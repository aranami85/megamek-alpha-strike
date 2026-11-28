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

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import megamek.common.alphaStrike.ASGame;

/**
 * An Alpha Strike situation as the AI engine (as_ai_engine) reads it: the map, every unit's card, C3 network and
 * state, and who acts now. Used by the AI bots and by the game record (for the prediction report).
 */
public final class ASSituation {

    /** For building messages. */
    public static final ObjectMapper JSON = new ObjectMapper();

    private ASSituation() {
    }

    /**
     * The situation a player decides in, as the AI engine reads it: map (optional), units, this turn's order of
     * play, phase, the player's side and their units that can act. Used for the AI's own decisions and to record
     * every decision of a game (for the prediction report).
     *
     * @param game     the game
     * @param playerId the player deciding
     * @param phase    0 = movement, 1 = combat
     * @param ready    the player's units that can act now
     * @param withMap  include the map (a game record keeps it only once)
     *
     * @return the message (without "cmd")
     */
    public static ObjectNode decisionMessage(ASGame game, int playerId, int phase, List<ASUnit> ready,
          boolean withMap) {
        ObjectNode msg = JSON.createObjectNode();
        putSituation(msg, game);
        if (!withMap) {
            msg.remove("hexes");
        }
        List<Integer> sides = game.sides();
        // this turn's order of play (side per step) and which step we're at
        ArrayNode order = msg.putArray("move_order");
        int first = -1;
        int last = -1;
        for (ASTurn t : game.getTurnsList()) {
            int s = sides.indexOf(game.sideOfPlayer(t.playerId()));
            order.add(s);
            if (first < 0) {
                first = s;
            }
            last = s;
        }
        // initiative winner: moves last; in combat the loser shoots first
        int winner = (phase == 0) ? last : ((first < 0) ? 0 : 1 - first);
        msg.put("init_winner", Math.max(0, winner));
        msg.put("move_step", Math.max(0, game.getTurnIndex()));
        msg.put("turn", Math.max(1, game.getCurrentRound()));
        msg.put("phase", phase);
        msg.put("side", sides.indexOf(game.sideOfPlayer(playerId)));
        ArrayNode rd = msg.putArray("ready");
        for (ASUnit u : ready) {
            rd.add(u.getId());
        }
        if (phase == 1) {
            msg.remove("move_order");
            msg.putArray("move_order");
        }
        return msg;
    }

    /**
     * Writes the map and every unit (card, C3 network, state) into a message for the AI engine.
     *
     * @param msg  the message
     * @param game the game
     */
    public static void putSituation(ObjectNode msg, ASGame game) {
        ASBoard b = game.asBoard();
        ArrayNode vd = msg.putArray("variable_damage");          // AS Settings: Variable Damage [p. 175]
        vd.add(game.getRules().multipleDamageRolls ? 1 : 0);
        vd.add(game.getRules().multipleAttackRolls ? 1 : 0);
        vd.add(game.getRules().infantryBuildings ? 1 : 0);    // (and the "units can enter buildings" option)
        msg.put("w", b.width);
        msg.put("h", b.height);
        ArrayNode hexes = msg.putArray("hexes");
        for (int i = 0; i < b.n; i++) {
            ArrayNode hx = hexes.addArray();
            for (int v : b.hexRecord(i)) {
                hx.add(v);
            }
        }
        List<Integer> sides = game.sides();
        ArrayNode units = msg.putArray("units");
        for (ASUnit u : game.getUnits()) {
            int side = sides.indexOf(game.sideOf(u));
            if ((side < 0) || (side > 1)) {
                continue;
            }
            ObjectNode o = units.addObject();
            o.put("id", u.getId());
            o.put("side", side);
            ArrayNode spec = o.putArray("spec");
            for (int v : new int[] { u.skill, u.pv, u.size, u.baseMove, u.baseJump, u.baseTmm, u.fullArmor,
                  u.fullStructure, u.ov, u.flags & ~u.offFlags, u.ht[0], u.ht[1], u.ht[2], u.jmps, u.jmpw, u.ecmRange,
                  (u.angelEcm ? 1 : 0) | (u.novaEcm ? 2 : 0), u.c3Type, u.c3Boosted ? 1 : 0, 0, u.c3Parent,
                  u.c3Net, u.motive, u.kind & ~u.offKinds, u.itCapacity, u.cargo, u.ifTimes2, u.artPackedNow(),
                  u.narcOff ? 0 : u.narcPacked, u.mslPacked, u.tasPackedNow() }) {
                spec.add(v);
            }
            ArrayNode dmg = o.putArray("dmg");
            for (int band = 0; band < 3; band++) {
                dmg.add(u.baseDamage(band));
            }
            for (int band = 0; band < 3; band++) {
                dmg.add(u.baseRearDamage(band));
            }
            for (int band = 0; band < 3; band++) {
                dmg.add(u.baseTurretDamage(band));
            }
            for (int band = 0; band < 3; band++) {
                dmg.add(u.baseFlak(band));                  // (0.8.4) FLK and TOR
            }
            for (int band = 0; band < 3; band++) {
                dmg.add(u.baseTorpedo(band));
            }
            ArrayNode st = o.putArray("state");
            int pos = (u.position == null) ? -1 : b.index(u.position);
            for (int v : new int[] { pos, u.facing, u.armor, u.structure, u.moveIn, u.jumpIn, u.tmm, u.heat,
                  u.shutdown ? 1 : 0, u.engineHits, u.fcHits, u.mpHits, u.weaponHits, u.armUsed ? 1 : 0,
                  (u.destroyed || (u.position == null)) ? 1 : 0, u.doomed ? 1 : 0, u.moved ? 1 : 0, u.mode,
                  u.acted ? 1 : 0, u.fired ? 1 : 0, u.ovUsed, u.incomingHeat, u.damageDealt, u.damageTaken,
                  u.kills }) {
                st.add(v);
            }
            List<Integer> crits = u.pendingCrits;
            st.add(Math.min(crits.size(), 4));
            for (int k = 0; k < 4; k++) {
                st.add((k < crits.size()) ? crits.get(k) : 0);
            }
            st.add(u.stunned);
            st.add(u.motiveHits);
            st.add(u.alt);                              // (0.7.8) flying units and QuadVees
            st.add(u.airborne ? 1 : 0);
            st.add(u.vehicleMode ? 1 : 0);
            st.add(u.aboard() ? u.carrierId() : -1);    // (0.7.10) the carrier's unit id, riding outside
            st.add(u.external ? 1 : 0);
            st.add(u.hasSpecial() ? u.specialTargetId() : -1);   // (0.8.1) a declared charge / DFA
            st.add(u.specialInches);
            st.add(u.spotting() ? u.spotTargetId() : -1);        // (0.8.2) spotting: a unit id or ART_HEX + hex
            st.add(u.narced ? 1 : 0);                            // (0.8.4) Narc beacon, stealth off, emergency master
            st.add(u.stealthOff ? 1 : 0);
            st.add(u.emergency);
            st.add(u.hullDown ? 1 : 0);                          // (0.8.4.3) hull down
            st.add(u.coolantOff);                                // (0.8.5) RHS / ECS used up
            st.add(u.empPending | (u.empShut ? 4 : 0) | (u.empTurns << 3));   // (0.8.5.1) taser / TSEMP
            st.add(u.oneShotsUsed);
        }
    }
}
