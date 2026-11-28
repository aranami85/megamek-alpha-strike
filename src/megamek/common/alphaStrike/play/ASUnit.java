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
          F_TUR = 1 << 19,      // turret: TUR(#/#/#) attacks outside the front arc [p. 80]
          F_TAG = 1 << 20,      // target acquisition gear: -1 to indirect artillery it spots within 24" [p. 47]
          F_LTAG = 1 << 21,     // light TAG: the same within 6"
          F_C3EM = 1 << 22;     // C3 emergency master: takes over when the network's master is lost [p. 81]

    /**
     * Artillery types [pp. 47, 76], in the order the AI programs number them (1-13): Arrow IV (IS, Clan), battle
     * armor tube artillery, cruise missiles 50 / 70 / 90 / 120, Thumper, Sniper, Long Tom, and the Thumper,
     * Sniper and Long Tom cannons.
     */
    public static final BattleForceSUA[] ART_TYPES = { BattleForceSUA.ARTAIS, BattleForceSUA.ARTAC,
          BattleForceSUA.ARTBA, BattleForceSUA.ARTCM5, BattleForceSUA.ARTCM7, BattleForceSUA.ARTCM9,
          BattleForceSUA.ARTCM12, BattleForceSUA.ARTT, BattleForceSUA.ARTS, BattleForceSUA.ARTLT,
          BattleForceSUA.ARTTC, BattleForceSUA.ARTSC, BattleForceSUA.ARTLTC };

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
          K_OMNI = 16384,                       // Omni unit: carries one MEC battle armor outside [p. 78]
          K_LG = 32768,                         // Large (LG): superheavy 'Mech or large support vehicle [p. 64]
          K_QUAD = 65536,                       // four-legged 'Mech: going hull down costs 2" [p. 38]
          // optional special abilities [pp. 82-91]
          K_BHJ2 = 1 << 17,                     // HarJel II: +1 armor back each End Phase (armor left)
          K_BHJ3 = 1 << 18,                     // HarJel III: +2
          K_ACI = 1 << 19,                      // has AC or IATM (what ballistic-reinforced armor resists)
          K_ABA = 1 << 20,                      // ablative armor (tasers / armor-piercing ammo: not in yet)
          K_BRA = 1 << 21,                      // ballistic-reinforced armor: AC / IATM / IF / LRM / SRM halved
          K_IRA = 1 << 22,                      // impact-resistant armor: physical -1, crit roll +1
          K_RCA = 1 << 23,                      // reactive armor: area / artillery / flak half, missiles less
          K_RFA = 1 << 24,                      // reflective armor: energy half, physical / area double, crit +2
          K_REL = 1 << 25,                      // re-engineered lasers: ignore reflective armor, CR only -1
          K_RHS = 1 << 26,                      // radical heat sinks: -1 heat in the End Phase (1 on 1d6 = gone)
          K_ECS = 1 << 27,                      // RISC emergency coolant: -2 heat at 4 (1 on 1d6 = gone + engine)
          K_SUPPORT = 1 << 28,                  // support vehicle (TSEMP effect roll +2) [p. 91]
          K_BT = 1 << 29,                       // booby trap: blows itself up instead of attacking [p. 84]
          K_DUN = 1 << 30;                      // dune buggy (DUN): wheeled, sand costs nothing extra [p. 59]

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
    /** Indirect fire IF# damage times two (0 = no IF; 1 = "0*") [p. 78]. */
    public int ifTimes2;
    /**
     * Artillery: up to three types, one byte each (type 1-13 in the high 4 bits, how many in the low 4), the
     * first type in the lowest byte. 0 = no artillery.
     */
    public int artPacked;
    /**
     * Narc beacons (SNARC#, CNARC#, INARC#) [pp. 78-79]: how many in the low 4 bits, the longest range band (0 = Short
     * for CNARC, 1 = Medium) above that. 0 = none.
     */
    public int narcPacked;
    /** FLK S/M/L and TOR S/M/L damage times two, one byte each (S lowest); 0 = none [pp. 78-79]. */
    public int flakPacked, torPacked;
    /** The larger of LRM / SRM at S/M/L, times two, one byte each (for reactive armor) [p. 88]. */
    public int mslPacked;
    /** AC, LRM and SRM damage x2 at S/M/L, a byte each - for alternate munitions [pp. 143-151]. */
    public int acPacked, lrmPacked, srmPacked;
    /** INARC (iNarc pods: haywire); TSMX / TSI (anti-TSM warheads hurt it more). */
    public boolean iNarc, tsmTarget;
    /** Alternate munitions loaded (ASAmmo: 4 bits per kind, 0 = standard) [p. 143]. */
    public int ammo;
    /** Haywire pod hit this turn (it can't spot next turn) / turns left it can't spot for indirect fire. */
    public boolean haywirePending;
    public int haywireTurns;
    /** Painted by an enemy's TAG / LTAG this turn: homing rounds and semi-guided LRMs aim at it [p. 47]. */
    public boolean painted;
    /** Homing rounds fired this turn, resolved at the end of the Combat Phase: {artillery type, ammo, key, hex}. */
    public java.util.List<int[]> homingShots;
    /** Inferno heat already taken this turn (at most 2 a turn from infernos) [p. 150]. */
    public int infernoHeat;
    /** Searchlight (SRCH): lit in darkness, it ignores darkness and lights up everything within 2" [p. 62]. */
    public boolean searchlight;
    /** Its searchlight is on (switched in the End Phase when asked: lightSwitch) [p. 62]. */
    public boolean lightsOn, lightSwitch;
    /** Move lost to the wind this turn (inches), and true if that left it only 2": move or attack, not both [p. 63]. */
    public int windLoss;
    public boolean windPinned;
    /**
     * Bogged down [p. 60]: stuck in mud, swamp, snow...; true after a failed bog down roll until a roll to get out
     * succeeds (attacks against it ignore its TMM). boggedJump: it landed there with a jump (a jump gets it out);
     * sunk: inches sunk into quicksand.
     */
    public boolean bogged, boggedJump;
    public int sunk;
    /** Got out of a bog this turn (no second roll when it starts moving); sinking: failed to get out of quicksand. */
    public boolean escapedBog, sinking;
    /** Went through fire this turn: +1 heat in the End Phase (heat scale), or took its 1 damage (others) [p. 167]. */
    public boolean fireHeat, fireHurt;
    /** Low gravity: extra Move it got (ground / jump inches) and turns in a row it used it (3rd = MP hit) [p. 62]. */
    public int gravityBonus, gravityJumpBonus, gravityTurns;
    /**
     * Tasers and TSEMPs [pp. 90-91], 4 bits each: 'Mech tasers (MTAS#, per turn), battle armor tasers (BTAS#, per
     * game), TSEMP# (per turn) and one-shot TSEMP-O# (per game). 0 = none.
     */
    public int tasPacked;
    /**
     * Optional special abilities switched off in AS Settings: flags and kind bits that don't count, and no artillery /
     * Narc (see applyRules).
     */
    public int offFlags, offKinds;
    public boolean artOff, narcOff, empOff, ammoOff;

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
    /**
     * A charge or death from above declared this turn [p. 46]: the target's id + 1 (0 = none; +1 so older saves read
     * as "none"), and the inches moved to get there. A jump makes it a DFA, a ground move a charge.
     */
    public int specialRef, specialInches;
    /**
     * Spotting for indirect fire this turn [p. 41]: the target's id + 1 (0 = not spotting). A spotter spots one
     * target a turn, for any number of indirect attacks; its own weapon attacks that turn are +1.
     */
    public int spotRef;
    /** Hit by a Narc / iNarc beacon: +1 damage from IF, LRM and SRM attacks for the rest of the game [p. 78]. */
    public boolean narced;
    /** Stealth (STL) switched off [p. 79], and a switch asked for this turn (it happens in the End Phase). */
    public boolean stealthOff, stealthSwitch;
    /**
     * C3 emergency master [p. 81]: 0 = waiting, 1-2 = running as the network's master (turns left), -1 = burnt out
     * (no longer in the network).
     */
    public int emergency;
    /** Hull down [p. 38]: +1 to be hit (not from the rear), half height, weaker attacks; moving costs 4" first. */
    public boolean hullDown;
    /** Coolant used up: 1 = radical heat sinks (RHS), 2 = emergency coolant (ECS) [p. 88]. */
    public int coolantOff;
    /**
     * Taser / TSEMP effects [pp. 90-91]: a hit this turn waits for the End Phase (pending 1 = interference, 2 = shut
     * down), then lasts through the next turn (empTurns 1; empShut = shut down, otherwise +1 to its attacks).
     */
    public int empPending, empTurns;
    public boolean empShut;
    /** One-shot weapons used: battle armor tasers in the low byte, one-shot TSEMPs in the next. */
    public int oneShotsUsed;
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
        int art = 0;
        int shift = 0;
        for (int t = 0; (t < ART_TYPES.length) && (shift < 24); t++) {
            if (element.hasSUA(ART_TYPES[t])) {
                int n = Math.max(1, Math.min(15, intSua(element, ART_TYPES[t])));
                art |= (((t + 1) << 4) | n) << shift;
                shift += 8;
            }
        }
        artPacked = art;
        f |= has(element, BattleForceSUA.TAG) ? F_TAG : 0;
        f |= has(element, BattleForceSUA.LTAG) ? F_LTAG : 0;
        f |= has(element, BattleForceSUA.C3EM) ? F_C3EM : 0;
        int narcs = intSua(element, BattleForceSUA.SNARC) + intSua(element, BattleForceSUA.INARC)
              + intSua(element, BattleForceSUA.CNARC);
        if (narcs > 0) {
            boolean medium = has(element, BattleForceSUA.SNARC) || has(element, BattleForceSUA.INARC);
            narcPacked = Math.min(narcs, 15) | ((medium ? 1 : 0) << 4);
        }
        tasPacked = Math.min(15, intSua(element, BattleForceSUA.MTAS)) | (Math.min(15, intSua(element,
              BattleForceSUA.BTAS)) << 4) | (Math.min(15, intSua(element, BattleForceSUA.TSEMP)) << 8)
              | (Math.min(15, intSua(element, BattleForceSUA.TSEMPO)) << 12);
        flakPacked = packed(element, BattleForceSUA.FLK);
        int lrm = packed(element, BattleForceSUA.LRM);
        int srm = packed(element, BattleForceSUA.SRM);
        lrmPacked = lrm;
        srmPacked = srm;
        acPacked = packed(element, BattleForceSUA.AC);
        iNarc = has(element, BattleForceSUA.INARC);
        tsmTarget = has(element, BattleForceSUA.TSMX) || has(element, BattleForceSUA.TSI);
        for (int band = 0; band < 3; band++) {
            int v = Math.max((lrm >> (8 * band)) & 0xFF, (srm >> (8 * band)) & 0xFF);
            mslPacked |= v << (8 * band);
        }
        torPacked = packed(element, BattleForceSUA.TOR);
        if (element.hasSUA(BattleForceSUA.IF) && (element.getSUA(BattleForceSUA.IF) instanceof ASDamage ifd)) {
            ifTimes2 = ifd.minimal ? 1 : 2 * ifd.damage;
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
            c3Type = C3_SLAVE;           // (an emergency master works as a slave until it takes over [p. 81])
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
        k |= (has(element, BattleForceSUA.LG) || has(element, BattleForceSUA.VLG) || has(element, BattleForceSUA.SLG))
              ? K_LG : 0;
        k |= element.isQuadMek() ? K_QUAD : 0;
        k |= has(element, BattleForceSUA.BHJ2) ? K_BHJ2 : 0;
        k |= has(element, BattleForceSUA.BHJ3) ? K_BHJ3 : 0;
        k |= (has(element, BattleForceSUA.AC) || has(element, BattleForceSUA.IATM)) ? K_ACI : 0;
        k |= has(element, BattleForceSUA.ABA) ? K_ABA : 0;
        k |= has(element, BattleForceSUA.BRA) ? K_BRA : 0;
        k |= has(element, BattleForceSUA.IRA) ? K_IRA : 0;
        k |= has(element, BattleForceSUA.RCA) ? K_RCA : 0;
        k |= has(element, BattleForceSUA.RFA) ? K_RFA : 0;
        k |= has(element, BattleForceSUA.REL) ? K_REL : 0;
        k |= has(element, BattleForceSUA.RHS) ? K_RHS : 0;
        k |= has(element, BattleForceSUA.ECS) ? K_ECS : 0;
        k |= element.isSupportVehicle() ? K_SUPPORT : 0;
        k |= has(element, BattleForceSUA.BT) ? K_BT : 0;
        k |= has(element, BattleForceSUA.DUN) ? K_DUN : 0;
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
        searchlight = has(element, BattleForceSUA.SRCH);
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

    /** True if the unit spots a target for indirect fire this turn. */
    public boolean spotting() {
        return spotRef != 0;
    }

    /** The id of the unit this one spots for indirect fire (only when spotting()). */
    public int spotTargetId() {
        return spotRef - 1;
    }

    /** The artillery types it carries (1-13, see ART_TYPES), first type first; empty = none. */
    public int[] artTypes() {
        int art = artPackedNow();
        int n = 0;
        for (int k = 0; k < 3; k++) {
            n += (((art >> (8 * k)) & 0xF0) != 0) ? 1 : 0;
        }
        int[] out = new int[n];
        for (int k = 0; k < n; k++) {
            out[k] = (art >> ((8 * k) + 4)) & 0xF;
        }
        return out;
    }

    /** How many artillery pieces of the k-th type it carries (ART-S2 = 2). */
    public int artCount(int k) {
        return (artPacked >> (8 * k)) & 0xF;
    }

    /** Indirect fire damage now (IF#, 0.5 = "0*"), after weapon hits [pp. 50, 78]; 0 = no IF. */
    public double indirectDamage() {
        return reduced(ifTimes2 / 2.0);
    }

    /** True if the unit declared a charge or death from above this turn. */
    public boolean hasSpecial() {
        return specialRef != 0;
    }

    /** The id of the unit this one charges / DFAs (only when hasSpecial()). */
    public int specialTargetId() {
        return specialRef - 1;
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

    /** True for a Large unit (LG, VLG, SLG). */
    public boolean isLarge() {
        return (kind & K_LG) != 0;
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
        boolean large = isLarge();               // superheavy 'Mechs 3 levels tall, large support vehicles 2 [p. 71]
        if ((motiveNow() == MOT_LEGS) && !isSmall()) {
            if (hullDown) {
                return ASBoard.STAND_MEK_LOW;    // hull down: half height (1 level) [p. 38]
            }
            return large ? ASBoard.STAND_SUPERHEAVY : ASBoard.STAND_MEK;
        }
        return (large && !hullDown) ? ASBoard.STAND_LARGE_VEHICLE : ASBoard.STAND_VEHICLE;
    }

    private static void fill(int[] times2, ASDamageVector v) {
        ASDamage[] b = { v.S(), v.M(), v.L() };
        for (int i = 0; i < 3; i++) {
            times2[i] = (b[i] == null) ? 0 : (b[i].minimal ? 1 : 2 * b[i].damage);
        }
    }

    /** S/M/L damage times two of a damage-vector special (FLK, TOR), one byte each; 0 = none. */
    private static int packed(AlphaStrikeElement e, BattleForceSUA sua) {
        if (!e.hasSUA(sua) || !(e.getSUA(sua) instanceof ASDamageVector v)) {
            return 0;
        }
        int[] t = new int[3];
        fill(t, v);
        return Math.min(t[0], 255) | (Math.min(t[1], 255) << 8) | (Math.min(t[2], 255) << 16);
    }

    /** FLK damage on the card at band 0/1/2 (0.5 = "0*"), before weapon hits. */
    public double baseFlak(int band) {
        return ((flakPacked >> (8 * band)) & 0xFF) / 2.0;
    }

    /** TOR damage on the card at band 0/1/2 (0.5 = "0*"), before weapon hits. */
    public double baseTorpedo(int band) {
        return ((torPacked >> (8 * band)) & 0xFF) / 2.0;
    }

    /** FLK damage at band 0/1/2 now (weapon hits count against it too). */
    public double flakAt(int band) {
        return reduced(baseFlak(band));
    }

    /** TOR damage at band 0/1/2 now (weapon hits count against it too). */
    public double torpedoAt(int band) {
        return reduced(baseTorpedo(band));
    }

    /** How many Narc / iNarc beacons it can fire a turn (0 = none). */
    public int narcCount() {
        return narcOff ? 0 : (narcPacked & 0xF);
    }

    /** The longest range band its Narc reaches: 0 = Short (CNARC), 1 = Medium (SNARC, INARC). */
    public int narcBand() {
        return narcPacked >> 4;
    }

    /**
     * True if the unit can go hull down [p. 38]: 'Mechs, ProtoMechs, infantry and tracked / wheeled vehicles on the
     * ground (not flying, not aboard a transport).
     */
    public boolean canHullDown() {
        int m = motiveNow();
        return !airborne && !isFlyer() && !aboard() && ((m == MOT_LEGS) || (m == MOT_TRACKED) || (m == MOT_WHEELED));
    }

    /** Move it costs to go hull down or to get up again, in hexes: 2" (1 hex) for infantry and quads, else 4". */
    public int hullDownHexes() {
        return (isInfantry() || ((kind & K_QUAD) != 0)) ? 1 : 2;
    }

    /**
     * An attack value while hull down [p. 38]: 'Mechs -1 (at least 0* if it wasn't 0), others half (rounded down).
     * Vehicles only use their turret (see ASEngine).
     */
    public double hullDownDamage(double d) {
        if (!hullDown || (d <= 0) || isVehicle()) {
            return d;
        }
        if (usesHeat()) {                        // ('Mechs: the units with a heat scale)
            return (d >= 2) ? (int) d - 1 : 0.5;
        }
        return (d >= 1) ? Math.floor(((int) d) / 2.0) : 0;
    }

    /** True while its stealth (STL) works: it has it and hasn't switched it off [p. 79]. */
    public boolean stealthOn() {
        return has(F_STL) && !stealthOff;
    }

    /** True if it can switch its stealth off and on (non-infantry units with STL) [p. 79]. */
    public boolean canSwitchStealth() {
        return has(F_STL) && !isInfantry();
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
        return (flags & ~offFlags & flag) != 0;
    }

    /** True if the unit has this kind bit (K_*), unless it is an optional ability switched off in AS Settings. */
    public boolean hasKind(int k) {
        return (kind & ~offKinds & k) != 0;
    }

    /**
     * Switches off the optional special abilities [pp. 82-91] the AS Settings left out (artillery and TAG, Narc,
     * C3 emergency master, special armor, coolant and HarJel). Safe to call again.
     *
     * @param r the game's rules
     */
    public void applyRules(ASRules r) {
        artOff = r.noArtillery;
        narcOff = r.noNarc;
        empOff = r.noTasers;
        ammoOff = !r.altAmmo;
        offFlags = (r.noArtillery ? (F_TAG | F_LTAG) : 0) | (r.noC3Emergency ? F_C3EM : 0);
        offKinds = (r.noSpecialArmor ? (K_ABA | K_BRA | K_IRA | K_RCA | K_RFA | K_REL) : 0)
              | (r.noCoolant ? (K_RHS | K_ECS | K_BHJ2 | K_BHJ3) : 0) | (r.noTasers ? K_BT : 0);
    }

    /** Tasers and TSEMPs it may use (0 = none or switched off), packed as tasPacked. */
    public int tasPackedNow() {
        return empOff ? 0 : tasPacked;
    }

    /** 'Mech tasers (shots a turn). */
    public int mtas() {
        return tasPackedNow() & 0xF;
    }

    /** Battle armor taser shots left this game. */
    public int btasLeft() {
        return Math.max(0, ((tasPackedNow() >> 4) & 0xF) - (oneShotsUsed & 0xFF));
    }

    /** TSEMP shots a turn. */
    public int tsemp() {
        return (tasPackedNow() >> 8) & 0xF;
    }

    /** One-shot TSEMP shots left this game. */
    public int tsempOneShotsLeft() {
        return Math.max(0, ((tasPackedNow() >> 12) & 0xF) - ((oneShotsUsed >> 8) & 0xFF));
    }

    /** +1 to its attacks while it suffers taser / TSEMP interference [pp. 90-91]. */
    public int empMod() {
        return ((empTurns > 0) && !empShut) ? 1 : 0;
    }

    /** The artillery the unit may use (0 = none, or switched off in AS Settings), packed as artPacked. */
    public int artPackedNow() {
        return artOff ? 0 : artPacked;
    }

    /** True if the card has an AC special (any damage). */
    public boolean hasAc() {
        return acPacked != 0;
    }

    /** True if the card has an LRM special. */
    public boolean hasLrm() {
        return lrmPacked != 0;
    }

    /** True if the card has an SRM special. */
    public boolean hasSrm() {
        return srmPacked != 0;
    }

    /**
     * AC (ASAmmo.AC), LRM or SRM damage at band 0/1/2 now (0.5 = "0*"), weapon hits counted.
     *
     * @param kind ASAmmo.AC, ASAmmo.LRM or ASAmmo.SRM
     * @param band 0/1/2
     *
     * @return the damage
     */
    public double specialAt(int kind, int band) {
        int packed = switch (kind) {
            case ASAmmo.AC -> acPacked;
            case ASAmmo.LRM -> lrmPacked;
            case ASAmmo.SRM -> srmPacked;
            default -> 0;
        };
        return reduced(((packed >> (8 * band)) & 0xFF) / 2.0);
    }

    /** The alternate munitions it may use (0 = none, or the optional rule is off). */
    public int ammoNow() {
        return ammoOff ? 0 : ammo;
    }

    /** All its artillery types (1-13), even with artillery switched off. */
    public int[] artTypesAll() {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int k = 0; k < 3; k++) {
            int t = (artPacked >> ((8 * k) + 4)) & 0xF;
            if (t != 0) {
                out.add(t);
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    /** The larger of LRM / SRM at this band (0.5 = "0*"; 0 = neither) [p. 88]. */
    public double missileAt(int band) {
        return ((mslPacked >> (8 * band)) & 0xFF) / 2.0;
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
        int m = moveIn - loss;
        if (windLoss > 0) {
            m -= windLoss;
            if (windPinned) {
                m = Math.max(m, 2);              // wind took it all: 2" (then no attack) [p. 63]
            }
        }
        return Math.max(m, 0);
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
        if ((mode == STAND) || (mode == MINIMUM) || bogged) {
            return 0;                            // (bogged down: attacks ignore its TMM [p. 60])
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
