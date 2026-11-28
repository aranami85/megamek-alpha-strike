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
package megamek.common.alphaStrike;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Vector;
import java.util.stream.Collectors;

import megamek.common.Player;
import megamek.common.Report;
import megamek.common.Team;
import megamek.common.alphaStrike.play.ASBoard;
import megamek.common.alphaStrike.play.ASRules;
import megamek.common.alphaStrike.play.ASTurn;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.board.Board;
import megamek.common.enums.GamePhase;
import megamek.common.event.GameTurnChangeEvent;
import megamek.common.event.UnitChangedGameEvent;
import megamek.common.event.entity.GameEntityChangeEvent;
import megamek.common.event.GamePhaseChangeEvent;
import megamek.common.game.AbstractGame;
import megamek.common.game.InGameObject;
import megamek.common.interfaces.ReportEntry;
import megamek.common.options.GameOptions;
import megamek.common.options.OptionsConstants;

/**
 * An Alpha Strike game (ASCE rules played on MegaMek hex maps; see "Converting Alpha Strike to Hex Maps", ASCE pp.
 * 68-71). Built the same way as the Strategic BattleForce game ({@link megamek.common.strategicBattleSystems.SBFGame}):
 * this object holds the game state on the server and on every client; the rules live in
 * {@link megamek.common.alphaStrike.play.ASEngine}, the phase flow in megamek.server.alphaStrike.ASGameManager.
 *
 * Units are {@link ASUnit}s: an AlphaStrikeElement card plus its in-game state.
 */
public class ASGame extends AbstractGame {

    private GamePhase phase = GamePhase.UNKNOWN;
    private GamePhase lastPhase = GamePhase.UNKNOWN;
    private final GameOptions options = new GameOptions();
    private final ASRules rules = new ASRules();
    private final List<ASTurn> turnList = new ArrayList<>();
    private final List<InGameObject> graveyard = new ArrayList<>();
    private final Map<Integer, List<String>> reports = new HashMap<>();   // round -> report lines (HTML)
    private int initiativeWinner = -1;                                   // side (team) that won initiative
    private transient ASBoard asBoard;
    /** Set when a building was damaged or collapsed: the server sends the map again (see takeTerrainChanged). */
    private transient boolean terrainChanged;
    /** The MegaMek board the cached Alpha Strike map was read from. */
    private transient megamek.common.board.Board asBoardSource;

    /** Creates an empty Alpha Strike game (units, board and players are added afterwards). */
    public ASGame() {
        setBoard(0, new Board());
    }

    // --- rules helpers ---------------------------------------------------------------------------

    public ASRules getRules() {
        return rules;
    }

    /** The rules' view of the map (rebuilt when the board changes). */
    private transient boolean asBoardSpecial;

    public ASBoard asBoard() {
        if ((asBoard == null) || (asBoardSource != getBoard()) || (asBoard.width != getBoard().getWidth())
              || (asBoard.height != getBoard().getHeight()) || (asBoardSpecial != rules.specialTerrain)) {
            // (also when a new map arrived - buildings damaged... - or the special terrain rule changed)
            asBoard = new ASBoard(getBoard(), rules.specialTerrain);
            asBoardSource = getBoard();
            asBoardSpecial = rules.specialTerrain;
        }
        asBoard.infantryBuildings = rules.infantryBuildings;
        return asBoard;
    }

    /** The map changed during play (a building was damaged or collapsed): work out the Alpha Strike map again. */
    public void terrainChanged() {
        asBoard = null;
        terrainChanged = true;
    }

    /** True once after the map changed (for the server: send it to everyone). */
    public boolean takeTerrainChanged() {
        boolean changed = terrainChanged;
        terrainChanged = false;
        return changed;
    }

    @Override
    public void setBoard(int boardId, Board board) {
        super.setBoard(boardId, board);
        asBoard = null;
    }

    @Override
    public void receiveBoards(Map<Integer, Board> boards) {
        super.receiveBoards(boards);
        asBoard = null;
    }

    @Override
    public void receiveBoard(int boardId, Board board) {
        super.receiveBoard(boardId, board);
        asBoard = null;
    }

    public List<ASUnit> getUnits() {
        return inGameObjects.values().stream()
              .filter(ASUnit.class::isInstance)
              .map(ASUnit.class::cast)
              .sorted((a, b) -> Integer.compare(a.getId(), b.getId()))
              .collect(Collectors.toList());
    }

    /** The unit with this id, or null. */
    public ASUnit getUnit(int id) {
        InGameObject o = inGameObjects.get(id);
        return (o instanceof ASUnit u) ? u : null;
    }

    /** The side a unit fights for: its owner's team (or the owner alone without a team). */
    public int sideOf(ASUnit unit) {
        return sideOfPlayer(unit.getOwnerId());
    }

    /** The side (team number, or 1000 + player id for a player without a team) a player fights on. */
    public int sideOfPlayer(int playerId) {
        Player p = getPlayer(playerId);
        if (p == null) {
            return -1000 - playerId;
        }
        return (p.getTeam() > Player.TEAM_NONE) ? p.getTeam() : 1000 + playerId;
    }

    /** A side's name for the window and report: its players' names, or "Team n". */
    public String sideName(int side) {
        if (side >= 1000) {
            Player p = getPlayer(side - 1000);
            return (p != null) ? p.getName() : ASMessages.getString("ASGame.player", side - 1000);
        }
        List<String> names = getPlayersList().stream().filter(p -> p.getTeam() == side).map(Player::getName).toList();
        return names.isEmpty() ? ASMessages.getString("ASGame.team", side) : String.join(" & ", names);
    }

    /** The sides (teams) that have units, in order. */
    public List<Integer> sides() {
        return getUnits().stream().map(this::sideOf).distinct().sorted().collect(Collectors.toList());
    }

    /** How many units of a side are still on the battlefield. */
    public int aliveCount(int side) {
        return (int) getUnits().stream().filter(u -> u.alive() && (sideOf(u) == side)).count();
    }

    public int getInitiativeWinner() {
        return initiativeWinner;
    }

    public void setInitiativeWinner(int side) {
        initiativeWinner = side;
    }

    // --- units -----------------------------------------------------------------------------------

    /** Server-side. */
    public void addUnit(ASUnit unit) {
        int id = unit.getId();
        if ((id < 0) || inGameObjects.containsKey(id)) {
            id = getNextEntityId();
            unit.setId(id);
        }
        inGameObjects.put(id, unit);
    }

    /** Client-side: a changed unit from the server. */
    public void receiveUnit(InGameObject unit) {
        InGameObject old = inGameObjects.put(unit.getId(), unit);
        fireGameEvent(new UnitChangedGameEvent(this, old, unit));
    }

    /** Client-side: all units from the server. */
    public void setUnitList(List<InGameObject> units) {
        inGameObjects.clear();
        for (InGameObject unit : units) {
            inGameObjects.put(unit.getId(), unit);
        }
        fireGameEvent(new GameEntityChangeEvent(this, null));
    }

    @Override
    public int getNextEntityId() {
        return inGameObjects.keySet().stream().mapToInt(Integer::intValue).max().orElse(0) + 1;
    }

    @Override
    public void replaceUnits(List<InGameObject> units) {
        units.forEach(u -> inGameObjects.put(u.getId(), u));
    }

    @Override
    public List<InGameObject> getGraveyard() {
        return graveyard;
    }

    /** Not used in Alpha Strike games (units stay in the list, marked destroyed). */
    public void setGraveyard(List<InGameObject> newGraveyard) {
        graveyard.clear();
        graveyard.addAll(newGraveyard);
    }

    // --- turns -----------------------------------------------------------------------------------

    @Override
    public ASTurn getTurn() {
        if ((turnIndex < 0) || (turnIndex >= turnList.size())) {
            return null;
        }
        return turnList.get(turnIndex);
    }

    @Override
    public List<ASTurn> getTurnsList() {
        return Collections.unmodifiableList(turnList);
    }

    /** Sets the turn order for the current phase. */
    public void setTurns(List<ASTurn> newTurns) {
        turnList.clear();
        turnList.addAll(newTurns);
    }

    @Override
    public boolean hasMoreTurns() {
        return turnList.size() > turnIndex + 1;
    }

    /** Moves to the next turn of the current phase and returns it. */
    public ASTurn changeToNextTurn() {
        turnIndex++;
        return getTurn();
    }

    /** Client-side. */
    public void setTurnIndex(int index, int prevPlayerId) {
        turnIndex = index;
        ASTurn turn = getTurn();
        if (turn != null) {
            fireGameEvent(new GameTurnChangeEvent(this, getPlayer(turn.playerId()), prevPlayerId));
        }
    }

    /**
     * Server-side: sets the turn index without telling anyone (when a saved game is loaded or a battle restarts).
     *
     * @param index the index in this phase's turn list
     */
    public void restoreTurnIndex(int index) {
        turnIndex = index;
    }

    /** Units the given player may act with right now. */
    public List<ASUnit> eligibleUnits(int playerId) {
        ASTurn turn = getTurn();
        if ((turn == null) || (turn.playerId() != playerId)) {
            return List.of();
        }
        return getUnits().stream().filter(u -> turn.isValidEntity(u, this)).toList();
    }

    // --- phases ----------------------------------------------------------------------------------

    @Override
    public GamePhase getPhase() {
        return phase;
    }

    @Override
    public void setPhase(GamePhase phase) {
        this.phase = phase;
    }

    @Override
    public void receivePhase(GamePhase newPhase) {
        GamePhase old = phase;
        setPhase(newPhase);
        fireGameEvent(new GamePhaseChangeEvent(this, old, newPhase));
    }

    public GamePhase getLastPhase() {
        return lastPhase;
    }

    @Override
    public void setLastPhase(GamePhase lastPhase) {
        this.lastPhase = lastPhase;
    }

    @Override
    public boolean isCurrentPhasePlayable() {
        return switch (phase) {
            case INITIATIVE, END, TARGETING, PHYSICAL, OFFBOARD, OFFBOARD_REPORT, PREMOVEMENT, PRE_FIRING,
                 DEPLOY_MINEFIELDS, SET_ARTILLERY_AUTO_HIT_HEXES, TARGETING_REPORT -> false;
            case MOVEMENT, FIRING -> hasMoreTurns();
            case DEPLOYMENT -> true;            // (players set up, then click Done)
            default -> true;
        };
    }

    @Override
    public boolean isForceVictory() {
        return false;
    }

    // --- players and teams -------------------------------------------------------------------------

    @Override
    public void addPlayer(int id, Player player) {
        super.addPlayer(id, player);
        player.setGame(this);
        setupTeams();
    }

    @Override
    public void setPlayer(int id, Player player) {
        players.put(id, player);
        player.setGame(this);
        setupTeams();
    }

    @Override
    public void removePlayer(int id) {
        players.remove(id);
        setupTeams();
    }

    @Override
    public void setupTeams() {
        Vector<Team> initTeams = new Vector<>();
        Map<Integer, Team> byId = new HashMap<>();
        for (Player player : getPlayersList()) {
            if (player.getTeam() == Player.TEAM_UNASSIGNED) {
                continue;
            }
            if (player.getTeam() == Player.TEAM_NONE) {
                Team t = new Team(Player.TEAM_NONE);
                t.addPlayer(player);
                initTeams.add(t);
            } else {
                Team t = byId.computeIfAbsent(player.getTeam(), Team::new);
                if (!initTeams.contains(t)) {
                    initTeams.add(t);
                }
                t.addPlayer(player);
            }
        }
        teams.clear();
        teams.addAll(initTeams);
    }

    // --- options and reports -----------------------------------------------------------------------

    @Override
    public GameOptions getOptions() {
        return options;
    }

    /** Alpha Strike games don't hide units (no double blind). */
    public boolean usesDoubleBlind() {
        return options.booleanOption(OptionsConstants.ADVANCED_DOUBLE_BLIND);
    }

    @Override
    public ReportEntry getNewReport(int messageId) {
        return new Report(messageId);
    }

    /** Stores a round's battle report lines. */
    public void addReports(int round, List<String> lines) {
        reports.computeIfAbsent(round, r -> new ArrayList<>()).addAll(lines);
    }

    public List<String> getReports(int round) {
        return reports.getOrDefault(round, List.of());
    }

    public Map<Integer, List<String>> getAllReports() {
        return reports;
    }

    /** Replaces every round's report lines (when a client receives them all at once). */
    public void replaceAllReports(Map<Integer, List<String>> newReports) {
        reports.clear();
        reports.putAll(newReports);
    }

    /** The unit with this id, if there is one. */
    public Optional<ASUnit> findUnit(int id) {
        return Optional.ofNullable(getUnit(id));
    }
}
