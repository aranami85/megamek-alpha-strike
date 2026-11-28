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
package megamek.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.play.ASOrder;
import megamek.common.alphaStrike.play.ASTurn;
import megamek.common.force.Forces;
import megamek.common.game.InGameObject;
import megamek.common.net.enums.PacketCommand;
import megamek.common.net.packets.Packet;
import megamek.logging.MMLogger;

/**
 * A client (human player or bot) in an Alpha Strike game. Keeps its copy of the {@link ASGame} up to date from the
 * server's packets and sends the player's orders. Modelled on SBFClient.
 */
public class ASClient extends AbstractClient {

    private static final MMLogger LOGGER = MMLogger.create(ASClient.class);

    private final ASGame game = new ASGame();

    /** Everything that happened this round so far (HTML lines), and listeners that want to know when it grows. */
    private final List<String> combatLog = new CopyOnWriteArrayList<>();
    private final List<Runnable> reportListeners = new CopyOnWriteArrayList<>();

    /** An Alpha Strike client for this player name and server. */
    public ASClient(String name, String host, int port) {
        super(name, host, port);
    }

    @Override
    public ASGame getGame() {
        return game;
    }

    @Override
    public boolean isMyTurn() {
        return (game.getTurn() != null) && game.getTurn().isValid(localPlayerNumber, game)
              && game.getTurn().isValid(game);
    }

    public List<String> getCombatLog() {
        return combatLog;
    }

    /** Called whenever new combat report lines arrive. */
    public void addReportListener(Runnable listener) {
        reportListeners.add(listener);
    }

    private void reportsChanged() {
        roundReport = String.join("<br>", game.getReports(game.getCurrentRound()));
        phaseReport = roundReport;
        reportListeners.forEach(Runnable::run);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected boolean handleGameSpecificPacket(Packet packet) {
        try {
            switch (packet.command()) {
                case SENDING_ENTITIES -> {
                    List<InGameObject> units = (List<InGameObject>) packet.getObject(0);
                    List<InGameObject> graveyard = (List<InGameObject>) packet.getObject(1);
                    Forces forces = (Forces) packet.getObject(2);
                    if (forces != null) {
                        game.setForces(forces);
                    }
                    game.setGraveyard(graveyard);
                    game.setUnitList(units);
                }
                case ENTITY_UPDATE -> game.receiveUnit((InGameObject) packet.getObject(0));
                case SENDING_TURNS -> game.setTurns((List<ASTurn>) packet.getObject(0));
                case TURN -> game.setTurnIndex(packet.getIntValue(0), packet.getIntValue(1));
                case SENDING_REPORTS_ALL -> {
                    game.replaceAllReports((Map<Integer, List<String>>) packet.getObject(0));
                    reportsChanged();
                }
                case SENDING_REPORTS -> {
                    List<String> lines = (List<String>) packet.getObject(0);
                    int round = packet.getIntValue(1);
                    if (round < 0) {
                        combatLog.addAll(lines);         // live: an attack just happened
                    } else {
                        game.addReports(round, lines);   // the whole round, at its end
                        combatLog.clear();
                    }
                    reportsChanged();
                }
                case SENDING_GAME_SETTINGS -> {
                    if (packet.getObject(0) instanceof megamek.common.alphaStrike.play.ASRules rules) {
                        game.getRules().copyFrom(rules);  // the battle's rules (optional rules on / off)
                    }
                }
                case SENDING_PLANETARY_CONDITIONS, SENDING_MINEFIELDS -> { }
                default -> {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            LOGGER.error("Invalid Alpha Strike packet: " + packet.command(), e);
            return false;
        }
    }

    /** Move a unit: hex x/y, movement mode (ASUnit.STAND...), facing 0-5. */
    public void moveUnit(int unitId, int x, int y, int mode, int facing) {
        moveUnit(unitId, x, y, mode, facing, -1);
    }

    /**
     * Move a unit with an air choice (VTOL height, WiGE in the air, QuadVee mode; -1 = as the AI bots).
     *
     * @param unitId the unit
     * @param x      hex x
     * @param y      hex y
     * @param mode   movement mode (ASUnit.STAND...)
     * @param facing facing 0-5
     * @param air    see ASEngine.legalMoves
     */
    public void moveUnit(int unitId, int x, int y, int mode, int facing, int air) {
        send(new Packet(PacketCommand.ENTITY_MOVE, ASOrder.move(unitId, x, y, mode, facing, air)));
    }

    /**
     * Move a unit and declare a charge (ground move) or death from above (jump) on an enemy next to where it ends.
     *
     * @param specialTarget the enemy unit's id (-1 = just move)
     */
    public void moveUnit(int unitId, int x, int y, int mode, int facing, int air, int specialTarget) {
        send(new Packet(PacketCommand.ENTITY_MOVE, ASOrder.moveAndCharge(unitId, x, y, mode, facing, air,
              specialTarget)));
    }

    /** Set off a unit's booby trap instead of attacking [p. 84]. */
    public void boobyTrap(int unitId) {
        send(new Packet(PacketCommand.ENTITY_ATTACK, ASOrder.boobyTrap(unitId)));
    }

    /** Move a unit, then try to go hull down where it ends [p. 38]. */
    public void moveUnitHullDown(int unitId, int x, int y, int mode, int facing, int air) {
        send(new Packet(PacketCommand.ENTITY_MOVE, ASOrder.moveHullDown(unitId, x, y, mode, facing, air)));
    }

    /** Attack with a unit; targetId -1 = no attack this turn. */
    public void attack(int unitId, int targetId, boolean physical, int overheat) {
        attack(unitId, targetId, physical, overheat, -1);
    }

    /** Attack plus a rear-weapons (REAR) attack on rearTargetId (-1 = none). */
    public void attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId) {
        attack(unitId, targetId, physical, overheat, rearTargetId, artChoice());
    }

    /** Attack, REAR attack and artillery (a unit id, ASEngine.ART_HEX + hex, ART_NONE or ART_AUTO) [p. 47]. */
    public void attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId, int artTarget) {
        attack(unitId, targetId, physical, overheat, rearTargetId, artTarget, false);
    }

    /** The same, and switch the unit's stealth off / back on in the End Phase (stealthSwitch true) [p. 79]. */
    public void attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId, int artTarget,
          boolean stealthSwitch) {
        send(new Packet(PacketCommand.ENTITY_ATTACK, ASOrder.attack(unitId, targetId, physical, overheat,
              rearTargetId, artTarget, stealthSwitch)));
    }

    /** A player's attack with the stealth switch and the tasers / TSEMPs held back or not [pp. 79, 90-91]. */
    public void attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId, int artTarget,
          boolean stealthSwitch, boolean holdEmp) {
        send(new Packet(PacketCommand.ENTITY_ATTACK, ASOrder.attack(unitId, targetId, physical, overheat,
              rearTargetId, artTarget, stealthSwitch, holdEmp)));
    }

    /** A player's attack with alternate munitions too (ammoUse: see ASAmmo.uses; 0 = standard) [p. 143]. */
    public void attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId, int artTarget,
          boolean stealthSwitch, boolean holdEmp, int ammoUse) {
        send(new Packet(PacketCommand.ENTITY_ATTACK, ASOrder.attack(unitId, targetId, physical, overheat,
              rearTargetId, artTarget, stealthSwitch, holdEmp, ammoUse)));
    }

    /** A player's attack with alternate munitions and a TAG painting attack (tagTarget -1 = none) [p. 47]. */
    public void attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId, int artTarget,
          boolean stealthSwitch, boolean holdEmp, int ammoUse, int tagTarget) {
        send(new Packet(PacketCommand.ENTITY_ATTACK, ASOrder.attack(unitId, targetId, physical, overheat,
              rearTargetId, artTarget, stealthSwitch, holdEmp, ammoUse, tagTarget)));
    }

    /** The artillery choice when an attack doesn't give one: none for players; the bots let the engine pick. */
    protected int artChoice() {
        return megamek.common.alphaStrike.play.ASEngine.ART_NONE;
    }

    /** The current round's report lines, including the live combat log. */
    public List<String> roundReportLines() {
        List<String> lines = new ArrayList<>(game.getReports(game.getCurrentRound()));
        lines.addAll(combatLog);
        return lines;
    }
}
