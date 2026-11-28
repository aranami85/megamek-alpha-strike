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

import java.io.Serializable;

/**
 * What a player sends to the server for one unit: a move (hex x/y, movement mode, facing, and the "air" choice: a
 * VTOL's height, a WiGE in the air or not, a QuadVee's mode - see ASEngine.legalMoves; -1 = as the AI bots) or an
 * attack (target id or -1 for "no attack", physical or weapon, overheat, and a target for its rear-firing (REAR)
 * weapons or -1), its artillery target, and whether to switch its stealth off / on in the End Phase; a move can
 * also try to go hull down, and an attack can use alternate munitions (ammoUse, see ASAmmo).
 */
public record ASOrder(int unitId, boolean isMove, int x, int y, int mode, int facing, int targetId, boolean physical,
      int overheat, int rearTargetId, int air, int artTarget, boolean stealthSwitch, boolean hullDown,
      boolean boobyTrap, boolean holdEmp, int ammoUse, int tagTarget) implements Serializable {

    /**
     * Flag added to an attack order's ammoUse: switch the unit's searchlight (SRCH) on / off in the End Phase [p. 62].
     * (ASAmmo uses only the low 5 bits.)
     */
    public static final int LIGHT_SWITCH = 1 << 8;

    /** A move order: where to, movement mode and facing (the air choice as the AI bots make it). */
    public static ASOrder move(int unitId, int x, int y, int mode, int facing) {
        return move(unitId, x, y, mode, facing, -1);
    }

    /**
     * A move order with an air choice.
     *
     * @param air VTOL height above the ground at the end (0 = land), WiGE 1 = in the air, QuadVee 1 = vehicle mode;
     *            -1 = as the AI bots
     */
    public static ASOrder move(int unitId, int x, int y, int mode, int facing, int air) {
        return new ASOrder(unitId, true, x, y, mode, facing, -1, false, 0, -1, air, ASEngine.ART_NONE, false,
              false, false, false, 0, -1);
    }

    /** A move after which the unit tries to go hull down [p. 38]. */
    public static ASOrder moveHullDown(int unitId, int x, int y, int mode, int facing, int air) {
        return new ASOrder(unitId, true, x, y, mode, facing, -1, false, 0, -1, air, ASEngine.ART_NONE, false, true,
              false, false, 0, -1);
    }

    /**
     * A move that declares a charge (ground move) or death from above (jump) on an enemy next to where it ends
     * [p. 46].
     *
     * @param targetId the enemy unit's id (-1 = a normal move)
     */
    public static ASOrder moveAndCharge(int unitId, int x, int y, int mode, int facing, int air, int targetId) {
        return new ASOrder(unitId, true, x, y, mode, facing, targetId, targetId >= 0, 0, -1, air, ASEngine.ART_NONE,
              false, false, false, false, 0, -1);
    }

    /** An attack order (targetId -1 = no attack). */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat) {
        return attack(unitId, targetId, physical, overheat, -1);
    }

    /** An attack order plus a target for the rear-firing (REAR) weapons (-1 = none). */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId) {
        return attack(unitId, targetId, physical, overheat, rearTargetId, ASEngine.ART_NONE);
    }

    /**
     * An attack order with artillery [p. 47].
     *
     * @param artTarget a unit's id, ASEngine.ART_HEX + hex, ART_NONE or ART_AUTO (the engine picks)
     */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId,
          int artTarget) {
        return attack(unitId, targetId, physical, overheat, rearTargetId, artTarget, false);
    }

    /**
     * A player's attack order: stealth switch, and holdEmp = true keeps the tasers / TSEMPs quiet this turn
     * [pp. 90-91].
     */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId,
          int artTarget, boolean stealthSwitch, boolean holdEmp) {
        return new ASOrder(unitId, false, 0, 0, 0, 0, targetId, physical, overheat, rearTargetId, -1, artTarget,
              stealthSwitch, false, false, holdEmp, 0, -1);
    }

    /**
     * A player's attack order with alternate munitions [p. 143]: ammoUse = one of ASAmmo.uses(unit), 0 = standard.
     */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId,
          int artTarget, boolean stealthSwitch, boolean holdEmp, int ammoUse) {
        return new ASOrder(unitId, false, 0, 0, 0, 0, targetId, physical, overheat, rearTargetId, -1, artTarget,
              stealthSwitch, false, false, holdEmp, ammoUse, -1);
    }

    /** A player's attack order with alternate munitions and a TAG painting attack (tagTarget -1 = none) [p. 47]. */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId,
          int artTarget, boolean stealthSwitch, boolean holdEmp, int ammoUse, int tagTarget) {
        return new ASOrder(unitId, false, 0, 0, 0, 0, targetId, physical, overheat, rearTargetId, -1, artTarget,
              stealthSwitch, false, false, holdEmp, ammoUse, tagTarget);
    }

    /** Set off the unit's booby trap instead of attacking [p. 84]. */
    public static ASOrder boobyTrap(int unitId) {
        return new ASOrder(unitId, false, 0, 0, 0, 0, -1, false, 0, -1, -1, ASEngine.ART_NONE, false, false, true,
              false, 0, -1);
    }

    /**
     * An attack order that can also switch the unit's stealth (STL) off or back on in the End Phase [p. 79].
     *
     * @param stealthSwitch true = switch it
     */
    public static ASOrder attack(int unitId, int targetId, boolean physical, int overheat, int rearTargetId,
          int artTarget, boolean stealthSwitch) {
        return new ASOrder(unitId, false, 0, 0, 0, 0, targetId, physical, overheat, rearTargetId, -1, artTarget,
              stealthSwitch, false, false, false, 0, -1);
    }
}
