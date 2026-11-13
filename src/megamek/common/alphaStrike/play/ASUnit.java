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

import megamek.common.alphaStrike.ASMessages;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

import megamek.common.alphaStrike.ASDamage;
import megamek.common.alphaStrike.ASDamageVector;
import megamek.common.alphaStrike.AlphaStrikeElement;
import megamek.common.alphaStrike.BattleForceSUA;
import megamek.common.board.Coords;
import megamek.common.game.InGameObject;
import megamek.common.units.Entity;

/**
 * A unit on the table in an Alpha Strike game: its card (an {@link AlphaStrikeElement}, made by MegaMek's own
 * ASConverter) plus everything that changes during the game (position, facing, damage, heat, crits, this turn's
 * movement mode...). The card values the rules use are copied into plain fields so the rules code stays simple.
 */
public class ASUnit implements InGameObject, Serializable {

    private static final long serialVersionUID = 324451177510214109L;   // (as in 0.7.5, so its saves load)

    // movement modes (same order as the Python simulator)
    public static final int STAND = 0;
    public static final int GROUND = 1;
    public static final int MINIMUM = 2;
    public static final int SPRINT = 3;
    public static final int JUMP = 4;
    public static final int IMMOBILE = 5;
    /**
     * The movement mode's name for the window and the report ("stand", "ground", "sprint"...).
     *
     * @param mode STAND, GROUND, MINIMUM, SPRINT, JUMP or IMMOBILE
     *
     * @return the name
     */
    public static String modeName(int mode) {
        return ASMessages.getString("ASUnit.mode." + mode);
    }

    // special abilities the rules use
    public static final int F_CASE = 1, F_CASEII = 2, F_ENE = 4, F_OVL = 8, F_MEL = 16, F_BAR = 32, F_ARM = 64,
          F_HT = 128,
          // stealth: +1 TN at Medium, +2 at Long; its own ECM is off and it counts as jammed [p. 79]
          F_STL = 1 << 8,
          F_MAS = 1 << 9,       // mimetic armor: +3 TN vs weapon attacks if it stood still [p. 78]
          F_LMAS = 1 << 10,     // light mimetic: +2
          F_AMS = 1 << 11,      // anti-missile: -1 damage (min 1) from IF/SRM/LRM units, front arc [p. 76]
          // shield: -1 damage from weapons/physical (min 0), +1 TN on its own weapon attacks [p. 76]
          F_SHLD = 1 << 12,
          F_TSM = 1 << 13,      // TSM: +2" Move and +1 physical damage when heat >= 1 [p. 79]
          F_ITSM = 1 << 14,     // industrial TSM: +1 physical damage, +2 TN physical [p. 78]
          F_CR = 1 << 15,       // critical-resistant: -2 on the critical hit roll [p. 86]
          F_FR = 1 << 16,       // fire resistant: no heat from HT attacks [p. 78]
          F_MISSILE = 1 << 17,  // has IF / SRM / LRM (what AMS stops)
          F_REAR = 1 << 18,     // rear-firing weapons: REAR#/#/# [p. 79]
          F_TUR = 1 << 19;      // turret: TUR(#/#/#) attacks outside the front arc [p. 80]

    // C3 [pp. 80-82]
    public static final int C3_NONE = 0, C3_MASTER = 1, C3_SLAVE = 2, C3_IMPROVED = 3, C3_NOVA = 4;
    /**
     * The C3 system's name for the window ("C3 master", "C3i"...).
     *
     * @param c3Type C3_MASTER, C3_SLAVE, C3_IMPROVED or C3_NOVA
     *
     * @return the name ("" for C3_NONE)
     */
    public static String c3Name(int c3Type) {
        return (c3Type == C3_NONE) ? "" : ASMessages.getString("ASUnit.c3." + c3Type);
    }

    // critical hit effects (C_STUNNED.. are vehicle results, C_MOTIVE_.. the Motive Systems Damage Table [p. 50])
    public static final int C_AMMO = 1, C_ENGINE = 2, C_FC = 3, C_WEAPON = 4, C_MP = 5, C_DESTROYED = 6,
          C_STUNNED = 7, C_CREW_KILLED = 8, C_MOTIVE_2 = 9, C_MOTIVE_HALF = 10, C_MOTIVE_IMMOBILE = 11;

    // movement types [p. 35]: the card's movement code
    public static final int MOT_LEGS = 0, MOT_TRACKED = 1, MOT_WHEELED = 2, MOT_HOVER = 3, MOT_NAVAL = 4,
          MOT_SUB = 5, MOT_VTOL = 6, MOT_WIGE = 7, MOT_RAIL = 8;
    // what kind of unit: K_* bits
    public static final int K_VEHICLE = 1,      // combat / support vehicle: vehicle crits, motive damage
          K_AMP = 2,                            // amphibious: tracked / wheeled units can cross water [p. 76]
          K_NO_ORO = 4,                         // wheeled support vehicle without off-road: +1" per inch [p. 36]
          K_NO_HEAT = 8,                        // no heat scale (only 'Mechs have one): HT adds damage [p. 78]
          K_QV_T = 16,                          // QuadVee with tracks in vehicle mode (card code qt) [p. 178]
          K_QV_W = 32,                          // QuadVee with wheels (qw)
          K_FC1 = 64,                           // +1 to-hit on weapon attacks: support vehicle with BFC, or an
                                                // IndustrialMech without AFC [p. 44]
          K_FC2 = 128,                          // +2: support vehicle with neither AFC nor BFC
          K_INF = 256,                          // infantry (conventional or battle armor): no crits, no facing
          K_BA = 512,                           // battle armor (also K_INF)
          K_PROTO = 1024,                       // ProtoMech: 1 level tall, its own critical hit table
          K_AM = 2048,                          // anti-'Mech (AM): infantry that can attack units next to it
          K_MEC = 4096,                         // battle armor that can ride outside an Omni unit [p. 78]
          K_XMEC = 8192,                        // battle armor that can ride outside any 'Mech or ground vehicle
          K_OMNI = 16384;                       // Omni unit: carries one MEC battle armor outside [p. 78]

    private int id = Entity.NONE;
    private int ownerId = -1;
    private final AlphaStrikeElement element;

    // the card (never changes)
    public final String name;
    public final int skill, pv, size, baseMove, baseJump, baseTmm, fullArmor, fullStructure, ov, flags, jmps, jmpw;
    public final int[] ht = new int[3];
    /** ECM bubble radius in hexes (ECM/AECM/WAT/NOVA 12" = 6, LECM 2" = 1), 0 = none [pp. 77-78]. */
    public final int ecmRange;
    public final boolean angelEcm, novaEcm;
    /** C3 system (C3_*) and whether it is a boosted one (only Angel ECM jams it). */
    public final int c3Type;
    public final boolean c3Boosted;
    /** Movement type (MOT_*) and kind of unit (K_* bits). */
    public final int motive, kind;
    /** Infantry transport space (IT#, rounded down) and the space this infantry unit needs (CAR#) [pp. 38, 77]. */
    public final int itCapacity, cargo;
    /**
     * C3 network set up in the lobby: the unit's master (-1 = none / top of the network) and network id (-1 = none).
     */
    public int c3Parent = -1;
    public int c3Net = -1;
    /** Damage S/M/L times two (so "0*" = 1 fits in an int; MegaMek's network filter doesn't allow double[]). */
    private final int[] dmgTimes2 = new int[3];
    /** REAR and TUR damage S/M/L, also times two. */
    private final int[] rearTimes2 = new int[3];
    private final int[] turTimes2 = new int[3];

    // the game state
    public Coords position;            // null = not deployed
    public int facing;
    public int armor, structure, moveIn, jumpIn, tmm, heat;
    public boolean shutdown, armUsed, destroyed, doomed;
    public int engineHits, fcHits, mpHits, weaponHits;
    /** Vehicles: turns the crew is still stunned (can't move or attack, counts as immobile) and motive hits. */
    public int stunned, motiveHits;
    /**
     * Flying (VTOL, WiGE): in the air or landed, and the level the bottom of the unit is at while in the air (map
     * levels, like hex elevations). QuadVees: in vehicle mode.
     */
    public boolean airborne, vehicleMode;
    public int alt;
    /** In the air: levels above the ground below it (for the map label). */
    public int heightAbove;
    /** Motive hits by kind, for the card: -2" results, halved results, immobilized. */
    public int motive2Hits, motiveHalfHits;
    public boolean motiveOut;
    public boolean moved, acted, fired;
    /**
     * Transport: the unit carrying this one, as its id + 1 (0 = not aboard; +1 so older saves read as "not aboard").
     * An aboard unit is at its carrier's position but not on the map: it can't attack or be attacked [p. 38].
     */
    public int carrierRef;
    /** Riding outside (mechanized battle armor, MEC / XMEC) rather than inside a transport bay (IT). */
    public boolean external;
    public int mode = STAND;
    public int ovUsed, incomingHeat;
    public final List<Integer> pendingCrits = new ArrayList<>();
    public int damageDealt, damageTaken, kills;

    /** A unit made from its Alpha Strike card (MegaMek's converted element). */
    public ASUnit(AlphaStrikeElement element) {
        this.element = element;
        id = element.getId();
        ownerId = element.getOwnerId();
        name = element.getName();
        skill = element.getSkill();
        pv = element.getPointValue();
        size = element.getSize();
        int ground = element.getPrimaryMovementValue();
        int jump = element.getJumpMove();
        baseMove = (ground > 0) ? ground : jump;
        baseJump = Math.max(jump, 0);
        baseTmm = element.getTMM();
        fullArmor = element.getFullArmor();
        fullStructure = element.getFullStructure();
        ov = element.getOV();
        ASDamageVector d = element.getStandardDamage();
        ASDamage[] bands = { d.S(), d.M(), d.L() };
        for (int i = 0; i < 3; i++) {
            ASDamage b = bands[i];
            dmgTimes2[i] = (b == null) ? 0 : (b.minimal ? 1 : 2 * b.damage);
        }
        int f = 0;
        f |= element.hasSUA(BattleForceSUA.CASE) ? F_CASE : 0;
        f |= element.hasSUA(BattleForceSUA.CASEII) ? F_CASEII : 0;
        f |= element.hasSUA(BattleForceSUA.ENE) ? F_ENE : 0;
        f |= element.hasSUA(BattleForceSUA.OVL) ? F_OVL : 0;
        f |= element.hasSUA(BattleForceSUA.MEL) ? F_MEL : 0;
        f |= element.hasSUA(BattleForceSUA.BAR) ? F_BAR : 0;
        f |= element.hasSUA(BattleForceSUA.ARM) ? F_ARM : 0;
        if (element.hasSUA(BattleForceSUA.HT) && (element.getSUA(BattleForceSUA.HT) instanceof ASDamageVector htv)) {
            f |= F_HT;
            ASDamage[] hb = { htv.S(), htv.M(), htv.L() };
            for (int i = 0; i < 3; i++) {
                ht[i] = (hb[i] == null) ? 0 : hb[i].damage;
            }
        }
        f |= has(element, BattleForceSUA.STL) ? F_STL : 0;
        f |= has(element, BattleForceSUA.MAS) ? F_MAS : 0;
        f |= has(element, BattleForceSUA.LMAS) ? F_LMAS : 0;
        f |= (has(element, BattleForceSUA.AMS) || has(element, BattleForceSUA.RAMS)) ? F_AMS : 0;
        f |= has(element, BattleForceSUA.SHLD) ? F_SHLD : 0;
        f |= has(element, BattleForceSUA.TSM) ? F_TSM : 0;
        f |= has(element, BattleForceSUA.ITSM) ? F_ITSM : 0;
        f |= has(element, BattleForceSUA.CR) ? F_CR : 0;
        f |= has(element, BattleForceSUA.FR) ? F_FR : 0;
        f |= (has(element, BattleForceSUA.IF) || has(element, BattleForceSUA.SRM) || has(element, BattleForceSUA.LRM))
              ? F_MISSILE : 0;
        if (element.hasSUA(BattleForceSUA.REAR) && (element.getSUA(BattleForceSUA.REAR) instanceof ASDamageVector rv)) {
            f |= F_REAR;
            fill(rearTimes2, rv);
        }
        if (element.hasSUA(BattleForceSUA.TUR)) {
            Object tv = element.getTUR().getSUA(BattleForceSUA.STD);
            if (tv instanceof ASDamageVector tdv) {
                f |= F_TUR;
                fill(turTimes2, tdv);
            }
        }
        flags = f;
        angelEcm = has(element, BattleForceSUA.AECM);
        novaEcm = has(element, BattleForceSUA.NOVA);
        if (angelEcm || novaEcm || has(element, BattleForceSUA.ECM) || has(element, BattleForceSUA.WAT)) {
            ecmRange = 6;
        } else if (has(element, BattleForceSUA.LECM)) {
            ecmRange = 1;
        } else {
            ecmRange = 0;
        }
        if (novaEcm) {
            c3Type = C3_NOVA;
        } else if (has(element, BattleForceSUA.C3I)) {
            c3Type = C3_IMPROVED;
        } else if (has(element, BattleForceSUA.C3M) || has(element, BattleForceSUA.C3BSM)) {
            c3Type = C3_MASTER;
        } else if (has(element, BattleForceSUA.C3S) || has(element, BattleForceSUA.C3BSS)
              || has(element, BattleForceSUA.C3EM)) {
            c3Type = C3_SLAVE;           // (an emergency master works as a slave until it takes over - not modelled)
        } else {
            c3Type = C3_NONE;
        }
        c3Boosted = has(element, BattleForceSUA.C3BSM) || has(element, BattleForceSUA.C3BSS);
        boolean infantry = element.isInfantry();
        String moveCode = element.getPrimaryMovementMode();
        // infantry with the s code (UMU) walk on land; they can't go into water yet
        motive = (infantry && "s".equals(moveCode)) ? MOT_LEGS : motiveOf(moveCode);
        boolean vehicle = element.isCombatVehicle() || (element.isSupportVehicle() && element.isGround());
        int k = vehicle ? K_VEHICLE : 0;
        k |= has(element, BattleForceSUA.AMP) ? K_AMP : 0;
        k |= (element.isSupportVehicle() && (motive == MOT_WHEELED) && !has(element, BattleForceSUA.ORO)) ? K_NO_ORO
              : 0;
        k |= element.isMek() ? 0 : K_NO_HEAT;
        String code = element.getPrimaryMovementMode();
        k |= "qt".equals(code) ? K_QV_T : ("qw".equals(code) ? K_QV_W : 0);
        boolean afc = has(element, BattleForceSUA.AFC);
        if (element.isSupportVehicle() && !afc) {
            k |= has(element, BattleForceSUA.BFC) ? K_FC1 : K_FC2;
        } else if (element.isIndustrialMek() && !afc) {
            k |= K_FC1;
        }
        k |= infantry ? K_INF : 0;
        k |= element.isBattleArmor() ? K_BA : 0;
        k |= element.isProtoMek() ? K_PROTO : 0;
        k |= (infantry && has(element, BattleForceSUA.AM)) ? K_AM : 0;
        k |= (element.isBattleArmor() && has(element, BattleForceSUA.MEC)) ? K_MEC : 0;
        k |= (element.isBattleArmor() && has(element, BattleForceSUA.XMEC)) ? K_XMEC : 0;
        k |= has(element, BattleForceSUA.OMNI) ? K_OMNI : 0;
        kind = k;
        airborne = motive == MOT_VTOL;            // VTOLs start in the air (their height is set when they're placed)
        itCapacity = intSua(element, BattleForceSUA.IT);
        cargo = infantry ? intSua(element, BattleForceSUA.CAR) : 0;
        jmps = intSua(element, BattleForceSUA.JMPS);
        jmpw = intSua(element, BattleForceSUA.JMPW);
        armor = fullArmor;
        structure = fullStructure;
        moveIn = baseMove;
        jumpIn = baseJump;
        tmm = baseTmm;
    }

    /** Movement type from the card's movement code [p. 35] ("" 'Mechs, t, w, h, n, s, v, g, r...). */
    static int motiveOf(String code) {
        if (code == null) {
            return MOT_LEGS;
        }
        return switch (code) {
            case "t" -> MOT_TRACKED;
            case "w", "w(b)", "w(m)" -> MOT_WHEELED;
            case "h" -> MOT_HOVER;
            case "n" -> MOT_NAVAL;
            case "s" -> MOT_SUB;
            case "v" -> MOT_VTOL;
            case "g" -> MOT_WIGE;
            case "r" -> MOT_RAIL;
            default -> MOT_LEGS;            // 'Mechs, QuadVees, ProtoMechs, infantry on foot / jump / motorized
        };
    }

    /** True for a VTOL or WiGE. */
    public boolean isFlyer() {
        return (motive == MOT_VTOL) || (motive == MOT_WIGE);
    }

    /** True for a QuadVee. */
    public boolean isQuadVee() {
        return (kind & (K_QV_T | K_QV_W)) != 0;
    }

    /** The movement type it uses right now (a QuadVee in vehicle mode moves on tracks or wheels). */
    public int motiveNow() {
        if (vehicleMode && isQuadVee()) {
            return ((kind & K_QV_T) != 0) ? MOT_TRACKED : MOT_WHEELED;
        }
        return motive;
    }

    /** Jump Move right now (none for a QuadVee in vehicle mode) [p. 178]. */
    public int jumpNow() {
        return (vehicleMode && isQuadVee()) ? 0 : jumpIn;
    }

    /** True for a combat or support vehicle. */
    public boolean isVehicle() {
        return (kind & K_VEHICLE) != 0;
    }

    /** True if the unit is riding in or on another unit. */
    public boolean aboard() {
        return carrierRef != 0;
    }

    /** The id of the unit carrying this one (only when aboard). */
    public int carrierId() {
        return carrierRef - 1;
    }

    /** True for conventional infantry and battle armor. */
    public boolean isInfantry() {
        return (kind & K_INF) != 0;
    }

    /** True for battle armor. */
    public boolean isBattleArmor() {
        return (kind & K_BA) != 0;
    }

    /** True for conventional infantry (not battle armor). */
    public boolean isConventionalInfantry() {
        return (kind & (K_INF | K_BA)) == K_INF;
    }

    /** True for a ProtoMech. */
    public boolean isProtoMek() {
        return (kind & K_PROTO) != 0;
    }

    /** True for infantry and ProtoMechs on foot: they move as small units (1 level tall, 1 level per hex). */
    public boolean isSmall() {
        return (kind & (K_INF | K_PROTO)) != 0;
    }

    /** True if the unit has a heat scale ('Mechs). */
    public boolean usesHeat() {
        return (kind & K_NO_HEAT) == 0;
    }

    /** How the unit stands for line of sight: ASBoard.STAND_MEK, STAND_VEHICLE or in the air (airStand). */
    public int stand() {
        if (airborne) {
            return ASBoard.airStand(alt);
        }
        return ((motiveNow() == MOT_LEGS) && !isSmall()) ? ASBoard.STAND_MEK : ASBoard.STAND_VEHICLE;
    }

    private static void fill(int[] times2, ASDamageVector v) {
        ASDamage[] b = { v.S(), v.M(), v.L() };
        for (int i = 0; i < 3; i++) {
            times2[i] = (b[i] == null) ? 0 : (b[i].minimal ? 1 : 2 * b[i].damage);
        }
    }

    /** REAR damage at band 0/1/2 (0.5 = "0*"); weapon hits count against it too. */
    public double rearDamageAt(int band) {
        return reduced(rearTimes2[band] / 2.0);
    }

    /**
     * REAR damage on the card at band 0/1/2 (0.5 = "0*"), before weapon hits.
     *
     * @param band 0, 1 or 2 (S, M, L)
     *
     * @return the damage
     */
    public double baseRearDamage(int band) {
        return rearTimes2[band] / 2.0;
    }

    /**
     * TUR damage on the card at band 0/1/2 (0.5 = "0*"), before weapon hits.
     *
     * @param band 0, 1 or 2 (S, M, L)
     *
     * @return the damage
     */
    public double baseTurretDamage(int band) {
        return turTimes2[band] / 2.0;
    }

    /** TUR damage at band 0/1/2 (0.5 = "0*"). */
    public double turretDamageAt(int band) {
        return reduced(turTimes2[band] / 2.0);
    }

    private static boolean has(AlphaStrikeElement e, BattleForceSUA sua) {
        return e.hasSUA(sua);
    }

    private static int intSua(AlphaStrikeElement e, BattleForceSUA sua) {
        if (!e.hasSUA(sua)) {
            return 0;
        }
        Object v = e.getSUA(sua);
        if (v instanceof Integer i) {
            return i;
        } else if (v instanceof Double dv) {
            return dv.intValue();
        } else if (v instanceof ASDamage ad) {
            return ad.damage;
        }
        return 0;
    }

    public AlphaStrikeElement getElement() {
        return element;
    }

    /** True if the unit has this special ability (one of the F_ flags). */
    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    /** True until the unit is removed from the battlefield (a unit destroyed this turn is still alive). */
    public boolean alive() {
        return !destroyed;
    }

    /** Ground Move in inches right now, after heat (and TSM). */
    public int groundInches() {
        int loss = 2 * heat;
        if (has(F_TSM) && (heat >= 1)) {
            loss = (heat == 1) ? -2 : loss - 2;     // TSM: +2" when hot, and heat 1 costs nothing [p. 79]
        }
        return Math.max(moveIn - loss, 0);
    }

    /** True if the unit can't move at all (shut down, crew stunned, or no Move left). */
    public boolean immobile() {
        return shutdown || (stunned > 0) || ((groundInches() <= 0) && (jumpIn <= 0));
    }

    /** Armor + structure left. */
    public int hp() {
        return armor + structure;
    }

    /** Armor + structure on the card (at least 1). */
    public int hpFull() {
        return Math.max(fullArmor + fullStructure, 1);
    }

    /** Target movement modifier for a movement mode this turn [p. 42]. */
    public int tmmNow(int mode, ASRules r) {
        if ((mode == IMMOBILE) || shutdown || (stunned > 0)) {
            return r.targetImmobile;
        }
        if ((mode == STAND) || (mode == MINIMUM)) {
            return 0;
        }
        int t = tmm;
        if (mode == JUMP) {
            // the card's TMM +1 for jumping [p. 45]; a different jump distance is already in JMPS / JMPW [p. 78]
            t += r.targetJumpedExtra + jmps - jmpw;
        }
        if (heat >= 2) {
            t -= 1;
        }
        return Math.max(t, 0);
    }

    /** Damage at range band 0/1/2 after weapon hits; 0.5 = "0*". */
    public double damageAt(int band) {
        return reduced(baseDamage(band));
    }

    /** Damage after weapon hits and a vehicle's engine hit (-50%, round down) [p. 50]. */
    private double reduced(double d) {
        if (weaponHits != 0) {
            d = (d >= 1) ? Math.max(0, (int) d - weaponHits) : 0;
        }
        if (isVehicle() && (engineHits > 0)) {
            d = (d >= 1) ? Math.floor(d / 2) : 0;
        }
        return d;
    }

    /** Card damage at band 0/1/2 (S/M/L), 0.5 = "0*". */
    public double baseDamage(int band) {
        return dmgTimes2[band] / 2.0;
    }

    /** Heat its HT special deals at range band 0/1/2 (after weapon hits). */
    public int heatAt(int band) {
        int h = has(F_HT) ? Math.max(0, ht[band] - weaponHits) : 0;
        return (isVehicle() && (engineHits > 0)) ? h / 2 : h;
    }

    /** How much it may overheat at range band 0/1/2 (Long only with OVL). */
    public int maxOv(int band) {
        return ((band == 2) && !has(F_OVL)) ? 0 : ov;
    }

    // --- InGameObject --------------------------------------------------------------------

    @Override
    public int getId() {
        return id;
    }

    @Override
    public void setId(int newId) {
        id = newId;
    }

    @Override
    public int getOwnerId() {
        return ownerId;
    }

    @Override
    public void setOwnerId(int newOwnerId) {
        ownerId = newOwnerId;
    }

    @Override
    public int getStrength() {
        return pv;
    }

    @Override
    public String generalName() {
        return element.getChassis();
    }

    @Override
    public String specificName() {
        return element.getModel();
    }

    @Override
    public boolean isMek() {
        return element.isMek();
    }

    @Override
    public boolean isGround() {
        return element.isGround();
    }

    /** Short status for tooltips and reports: "Atlas AS7-D  A5/S8  heat 1". */
    public String statusText() {
        return name + "  A" + armor + "/S" + structure + ((heat > 0) ? "  heat " + heat : "")
              + (shutdown ? "  SHUTDOWN" : "") + ((destroyed || doomed) ? "  DESTROYED" : "");
    }

    @Override
    public String toString() {
        return "[ASUnit " + id + "] " + name;
    }
}
