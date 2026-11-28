/*
 * Copyright (C) 2026 The MegaMek Team. All Rights Reserved.
 *
 * This file is part of MegaMek.
 *
 * MegaMek is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License (GPL),
 * version 3 or (at your option) any later version,
 * as published by the Free Software Foundation.
 *
 * MegaMek is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * A copy of the GPL should have been included with this project;
 * if not, see <https://www.gnu.org/licenses/>.
 *
 * NOTICE: The MegaMek organization is a non-profit group of volunteers
 * creating free software for the BattleTech community.
 *
 * MechWarrior, BattleMech, `Mech and AeroTech are registered trademarks
 * of The Topps Company, Inc. All Rights Reserved.
 *
 * Catalyst Game Labs and the Catalyst Game Labs logo are trademarks of
 * InMediaRes Productions, LLC.
 *
 * MechWarrior Copyright Microsoft Corporation. MegaMek was created under
 * Microsoft's "Game Content Usage Rules"
 * <https://www.xbox.com/en-US/developers/rules> and it is not endorsed by or
 * affiliated with Microsoft.
 */
package megamek.server.alphaStrike;

import megamek.common.alphaStrike.ASMessages;
import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import megamek.common.Player;
import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.play.ASEngine;
import megamek.common.alphaStrike.play.ASGameRecord;
import megamek.common.alphaStrike.play.ASGameState;
import megamek.common.alphaStrike.play.ASLobbySupport;
import megamek.common.alphaStrike.play.ASSaveFile;
import megamek.common.alphaStrike.play.ASSituation;
import megamek.common.alphaStrike.play.ASOrder;
import megamek.common.alphaStrike.play.ASTurn;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.compute.Compute;
import megamek.common.enums.GamePhase;
import megamek.common.game.IGame;
import megamek.common.game.InGameObject;
import megamek.common.interfaces.ReportEntry;
import megamek.common.net.enums.PacketCommand;
import megamek.common.net.packets.Packet;
import megamek.logging.MMLogger;
import megamek.server.AbstractGameManager;
import megamek.server.Server;
import megamek.server.commands.ServerCommand;

/**
 * The server side of an Alpha Strike game: runs the phases, checks every order a player sends, applies the rules
 * ({@link ASEngine}) and tells the clients what happened. Modelled on the Strategic BattleForce game manager.
 *
 * Phase flow per round: INITIATIVE (rolled automatically) - MOVEMENT (one unit per turn, sides alternating) - FIRING
 * (one unit per turn; initiative loser first) - END (crits, wrecks, heat; automatic) - END_REPORT (every player
 * clicks Done) - next round, or VICTORY when a side is wiped out or the turn limit is reached.
 */
public final class ASGameManager extends AbstractGameManager {

    private static final MMLogger LOGGER = MMLogger.create(ASGameManager.class);

    private ASGame game;
    private ASEngine engine;
    private final List<String> pendingReports = new ArrayList<>();
    /** Let players set up their units before round 1 (-Das.deploy=false skips it). */
    /** The side that won the setup Initiative roll (it places second). */
    private int setupWinner;
    private final boolean deployEnabled = !"false".equalsIgnoreCase(System.getProperty("as.deploy"));
    private final Random deployRandom = new Random();

    /** The battle before deployment (for "restart"); null until the battle starts. */
    private ASGameState startState;
    /** Every decision of this battle, for the AI prediction report. */
    private ASGameRecord record;
    /** A loaded game waits for everyone to reconnect, then carries on where it was saved. */
    private boolean resuming;
    private String lastResult = "";

    private record PendingPacket(int recipient, Packet packet) {}

    /**
     * Packets waiting to go out together. Players can (re)connect at the same moment on different threads, so
     * everything that adds to or sends this list is synchronized (in 0.7.12.1 two players reconnecting at once to a
     * loaded game could lose the map).
     */
    private final List<PendingPacket> pendingPackets = new ArrayList<>();

    @Override
    public ASGame getGame() {
        return game;
    }

    @Override
    public void setGame(IGame g) {
        if (!(g instanceof ASGame asGame)) {
            LOGGER.fatal("Attempted to set game to incorrect class.");
            return;
        }
        game = asGame;
        engine = new ASEngine(game, Compute::d6);
    }

    // --- packets ---------------------------------------------------------------------------------

    @Override
    public synchronized void handlePacket(int connId, Packet packet) {
        super.handlePacket(connId, packet);
        try {
            switch (packet.command()) {
                case ENTITY_MOVE, ENTITY_ATTACK -> receiveOrder(connId, (ASOrder) packet.getObject(0));
                default -> { }
            }
        } catch (Exception e) {
            LOGGER.error("Bad Alpha Strike order", e);
        }
        sendPendingPackets();
    }

    private synchronized void sendPendingPackets() {
        if (game.takeTerrainChanged()) {
            // a building was damaged or collapsed: everyone gets the map again (first, before the unit updates)
            pendingPackets.add(0, new PendingPacket(Player.PLAYER_NONE, packetHelper.createBoardsPacket()));
        }
        if (pendingPackets.isEmpty()) {
            return;
        }
        List<PendingPacket> toSend = new ArrayList<>(pendingPackets);
        pendingPackets.clear();
        for (Player player : game.getPlayersList()) {
            List<Packet> packets = toSend.stream()
                  .filter(p -> (p.recipient == Player.PLAYER_NONE) || (p.recipient == player.getId()))
                  .map(PendingPacket::packet)
                  .toList();
            if (!packets.isEmpty()) {
                super.send(player.getId(), new Packet(PacketCommand.MULTI_PACKET, new ArrayList<>(packets)));
            }
        }
    }

    @Override
    public synchronized void send(Packet packet) {
        pendingPackets.add(new PendingPacket(Player.PLAYER_NONE, packet));
    }

    @Override
    public synchronized void send(int connId, Packet p) {
        pendingPackets.add(new PendingPacket(connId, p));
    }

    private Packet unitsPacket() {
        return new Packet(PacketCommand.SENDING_ENTITIES, new ArrayList<InGameObject>(game.getInGameObjects()),
              new ArrayList<>(game.getGraveyard()), game.getForces());
    }

    private Packet unitPacket(ASUnit unit) {
        return new Packet(PacketCommand.ENTITY_UPDATE, unit);
    }

    private Packet turnsPacket() {
        return new Packet(PacketCommand.SENDING_TURNS, new ArrayList<>(game.getTurnsList()));
    }

    /**
     * The battle's rules for the clients (optional rules such as "Units can enter buildings" change what the
     * player's screen shows as possible moves and attacks).
     */
    private Packet rulesPacket() {
        megamek.common.alphaStrike.play.ASRules copy = new megamek.common.alphaStrike.play.ASRules();
        copy.copyFrom(game.getRules());
        return new Packet(PacketCommand.SENDING_GAME_SETTINGS, copy);
    }

    private Packet allReportsPacket() {
        Map<Integer, List<String>> copy = new HashMap<>();
        game.getAllReports().forEach((round, lines) -> copy.put(round, new ArrayList<>(lines)));
        return new Packet(PacketCommand.SENDING_REPORTS_ALL, copy);
    }

    private Packet roundReportPacket(List<String> lines) {
        return new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(lines), game.getCurrentRound());
    }

    @Override
    public synchronized void sendCurrentInfo(int connId) {
        send(connId, packetHelper.createGameSettingsPacket());
        send(connId, rulesPacket());
        Player player = game.getPlayer(connId);
        if (player != null) {
            send(connId, packetHelper.createCurrentRoundNumberPacket());
            send(connId, packetHelper.createBoardsPacket());
            send(connId, allReportsPacket());
            send(connId, unitsPacket());
            send(connId, packetHelper.createPhaseChangePacket());
            // (a loaded game says whose turn it is once everyone is back - see carryOn)
            if (game.getPhase().usesTurns() && (game.getTurn() != null) && !resuming) {
                send(connId, turnsPacket());
                send(connId, packetHelper.createTurnIndexPacket(Player.PLAYER_NONE));
            }
        }
        sendPendingPackets();
        if (resuming && everyoneConnected()) {
            resuming = false;
            carryOn();
        }
    }

    // --- phases ------------------------------------------------------------------------------------

    @Override
    protected void prepareForCurrentPhase() {
        switch (game.getPhase()) {
            case INITIATIVE -> {
                if (game.getCurrentRound() >= 1) {
                    pendingReports.clear();       // (round 1 keeps the Deployment lines in its report)
                }
                resetPlayersDone(false);
                if (game.getCurrentRound() < 0) {
                    game.setCurrentRound(0);          // first round = round 1
                }
                incrementAndSendGameRound();
                deployAll();                          // (only units that have no position yet)
                engine.startTurn();
                List<String> envLines = new ArrayList<>();
                engine.environmentTurn(envLines);     // earthquake, wind [pp. 62-63]
                pendingReports.addAll(envLines);
                if (!envLines.isEmpty()) {
                    send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(envLines), -1)); // live log
                }
                send(rulesPacket());                  // (the conditions can change from turn to turn)
                List<Integer> sides = game.sides();
                if (sides.size() >= 2) {
                    List<String> lines = new ArrayList<>();
                    lines.add(ASMessages.getString("ASGameManager.round", game.getCurrentRound()));
                    int winner = engine.rollInitiative(sides.get(0), sides.get(1), lines);
                    game.setInitiativeWinner(winner);
                    pendingReports.addAll(lines);
                    send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(lines), -1)); // live log
                }
                send(unitsPacket());
            }
            case MOVEMENT, FIRING -> {
                setTurnsFor(game.getPhase());
                send(turnsPacket());
                send(unitsPacket());
            }
            case END -> {
                // (END isn't a "playable" phase, so MegaMek skips straight to endCurrentPhase(): do the work here)
                pendingReports.add(ASMessages.getString("ASGameManager.endPhase"));
                pendingReports.addAll(engine.endPhase());
                checkVictory();
                if (isGameOver()) {
                    finishRecord();
                }
                game.addReports(game.getCurrentRound(), pendingReports);
                send(roundReportPacket(pendingReports));
                pendingReports.clear();
                send(unitsPacket());
            }
            case DEPLOYMENT -> {
                // before round 1 [p. 30]: a setup Initiative roll, then the sides take turns placing one unit at a
                // time in their zone (the loser places first); uneven forces place in proportion like movement
                send(packetHelper.createBoardsPacket());     // everyone has the map, whoever reconnected first
                List<Integer> sides = game.sides();
                List<String> lines = new ArrayList<>();
                lines.add(ASMessages.getString("ASGameManager.deployment", ASEngine.DEPLOY_DEPTH * 2));
                if (sides.size() >= 2) {
                    setupWinner = rollSetupInitiative(sides.get(0), sides.get(1), lines);
                }
                pendingReports.addAll(lines);
                send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(lines), -1));
                setTurnsFor(GamePhase.DEPLOYMENT);
                send(turnsPacket());
                send(unitsPacket());
            }
            case END_REPORT, VICTORY -> {
                resetPlayersDone(true);
                transmitAllPlayerDones();
            }
            default -> { }
        }
    }

    @Override
    protected void executeCurrentPhase() {
        switch (game.getPhase()) {
            case DEPLOYMENT, MOVEMENT, FIRING -> changeToNextTurn(Player.PLAYER_NONE);
            default -> { }
        }
    }

    @Override
    protected void endCurrentPhase() {
        switch (game.getPhase()) {
            case LOUNGE, EXCHANGE, STARTING_SCENARIO -> {
                startState = ASGameState.capture(game, setupWinner, pendingReports);
                startRecord();
                changePhase(deployEnabled ? GamePhase.DEPLOYMENT : GamePhase.INITIATIVE);
            }
            case DEPLOYMENT, INITIATIVE_REPORT -> changePhase(GamePhase.INITIATIVE);
            case INITIATIVE -> changePhase(GamePhase.MOVEMENT);
            case MOVEMENT -> changePhase(GamePhase.FIRING);
            case FIRING -> changePhase(GamePhase.END);
            case END -> changePhase(isGameOver() ? GamePhase.VICTORY : GamePhase.END_REPORT);
            case END_REPORT -> changePhase(GamePhase.INITIATIVE);
            default -> { }
        }
        sendPendingPackets();
    }

    private void resetPlayersDone(boolean report) {
        for (Player player : game.getPlayersList()) {
            player.setDone(false);
        }
    }

    // --- turns ---------------------------------------------------------------------------------

    /** Builds this phase's turn list from Alpha Strike's alternating order. */
    private void setTurnsFor(GamePhase phase) {
        List<Integer> sides = game.sides();
        List<ASTurn> turns = new ArrayList<>();
        if (sides.size() >= 2) {
            boolean deploying = phase.isDeployment();
            int winner = deploying ? setupWinner : game.getInitiativeWinner();
            int loser = (sides.get(0) == winner) ? sides.get(1) : sides.get(0);
            List<Integer> order;
            if (deploying) {
                order = engine.deploymentOrder(loser, winner);
            } else if (phase.isMovement()) {
                order = engine.movementOrder(loser, winner);
            } else {
                order = engine.combatOrder(loser, winner);
            }
            // units left to act per player, to share a team's steps among its players
            Map<Integer, Integer> left = new HashMap<>();
            for (ASUnit u : game.getUnits()) {
                boolean counts = deploying ? (u.position == null) : (u.position != null);
                if (u.alive() && counts) {
                    left.merge(u.getOwnerId(), 1, Integer::sum);
                }
            }
            for (int side : order) {
                int bestPlayer = Player.PLAYER_NONE;
                int most = 0;
                for (Player p : game.getPlayersList()) {
                    int n = left.getOrDefault(p.getId(), 0);
                    if ((game.sideOfPlayer(p.getId()) == side) && (n > most)) {
                        most = n;
                        bestPlayer = p.getId();
                    }
                }
                if (bestPlayer != Player.PLAYER_NONE) {
                    left.merge(bestPlayer, -1, Integer::sum);
                    turns.add(new ASTurn(bestPlayer));
                }
            }
        }
        game.setTurns(turns);
        game.resetTurnIndex();
    }

    private void changeToNextTurn(int prevPlayerId) {
        if (!game.hasMoreTurns()) {
            endCurrentPhase();
            return;
        }
        ASTurn next = game.changeToNextTurn();
        boolean valid = next.isValid(game);
        while (game.hasMoreTurns() && !valid) {
            next = game.changeToNextTurn();
            valid = next.isValid(game);
        }
        if (!valid) {
            endCurrentPhase();
            return;
        }
        send(packetHelper.createTurnIndexPacket(prevPlayerId));
        Player player = game.getPlayer(next.playerId());
        if ((player != null) && player.isGhost()) {
            sendGhostSkipMessage(player);
        }
    }

    // --- orders --------------------------------------------------------------------------------

    private void receiveOrder(int connId, ASOrder order) {
        if (game.getPhase().isDeployment()) {
            receiveDeployment(connId, order);
            return;
        }
        ASTurn turn = game.getTurn();
        ASUnit unit = game.getUnit(order.unitId());
        if ((turn == null) || (unit == null) || !turn.isValid(connId, unit, game)) {
            LOGGER.error("Player {} sent an order for unit {} out of turn", connId, order.unitId());
            send(connId, turnsPacket());
            send(connId, packetHelper.createTurnIndexPacket(Player.PLAYER_NONE));
            return;
        }
        if (order.isMove() && game.getPhase().isMovement()) {
            int dest = game.asBoard().index(new megamek.common.board.Coords(order.x(), order.y()));
            if (!engine.isLegalMove(unit, dest, order.mode(), order.air())) {
                LOGGER.error("Illegal move for {}: {}", unit, order);
                send(connId, unitPacket(unit));
                return;
            }
            String where = hexName(new megamek.common.board.Coords(order.x(), order.y()));
            recordDecision(connId, unit, 0, new int[] { unit.getId(), dest, order.mode(), order.facing() },
                  (order.mode() == ASUnit.STAND) ? ASMessages.getString("ASGameManager.recordStand", unit.name, where)
                  : ASMessages.getString("ASGameManager.recordMove", unit.name, ASUnit.modeName(order.mode()), where));
            String from = hexName(unit.position);
            List<String> flight = engine.applyMove(unit, dest, order.mode(), order.facing(), order.air(),
                  order.targetId(), order.hullDown());
            if ((order.mode() != ASUnit.STAND) && (order.mode() != ASUnit.IMMOBILE)) {
                String verb = switch (order.mode()) {
                    case ASUnit.JUMP -> ASMessages.getString("ASGameManager.jumps");
                    case ASUnit.SPRINT -> ASMessages.getString("ASGameManager.sprints");
                    default -> ASMessages.getString("ASGameManager.moves");
                };
                String line = ASMessages.getString("ASGameManager.moveLine", tag(unit), verb, from,
                      hexName(unit.position));
                pendingReports.add(line);
                send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(List.of(line)), -1)); // live log
            }
            if (!flight.isEmpty()) {                       // take-off, landing, QuadVee conversion, crash
                pendingReports.addAll(flight);
                send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(flight), -1));
            }
            send(unitPacket(unit));
            for (ASUnit rider : engine.passengers(unit)) {
                send(unitPacket(rider));                   // the riders moved along with it
            }
        } else if (!order.isMove() && game.getPhase().isFiring()) {
            ASUnit chosen = game.getUnit(order.targetId());
            recordDecision(connId, unit, 1, new int[] { unit.getId(), order.targetId(), order.physical() ? 1 : 0,
                  order.overheat() }, (chosen == null) ? ASMessages.getString("ASGameManager.recordHold", unit.name)
                  : ASMessages.getString(order.physical() ? "ASGameManager.recordPhysical"
                  : "ASGameManager.recordAttack", unit.name, chosen.name)
                  + ((order.overheat() > 0) ? " OV" + order.overheat() : ""));
            unit.stealthSwitch = order.stealthSwitch() && unit.canSwitchStealth();   // (in the End Phase) [p. 79]
            unit.lightSwitch = ((order.ammoUse() & ASOrder.LIGHT_SWITCH) != 0) && unit.searchlight;   // [p. 62]
            if (order.boobyTrap() && unit.hasKind(ASUnit.K_BT)) {
                List<String> lines = engine.boobyTrap(unit);    // instead of any attack [p. 84]
                pendingReports.addAll(lines);
                send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(lines), -1));
                send(unitsPacket());
                changeToNextTurn(connId);
                return;
            }
            List<String> lines = engine.applyAttack(unit, order.targetId(), order.physical(), order.overheat(),
                  order.rearTargetId(), order.artTarget(), order.holdEmp(), order.ammoUse() & ~ASOrder.LIGHT_SWITCH,
                  order.tagTarget());
            pendingReports.addAll(lines);
            send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(lines), -1)); // live combat log
            send(unitPacket(unit));
            if ((order.artTarget() != ASEngine.ART_NONE) && (unit.artPackedNow() != 0)) {
                send(unitsPacket());                    // artillery: anyone in the area may have been hit
            }
            ASUnit target = game.getUnit(order.targetId());
            if (target != null) {
                send(unitPacket(target));
            }
            ASUnit rearTarget = game.getUnit(order.rearTargetId());
            if ((rearTarget != null) && (rearTarget != target)) {
                send(unitPacket(rearTarget));
            }
        } else {
            LOGGER.error("Order {} doesn't fit phase {}", order, game.getPhase());
            return;
        }
        changeToNextTurn(connId);
    }

    /** Deployment Phase: on their turn, a player places one of their units in their zone. */
    private void receiveDeployment(int connId, ASOrder order) {
        ASTurn turn = game.getTurn();
        ASUnit unit = game.getUnit(order.unitId());
        boolean validTurn = (turn != null) && (unit != null) && turn.isValid(connId, unit, game);
        int dest = game.asBoard().index(new megamek.common.board.Coords(order.x(), order.y()));
        if (!validTurn || !order.isMove() || !engine.placeUnit(unit, dest, order.facing(), order.air())) {
            LOGGER.error("Player {} sent a bad deployment order {}", connId, order);
            send(connId, turnsPacket());
            send(connId, packetHelper.createTurnIndexPacket(Player.PLAYER_NONE));
            send(connId, unitsPacket());
            return;
        }
        String line = ASMessages.getString("ASGameManager.placed", tag(unit), hexName(unit.position));
        pendingReports.add(line);
        send(new Packet(PacketCommand.SENDING_REPORTS, new ArrayList<>(List.of(line)), -1));
        send(unitPacket(unit));
        changeToNextTurn(connId);
    }

    private static String hexName(megamek.common.board.Coords c) {
        return String.format("%02d%02d", c.getX() + 1, c.getY() + 1);
    }

    private String tag(ASUnit unit) {
        Player p = game.getPlayer(unit.getOwnerId());
        return "[" + ((p != null) ? p.getName() : "?") + "] " + unit.name;
    }

    // --- deployment and victory -------------------------------------------------------------------

    /** Units without a position deploy automatically along their player's edge (scenario "deploy:"). */
    /** The setup Initiative roll [p. 30]: 2d6 each, re-roll ties; the loser places first. Returns the winner. */
    private int rollSetupInitiative(int sideA, int sideB, List<String> lines) {
        int a;
        int b;
        do {
            a = engine.roll2d6();
            b = engine.roll2d6();
        } while (a == b);
        int winner = (a > b) ? sideA : sideB;
        int loser = (winner == sideA) ? sideB : sideA;
        lines.add(ASMessages.getString("ASGameManager.setupInitiative", game.sideName(sideA), a, game.sideName(sideB),
              b, game.sideName(loser)));
        return winner;
    }

    private void deployAll() {
        for (int side : game.sides()) {
            engine.deploy(side, engine.deployEdge(side), deployRandom);
        }
    }

    private boolean isGameOver() {
        long sidesLeft = game.sides().stream().filter(s -> game.aliveCount(s) > 0).count();
        int maxRounds = game.getRules().maxTurns;           // 0 = until one side is destroyed
        return (sidesLeft <= 1) || ((maxRounds > 0) && (game.getCurrentRound() >= maxRounds));
    }

    private void checkVictory() {
        if (!isGameOver()) {
            return;
        }
        List<Integer> sides = game.sides();
        List<Integer> alive = sides.stream().filter(s -> game.aliveCount(s) > 0).toList();
        String result;
        if (alive.size() == 1) {
            result = ASMessages.getString("ASGameManager.wins", game.sideName(alive.get(0)));
        } else if (alive.isEmpty()) {
            result = ASMessages.getString("ASGameManager.drawNobody");
        } else {
            // out of time: whoever has more left wins [same as the simulator]
            int a = sides.get(0);
            int b = sides.get(1);
            double sa = engine.score(a);
            double sb = engine.score(b);
            result = (Math.abs(sa - sb) < 0.05) ? ASMessages.getString("ASGameManager.drawTime")
                  : ASMessages.getString("ASGameManager.winsOnPoints", game.sideName((sa > sb) ? a : b));
            result += ASMessages.getString("ASGameManager.strengthLeft", game.sideName(a), Math.round(100 * sa),
                  game.sideName(b), Math.round(100 * sb));
        }
        lastResult = ASMessages.getString("ASGameManager.gameOver", result);
        pendingReports.add(lastResult);
    }

    // --- game record, save, load, restart ----------------------------------------------------------

    private static String now(String pattern) {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern(pattern));
    }

    private void startRecord() {
        List<String> names = new ArrayList<>();
        for (int side : game.sides()) {
            names.add(game.sideName(side));
        }
        record = new ASGameRecord(String.join(" vs ", names), now("yyyy-MM-dd HH:mm"));
        var msg = ASSituation.JSON.createObjectNode();
        ASSituation.putSituation(msg, game);
        record.setMap(game.asBoard().width, game.asBoard().height, msg.get("hexes").toString());
        for (ASUnit u : game.getUnits()) {
            record.unitNames().put(u.getId(), u.name);
        }
    }

    /** Notes what a player did and the situation they did it in (for the AI prediction report). */
    private void recordDecision(int playerId, ASUnit unit, int phase, int[] actual, String text) {
        if (record == null) {
            return;
        }
        try {
            Player p = game.getPlayer(playerId);
            String situation = ASSituation.decisionMessage(game, playerId, phase, game.eligibleUnits(playerId),
                  false).toString();
            record.add(new ASGameRecord.Entry(game.getCurrentRound(), phase, (p == null) ? "?" : p.getName(),
                  (p != null) && p.isBot(), unit.name, situation, actual, text));
        } catch (Exception ex) {
            LOGGER.warn("Could not record a decision: {}", ex.getMessage());
        }
    }

    private void finishRecord() {
        if (record == null) {
            return;
        }
        record.setResult(List.of(lastResult));
        writeRecord();
    }

    /**
     * Writes the game record so far to savegames/alphastrike/records.
     *
     * @return the file, or null if there is nothing to write
     */
    File writeRecord() {
        if ((record == null) || record.entries().isEmpty()) {
            return null;
        }
        File file = new File(ASSaveFile.RECORD_DIR, ASSaveFile.safeName(record.started().replace(':', '-') + " "
              + record.title()) + ASSaveFile.RECORD_EXT);
        try {
            ASSaveFile.write(file, record);
            return file;
        } catch (IOException ex) {
            LOGGER.error(ex, "Could not write the game record {}", file);
            return null;
        }
    }

    /**
     * Saves the battle, with the battle before deployment and the record so far.
     *
     * @param name a name (saved as savegames/name.asgame) or a full path (File - Save Game)
     *
     * @return the file
     *
     * @throws IOException if it can't be written
     */
    File save(String name) throws IOException {
        Map<String, String> bots = new HashMap<>();
        for (Player p : game.getPlayersList()) {
            if (p.isBot()) {
                bots.put(p.getName(), ASLobbySupport.botType(p.getName()));
            }
        }
        File file;
        if (new File(name).isAbsolute()) {
            // a path from File - Save Game; always an .asgame file, so no other kind of file can be overwritten
            file = new File(name.endsWith(ASSaveFile.SAVE_EXT) ? name : name + ASSaveFile.SAVE_EXT);
        } else {
            file = new File(ASSaveFile.SAVE_DIR, ASSaveFile.safeName(name) + ASSaveFile.SAVE_EXT);
        }
        ASSaveFile.write(file, new ASSaveFile(ASGameState.capture(game, setupWinner, pendingReports), startState,
              bots, record));
        writeRecord();
        return file;
    }

    /** @return true if the battle can be saved (it has started and isn't over) */
    boolean inBattle() {
        return (startState != null) && !game.getPhase().isVictory();
    }

    /** @return true if the battle has started (it can be restarted, also once it is over) */
    boolean started() {
        return startState != null;
    }

    /**
     * Starts the battle again from deployment, with the same forces and map (everyone stays connected).
     *
     * @return false if the battle hasn't started yet
     */
    boolean restart() {
        if (startState == null) {
            return false;
        }
        writeRecord();
        startState.restoreInto(game, true);
        setupWinner = startState.setupWinner();
        pendingReports.clear();
        startRecord();
        for (Player p : game.getPlayersList()) {
            p.setDone(false);
        }
        send(rulesPacket());
        send(allReportsPacket());
        send(unitsPacket());
        send(packetHelper.createCurrentRoundNumberPacket());
        changePhase(deployEnabled ? GamePhase.DEPLOYMENT : GamePhase.INITIATIVE);
        sendPendingPackets();
        return true;
    }

    /**
     * Gets ready to carry on a saved battle: call after the server has the loaded game (server.setGame). The
     * players reconnect by name; when the last one is back, the battle carries on where it was saved.
     *
     * @param save the save file
     */
    public void resume(ASSaveFile save) {
        startState = save.start();
        record = (save.record() != null) ? save.record() : null;
        setupWinner = save.state().setupWinner();
        pendingReports.clear();
        pendingReports.addAll(save.state().pendingReports());
        save.botTypes().forEach(ASLobbySupport::setBotType);
        for (Player p : game.getPlayersList()) {
            p.setGhost(true);
            p.setDone(false);
        }
        resuming = true;
    }

    private boolean everyoneConnected() {
        for (Player p : game.getPlayersList()) {
            if (p.isGhost() && !p.isObserver() && game.getUnits().stream().anyMatch(u -> u.getOwnerId() == p.getId())) {
                return false;
            }
        }
        return true;
    }

    /** A loaded battle: everyone is back, so tell them whose turn it is (bots act on that). */
    private void carryOn() {
        sendServerChat(ASMessages.getString("ASGameManager.loaded", game.getCurrentRound(),
              game.getPhase().toString()));
        // everyone gets the map, the rules and the units again: the player who reconnected first can lose them
        // while the others connect
        send(rulesPacket());
        send(packetHelper.createCurrentRoundNumberPacket());
        send(packetHelper.createBoardsPacket());
        send(allReportsPacket());
        send(unitsPacket());
        send(packetHelper.createPhaseChangePacket());
        if (game.getPhase().usesTurns() && (game.getTurn() != null)) {
            send(turnsPacket());
            send(packetHelper.createTurnIndexPacket(Player.PLAYER_NONE));
        }
        sendPendingPackets();
    }

    // --- the rest of IGameManager ------------------------------------------------------------------

    @Override
    public void resetGame() {
    }

    @Override
    public void disconnect(Player player) {
        // While players are (re)connecting at the start, a disconnect is expected (the lobby window closing).
        if ((player == null) || (game.getPhase() == GamePhase.STARTING_SCENARIO) || game.getPhase().isVictory()) {
            return;
        }
        player.setGhost(true);
        transmitPlayerUpdate(player);
        sendServerChat(ASMessages.getString("ASGameManager.disconnected", player.getName()));
    }

    /** At the start, wait until every player who owns units has connected (bots and humans reconnecting). */
    @Override
    protected void checkReady() {
        if (game.getPhase() == GamePhase.STARTING_SCENARIO) {
            for (Player p : game.getPlayersList()) {
                if (p.isGhost() && !p.isObserver()
                      && game.getUnits().stream().anyMatch(u -> u.getOwnerId() == p.getId())) {
                    return;
                }
            }
        }
        super.checkReady();
    }

    @Override
    public void removeAllEntitiesOwnedBy(Player player) {
    }

    @Override
    public void handleCfrPacket(Server.ReceivedPacket rp) {
    }

    @Override
    public void requestGameMaster(Player player) {
    }

    @Override
    public List<ServerCommand> getCommandList(Server server) {
        return ASGameCommand.commands(server, () -> this);
    }

    @Override
    public void addReport(ReportEntry r) {
        pendingReports.add(r.text());
    }

    @Override
    public void calculatePlayerInitialCounts() {
    }

    @Override
    public void requestTeamChangeForPlayer(int teamID, Player player) {
    }

    @Override
    protected void transmitAllPlayerDones() {
        game.getPlayersList().forEach(p -> send(packetHelper.createPlayerDonePacket(p.getId())));
    }
}
