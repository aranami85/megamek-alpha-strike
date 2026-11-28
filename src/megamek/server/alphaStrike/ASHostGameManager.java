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
import java.util.ArrayList;
import java.util.List;

import megamek.common.Player;
import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.AlphaStrikeElement;
import megamek.common.alphaStrike.conversion.ASConverter;
import megamek.common.alphaStrike.play.ASLobbySupport;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.enums.GamePhase;
import megamek.common.game.Game;
import megamek.common.game.IGame;
import megamek.common.net.packets.Packet;
import megamek.common.units.Entity;
import megamek.logging.MMLogger;
import megamek.server.IGameManager;
import megamek.server.Server;
import megamek.server.commands.ServerCommand;
import megamek.server.totalWarfare.TWGameManager;
import megamek.common.interfaces.ReportEntry;

/**
 * Game manager for an Alpha Strike game that is set up in MegaMek's normal lobby ("Host Alpha Strike Game").
 *
 * The lobby part is run by MegaMek's own Total Warfare game manager, so the lobby looks and works exactly like a
 * normal MegaMek game (players, teams, unit selector, forces, skills, maps, deployment edges...). When everyone has
 * clicked Done and the map has been made, the units are converted to Alpha Strike cards with MegaMek's ASConverter and
 * this manager hands over to the {@link ASGameManager}. The clients are told (by a server chat line) to reopen as
 * Alpha Strike clients; they reconnect with the same name and take their player back.
 */
public class ASHostGameManager implements IGameManager {

    private static final MMLogger LOGGER = MMLogger.create(ASHostGameManager.class);

    private final LobbyManager lobby = new LobbyManager(this);
    private ASGameManager battle;

    /** MegaMek's normal game manager, except that it stops after the map is made (end of the EXCHANGE phase). */
    static class LobbyManager extends TWGameManager {
        private final ASHostGameManager host;

        LobbyManager(ASHostGameManager host) {
            this.host = host;
        }

        @Override
        protected void endCurrentPhase() {
            if (getGame().getPhase() == GamePhase.EXCHANGE) {
                host.startBattle();
            } else {
                super.endCurrentPhase();
            }
        }
    }

    private IGameManager current() {
        return (battle != null) ? battle : lobby;
    }

    /** True once the lobby has been turned into the Alpha Strike battle. */
    public boolean inBattle() {
        return battle != null;
    }

    /** Converts the lobby's game into an Alpha Strike game and switches to it. */
    synchronized void startBattle() {
        Game twGame = lobby.getGame();
        ASGame asGame = new ASGame();
        List<String> notes = new ArrayList<>();
        for (Player player : twGame.getPlayersList()) {
            asGame.addPlayer(player.getId(), player);
        }
        asGame.setBoard(0, twGame.getBoard(0));
        int converted = 0;
        // the battlefield conditions from AS Settings (Battlefield tab), random ones rolled now [pp. 61-64]
        megamek.common.alphaStrike.play.ASEnvironment env = megamek.common.alphaStrike.play.ASEnvironment.fromSpec(
              envSpec, megamek.common.compute.Compute::d6, notes);
        asGame.getRules().env = env;
        asGame.getRules().setOptions(options);
        asGame.terrainChanged();                        // (the special terrain rule decides what the map is)
        for (Entity entity : twGame.getEntitiesVector()) {
            if (!ASConverter.canConvert(entity)) {
                notes.add(ASMessages.getString("ASHostGameManager.noCard", entity.getShortName()));
                continue;
            }
            try {
                AlphaStrikeElement element = ASConverter.convert(entity);
                element.setId(entity.getId());
                element.setOwnerId(entity.getOwnerId());
                ASUnit unit = new ASUnit(element);
                String cannot = env.cannotOperate(unit);
                if (cannot != null) {
                    notes.add(cannot);                // vacuum: it can't take part [p. 61]
                    continue;
                }
                int move = env.adjustMove(unit, unit.moveIn);
                int jump = env.adjustJump(unit.jumpIn);
                unit.gravityBonus = Math.max(0, move - unit.moveIn);
                unit.gravityJumpBonus = Math.max(0, jump - unit.jumpIn);
                unit.moveIn = move;
                unit.jumpIn = jump;
                asGame.addUnit(unit);
                converted++;
            } catch (Exception ex) {
                LOGGER.error(ex, "Could not convert {}", entity.getShortName());
                notes.add(ASMessages.getString("ASHostGameManager.notConverted", entity.getShortName()));
            }
        }
        copyC3Networks(twGame, asGame);
        if (options.contains(megamek.common.alphaStrike.play.ASRules.OPT_ALT_AMMO)) {
            for (ASUnit u : asGame.getUnits()) {             // alternate munitions picked in the lobby [p. 143]
                u.ammo = megamek.common.alphaStrike.play.ASAmmo.valid(u, ammo.getOrDefault(u.getId(), 0));
            }
        }
        for (Player player : asGame.getPlayersList()) {
            boolean ownsUnits = asGame.getUnits().stream().anyMatch(u -> u.getOwnerId() == player.getId());
            if (!ownsUnits) {
                player.setObserver(true);
            }
            // everyone reconnects with the Alpha Strike client and takes their player back
            player.setGhost(true);
            player.setDone(false);
        }
        if (asGame.sides().size() > 2) {
            notes.add(ASMessages.getString("ASHostGameManager.twoSides"));
        }
        asGame.setupTeams();
        asGame.getRules().maxTurns = rounds;
        asGame.getRules().frontLoaded = frontLoaded;
        asGame.getRules().setOptions(options);
        asGame.setPhase(GamePhase.STARTING_SCENARIO);
        for (String line : env.describe()) {
            notes.add(ASMessages.getString("ASHostGameManager.condition", line));
        }
        for (String note : notes) {
            lobby.sendServerChat(note);
        }
        LOGGER.info("Switching to Alpha Strike: {} units", converted);
        // tell the lobby clients to reopen as Alpha Strike clients (they still speak the lobby's protocol right now)
        lobby.sendServerChat(ASLobbySupport.SWITCH_TAG + " " + ASMessages.getString("ASHostGameManager.converted",
              converted));
        ASGameManager asManager = new ASGameManager();
        asManager.setGame(asGame);
        battle = asManager;
    }

    // --- IGameManager: everything goes to the current manager ------------------------------------

    @Override
    public IGame getGame() {
        return current().getGame();
    }

    @Override
    public void setGame(IGame g) {
        current().setGame(g);
        if ((battle == null) && (g instanceof Game twGame) && (twGame.getVictoryContext() != null)
              && (twGame.getVictoryContext().get(ASLobbySupport.SAVE_KEY) instanceof String saved)) {
            // a lobby save made in an Alpha Strike lobby: take its settings and ammo back
            twGame.getVictoryContext().remove(ASLobbySupport.SAVE_KEY);
            rounds = ASLobbySupport.parseRounds(saved, rounds);
            frontLoaded = ASLobbySupport.parseFrontLoaded(saved);
            options = java.util.Set.copyOf(ASLobbySupport.parseOptions(saved));
            envSpec = ASLobbySupport.parseEnv(saved);
            ammo.clear();
            ammo.putAll(ASLobbySupport.parseAmmo(saved));
            LOGGER.info("Alpha Strike lobby save loaded: {}", saved);
        }
    }

    /**
     * Before a save in the lobby: puts the Alpha Strike settings and ammo into the game (MegaMek saves the game's
     * victory context with it), so loading the save brings back an Alpha Strike lobby.
     */
    private void stampLobbySave() {
        Game twGame = lobby.getGame();
        java.util.HashMap<String, Object> ctx = (twGame.getVictoryContext() != null) ? twGame.getVictoryContext()
              : new java.util.HashMap<>();
        ctx.put(ASLobbySupport.SAVE_KEY, ASLobbySupport.settingsLine(rounds, frontLoaded, options, envSpec) + "\n"
              + ASLobbySupport.ammoLine(ammo));
        twGame.setVictoryContext(ctx);
    }

    @Override
    public void resetGame() {
        current().resetGame();
    }

    @Override
    public void disconnect(Player player) {
        current().disconnect(player);
    }

    @Override
    public void sendCurrentInfo(int connId) {
        current().sendCurrentInfo(connId);
        if (battle == null) {
            lobby.sendServerChat(connId, ASLobbySupport.LOBBY_TAG + " "
                  + ASMessages.getString("ASHostGameManager.lobbyNote"));
            lobby.sendServerChat(connId, ASLobbySupport.settingsLine(rounds, frontLoaded, options, envSpec));
            lobby.sendServerChat(connId, ASLobbySupport.ammoLine(ammo));
        }
    }

    @Override
    public void send(Packet packet) {
        current().send(packet);
    }

    @Override
    public void send(int connId, Packet p) {
        current().send(connId, p);
    }

    @Override
    public void saveGame(String fileName, boolean sendChat) {
        if (battle == null) {
            stampLobbySave();
        }
        current().saveGame(fileName, sendChat);
    }

    @Override
    public void sendSaveGame(int connId, String fileName, String localPath) {
        if (battle == null) {
            stampLobbySave();
        }
        current().sendSaveGame(connId, fileName, localPath);
    }

    @Override
    public void removeAllEntitiesOwnedBy(Player player) {
        current().removeAllEntitiesOwnedBy(player);
    }

    @Override
    public void handlePacket(int connId, Packet packet) {
        current().handlePacket(connId, packet);
    }

    @Override
    public void handleCfrPacket(Server.ReceivedPacket rp) {
        current().handleCfrPacket(rp);
    }

    @Override
    public void requestGameMaster(Player player) {
        current().requestGameMaster(player);
    }

    @Override
    public List<ServerCommand> getCommandList(Server server) {
        List<ServerCommand> commands = new ArrayList<>(lobby.getCommandList(server));
        commands.add(new ASSettingsCommand(server, this));
        commands.add(new ASAmmoCommand(server, this));
        commands.addAll(ASGameCommand.commands(server, () -> battle));
        return commands;
    }

    private int rounds = new megamek.common.alphaStrike.play.ASRules().maxTurns;
    private boolean frontLoaded;
    private java.util.Set<String> options = megamek.common.alphaStrike.play.ASRules.DEFAULT_OPTIONS;

    /** Game length chosen in the lobby (0 = until one side is destroyed). */
    int rounds() {
        return rounds;
    }

    /** Front loaded turn order chosen in the lobby. */
    boolean frontLoaded() {
        return frontLoaded;
    }

    /** Optional rules chosen in the lobby (ASRules.OPTIONS keys). */
    java.util.Set<String> options() {
        return options;
    }

    /** Alternate munitions picked in the lobby: entity id -> loadout (ASAmmo) [p. 143]. */
    private final java.util.Map<Integer, Integer> ammo = new java.util.concurrent.ConcurrentHashMap<>();

    /** The lobby's alternate munitions (entity id -> loadout); changed by ASAmmoCommand. */
    java.util.Map<Integer, Integer> ammo() {
        return ammo;
    }

    /** The lobby's game (MegaMek's units, before the battle). */
    Game lobbyGame() {
        return lobby.getGame();
    }

    /** New settings from the AS Settings dialog (via ASSettingsCommand). */
    void setSettings(int rounds, boolean frontLoaded, java.util.Set<String> options) {
        setSettings(rounds, frontLoaded, options, envSpec);
    }

    /** New settings with the battlefield conditions (the Battlefield tab, ASEnvironment spec). */
    void setSettings(int rounds, boolean frontLoaded, java.util.Set<String> options, String env) {
        this.rounds = rounds;
        this.frontLoaded = frontLoaded;
        this.options = java.util.Set.copyOf(options);
        this.envSpec = env;
    }

    /** The battlefield conditions chosen in the lobby (ASEnvironment spec; random ones are rolled at the start). */
    String envSpec() {
        return envSpec;
    }

    private String envSpec = megamek.common.alphaStrike.play.ASEnvironment.DEFAULT_SPEC;

    @Override
    public void addReport(ReportEntry r) {
        current().addReport(r);
    }

    @Override
    public void calculatePlayerInitialCounts() {
        current().calculatePlayerInitialCounts();
    }

    @Override
    public void requestTeamChangeForPlayer(int teamID, Player player) {
        current().requestTeamChangeForPlayer(teamID, player);
    }

    /**
     * Carries the C3 networks set up in the lobby (MegaMek's own C3 links, also saved in MUL files) over to the
     * Alpha Strike units: c3Parent = the unit's master, c3Net = one id per whole network.
     */
    private static void copyC3Networks(Game twGame, ASGame asGame) {
        java.util.Map<String, Integer> nhNets = new java.util.HashMap<>();
        for (ASUnit u : asGame.getUnits()) {
            Entity e = twGame.getEntity(u.getId());
            if ((e == null) || (u.c3Type == ASUnit.C3_NONE)) {
                continue;
            }
            if ((u.c3Type == ASUnit.C3_IMPROVED) || (u.c3Type == ASUnit.C3_NOVA)) {
                String net = e.getC3NetId();
                long members = (net == null) ? 0 : twGame.getEntitiesVector().stream()
                      .filter(o -> net.equals(o.getC3NetId())).count();
                if (members >= 2) {
                    u.c3Net = nhNets.computeIfAbsent(net, k -> 100000 + nhNets.size());
                }
                continue;
            }
            int master = e.getC3MasterId();
            u.c3Parent = (master == e.getId()) ? -1 : master;
        }
        // network id = the top master of each chain; units with no master and no members stay out
        for (ASUnit u : asGame.getUnits()) {
            if ((u.c3Type != ASUnit.C3_MASTER) && (u.c3Type != ASUnit.C3_SLAVE)) {
                continue;
            }
            ASUnit top = u;
            for (int k = 0; (k < 12) && (top.c3Parent >= 0) && (asGame.getUnit(top.c3Parent) != null); k++) {
                top = asGame.getUnit(top.c3Parent);
            }
            final ASUnit root = top;
            boolean hasMembers = (root != u) || asGame.getUnits().stream().anyMatch(o -> o.c3Parent == root.getId());
            if (hasMembers) {
                u.c3Net = root.getId();
            }
        }
    }
}
