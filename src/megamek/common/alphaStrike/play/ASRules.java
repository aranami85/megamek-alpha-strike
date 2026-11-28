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
 * The rule numbers of Alpha Strike on hexes in one place (ASCE page numbers in brackets). Same defaults as the Python
 * Alpha Strike simulator (as_engine.RULES).
 */
public class ASRules implements Serializable {

    private static final long serialVersionUID = 4471034061294669466L;  // (as in 0.7.5, so its saves load)

    public int[] rangeBands = { 3, 12, 21 };    // last hex of Short, Medium, Long [p. 68]
    public int[] rangeMods = { 0, 2, 4 };
    public boolean moveRoundUp = false;         // odd inches: 5" -> 2 hexes
    public int costClear = 1;
    public int costRough = 1;
    public int costWoods = 1;
    public int costWater1 = 1;
    public int costPerLevel = 1;
    public int maxLevelChange = 4;              // 'Mechs: 2" of elevation per 1" moved [p. 34]
    public int vehicleMaxLevelChange = 2;       // vehicles: 1" of elevation per 1" moved [p. 34]
    public int vehicleCostPerLevel = 2;         // vehicles: +4" per 1" of level change [p. 34]
    public double sprintFactor = 1.5;
    public int attackerJumped = 2;
    public int attackerStoodStill = -1;
    public int targetJumpedExtra = 1;
    public int targetImmobile = -4;
    public int woodsMod = 1;
    public int partialCoverMod = 1;
    public int fireControlMod = 2;
    public int rearDamageBonus = 1;
    public int maxHtHeatPerTurn = 2;
    public int shutdownHeat = 4;
    /** Game length in rounds; 0 = play until one side is destroyed. */
    public int maxTurns = 15;
    /**
     * Uneven unit counts [p. 32]: false = the standard rule (the bigger side moves extra units once it has twice as
     * many left, so its extra moves come late in the order: "back loaded"); true = "front loaded" (the bigger side
     * moves its extra units early, spread from the start of the order).
     */
    public boolean frontLoaded = false;
    /**
     * Optional rule Variable Damage - Multiple Damage Rolls [p. 175]: after a successful weapon attack, 1d6 for every
     * point of damage, each 3+ deals 1 point (at least 1 in all); a 0* hit deals 1 point on a 5+.
     */
    public boolean multipleDamageRolls = false;
    /**
     * Optional rule Variable Damage - Multiple Attack Rolls [p. 175]: one 2d6 to-hit roll for every point of damage a
     * weapon attack can deal, each hit deals 1 point. A 0* attack is one normal roll (then 1 point on a 4+).
     */
    public boolean multipleAttackRolls = false;
    /**
     * Optional rule: infantry (conventional and battle armor) can enter buildings [p. 72]. Inside, they can't be
     * attacked directly: attacks aim at the building (as an immobile target) and the building takes some of the
     * damage [p. 73]. Off = buildings are solid terrain for every unit.
     */
    public boolean infantryBuildings = false;
    /**
     * Optional special abilities [pp. 82-91] switched OFF (the names are "no..." so that saves from before 0.8.5,
     * which don't have them, keep everything on): artillery and TAG / LTAG, Narc / iNarc, the C3 emergency master,
     * special armor (ablative, ballistic-reinforced, impact-resistant, reactive, reflective, re-engineered lasers),
     * coolant (radical heat sinks, RISC emergency coolant) and HarJel II / III.
     */
    public boolean noArtillery, noNarc, noC3Emergency, noSpecialArmor, noCoolant, noTasers;
    /** Optional rule: alternate munitions [p. 143] (each unit's ammo is picked in the lobby, see ASAmmo). */
    public boolean altAmmo;
    /** The environmental conditions [pp. 58-63] (from MegaMek's Planetary Conditions; standard by default). */
    public ASEnvironment env = new ASEnvironment();
    /** (0.9.0.0 only; the wind is now set in the Battlefield tab.) */
    public boolean randomWind;
    /**
     * Optional rule: special terrain [pp. 56-60] (mud, swamp, deep snow, ice, magma, jungle...). Off (tournament
     * play): only the basic terrain - those hexes count as rough.
     */
    public boolean specialTerrain;
    /** Optional rule: fire and smoke [pp. 166-167]. */
    public boolean smokeFire;

    /** Optional rule key: Variable Damage - Multiple Damage Rolls. */
    public static final String OPT_MULTIPLE_DAMAGE = "multidamage";
    /** Optional rule key: Variable Damage - Multiple Attack Rolls. */
    public static final String OPT_MULTIPLE_ROLLS = "multiroll";
    /** Optional rule key: units (infantry for now) can enter buildings. */
    public static final String OPT_INFANTRY_BUILDINGS = "buildings";
    /** Optional rule key: alternate munitions. */
    public static final String OPT_ALT_AMMO = "altammo";
    /** Optional special abilities (on by default): artillery and TAG. */
    public static final String OPT_ARTILLERY = "abart";
    /** Optional special abilities: Narc / iNarc. */
    public static final String OPT_NARC = "abnarc";
    /** Optional special abilities: the C3 emergency master. */
    public static final String OPT_C3EM = "abc3em";
    /** Optional special abilities: special armor (ABA, BRA, IRA, RCA, RFA, REL). */
    public static final String OPT_ARMOR = "abarmor";
    /** Optional special abilities: coolant (RHS, ECS) and HarJel II / III. */
    public static final String OPT_COOLANT = "abcool";
    /** Optional special abilities: tasers (MTAS, BTAS), TSEMP and booby traps (BT). */
    public static final String OPT_TASERS = "abemp";
    /** Battlefield option: special terrain [pp. 56-60]. */
    public static final String OPT_SPECIAL_TERRAIN = "terrain";
    /** Battlefield option: smoke and fire [pp. 166-167]. */
    public static final String OPT_SMOKE_FIRE = "smoke";
    /** The battlefield options (AS Settings, Battlefield tab), all off unless switched on. */
    public static final java.util.List<String> BATTLEFIELD = java.util.List.of(OPT_INFANTRY_BUILDINGS,
          OPT_SPECIAL_TERRAIN, OPT_SMOKE_FIRE);
    /** The optional special abilities, in the dialog's order (all on unless switched off). */
    public static final java.util.List<String> ABILITIES = java.util.List.of(OPT_ARTILLERY, OPT_NARC, OPT_C3EM,
          OPT_ARMOR, OPT_COOLANT, OPT_TASERS);
    /** The optional rules, in the order the AS Settings dialog lists them. */
    public static final java.util.List<String> OPTIONS = java.util.List.of(OPT_MULTIPLE_DAMAGE, OPT_MULTIPLE_ROLLS,
          OPT_INFANTRY_BUILDINGS, OPT_ALT_AMMO, OPT_ARTILLERY, OPT_NARC, OPT_C3EM, OPT_ARMOR, OPT_COOLANT, OPT_TASERS,
          OPT_SPECIAL_TERRAIN, OPT_SMOKE_FIRE);
    /** The settings a new lobby starts with: the optional special abilities on, the optional rules off. */
    public static final java.util.Set<String> DEFAULT_OPTIONS = java.util.Set.copyOf(ABILITIES);
    /** Optional rules of which only one can be on at a time (the dialog shows them as one choice). */
    public static final java.util.List<java.util.List<String>> EXCLUSIVE = java.util.List.of(
          java.util.List.of(OPT_MULTIPLE_DAMAGE, OPT_MULTIPLE_ROLLS));

    /**
     * Switches the optional rules: the ones in the set on, all others off.
     *
     * @param on the keys of the optional rules to use (see OPTIONS)
     */
    public void setOptions(java.util.Collection<String> on) {
        multipleAttackRolls = on.contains(OPT_MULTIPLE_ROLLS);
        multipleDamageRolls = on.contains(OPT_MULTIPLE_DAMAGE) && !multipleAttackRolls;   // (only one of the two)
        infantryBuildings = on.contains(OPT_INFANTRY_BUILDINGS);
        altAmmo = on.contains(OPT_ALT_AMMO);
        noArtillery = !on.contains(OPT_ARTILLERY);
        noNarc = !on.contains(OPT_NARC);
        noC3Emergency = !on.contains(OPT_C3EM);
        noSpecialArmor = !on.contains(OPT_ARMOR);
        noCoolant = !on.contains(OPT_COOLANT);
        noTasers = !on.contains(OPT_TASERS);
        specialTerrain = on.contains(OPT_SPECIAL_TERRAIN);
        smokeFire = on.contains(OPT_SMOKE_FIRE);
    }

    /** A save from before 0.7.7 has no vehicle numbers yet: use the standard ones. */
    private Object readResolve() {
        if (env == null) {
            env = new ASEnvironment();               // (a save from before 0.9.0: standard conditions)
        }
        if (vehicleMaxLevelChange == 0) {
            vehicleMaxLevelChange = 2;
            vehicleCostPerLevel = 2;
        }
        return this;
    }

    /** Range band (0 S, 1 M, 2 L) for a distance in hexes, -1 = out of range. */
    public int rangeBand(int distance) {
        for (int band = 0; band < 3; band++) {
            if (distance <= rangeBands[band]) {
                return band;
            }
        }
        return -1;
    }

    /** Chance that 2d6 rolls this number or higher. */
    public static double hitChance(int tn) {
        if (tn <= 2) {
            return 1.0;
        }
        if (tn > 12) {
            return 0.0;
        }
        int count = 0;
        for (int a = 1; a <= 6; a++) {
            for (int b = 1; b <= 6; b++) {
                if (a + b >= tn) {
                    count++;
                }
            }
        }
        return count / 36.0;
    }

    /** Standard Alpha Strike TMM for a Move value in inches. */
    public static int tmmForMove(int inches) {
        int[][] table = { { 4, 0 }, { 8, 1 }, { 12, 2 }, { 18, 3 }, { 34, 4 } };
        for (int[] row : table) {
            if (inches <= row[0]) {
                return row[1];
            }
        }
        return 5;
    }

    /** Inches to hexes (1 hex = 2"). */
    public int toHexes(double inches) {
        return moveRoundUp ? (int) Math.ceil(inches / 2) : (int) Math.floor(inches / 2);
    }

    /**
     * Takes every rule number from another set of rules (when a saved game is loaded or a battle restarts).
     *
     * @param from the rules to copy
     */
    public void copyFrom(ASRules from) {
        rangeBands = from.rangeBands.clone();
        rangeMods = from.rangeMods.clone();
        moveRoundUp = from.moveRoundUp;
        costClear = from.costClear;
        costRough = from.costRough;
        costWoods = from.costWoods;
        costWater1 = from.costWater1;
        costPerLevel = from.costPerLevel;
        maxLevelChange = from.maxLevelChange;
        vehicleMaxLevelChange = from.vehicleMaxLevelChange;
        vehicleCostPerLevel = from.vehicleCostPerLevel;
        sprintFactor = from.sprintFactor;
        attackerJumped = from.attackerJumped;
        attackerStoodStill = from.attackerStoodStill;
        targetJumpedExtra = from.targetJumpedExtra;
        targetImmobile = from.targetImmobile;
        woodsMod = from.woodsMod;
        partialCoverMod = from.partialCoverMod;
        fireControlMod = from.fireControlMod;
        rearDamageBonus = from.rearDamageBonus;
        maxHtHeatPerTurn = from.maxHtHeatPerTurn;
        shutdownHeat = from.shutdownHeat;
        maxTurns = from.maxTurns;
        frontLoaded = from.frontLoaded;
        multipleAttackRolls = from.multipleAttackRolls;
        multipleDamageRolls = from.multipleDamageRolls;
        infantryBuildings = from.infantryBuildings;
        noArtillery = from.noArtillery;
        noNarc = from.noNarc;
        noC3Emergency = from.noC3Emergency;
        noSpecialArmor = from.noSpecialArmor;
        noCoolant = from.noCoolant;
        noTasers = from.noTasers;
        altAmmo = from.altAmmo;
        randomWind = from.randomWind;
        specialTerrain = from.specialTerrain;
        smokeFire = from.smokeFire;
        env = (from.env != null) ? from.env.copy() : new ASEnvironment();
    }
}
