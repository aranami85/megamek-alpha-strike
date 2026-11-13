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
package megamek.common.alphaStrike.play;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import megamek.common.Player;
import megamek.common.alphaStrike.ASGame;
import megamek.common.board.Board;
import megamek.common.enums.GamePhase;
import megamek.common.game.InGameObject;

/**
 * Everything about an Alpha Strike battle at one moment: players, map, units, phase, round, turn order, battle
 * reports and rules. Used to save and load games and to restart a battle from deployment. (MegaMek's own save game
 * code doesn't know Alpha Strike games.)
 */
public class ASGameState implements Serializable {

    private static final long serialVersionUID = 1L;

    private final List<Player> players = new ArrayList<>();
    private Board board;
    private final List<ASUnit> units = new ArrayList<>();
    private final List<InGameObject> graveyard = new ArrayList<>();
    private GamePhase phase;
    private GamePhase lastPhase;
    private int round;
    private final List<ASTurn> turns = new ArrayList<>();
    private int turnIndex;
    private int initiativeWinner;
    private final Map<Integer, List<String>> reports = new HashMap<>();
    private ASRules rules;
    private int setupWinner;
    private final List<String> pendingReports = new ArrayList<>();

    /**
     * A copy of the battle as it is now.
     *
     * @param game           the game
     * @param setupWinner    the side that won the setup Initiative roll
     * @param pendingReports this round's report lines not yet handed to the game
     *
     * @return the state (sharing nothing with the game)
     */
    public static ASGameState capture(ASGame game, int setupWinner, List<String> pendingReports) {
        ASGameState s = new ASGameState();
        s.players.addAll(game.getPlayersList());
        s.board = game.getBoard();
        s.units.addAll(game.getUnits());
        s.graveyard.addAll(game.getGraveyard());
        s.phase = game.getPhase();
        s.lastPhase = game.getLastPhase();
        s.round = game.getCurrentRound();
        s.turns.addAll(game.getTurnsList());
        s.turnIndex = game.getTurnIndex();
        s.initiativeWinner = game.getInitiativeWinner();
        game.getAllReports().forEach((r, lines) -> s.reports.put(r, new ArrayList<>(lines)));
        s.rules = game.getRules();
        s.setupWinner = setupWinner;
        s.pendingReports.addAll(pendingReports);
        return s.copy();                    // a deep copy, so later changes to the game don't touch it
    }

    /**
     * Puts this state into a game (its players are replaced only if keepPlayers is false).
     *
     * @param game        the game to change
     * @param keepPlayers keep the game's own players (a restart while everyone is connected)
     */
    public void restoreInto(ASGame game, boolean keepPlayers) {
        ASGameState s = copy();
        if (!keepPlayers) {
            for (Player p : new ArrayList<>(game.getPlayersList())) {
                game.removePlayer(p.getId());
            }
            for (Player p : s.players) {
                game.addPlayer(p.getId(), p);
            }
        }
        game.setBoard(0, s.board);
        game.setUnitList(new ArrayList<>(s.units));
        game.setGraveyard(s.graveyard);
        game.setPhase(s.phase);
        game.setLastPhase(s.lastPhase);
        game.setCurrentRound(s.round);
        game.setTurns(s.turns);
        game.restoreTurnIndex(s.turnIndex);
        game.setInitiativeWinner(s.initiativeWinner);
        game.replaceAllReports(s.reports);
        game.getRules().copyFrom(s.rules);
    }

    /** @return the players as they were saved */
    public List<Player> players() {
        return players;
    }

    /** @return the phase the battle was in */
    public GamePhase phase() {
        return phase;
    }

    /** @return the round the battle was in */
    public int round() {
        return round;
    }

    /** @return the side that won the setup Initiative roll */
    public int setupWinner() {
        return setupWinner;
    }

    /** @return this round's report lines not yet handed to the game */
    public List<String> pendingReports() {
        return pendingReports;
    }

    /** @return a deep copy (through serialization) */
    public ASGameState copy() {
        return (ASGameState) deepCopy(this);
    }

    /**
     * A deep copy of something serializable.
     *
     * @param o the object
     *
     * @return the copy
     */
    static Object deepCopy(Serializable o) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ObjectOutputStream oos = new ObjectOutputStream(bos)) {
                oos.writeObject(o);
            }
            try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(bos.toByteArray()))) {
                ois.setObjectInputFilter(FILTER);
                return ois.readObject();
            }
        } catch (IOException | ClassNotFoundException ex) {
            throw new IllegalStateException("Could not copy the battle", ex);
        }
    }

    /** What a save file may contain: MegaMek's own classes and Java's basic ones. */
    static final ObjectInputFilter FILTER = ObjectInputFilter.Config.createFilter(
          "maxdepth=200;java.**;megamek.**;!*");
}
