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
import static megamek.common.alphaStrike.play.ASUnit.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.IntSupplier;

import megamek.common.alphaStrike.ASGame;
import megamek.common.board.Coords;
import megamek.common.units.Terrain;
import megamek.common.units.Terrains;

/**
 * The Alpha Strike rules on hexes (ASCE; page numbers in brackets) - a port of the Python simulator's as_engine.py /
 * as_core engine.rs. Works on an {@link ASGame}; the server uses all of it, clients use the parts that show what is
 * possible (legal moves, to-hit numbers).
 *
 * A turn: initiative (2d6 per side, ties re-roll; the loser moves first) - movement in pairs, loser first (a side with
 * 2x/3x as many units left moves 2/3 per pair) [p. 32] - combat: the loser makes ALL its attacks, then the winner
 * [p. 40]; damage lands at once, but destruction and crits wait for the End Phase - End Phase: crits, wrecks removed,
 * heat [p. 53].
 */
public class ASEngine {

    private final ASGame game;
    private final IntSupplier d6;

    /**
     * One possible attack. band 0/1/2 = S/M/L, -1 = physical. rear = the attacker is in the target's rear arc.
     * arc = which weapons: ARC_FRONT (normal), ARC_TURRET (TUR, outside the front arc), ARC_REAR (REAR weapons).
     */
    public record AttackInfo(int target, boolean physical, int tn, int band, double damage, int maxOv, boolean rear,
          boolean woods, boolean partial, int arc) {}

    public static final int ARC_FRONT = 0, ARC_TURRET = 1, ARC_REAR = 2;
    /** An indirect fire attack (IF#) on a target the attacker can't see, through a spotter [pp. 41, 78]. */
    public static final int ARC_INDIRECT = 3;

    /**
     * Artillery target keys [p. 47]: a unit's id, or ART_HEX + hex for a point of impact; ART_NONE = no artillery
     * attack, ART_AUTO = let the engine pick (bots).
     */
    public static final int ART_HEX = 100000, ART_NONE = -1, ART_AUTO = -2;
    /**
     * The Artillery Range and Damage Table [p. 47], per type 1-13 (ASUnit.ART_TYPES): damage x2 in the 2" area,
     * damage x2 in the 6" ring (0 = none), area radius in hexes (2" = 1, 6" = 2), and for artillery cannons the
     * longest range band (-1 = any range; cannons use the normal range modifiers instead of +4).
     */
    public static final int[][] ART_TABLE = {
          { 0, 0, 0, -1 },
          { 4, 0, 1, -1 }, { 4, 0, 1, -1 }, { 2, 0, 1, -1 },                     // Arrow IV IS / Clan, BA tube
          { 10, 0, 1, -1 }, { 14, 4, 2, -1 }, { 18, 8, 2, -1 }, { 24, 10, 2, -1 },  // cruise missiles
          { 2, 0, 1, -1 }, { 4, 0, 1, -1 }, { 6, 2, 2, -1 },                     // Thumper, Sniper, Long Tom
          { 1, 0, 1, 1 }, { 2, 0, 1, 1 }, { 4, 0, 1, 2 } };                      // cannons

    /** One possible artillery attack: the roll needed, the point of impact, and the spotter if fired indirectly. */
    public record ArtInfo(int tn, int hex, boolean indirect, ASUnit spotter) {}

    /** One place a unit can end its move. */
    public record MoveOption(int dest, int mode, int cost, int air) {
        /** A move without an air choice. */
        public MoveOption(int dest, int mode, int cost) {
            this(dest, mode, cost, 0);
        }
    }

    /** Special physical attacks [p. 46]: a charge (after a ground move) and death from above (after a jump). */
    public static final int CHARGE = 1;
    public static final int DFA = 2;

    /** An engine working on this game, with this die (a supplier of 1-6 rolls, so tests can fix the rolls). */
    public ASEngine(ASGame game, IntSupplier d6) {
        this.game = game;
        this.d6 = d6;
        for (ASUnit u : game.getUnits()) {
            u.applyRules(game.getRules());       // optional special abilities switched off in AS Settings
        }
    }

    private ASBoard board() {
        return game.asBoard();
    }

    private ASRules rules() {
        return game.getRules();
    }

    /** Rolls two dice. */
    public int roll2d6() {
        return d6.getAsInt() + d6.getAsInt();
    }

    /** Rolls one die. */
    int d6() {
        return d6.getAsInt();
    }

    private ASFire fireRules;

    /** Fire and smoke [pp. 166-167] (does nothing unless the optional rule is on). */
    ASFire fire() {
        if (fireRules == null) {
            fireRules = new ASFire(this, game);
        }
        return fireRules;
    }

    // --- units ---------------------------------------------------------------------------------

    /** All units still alive on the other side. */
    public List<ASUnit> enemies(ASUnit unit) {
        List<ASUnit> out = new ArrayList<>();
        int side = game.sideOf(unit);
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && !u.aboard() && (game.sideOf(u) != side)) {
                out.add(u);                      // (units aboard a transport aren't on the map)
            }
        }
        return out;
    }

    private ASUnit occupantAt(int hex) {
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && !u.aboard() && (u.position != null) && (board().index(u.position) == hex)) {
                return u;
            }
        }
        return null;
    }

    private boolean occupied(int hex, Map<Integer, ASUnit> occ) {
        return occ.containsKey(hex);
    }

    private Map<Integer, ASUnit> occupancy() {
        Map<Integer, ASUnit> occ = new LinkedHashMap<>();
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && !u.aboard() && (u.position != null)) {
                occ.put(board().index(u.position), u);
            }
        }
        return occ;
    }

    // --- movement [pp. 32-38] -----------------------------------------------------------------------

    /**
     * Every way the unit can end its move: hex, movement mode and its "air" choice - a VTOL's height above the
     * ground at the end (0 = landed), a WiGE in the air (1) or landed (0), a QuadVee in vehicle (1) or 'Mech mode (0);
     * 0 for everything else. See aiMoves for the moves the AI bots consider.
     */
    public List<MoveOption> legalMoves(ASUnit unit) {
        return moves(unit, true);
    }

    /**
     * The moves the AI bots consider (and the AI engine plays): VTOLs fly as low as they can over their end hex, WiGEs
     * stay in the air when they can, QuadVees keep their mode. For other units, the same as legalMoves.
     */
    public List<MoveOption> aiMoves(ASUnit unit) {
        return moves(unit, false);
    }

    private List<MoveOption> moves(ASUnit unit, boolean all) {
        if (unit.aboard()) {
            return aboardMoves(unit);
        }
        if (unit.motive == MOT_VTOL) {
            return vtolMoves(unit, all);
        }
        if (unit.motive == MOT_WIGE) {
            return wigeMoves(unit, all);
        }
        if (unit.isQuadVee()) {
            int now = unit.vehicleMode ? 1 : 0;
            List<MoveOption> out = new ArrayList<>(groundMoves(unit, unit.motiveNow(), unit.jumpNow(), now));
            if (all && unit.alive() && !unit.immobile()) {
                boolean toVehicle = !unit.vehicleMode;   // the other mode: converting is free [p. 178]
                int other = ((unit.kind & K_QV_T) != 0) ? MOT_TRACKED : MOT_WHEELED;
                for (MoveOption m : groundMoves(unit, toVehicle ? other : MOT_LEGS, toVehicle ? 0 : unit.jumpIn,
                      toVehicle ? 1 : 0)) {
                    if ((m.mode() != STAND) && (m.mode() != IMMOBILE)) {
                        out.add(m);
                    }
                }
            }
            return out;
        }
        return groundMoves(unit, unit.motiveNow(), unit.jumpNow(), 0);
    }

    // --- transporting infantry [pp. 38, 77-78] ---------------------------------------------------------

    /** The units riding in or on this one (alive), in game order. */
    public List<ASUnit> passengers(ASUnit t) {
        List<ASUnit> out = new ArrayList<>();
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && (u.carrierRef == (t.getId() + 1))) {
                out.add(u);
            }
        }
        return out;
    }

    /** The battle armor riding outside this unit (MEC / XMEC) that is still in one piece, or null. */
    public ASUnit externalRider(ASUnit t) {
        for (ASUnit u : passengers(t)) {
            if (u.external && !u.doomed) {
                return u;
            }
        }
        return null;
    }

    /** Move this unit loses for the XMEC battle armor riding on it: 2" each [p. 38]. */
    private int xmecLoad(ASUnit t) {
        int load = 0;
        for (ASUnit u : passengers(t)) {
            if (u.external && ((u.kind & K_XMEC) != 0) && (((u.kind & K_MEC) == 0) || ((t.kind & K_OMNI) == 0))) {
                load += 2;
            }
        }
        return load;
    }

    /**
     * Can infantry unit u get on unit t now? 0 = no, 1 = inside (infantry transport: the CAR# of everyone inside
     * fits in its IT#), 2 = outside (mechanized battle armor: MEC on an Omni unit, XMEC on any 'Mech or ground
     * vehicle, one at a time) [pp. 38, 77-78]. Only infantry on foot / jump / motorized and battle armor, onto a
     * friendly unit on the ground that hasn't moved yet this turn (getting on is done before the transport moves).
     */
    public int carrierFit(ASUnit t, ASUnit u) {
        if ((t == u) || !u.isInfantry() || (u.motive != MOT_LEGS) || u.aboard() || !t.alive() || t.doomed
              || t.aboard() || t.isInfantry() || t.airborne || t.moved || (t.position == null)
              || (game.sideOf(t) != game.sideOf(u))) {
            return 0;
        }
        List<ASUnit> riders = passengers(t);
        if ((t.itCapacity > 0) && (u.cargo > 0)) {
            int used = 0;
            for (ASUnit p : riders) {
                used += p.external ? 0 : p.cargo;
            }
            if ((used + u.cargo) <= t.itCapacity) {
                return 1;
            }
        }
        boolean ground = !t.isSmall() && !t.isFlyer();
        boolean mec = ((u.kind & K_MEC) != 0) && ((t.kind & K_OMNI) != 0);
        if (u.isBattleArmor() && ground && (mec || ((u.kind & K_XMEC) != 0))) {
            for (ASUnit p : riders) {
                if (p.external) {
                    return 0;
                }
            }
            return 2;
        }
        return 0;
    }

    /**
     * Why infantry u can't get on friendly unit t now (for the player), or null when it can - or when t isn't
     * something u could ever ride (then the click just picks t).
     *
     * @param t the unit clicked
     * @param u the infantry
     *
     * @return the reason, or null
     */
    public String whyCantBoard(ASUnit t, ASUnit u) {
        if ((t == u) || !u.isInfantry() || u.aboard() || t.isInfantry() || (game.sideOf(t) != game.sideOf(u))
              || (carrierFit(t, u) > 0)) {
            return null;
        }
        boolean inside = (t.itCapacity > 0) && (u.cargo > 0);
        boolean outside = u.isBattleArmor() && !t.isSmall() && !t.isFlyer()
              && ((((u.kind & K_MEC) != 0) && ((t.kind & K_OMNI) != 0)) || ((u.kind & K_XMEC) != 0));
        if (!inside && !outside) {
            if (u.isBattleArmor() && ((u.kind & (K_MEC | K_XMEC)) != 0) && ((u.kind & K_XMEC) == 0)
                  && ((t.kind & K_OMNI) == 0) && !t.isFlyer()) {
                return ASMessages.getString("ASEngine.board.notOmni", u.name, t.name);
            }
            return null;
        }
        if (u.motive != MOT_LEGS) {
            return ASMessages.getString("ASEngine.board.motive", u.name);
        }
        if (t.moved) {
            return ASMessages.getString("ASEngine.board.moved", t.name);
        }
        if (t.airborne) {
            return ASMessages.getString("ASEngine.board.airborne", t.name);
        }
        if (!t.alive() || t.doomed || t.aboard() || (t.position == null)) {
            return null;
        }
        return ASMessages.getString("ASEngine.board.full", t.name, u.name);
    }

    /** The friendly unit in this hex that u could get on, or null. */
    private ASUnit rideAt(ASUnit u, int hex) {
        ASUnit t = occupantAt(hex);
        return ((t != null) && (carrierFit(t, u) > 0)) ? t : null;
    }

    /**
     * An aboard unit's moves: stay aboard, or get off into a free hex next to the transport (base-to-base: at most 1
     * level up or down; from a transport in the air only jump-capable infantry) - it can't move on after that and
     * counts as having moved (TMM 0) [p. 38].
     */
    private List<MoveOption> aboardMoves(ASUnit unit) {
        ASBoard b = board();
        List<MoveOption> out = new ArrayList<>();
        int pos = b.index(unit.position);
        if (!unit.alive() || unit.shutdown || (unit.stunned > 0)) {
            out.add(new MoveOption(pos, IMMOBILE, 0, 0));
            return out;
        }
        out.add(new MoveOption(pos, STAND, 0, 0));
        ASUnit carrier = game.getUnit(unit.carrierId());
        Map<Integer, ASUnit> occ = occupancy();
        for (int dir = 0; dir < 6; dir++) {
            int n = b.neighbor(pos, dir);
            if ((n < 0) || occupied(n, occ) || !b.canStand(n, unit.motive, unit.kind)) {
                continue;
            }
            boolean ok = ((carrier != null) && carrier.airborne) ? (unit.baseJump > 0)
                  : (Math.abs(b.base(n, unit.stand()) - b.base(pos, unit.stand())) <= 1);
            if (ok) {
                out.add(new MoveOption(n, MINIMUM, 0, 0));
            }
        }
        return out;
    }

    /** Hops (1 per hex) to every hex a unit flying at this level can reach (-1 = can't): below level the whole way. */
    private int[] flightDistances(ASUnit unit, int level, boolean[] enemyHex) {
        ASBoard b = board();
        int[] dist = new int[b.n];
        java.util.Arrays.fill(dist, -1);
        int pos = b.index(unit.position);
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        dist[pos] = 0;
        queue.add(pos);
        while (!queue.isEmpty()) {
            int here = queue.poll();
            for (int dir = 0; dir < 6; dir++) {
                int nxt = b.neighbor(here, dir);
                if ((nxt < 0) || (dist[nxt] >= 0) || enemyHex[nxt] || (b.minClear(nxt) > level)) {
                    continue;
                }
                dist[nxt] = dist[here] + 1;
                queue.add(nxt);
            }
        }
        return dist;
    }

    private boolean[] enemyHexes(ASUnit unit) {
        boolean[] enemyHex = new boolean[board().n];
        for (ASUnit e : enemies(unit)) {
            if (e.position != null) {
                enemyHex[board().index(e.position)] = true;
            }
        }
        return enemyHex;
    }

    /**
     * VTOL moves [p. 36]: 2" (1 hex) per hex flown and 2" per level up or down, never through woods or buildings that
     * reach its height. It can climb at the start and come down at the end, so the hexes on the way must be below the
     * higher of its start and end heights. Landing (height 0) only where a VTOL can land.
     */
    private List<MoveOption> vtolMoves(ASUnit unit, boolean all) {
        ASBoard b = board();
        ASRules r = rules();
        int pos = b.index(unit.position);
        int a0 = unit.airborne ? unit.alt : b.ground(pos);
        int here = a0 - b.ground(pos);
        List<MoveOption> out = new ArrayList<>();
        if (!unit.alive() || unit.immobile()) {
            out.add(new MoveOption(pos, IMMOBILE, 0, here));
            return out;
        }
        out.add(new MoveOption(pos, STAND, 0, here));
        int groundIn = unit.groundInches();
        int mp = r.toHexes(groundIn);
        int sprintMp = r.toHexes(Math.ceil(groundIn * r.sprintFactor));
        Map<Integer, ASUnit> occ = occupancy();
        boolean[] enemyHex = enemyHexes(unit);
        Map<Integer, int[]> byLevel = new java.util.HashMap<>();
        boolean amphibious = (unit.kind & K_AMP) != 0;
        java.util.TreeSet<Integer> levelSet = new java.util.TreeSet<>();   // flight levels worth trying on the way
        for (int i = 0; i < b.n; i++) {
            levelSet.add(b.minClear(i));                  // (where a hex opens up)
            for (int h = 0; h <= MAX_VTOL_HEIGHT; h++) {
                levelSet.add(b.ground(i) + h);            // (every end height)
            }
        }
        levelSet.add(a0);
        List<Integer> levels = new ArrayList<>(levelSet);
        for (int dest = 0; dest < b.n; dest++) {
            if ((dest != pos) && occupied(dest, occ)) {
                continue;
            }
            int ground = b.ground(dest);
            int lowest = b.minClear(dest) - ground;
            int highest = all ? Math.max(MAX_VTOL_HEIGHT, lowest) : lowest;
            for (int h = (all ? 0 : lowest); h <= highest; h++) {
                if (((h == 0) && !b.canLandVtol(dest, amphibious)) || ((h > 0) && (h < lowest))) {
                    continue;
                }
                int a1 = ground + h;
                if ((dest == pos) && ((a1 == a0) || !all)) {
                    continue;                               // (that's standing still)
                }
                // fly at level L on the way (climbing at the start, coming down at the end): hops + (L - a0) + (L - a1)
                int cost = Integer.MAX_VALUE;
                for (int level : levels) {
                    if ((level < Math.max(a0, a1)) || ((((2 * level) - a0) - a1) > sprintMp)) {
                        continue;
                    }
                    int[] dist = byLevel.computeIfAbsent(level, l -> flightDistances(unit, l, enemyHex));
                    if (dist[dest] >= 0) {
                        cost = Math.min(cost, dist[dest] + (((2 * level) - a0) - a1));
                    }
                }
                if (cost <= sprintMp) {
                    out.add(new MoveOption(dest, (cost <= mp) ? GROUND : SPRINT, cost, h));
                }
            }
        }
        return out;
    }

    /** How high a VTOL may fly above the ground (in levels) when you choose its height. */
    public static final int MAX_VTOL_HEIGHT = 10;

    /**
     * WiGE moves [p. 36]: on the ground it moves 2" like a hover vehicle; taking off costs 4". In the air it flies
     * 1 level above the ground around woods and buildings, not slowed by water or rough. It stays up only if it moves
     * at least 4" (2 hexes) this turn; otherwise it lands at the end - and crashes if that isn't clear ground.
     */
    private List<MoveOption> wigeMoves(ASUnit unit, boolean all) {
        ASBoard b = board();
        ASRules r = rules();
        int pos = b.index(unit.position);
        List<MoveOption> out = new ArrayList<>();
        if (!unit.alive() || unit.immobile()) {
            out.add(new MoveOption(pos, IMMOBILE, 0, unit.airborne ? 1 : 0));
            return out;
        }
        out.add(new MoveOption(pos, STAND, 0, 0));        // (in the air: it lands there, or crashes)
        int groundIn = unit.groundInches();
        int mp = r.toHexes(groundIn);
        int sprintMp = r.toHexes(Math.ceil(groundIn * r.sprintFactor));
        Map<Integer, ASUnit> occ = occupancy();
        boolean[] enemyHex = enemyHexes(unit);
        int startCost = unit.airborne ? 0 : 2;            // take-off: 4"
        int[] best = new int[b.n];
        java.util.Arrays.fill(best, Integer.MAX_VALUE);
        List<Integer> order = new ArrayList<>();
        if (startCost <= sprintMp) {
            best[pos] = startCost;
            order.add(pos);
            PriorityQueue<int[]> frontier = new PriorityQueue<>((x, y) -> (x[0] != y[0]) ? Integer.compare(x[0], y[0])
                  : Integer.compare(x[1], y[1]));
            frontier.add(new int[] { startCost, pos });
            while (!frontier.isEmpty()) {
                int[] item = frontier.poll();
                if (item[0] > best[item[1]]) {
                    continue;
                }
                for (int dir = 0; dir < 6; dir++) {
                    int nxt = b.neighbor(item[1], dir);
                    if ((nxt < 0) || enemyHex[nxt]) {
                        continue;
                    }
                    Integer step = b.wigeFlyCost(item[1], nxt, r);
                    if (step == null) {
                        continue;
                    }
                    int total = item[0] + step;
                    if ((total <= sprintMp) && (total < best[nxt])) {
                        if (best[nxt] == Integer.MAX_VALUE) {
                            order.add(nxt);
                        }
                        best[nxt] = total;
                        frontier.add(new int[] { total, nxt });
                    }
                }
            }
        }
        java.util.Set<Integer> flown = new java.util.HashSet<>();
        for (int dest : order) {
            int cost = best[dest];
            if ((dest == pos) || occupied(dest, occ)) {
                continue;
            }
            int mode = (cost <= mp) ? GROUND : SPRINT;
            boolean staysUp = cost >= 2;
            if (staysUp) {
                out.add(new MoveOption(dest, mode, cost, 1));
                flown.add(dest);
            }
            if (unit.airborne && (!staysUp || all)) {
                out.add(new MoveOption(dest, mode, cost, 0));  // lands at the end (a crash if it can't)
            }
        }
        if (!unit.airborne) {
            // on the ground: 2" of hover movement (1 hex), staying on the ground
            for (MoveOption m : groundMoves(unit, MOT_HOVER, 0, 0)) {
                if ((m.mode() == STAND) || (m.mode() == IMMOBILE) || (b.distance(pos, m.dest()) > 1)
                      || ((m.cost() > 1) && (m.mode() != MINIMUM)) || (!all && flown.contains(m.dest()))) {
                    continue;
                }
                out.add(new MoveOption(m.dest(), m.mode(), m.cost(), 0));
            }
        }
        return out;
    }

    /** Is this a legal move for the unit? (mode must match one of the legal options for that hex) */
    public boolean isLegalMove(ASUnit unit, int dest, int mode) {
        return isLegalMove(unit, dest, mode, -1);
    }

    /**
     * Is this a legal move?
     *
     * @param unit the unit
     * @param dest the hex
     * @param mode the movement mode
     * @param air  the unit's air choice (see legalMoves), -1 = the one the AI bots would make
     *
     * @return true if it is
     */
    public boolean isLegalMove(ASUnit unit, int dest, int mode, int air) {
        if (air < 0) {
            return aiMoves(unit).stream().anyMatch(m -> (m.dest() == dest) && (m.mode() == mode));
        }
        return legalMoves(unit).stream().anyMatch(m -> (m.dest() == dest) && (m.mode() == mode) && (m.air() == air));
    }

    /** The air choice the AI bots make for a move (see aiMoves), or the unit's current one if it isn't theirs. */
    public int aiAir(ASUnit unit, int dest, int mode) {
        for (MoveOption m : aiMoves(unit)) {
            if ((m.dest() == dest) && (m.mode() == mode)) {
                return m.air();
            }
        }
        return unit.isQuadVee() ? (unit.vehicleMode ? 1 : 0) : 0;
    }

    /** Moves a unit (the move must be legal, see legalMoves): position, movement mode and facing. */
    public void applyMove(ASUnit unit, int dest, int mode, int facing) {
        applyMove(unit, dest, mode, facing, -1);
    }

    /**
     * Moves a unit (the move must be legal): position, movement mode, facing and its air choice.
     *
     * @param unit   the unit
     * @param dest   the hex
     * @param mode   the movement mode
     * @param facing the facing
     * @param air    see legalMoves; -1 = as the AI bots
     *
     * @return report lines (take-off, landing, a WiGE crashing because it had to land where it can't)
     */
    public List<String> applyMove(ASUnit unit, int dest, int mode, int facing, int air) {
        return applyMove(unit, dest, mode, facing, air, -1);
    }

    /**
     * Moves a unit and declares a charge or death from above on an enemy next to where it ends [p. 46] (specialTarget
     * -1 = none). The declaration only counts if the attack is possible from there (see canDeclareSpecial).
     *
     * @param unit          the unit
     * @param dest          the hex
     * @param mode          the movement mode (GROUND = charge, JUMP = death from above)
     * @param facing        the facing
     * @param air           see legalMoves; -1 = as the AI bots
     * @param specialTarget the enemy unit's id, or -1
     *
     * @return report lines
     */
    public List<String> applyMove(ASUnit unit, int dest, int mode, int facing, int air, int specialTarget) {
        return applyMove(unit, dest, mode, facing, air, specialTarget, false);
    }

    /**
     * Moves a unit, declares a charge / death from above, or tries to go hull down where it ends [p. 38].
     *
     * @param hullDown try to go hull down after the move (see hullDownTries; ignored with a charge / DFA)
     *
     * @return report lines
     */
    public List<String> applyMove(ASUnit unit, int dest, int mode, int facing, int air, int specialTarget,
          boolean hullDown) {
        ASBoard b = board();
        int start = (unit.position == null) ? dest : b.index(unit.position);
        int tries = (hullDown && (specialTarget < 0)) ? hullDownTries(unit, dest, mode) : 0;
        List<String> strain = new ArrayList<>();
        List<String> terrain = new ArrayList<>();
        int planned = dest;
        if (!unit.aboard() && (rideAt(unit, dest) == null)) {
            gravityStrain(unit, dest, mode, strain);      // (worked out on the move as planned)
            dest = terrainMove(unit, start, dest, mode, terrain);   // special terrain may stop it [pp. 59-60]
            if (dest != planned) {
                tries = 0;
            }
        }
        List<String> report = moveUnit(unit, dest, mode, facing, air);
        report.addAll(strain);
        report.addAll(terrain);
        if (tries > 0) {
            goHullDown(unit, dest, tries, report);
        }
        unit.specialRef = 0;
        unit.specialInches = 0;
        ASUnit t = (specialTarget >= 0) ? game.getUnit(specialTarget) : null;
        if (t != null) {
            int inches = 2 * b.distance(start, dest);
            String what = specialName(specialKind(unit, unit.mode));
            AttackInfo info = canDeclareSpecial(unit, inches, t) ? checkSpecial(unit, b.index(unit.position),
                  unit.mode, inches, t, b.index(t.position), t.mode, t.facing) : null;
            if (info != null) {
                unit.specialRef = t.getId() + 1;
                unit.specialInches = inches;
                report.add(ASMessages.getString("ASEngine.report.declares", unit.name, what, t.name, info.tn(),
                      (int) info.damage()));
            } else {
                report.add(ASMessages.getString("ASEngine.report.cantDeclare", unit.name, t.name));
            }
        }
        return report;
    }

    /**
     * How many times the unit may try to go hull down after this move [p. 38]: a ground move (or standing still)
     * with Move left over, 4" (2" infantry / quads) a try. 0 = it can't.
     */
    public int hullDownTries(ASUnit unit, int dest, int mode) {
        if (!unit.canHullDown() || unit.hullDown || unit.immobile() || ((mode != STAND) && (mode != GROUND))) {
            return 0;
        }
        int cost = -1;
        for (MoveOption m : legalMoves(unit)) {
            if ((m.dest() == dest) && (m.mode() == mode)) {
                cost = m.cost();
                break;
            }
        }
        int groundIn = Math.max(0, unit.groundInches() - xmecLoad(unit));
        int mp = (groundIn >= 1) ? rules().toHexes(groundIn) : 0;
        return (cost < 0) ? 0 : Math.max(0, (mp - cost) / unit.hullDownHexes());
    }

    /** The roll needed to go hull down here: 7+, or 5+ in terrain that costs extra Move or next to a slope. */
    public int hullDownTarget(int pos) {
        ASBoard b = board();
        int[] h = b.hexRecord(pos);
        boolean cover = (h[1] > 0) || (h[2] > 0) || (h[3] > 0) || b.isBuilding(pos);
        for (int dir = 0; !cover && (dir < 6); dir++) {
            int n = b.neighbor(pos, dir);
            cover = (n >= 0) && (b.ground(n) != b.ground(pos));
        }
        return cover ? 5 : 7;
    }

    /** Rolls to go hull down (2d6, up to tries times) after a move; it counts as having used ground movement. */
    private void goHullDown(ASUnit unit, int pos, int tries, List<String> report) {
        unit.mode = GROUND;
        int need = hullDownTarget(pos);
        for (int k = 0; k < tries; k++) {
            int roll = roll2d6();
            unit.hullDown = roll >= need;
            report.add(ASMessages.getString("ASEngine.report.hullDown", unit.name, need, roll,
                  ASMessages.getString(unit.hullDown ? "ASEngine.report.hullDownYes" : "ASEngine.report.hullDownNo")));
            if (unit.hullDown) {
                return;
            }
        }
    }

    /** +1 to hit a hull-down target, unless the attack comes from its rear arc (infantry: always +1) [p. 38]. */
    public int hullDownMod(ASUnit tgt, int tPos, int tFacing, int aPos) {
        if (!tgt.hullDown) {
            return 0;
        }
        return (!tgt.isInfantry() && board().inRearArc(tPos, tFacing, aPos)) ? 0 : 1;
    }

    private List<String> moveUnit(ASUnit unit, int dest, int mode, int facing, int air) {
        List<String> report = new ArrayList<>();
        ASBoard b = board();
        if (unit.aboard()) {                     // stays aboard, or gets off next to the transport [p. 38]
            if (dest != b.index(unit.position)) {
                ASUnit carrier = game.getUnit(unit.carrierId());
                unit.carrierRef = 0;
                unit.external = false;
                report.add(ASMessages.getString("ASEngine.report.dismounts", unit.name,
                      (carrier == null) ? "?" : carrier.name));
            }
            unit.position = b.coords(dest);
            unit.mode = mode;
            unit.moved = true;
            unit.facing = Math.floorMod(facing, 6);
            return report;
        }
        if (unit.hullDown && (mode != STAND) && (mode != IMMOBILE)) {
            unit.hullDown = false;               // it spent the hull down cost to get up first [p. 38]
            report.add(ASMessages.getString("ASEngine.report.getsUp", unit.name));
        }
        ASUnit ride = unit.isInfantry() ? rideAt(unit, dest) : null;
        if (ride != null) {                      // gets on a transport
            unit.external = carrierFit(ride, unit) == 2;
            unit.carrierRef = ride.getId() + 1;
            unit.position = b.coords(dest);
            unit.mode = mode;
            unit.moved = true;
            report.add(ASMessages.getString(unit.external ? "ASEngine.report.mountsOutside"
                  : "ASEngine.report.mounts", unit.name, ride.name));
            return report;
        }
        int a = (air < 0) ? aiAir(unit, dest, mode) : air;
        boolean wasUp = unit.airborne;
        unit.position = b.coords(dest);
        unit.mode = mode;
        unit.moved = true;
        if (mode != IMMOBILE) {
            unit.facing = Math.floorMod(facing, 6);
        }
        if ((unit.motive == MOT_VTOL) && (mode != STAND) && (mode != IMMOBILE)) {
            unit.airborne = a > 0;
            unit.alt = b.ground(dest) + a;
            unit.heightAbove = a;
            if (wasUp && !unit.airborne) {
                report.add(ASMessages.getString("ASEngine.report.lands", unit.name));
            } else if (!wasUp && unit.airborne) {
                report.add(ASMessages.getString("ASEngine.report.takesOff", unit.name));
            }
        } else if ((unit.motive == MOT_WIGE) && (mode != IMMOBILE)) {
            unit.airborne = a > 0;
            unit.alt = b.ground(dest) + (unit.airborne ? 1 : 0);
            unit.heightAbove = unit.airborne ? 1 : 0;
            if (wasUp && !unit.airborne) {
                if (b.canLandWige(dest)) {
                    report.add(ASMessages.getString("ASEngine.report.lands", unit.name));
                } else {
                    crash(unit, report);
                }
            } else if (!wasUp && unit.airborne) {
                report.add(ASMessages.getString("ASEngine.report.takesOff", unit.name));
            }
        } else if (unit.isQuadVee() && (mode != STAND) && (mode != IMMOBILE) && (unit.vehicleMode != (a == 1))) {
            unit.vehicleMode = a == 1;
            report.add(ASMessages.getString(unit.vehicleMode ? "ASEngine.report.qvVehicle" : "ASEngine.report.qvMek",
                  unit.name));
        }
        for (ASUnit p : passengers(unit)) {
            p.position = unit.position;          // the riders go along
        }
        if ((mode != STAND) && (mode != IMMOBILE) && !unit.isInfantry() && b.isBuilding(dest) && !unit.airborne) {
            enterBuilding(unit, dest, report);
        }
        return report;
    }

    // --- buildings [pp. 72-74] -------------------------------------------------------------------------

    /**
     * A unit other than infantry moved into a building hex: if it is heavier (Size) than the building can hold
     * (light 1, medium 2, heavy 3, hardened 4) the building collapses; otherwise moving through it does 1 damage
     * per inch (2 for the hex).
     */
    private void enterBuilding(ASUnit unit, int hex, List<String> report) {
        ASBoard b = board();
        if (unit.size > b.buildingType(hex)) {
            report.add(ASMessages.getString("ASEngine.report.tooHeavy", unit.name));
            collapse(hex, report);
        } else {
            damageBuilding(hex, 2, report);
        }
    }

    /** Damage to the building in a hex; at 0 CF it collapses [p. 74]. */
    public void damageBuilding(int hex, int amount, List<String> report) {
        ASBoard b = board();
        int cf = b.buildingCf(hex);
        if ((cf <= 0) || (amount <= 0)) {
            return;
        }
        int left = cf - amount;
        if (left <= 0) {
            report.add(ASMessages.getString("ASEngine.report.buildingDamage", b.coords(hex).getBoardNum(), amount, 0));
            collapse(hex, report);
            return;
        }
        Coords c = b.coords(hex);
        megamek.common.Hex h = game.getBoard().getHex(c);
        h.removeTerrain(Terrains.BLDG_CF);
        h.addTerrain(new Terrain(Terrains.BLDG_CF, left * 10));      // (stored on MegaMek's scale)
        game.getBoard().setHex(c, h);
        game.terrainChanged();
        report.add(ASMessages.getString("ASEngine.report.buildingDamage", c.getBoardNum(), amount, left));
    }

    /**
     * A building hex collapses [p. 74]: infantry inside are destroyed; other units inside take the collapse damage
     * (per 4" of height: light 0*, medium 1, heavy 2, hardened 3); the hex becomes rubble.
     */
    void collapse(int hex, List<String> report) {
        ASBoard b = board();
        int type = b.buildingType(hex);
        int fours = Math.max(1, (b.buildingHeight(hex) + 3) / 4);
        Coords c = b.coords(hex);
        report.add(ASMessages.getString("ASEngine.report.collapse", c.getBoardNum()));
        for (ASUnit u : game.getUnits()) {
            if (!u.alive() || u.aboard() || (u.position == null) || !u.position.equals(c) || u.doomed) {
                continue;
            }
            if (u.isInfantry()) {
                u.doomed = true;
                report.add(ASMessages.getString("ASEngine.report.buriedInfantry", u.name));
            } else {
                int dmg = (type <= 1) ? ((d6.getAsInt() >= 4) ? 1 : 0) : ((type - 1) * fours);
                damage(u, dmg, null, false, true, report);
            }
        }
        toRubble(c, type);
        game.terrainChanged();
    }

    /** Turns a collapsed building hex into rubble (also when the map has no building records, as in tests). */
    private void toRubble(Coords c, int type) {
        megamek.common.board.Board mm = game.getBoard();
        if (mm.getBuildingAt(c) != null) {
            mm.collapseBuilding(c);
        }
        megamek.common.Hex h = mm.getHex(c);
        for (int t : new int[] { Terrains.BUILDING, Terrains.BLDG_ELEV, Terrains.BLDG_CF, Terrains.BLDG_CLASS,
              Terrains.BLDG_ARMOR, Terrains.BLDG_BASEMENT_TYPE, Terrains.BLDG_BASE_COLLAPSED }) {
            h.removeTerrain(t);
        }
        if (!h.containsTerrain(Terrains.RUBBLE)) {
            h.addTerrain(new Terrain(Terrains.RUBBLE, Math.max(1, type)));
        }
        mm.setHex(c, h);
    }

    /** After a hit on a unit inside a building, the building takes what it absorbed [p. 73]. */
    private void buildingAbsorbs(ASUnit tgt, List<String> report) {
        if ((tgt.position == null) || tgt.aboard() || tgt.airborne) {
            return;
        }
        int hex = board().index(tgt.position);
        int absorbed = board().absorption(hex, tgt.isInfantry());
        if (absorbed > 0) {
            damageBuilding(hex, absorbed, report);
        }
    }

    /** A VTOL or WiGE crashes [pp. 36, 50]: 1 damage (critical hits as normal), immobilized for the rest of it. */
    void crash(ASUnit unit, List<String> report) {
        unit.airborne = false;
        unit.alt = board().ground(board().index(unit.position));
        unit.heightAbove = 0;
        unit.moveIn = 0;
        unit.motiveOut = true;
        report.add(ASMessages.getString("ASEngine.report.crash", unit.name));
        damage(unit, 1, null, false, true, report);
    }

    /** Ground movement (and jumping) with this movement type; every option gets this air choice. */
    private List<MoveOption> groundMoves(ASUnit unit, int motive, int jumpIn, int air) {
        ASBoard b = board();
        ASRules r = rules();
        int pos = b.index(unit.position);
        List<MoveOption> out = new ArrayList<>();
        if (!unit.alive() || unit.immobile()) {
            out.add(new MoveOption(pos, IMMOBILE, 0, air));
            return out;
        }
        out.add(new MoveOption(pos, STAND, 0, air));
        Map<Integer, ASUnit> occ = occupancy();
        // hull down: getting up costs 4" (2" infantry / quads) before it can move, and it can't jump [p. 38]
        int getUp = unit.hullDown ? 2 * unit.hullDownHexes() : 0;
        int groundIn = Math.max(0, unit.groundInches() - xmecLoad(unit) - getUp);
        if (unit.bogged) {
            groundIn = 0;                    // stuck [p. 60]: no ground move (one that landed with a jump may jump out)
            if (!unit.boggedJump) {
                jumpIn = 0;
            }
        }
        int mp = 0;
        Map<Integer, Integer> best = new LinkedHashMap<>();
        if (groundIn >= 1) {
            mp = r.toHexes(groundIn);
            int sprintMp = r.toHexes(Math.ceil(groundIn * r.sprintFactor));
            boolean[] enemyHex = new boolean[b.n];
            for (ASUnit e : enemies(unit)) {
                if (e.position != null) {
                    enemyHex[b.index(e.position)] = true;
                }
            }
            best.put(pos, 0);
            PriorityQueue<int[]> frontier = new PriorityQueue<>((x, y) -> (x[0] != y[0]) ? Integer.compare(x[0], y[0])
                  : Integer.compare(x[1], y[1]));
            frontier.add(new int[] { 0, pos });
            while (!frontier.isEmpty()) {
                int[] item = frontier.poll();
                int cost = item[0];
                int here = item[1];
                if (cost > best.getOrDefault(here, 1 << 30)) {
                    continue;
                }
                for (int dir = 0; dir < 6; dir++) {
                    int nxt = b.neighbor(here, dir);
                    if ((nxt < 0) || enemyHex[nxt]) {
                        continue;
                    }
                    Integer step = b.enterCost(here, nxt, r, motive, unit.kind);
                    if (step == null) {
                        continue;
                    }
                    int total = cost + step;
                    if ((total <= sprintMp) && (total < best.getOrDefault(nxt, 1 << 30))) {
                        best.put(nxt, total);
                        frontier.add(new int[] { total, nxt });
                    }
                }
            }
            for (Map.Entry<Integer, Integer> e : best.entrySet()) {
                int dest = e.getKey();
                if ((dest != pos) && !occupied(dest, occ)) {
                    out.add(new MoveOption(dest, (e.getValue() <= mp) ? GROUND : SPRINT, e.getValue(), air));
                }
            }
            // Minimum movement: a mobile unit can always move 2" (1 hex) [p. 32]
            for (int dir = 0; dir < 6; dir++) {
                int nxt = b.neighbor(pos, dir);
                if ((nxt < 0) || occupied(nxt, occ)) {
                    continue;
                }
                boolean isGround = best.containsKey(nxt) && (best.get(nxt) <= mp);
                if (!isGround && (b.enterCost(pos, nxt, r, motive, unit.kind) != null)) {
                    out.add(new MoveOption(nxt, MINIMUM, 1, air));
                }
            }
        }
        int jump = unit.hullDown ? 0 : r.toHexes(jumpIn);
        if ((jump > 0) && (b.waterDepth(pos) == 0)) {          // can't jump out of water [p. 38]
            int ceiling = b.floor(pos) + Math.floorDiv(jumpIn, 2);
            for (int dest : b.within(pos, jump)) {
                boolean land = b.canStand(dest, motive, unit.kind);   // (also a building, with the option)
                if ((dest == pos) || occupied(dest, occ) || !land) {
                    continue;
                }
                int[] line = b.firstLine(pos, dest);
                boolean clear = true;
                for (int k = 1; k < line.length - 1; k++) {
                    if ((line[k] >= 0) && (b.terrainTop(line[k]) > ceiling)) {
                        clear = false;
                        break;
                    }
                }
                if (clear) {
                    out.add(new MoveOption(dest, JUMP, b.distance(pos, dest), air));
                }
            }
        }
        // getting on a transport: reach a hex next to it (base-to-base), then 2" (1 hex) more [p. 38]
        if ((mp > 0) && unit.isInfantry()) {
            for (ASUnit t : game.getUnits()) {
                if ((t.position == null) || (carrierFit(t, unit) == 0)) {
                    continue;
                }
                int tp = b.index(t.position);
                int cheapest = Integer.MAX_VALUE;
                for (int dir = 0; dir < 6; dir++) {
                    int n = b.neighbor(tp, dir);
                    if ((n < 0) || !best.containsKey(n) || ((n != pos) && occupied(n, occ))
                          || (Math.abs(b.base(n, unit.stand()) - b.base(tp, t.stand())) > 1)) {
                        continue;
                    }
                    cheapest = Math.min(cheapest, best.get(n) + 1);
                }
                if (cheapest <= mp) {
                    out.add(new MoveOption(tp, GROUND, cheapest, air));
                }
            }
        }
        return out;
    }

    // --- attacks [pp. 42-48] ----------------------------------------------------------------------

    /** Can att standing at aPos attack tgt at tPos? Returns the to-hit number and damage, or null. */
    public AttackInfo checkAttack(ASUnit att, int aPos, int aMode, int aFacing, ASUnit tgt, int tPos, int tMode,
          int tFacing, boolean physical) {
        return attackCore(att, aPos, aMode, aFacing, tgt, tPos, tMode, tFacing, physical, false);
    }

    // --- artillery [p. 47] ---------------------------------------------------------------------------

    /**
     * Can att (at aPos, after moving in aMode, facing aFacing) make an attack with artillery of this type (1-13) at
     * this target key (a unit's id or ART_HEX + hex)? A unit needs a line of sight; a hex without one can be hit
     * indirectly through a spotter (TAG / LTAG spotters within 24" / 6": -1). To hit: skill, the attacker's
     * movement, heat and fire control, +4 (artillery cannons: the range modifier; beyond 42": +6), +1 area of
     * effect; at a unit also its movement, woods / partial cover and the battle armor / ProtoMech / Large
     * modifiers; fired indirectly +1, +1 more if the spotter attacked.
     *
     * @return the attack, or null if it can't be made
     */
    public ArtInfo checkArtillery(ASUnit att, int aPos, int aMode, int aFacing, int type, int key) {
        if ((type < 1) || (type >= ART_TABLE.length) || att.shutdown || (att.stunned > 0) || (aMode == SPRINT)
              || att.aboard() || (key < 0) || (att.hullDown && att.isVehicle())) {
            return null;                            // (a hull-down vehicle only fires its turret [p. 38])
        }
        ASBoard b = board();
        ASRules r = rules();
        ASUnit tgt = null;
        int tHex;
        if (key < ART_HEX) {
            tgt = game.getUnit(key);
            if ((tgt == null) || !tgt.alive() || tgt.doomed || tgt.aboard() || tgt.airborne || (tgt.position == null)
                  || (game.sideOf(tgt) == game.sideOf(att))) {
                return null;
            }
            tHex = b.index(tgt.position);
        } else {
            tHex = key - ART_HEX;
            if (tHex >= b.n) {
                return null;
            }
        }
        if (tHex == aPos) {
            return null;
        }
        int dist = b.distance(aPos, tHex);
        int maxBand = ART_TABLE[type][3];
        int band = r.rangeBand(dist);
        if ((maxBand >= 0) && ((band < 0) || (band > maxBand))) {
            return null;
        }
        if (!att.isInfantry() && (ASBoard.angleOff(aFacing, b.bearing(aPos, tHex)) > 90.01)) {
            return null;
        }
        int st = (tgt != null) ? tgt.stand() : ASBoard.STAND_VEHICLE;
        ASBoard.LOS los = b.los(aPos, tHex, att.stand(), st);
        boolean seen = !los.blocked() && !largeBlocks(aPos, tHex, att.stand(), st);
        ASUnit spotter = null;
        int tn = att.skill;
        if (!seen) {
            if (tgt != null) {
                return null;                        // fired indirectly, artillery only hits a point [p. 47]
            }
            spotter = artSpotter(att, tHex, key);
            if (spotter == null) {
                return null;
            }
            tn += 1 + artSpotterMods(spotter, tHex);
        }
        if (!att.isInfantry() && (aMode == JUMP)) {
            tn += r.attackerJumped;
        } else if (!att.isInfantry() && ((aMode == STAND) || (aMode == IMMOBILE))) {
            tn += r.attackerStoodStill;
        }
        tn += att.heat + (r.fireControlMod * att.fcHits) + (att.spotting() ? 1 : 0) + 1;
        tn += (maxBand >= 0) ? r.rangeMods[band] : ((dist > r.rangeBands[2]) ? 6 : 4);
        tn += ((att.kind & K_FC2) != 0) ? 2 : (((att.kind & K_FC1) != 0) ? 1 : 0);
        tn += att.has(F_SHLD) ? 1 : 0;
        tn += att.empMod();
        if (tgt != null) {
            tn += tgt.tmmNow(tgt.mode, r) + (los.woods() ? r.woodsMod : 0) + (los.partial() ? r.partialCoverMod : 0);
            tn += ((tgt.kind & (K_BA | K_PROTO)) != 0) ? 1 : 0;
            tn -= ((tgt.kind & K_LG) != 0) ? 1 : 0;
            tn += hullDownMod(tgt, tHex, tgt.facing, aPos);
        }
        return (tn > 12) ? null : new ArtInfo(tn, tHex, spotter != null, spotter);
    }

    /** What a spotter adds to an indirect artillery attack: +1 if it attacked, -1 with TAG / LTAG in range. */
    private int artSpotterMods(ASUnit s, int tHex) {
        int d = board().distance(board().index(s.position), tHex);
        boolean tag = (s.has(F_TAG) && (d <= 12)) || (s.has(F_LTAG) && (d <= 3));
        return (s.acted ? 1 : 0) - (tag ? 1 : 0);
    }

    /**
     * The best spotter for indirect artillery at a hex [pp. 41, 47]: a friendly unit (not aboard or shut down) that
     * sees the hex within 42" and isn't spotting another target; the lowest modifiers win, the first unit on a tie.
     */
    private ASUnit artSpotter(ASUnit att, int tHex, int key) {
        ASBoard b = board();
        ASUnit best = null;
        int bestMods = Integer.MAX_VALUE;
        for (ASUnit s : game.getUnits()) {
            if ((s == att) || !s.alive() || s.aboard() || s.shutdown || (s.position == null) || (s.haywireTurns > 0)
                  || (game.sideOf(s) != game.sideOf(att)) || (s.spotting() && (s.spotTargetId() != key))) {
                continue;
            }
            int sPos = b.index(s.position);
            if ((sPos == tHex) || (b.distance(sPos, tHex) > rules().rangeBands[2])) {
                continue;
            }
            if (b.los(sPos, tHex, s.stand(), ASBoard.STAND_VEHICLE).blocked()
                  || largeBlocks(sPos, tHex, s.stand(), ASBoard.STAND_VEHICLE)) {
                continue;
            }
            int mods = artSpotterMods(s, tHex);
            if (mods < bestMods) {
                bestMods = mods;
                best = s;
            }
        }
        return best;
    }

    /**
     * The artillery target a bot picks [p. 47]: an enemy unit, or the hex it stands in, whichever expects the most
     * damage on enemies less 1.5x the damage on friendly units in the area (ways to hit x damage, in whole
     * numbers so every program picks the same). -1 = none worth it.
     */
    public int pickArtillery(ASUnit unit) {
        int[] types = unit.artTypes();
        if ((types.length == 0) || (unit.position == null)) {
            return ART_NONE;
        }
        ASBoard b = board();
        int pos = b.index(unit.position);
        int best = ART_NONE;
        long bestScore = 0;
        for (ASUnit e : enemies(unit)) {
            if (e.doomed || e.aboard() || e.airborne || (e.position == null)) {
                continue;
            }
            for (int key : new int[] { e.getId(), ART_HEX + b.index(e.position) }) {
                ArtInfo info = checkArtillery(unit, pos, unit.mode, unit.facing, types[0], key);
                if (info == null) {
                    continue;
                }
                long value = 0;
                for (ASUnit u : game.getUnits()) {
                    int dmg2 = artDamage2(types[0], info.hex(), u);
                    if (dmg2 > 0) {
                        value += (game.sideOf(u) == game.sideOf(unit)) ? -3L * dmg2 : 2L * dmg2;
                    }
                }
                long score = ways(info.tn()) * value;
                if (score > bestScore) {
                    bestScore = score;
                    best = key;
                }
            }
        }
        return best;
    }

    /** Damage x2 artillery of this type does to unit u if it lands on hex poi (0 = none: out of the area). */
    private int artDamage2(int type, int poi, ASUnit u) {
        if (!u.alive() || u.doomed || u.aboard() || u.airborne || (u.position == null)) {
            return 0;
        }
        int d = board().distance(poi, board().index(u.position));
        int ammo = ASAmmo.artCanFire(type, artAmmo) ? artAmmo : 0;
        if (ammo == ASAmmo.CLUSTER) {
            // cluster [p. 145]: the area grows to 6" (or 2" more); the old area takes the damage -1, the new ring
            // half the damage (rounded down); damage cut to 0 this way is 0*
            int radius = ART_TABLE[type][2];
            int full = ART_TABLE[type][0] / 2;
            if (d <= radius) {
                return (full - 1 > 0) ? 2 * (full - 1) : 1;
            }
            return (d <= radius + 1) ? (((full / 2) > 0) ? 2 * (full / 2) : 1) : 0;
        }
        int dmg2 = (d <= 1) ? ART_TABLE[type][0] : ((d <= ART_TABLE[type][2]) ? ART_TABLE[type][1] : 0);
        if (ammo == ASAmmo.ART_FLECHETTE) {
            return u.isConventionalInfantry() ? 2 * dmg2 : 0;     // flechette: double vs infantry, else none
        }
        return dmg2;
    }

    /**
     * Makes a unit's artillery attacks at this target key [p. 47]: each piece of each type separately. A miss
     * scatters (1d6 direction, 1d6 x2" - artillery cannons 1d6") and every unit in the area at the final point of
     * impact is damaged, friend or foe.
     */
    private void applyArtillery(ASUnit unit, int key, List<String> report) {
        int[] types = unit.artTypes();
        ASBoard b = board();
        for (int k = 0; k < types.length; k++) {
            int type = types[k];
            String name = ASMessages.getString("ASEngine.art." + type);
            if (ASAmmo.artCanFire(type, artAmmo)) {
                name = name + " (" + ASAmmo.typeName(ASAmmo.ART, artAmmo) + ")";
            }
            for (int n = 0; n < unit.artCount(k); n++) {
                if (unit.position == null) {
                    return;
                }
                ArtInfo info = checkArtillery(unit, b.index(unit.position), unit.mode, unit.facing, type, key);
                if (info == null) {
                    report.add(ASMessages.getString("ASEngine.report.noArtillery", unit.name, name));
                    continue;
                }
                if (ASAmmo.isHoming(artAmmo) && ASAmmo.artCanFire(type, artAmmo)) {
                    if (unit.homingShots == null) {
                        unit.homingShots = new ArrayList<>();
                    }
                    unit.homingShots.add(new int[] { type, artAmmo, key, info.hex() });
                    report.add(ASMessages.getString("ASEngine.report.homingFired", unit.name, name,
                          b.coords(info.hex()).getBoardNum()));
                    continue;
                }
                if (info.indirect()) {
                    info.spotter().spotRef = key + 1;
                }
                int roll = roll2d6();
                boolean hit = roll >= info.tn();
                int poi = info.hex();
                String where = b.coords(poi).getBoardNum();
                report.add(ASMessages.getString("ASEngine.report.artillery", unit.name, name, where, info.tn(),
                      info.indirect() ? ASMessages.getString("ASEngine.report.artSpotted", info.spotter().name) : "",
                      roll, ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss")));
                if (!hit) {
                    int dir = d6.getAsInt() - 1;
                    int dist = d6.getAsInt();
                    int hexes = (ART_TABLE[type][3] >= 0) ? ((dist + 1) / 2) : dist;
                    for (int s = 0; (s < hexes) && (poi >= 0); s++) {
                        poi = b.neighbor(poi, dir);
                    }
                    if (poi < 0) {
                        report.add(ASMessages.getString("ASEngine.report.artOffMap"));
                        continue;
                    }
                    report.add(ASMessages.getString("ASEngine.report.artScatter", b.coords(poi).getBoardNum()));
                }
                for (ASUnit u : game.getUnits()) {
                    int dmg2 = artDamage2(type, poi, u);
                    if (dmg2 <= 0) {
                        continue;
                    }
                    int dmg = (dmg2 == 1) ? ((d6.getAsInt() >= 4) ? 1 : 0) : (dmg2 / 2);
                    if (dmg <= 0) {
                        continue;
                    }
                    int uPos = b.index(u.position);
                    double left = sheltered(u, uPos) ? shelteredDamage(dmg, b.infantryAbsorption(uPos))
                          : shelteredDamage(dmg, b.absorption(uPos, false), u);
                    hit(u, armorDamage(unit, u, (int) left, ARM_AREA, null, report), unit, false, report);
                    buildingAbsorbs(u, report);
                }
                if (fire().on()) {                       // the area: fires put out (4+) or started [pp. 166-167]
                    fire().areaEffect(b.within(poi, Math.max(1, ART_TABLE[type][2])), ART_TABLE[type][0] / 2,
                          report);
                }
            }
        }
    }

    /** True if att has no line of sight to tgt (blocked terrain, or a Large unit in the way). */
    private boolean noLos(ASUnit att, int aPos, ASUnit tgt, int tPos) {
        ASBoard b = board();
        return b.los(aPos, tPos, att.stand(), tgt.stand()).blocked()
              || largeBlocks(aPos, tPos, att.stand(), tgt.stand());
    }

    /**
     * A friendly unit spotting tgt for an indirect attack by att [p. 41], and what it adds to the roll: woods and
     * partial cover on its own line of sight, +1 if it has made an attack this turn.
     */
    public record Spot(ASUnit unit, int mods, boolean woods, boolean partial) {}

    /**
     * The best spotter for an indirect attack on tgt [p. 41]: a friendly unit on the map (not aboard, not shut down)
     * with a line of sight to the target within Long range (42"), that isn't spotting another target this turn.
     * The lowest modifiers win; on a tie, the first unit in the list.
     *
     * @return the spotter, or null if there is none
     */
    public Spot bestSpotter(ASUnit att, ASUnit tgt, int tPos) {
        ASBoard b = board();
        ASRules r = rules();
        Spot best = null;
        for (ASUnit s : game.getUnits()) {
            if ((s == att) || !s.alive() || s.aboard() || s.shutdown || (s.position == null) || (s.haywireTurns > 0)
                  || (game.sideOf(s) != game.sideOf(att)) || (s.spotting() && (s.spotTargetId() != tgt.getId()))) {
                continue;
            }
            int sPos = b.index(s.position);
            if ((sPos == tPos) || (b.distance(sPos, tPos) > r.rangeBands[2])) {
                continue;
            }
            ASBoard.LOS los = b.los(sPos, tPos, s.stand(), tgt.stand());
            if (los.blocked() || largeBlocks(sPos, tPos, s.stand(), tgt.stand())) {
                continue;
            }
            int mods = (los.woods() ? r.woodsMod : 0) + (los.partial() ? r.partialCoverMod : 0) + (s.acted ? 1 : 0);
            if ((best == null) || (mods < best.mods())) {
                best = new Spot(s, mods, los.woods(), los.partial());
            }
        }
        return best;
    }

    /**
     * An indirect fire attack [pp. 41, 78]: IF# damage instead of the normal attack, on a target in range and in
     * the front arc that the attacker can't see. The attacker's movement and range modifiers, the target's
     * movement, the spotter's terrain modifiers, +1 for indirect fire, +1 more if the spotter has attacked.
     */
    private AttackInfo indirect(ASUnit att, int aPos, int aMode, ASUnit tgt, int tPos, int tMode, int tFacing,
          int band, boolean sheltered) {
        ASBoard b = board();
        ASRules r = rules();
        double damage = att.hullDownDamage(att.indirectDamage());
        damage = sheltered ? shelteredDamage(damage, b.infantryAbsorption(tPos))
              : shelteredDamage(damage, b.absorption(tPos, false), tgt);
        if (damage <= 0) {
            return null;
        }
        Spot spot = bestSpotter(att, tgt, tPos);
        if (spot == null) {
            return null;
        }
        boolean infantry = att.isInfantry();
        int tn = att.skill;
        if (!infantry && (aMode == JUMP)) {
            tn += r.attackerJumped;
        } else if (!infantry && ((aMode == STAND) || (aMode == IMMOBILE))) {
            tn += r.attackerStoodStill;
        }
        tn += sheltered ? r.targetImmobile : tgt.tmmNow(tMode, r);
        tn += spot.mods() + 1;
        tn += r.fireControlMod * att.fcHits;
        tn += att.heat;
        tn += r.rangeMods[band];
        tn += att.spotting() ? 1 : 0;
        tn += specialMods(att, tgt, tMode, false, band, sheltered, null);
        tn += unitTypeMods(att, tgt, false, sheltered, null);
        tn += sheltered ? 0 : hullDownMod(tgt, tPos, tFacing, aPos);
        tn += att.empMod();
        if (tn > 12) {
            return null;
        }
        return new AttackInfo(tgt.getId(), false, tn, band, damage, 0, false, spot.woods(), spot.partial(),
              ARC_INDIRECT);
    }

    /**
     * A REAR-weapons attack [p. 79]: only on a target outside the front arc, REAR damage, +1 to hit, no overheat.
     * It can go with a normal attack in the same turn, but the normal attack loses that much damage.
     */
    public AttackInfo checkRearAttack(ASUnit att, int aPos, int aMode, int aFacing, ASUnit tgt, int tPos, int tMode,
          int tFacing) {
        if (!att.has(F_REAR)) {
            return null;
        }
        return attackCore(att, aPos, aMode, aFacing, tgt, tPos, tMode, tFacing, false, true);
    }

    /**
     * The environment's to-hit modifier [pp. 58, 62]: weather, wind, earthquake and EMI, and darkness - unless the
     * attacker is a BattleMech or carries a searchlight, or the target is lit up by a searchlight.
     */
    public int environmentMod(ASUnit att, ASUnit tgt, int tPos, boolean physical) {
        ASEnvironment env = rules().env;
        if ((env == null) || ((env.light == 0) && env.isStandard() && (env.quake == 0))) {
            return 0;
        }
        boolean noDark = (env.light == 0) || att.getElement().isBattleMek() || att.searchlight || lit(tPos);
        return env.attackMod(noDark, !physical, att.isConventionalInfantry());
    }

    /**
     * Smoke and planted fields on the line of fire [pp. 60, 167]: the thickest smoke in the target's hex or between
     * (light +1, heavy +2); planted fields +1 for every 4" (2 hexes) between, 12" (6 hexes) block, +1 more against
     * infantry standing in them. Returns -1 if blocked.
     *
     * @param mods adds the parts for the to-hit breakdown (or null)
     */
    int lineMods(int aPos, int tPos, ASUnit tgt, List<String> mods) {
        ASBoard b = board();
        if (aPos == tPos) {
            return 0;
        }
        int[] line = b.firstLine(aPos, tPos);
        int smoke = b.smoke(tPos);
        int fieldHexes = 0;
        for (int h : line) {
            if ((h < 0) || (h == aPos) || (h == tPos)) {
                continue;
            }
            smoke = Math.max(smoke, b.smoke(h));
            fieldHexes += b.fields(h) ? 1 : 0;
        }
        if (fieldHexes >= 6) {
            return -1;
        }
        int mod = 0;
        if (smoke > 0) {
            mod += smoke;
            if (mods != null) {
                mods.add(ASMessages.getString("ASEngine.mod.smoke", signed(smoke)));
            }
        }
        int fields = fieldHexes / 2 + ((b.fields(tPos) && tgt.isInfantry()) ? 1 : 0);
        if (fields > 0) {
            mod += fields;
            if (mods != null) {
                mods.add(ASMessages.getString("ASEngine.mod.fields", signed(fields)));
            }
        }
        return mod;
    }

    /** True if a hex is lit by a searchlight in darkness: within 2" (1 hex) of a unit with SRCH [p. 62]. */
    public boolean lit(int pos) {
        ASBoard b = board();
        for (ASUnit u : game.getUnits()) {
            if (u.searchlight && u.lightsOn && u.alive() && !u.aboard() && (u.position != null)
                  && (b.distance(b.index(u.position), pos) <= 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The environment at the start of a turn [pp. 62-63]: an earthquake rolled last End Phase starts (damage to every
     * ground unit on 8+, fissures on 12), and the wind's Move loss for infantry.
     *
     * @param report the battle log lines
     */
    public void environmentTurn(List<String> report) {
        terrainTurn(report);
        ASEnvironment env = rules().env;
        if (env == null) {
            return;
        }
        if ((env.quakeRound > 0) && (env.quakeRound == game.getCurrentRound()) && (env.quake == 0)
              && (env.quakeNext == 0)) {
            env.quakeNext = roll2d6();                    // the earthquake set in AS Settings for this round [p. 62]
        }
        if (env.quakeNext > 0) {
            env.quake = env.quakeNext;
            env.quakeNext = 0;
            report.add(ASMessages.getString("ASEngine.report.quake", env.quake, env.quake / 2));
            if (env.quake >= 8) {
                for (ASUnit u : new ArrayList<>(game.getUnits())) {
                    if (u.alive() && !u.doomed && (u.position != null) && !u.airborne && !u.aboard()) {
                        damage(u, 1, null, false, true, report);
                    }
                }
            }
            if (env.quake >= 12) {
                for (ASUnit u : new ArrayList<>(game.getUnits())) {
                    if (u.alive() && !u.doomed && (u.position != null) && !u.airborne && !u.aboard()) {
                        int roll = roll2d6();
                        if (roll == 2) {
                            report.add(ASMessages.getString("ASEngine.report.fissure", u.name));
                            damage(u, 1, null, false, true, report);
                        }
                    }
                }
            }
            for (ASUnit u : game.getUnits()) {         // (before the Movement Phase: crits and wrecks now)
                if (u.alive()) {
                    applyCrits(u, report);
                    if (u.doomed) {
                        u.destroyed = true;
                        report.add(ASMessages.getString("ASEngine.report.removed", u.name));
                    }
                }
            }
        }
        for (ASUnit u : game.getUnits()) {
            u.windLoss = u.alive() ? env.windMoveLoss(u) : 0;
            u.windPinned = (u.windLoss > 0) && ((u.moveIn - u.windLoss) <= 0);
        }
    }

    /**
     * The environment in the End Phase [pp. 62-63]: storm winds hurt conventional infantry outside buildings, extreme
     * cold or heat hurts them every 5th turn, an earthquake ends, a new one may start (2d6 = 12), variable winds.
     */
    private void environmentEnd(List<String> report) {
        ASEnvironment env = rules().env;
        if (env == null) {
            return;
        }
        int round = game.getCurrentRound();
        for (ASUnit u : new ArrayList<>(game.getUnits())) {
            if (!u.alive() || u.doomed || (u.position == null) || u.aboard() || !u.isConventionalInfantry()) {
                continue;
            }
            int pos = board().index(u.position);
            if (env.windHurts(u) && !sheltered(u, pos)) {
                report.add(ASMessages.getString("ASEngine.report.stormHurts", u.name));
                damage(u, 1, null, false, true, report);
            }
            if ((env.temperature != 0) && (round > 0) && ((round % 5) == 0) && !u.doomed) {
                report.add(ASMessages.getString(env.temperature < 0 ? "ASEngine.report.coldHurts"
                      : "ASEngine.report.heatHurts", u.name));
                damage(u, 1, null, false, true, report);
            }
        }
        if (env.quake > 0) {
            env.quake = 0;
            report.add(ASMessages.getString("ASEngine.report.quakeEnds"));
        }
        if (env.earthquakes && (env.quakeNext == 0)) {
            int roll = roll2d6();
            if (roll == 12) {
                env.quakeNext = roll2d6();
                report.add(ASMessages.getString("ASEngine.report.quakeComing", env.quakeNext));
            }
        }
        if (env.variableWind) {
            int was = env.wind;
            int die = d6.getAsInt();
            env.wind = env.rollWind(die);
            report.add(ASMessages.getString("ASEngine.report.wind", die, env.wind, was));
        }
    }

    // --- special terrain [pp. 56-60] ------------------------------------------------------------

    /** The hexes a ground move goes through (start left out, dest last): the cheapest route; a jump: just dest. */
    public List<Integer> route(ASUnit unit, int start, int dest, int mode) {
        List<Integer> path = new ArrayList<>();
        if ((mode == STAND) || (mode == IMMOBILE) || (start == dest)) {
            return path;
        }
        ASBoard b = board();
        if ((mode == JUMP) || (b.distance(start, dest) == 1)) {
            path.add(dest);
            return path;
        }
        int motive = unit.motiveNow();
        boolean[] enemyHex = new boolean[b.n];
        for (ASUnit e : enemies(unit)) {
            if (e.position != null) {
                enemyHex[b.index(e.position)] = true;
            }
        }
        int[] best = new int[b.n];
        int[] from = new int[b.n];
        java.util.Arrays.fill(best, Integer.MAX_VALUE);
        best[start] = 0;
        PriorityQueue<int[]> frontier = new PriorityQueue<>((x, y) -> (x[0] != y[0]) ? Integer.compare(x[0], y[0])
              : Integer.compare(x[1], y[1]));
        frontier.add(new int[] { 0, start });
        while (!frontier.isEmpty()) {
            int[] item = frontier.poll();
            if (item[0] > best[item[1]]) {
                continue;
            }
            if (item[1] == dest) {
                break;
            }
            for (int dir = 0; dir < 6; dir++) {
                int nxt = b.neighbor(item[1], dir);
                if ((nxt < 0) || enemyHex[nxt]) {
                    continue;
                }
                Integer step = b.enterCost(item[1], nxt, rules(), motive, unit.kind);
                if ((step != null) && (item[0] + step < best[nxt])) {
                    best[nxt] = item[0] + step;
                    from[nxt] = item[1];
                    frontier.add(new int[] { best[nxt], nxt });
                }
            }
        }
        if (best[dest] == Integer.MAX_VALUE) {
            path.add(dest);
            return path;
        }
        for (int h = dest; h != start; h = from[h]) {
            path.add(0, h);
        }
        return path;
    }

    /** Ice and magma crust break under 'Mechs, ProtoMechs and tracked / wheeled vehicles [p. 59]. */
    private static boolean breaksThrough(ASUnit u) {
        int m = u.motiveNow();
        return (m == MOT_LEGS && !u.isInfantry()) || (m == MOT_TRACKED) || (m == MOT_WHEELED);
    }

    /** Bog down roll [p. 60]: 2d6 >= Skill (+1 tundra, magma crust, deep snow, mud; -1 quad 'Mech); true = stuck. */
    private boolean bogRoll(ASUnit u, int hex, List<String> report) {
        int need = u.skill + board().bogMod(hex) - (u.hasKind(K_QUAD) ? 1 : 0);
        int roll = roll2d6();
        boolean stuck = roll < need;
        report.add(ASMessages.getString(stuck ? "ASEngine.report.bogged" : "ASEngine.report.notBogged", u.name, need,
              roll, board().coords(hex).getBoardNum()));
        return stuck;
    }

    /** Changes a terrain on the map (ice breaking, crust melting, quicksand); everyone gets the new map. */
    void setTerrain(int hex, int type, int level) {
        Coords c = board().coords(hex);
        megamek.common.Hex h = game.getBoard().getHex(c);
        h.removeTerrain(type);
        if (level > 0) {
            h.addTerrain(new Terrain(type, level));
        }
        game.getBoard().setHex(c, h);
        game.terrainChanged();
    }

    /**
     * Special terrain along a move [pp. 59-60]: rolls to get stuck (Bogging Down: when it starts moving in such
     * terrain, enters it, and for every hex it goes on through it), quicksand, ice and magma crust breaking under it,
     * hazardous liquid and liquid magma. Returns the hex where the move really ends (it stops where it got stuck or
     * fell through).
     */
    int terrainMove(ASUnit unit, int start, int dest, int mode, List<String> report) {
        ASBoard b = board();
        if ((unit.position == null) || unit.airborne || unit.isFlyer()) {
            return dest;
        }
        int motive = unit.motiveNow();
        boolean escaped = unit.escapedBog;
        unit.escapedBog = false;
        if (mode == JUMP) {
            unit.bogged = false;
            unit.boggedJump = false;
        }
        List<Integer> path = route(unit, start, dest, mode);
        if ((mode != STAND) && (mode != IMMOBILE) && (mode != JUMP) && !escaped
              && b.canBogDown(start, motive, unit.kind) && !b.hasSpecial(start, ASBoard.S_QUICKSAND)) {
            if (bogRoll(unit, start, report)) {      // it starts its move in terrain it can get stuck in
                unit.bogged = true;
                return start;
            }
        }
        if ((mode == STAND) || (mode == IMMOBILE)) {
            path = new ArrayList<>(List.of(start));  // standing a whole turn on ice / crust: a roll too [p. 59]
            if (!b.hasSpecial(start, ASBoard.S_ICE | ASBoard.S_CRUST)) {
                return dest;
            }
        }
        int hazard = 0;
        int magma = 0;
        for (int k = 0; k < path.size(); k++) {
            int h = path.get(k);
            boolean last = k == path.size() - 1;
            if ((mode != STAND) && (mode != IMMOBILE)) {
                fire().entersFire(unit, h, report);       // through a burning hex [p. 167]
            }
            if (b.hasSpecial(h, ASBoard.S_HAZARD)) {
                hazard++;
            }
            if (b.hasSpecial(h, ASBoard.S_MAGMA)) {
                magma++;
            }
            // ice over water / magma crust: 1d6 6+ breaks (jumping: only where it lands; crust +2) [p. 59]
            boolean onlyLanding = (mode == JUMP) || (mode == STAND) || (mode == IMMOBILE);
            if (breaksThrough(unit) && (!onlyLanding || last)) {
                if ((b.iceDepth(h) > 0) && b.hasSpecial(h, ASBoard.S_ICE)) {
                    int die = d6.getAsInt();
                    if (die >= 6) {
                        report.add(ASMessages.getString("ASEngine.report.iceBreaks", unit.name, die,
                              b.coords(h).getBoardNum()));
                        setTerrain(h, Terrains.ICE, 0);
                        setTerrain(h, Terrains.BLACK_ICE, 0);
                        fallThroughIce(unit, h, report);
                        return h;
                    }
                }
                if (b.hasSpecial(h, ASBoard.S_CRUST)) {
                    int die = d6.getAsInt() + ((mode == JUMP) ? 2 : 0);
                    if (die >= 6) {
                        report.add(ASMessages.getString("ASEngine.report.crustBreaks", unit.name, die,
                              b.coords(h).getBoardNum()));
                        setTerrain(h, Terrains.MAGMA, 2);
                        intoMagma(unit, report);
                        unit.bogged = !unit.doomed && bogRoll(unit, h, report);
                        return h;
                    }
                }
            }
            if (b.hasSpecial(h, ASBoard.S_QUICKSAND) && b.canBogDown(h, motive, unit.kind)) {
                report.add(ASMessages.getString("ASEngine.report.quicksand", unit.name, b.coords(h).getBoardNum()));
                unit.bogged = true;
                unit.boggedJump = mode == JUMP;
                return h;
            }
            if (b.canBogDown(h, motive, unit.kind) && (mode != STAND) && (mode != IMMOBILE)
                  && bogRoll(unit, h, report)) {
                unit.bogged = true;
                unit.boggedJump = mode == JUMP;
                if (b.hasSpecial(h, ASBoard.S_SWAMP)) {
                    int roll = roll2d6();                // stuck in swamp: 12 = it turns into quicksand [p. 60]
                    if (roll == 12) {
                        report.add(ASMessages.getString("ASEngine.report.becomesQuicksand",
                              b.coords(h).getBoardNum()));
                        setTerrain(h, Terrains.SWAMP, 3);
                    }
                }
                applyLiquids(unit, hazard, magma, report);
                return h;
            }
        }
        applyLiquids(unit, hazard, magma, report);
        return dest;
    }

    /** Hazardous liquid and liquid magma along the move [pp. 58-59]. */
    private void applyLiquids(ASUnit unit, int hazardHexes, int magmaHexes, List<String> report) {
        if (hazardHexes > 0) {
            hazardDamage(unit, hazardHexes, report);
        }
        if ((magmaHexes > 0) && !unit.doomed) {
            magmaDamage(unit, magmaHexes, report);
        }
    }

    /**
     * Hazardous liquid [p. 58]: 1 damage for touching it, +1 for each full 2" moved through it (here: each hex
     * entered after the first); doubled for units that aren't BattleMechs and have no SEAL.
     */
    private void hazardDamage(ASUnit unit, int hexes, List<String> report) {
        int dmg = Math.max(1, hexes);
        if (!unit.getElement().isBattleMek() && !unit.getElement().hasSUA(
              megamek.common.alphaStrike.BattleForceSUA.SEAL)) {
            dmg *= 2;
        }
        report.add(ASMessages.getString("ASEngine.report.hazard", unit.name));
        damage(unit, dmg, null, false, true, report);
    }

    /**
     * Liquid magma [p. 59]: only 'Mechs can go in (others are destroyed; an IndustrialMech needs SEAL); a 'Mech with
     * no armor left takes 1 damage +1 for each further hex (an IndustrialMech without armor is destroyed).
     */
    private void magmaDamage(ASUnit unit, int hexes, List<String> report) {
        var e = unit.getElement();
        boolean battleMek = e.isBattleMek();
        boolean sealed = e.hasSUA(megamek.common.alphaStrike.BattleForceSUA.SEAL);
        if (!unit.isMek() || (!battleMek && !sealed) || (!battleMek && (unit.armor <= 0))) {
            if (!unit.doomed) {
                unit.doomed = true;
                report.add(ASMessages.getString("ASEngine.report.magmaDestroys", unit.name));
            }
            return;
        }
        if (unit.armor <= 0) {
            damage(unit, hexes, null, false, true, report);
        }
    }

    /** A unit falls into liquid magma (broken crust). */
    private void intoMagma(ASUnit unit, List<String> report) {
        magmaDamage(unit, 1, report);
    }

    /**
     * A unit falls through breaking ice to the bottom of the water [p. 59]: 1 damage (a hull breach check in a
     * vacuum, as for any damage); vehicles and infantry can't go under water: destroyed.
     */
    private void fallThroughIce(ASUnit unit, int hex, List<String> report) {
        if (!unit.isMek() && !unit.isProtoMek()) {
            unit.doomed = true;
            report.add(ASMessages.getString("ASEngine.report.sinks", unit.name));
            return;
        }
        damage(unit, 1, null, false, true, report);
    }

    /**
     * Special terrain at the start of a turn [pp. 58-60]: stuck units try to get out (2d6 >= Skill), units in
     * hazardous liquid take its damage, 'Mechs in liquid magma without armor take 1.
     */
    private void terrainTurn(List<String> report) {
        ASBoard b = board();
        for (ASUnit u : new ArrayList<>(game.getUnits())) {
            if (!u.alive() || u.doomed || (u.position == null) || u.aboard() || u.airborne) {
                continue;
            }
            int h = b.index(u.position);
            u.escapedBog = false;
            if (u.bogged) {
                if (bogRoll(u, h, report)) {
                    report.add(ASMessages.getString(u.boggedJump ? "ASEngine.report.stillStuckJump"
                          : "ASEngine.report.stillStuck", u.name));
                    u.sinking = b.hasSpecial(h, ASBoard.S_QUICKSAND);
                } else {
                    u.bogged = false;
                    u.boggedJump = false;
                    u.escapedBog = true;
                    u.sinking = false;
                    u.sunk = 0;
                    report.add(ASMessages.getString("ASEngine.report.unstuck", u.name));
                }
            }
            if (b.hasSpecial(h, ASBoard.S_HAZARD)) {
                hazardDamage(u, 1, report);
            }
            if (b.hasSpecial(h, ASBoard.S_MAGMA) && !u.doomed) {
                magmaDamage(u, 1, report);
            }
        }
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && u.doomed) {
                applyCrits(u, report);
                u.destroyed = true;
                report.add(ASMessages.getString("ASEngine.report.removed", u.name));
            }
        }
    }

    /**
     * Special terrain in the End Phase [pp. 56-60]: heat 'Mechs on magma (crust or liquid) +1 heat; in deep snow an
     * overheating 'Mech sheds 1 extra (both in the heat step); quicksand: a unit that couldn't get out sinks 2", and
     * is destroyed once it is deeper than its own height.
     */
    private void terrainEnd(List<String> report) {
        for (ASUnit u : game.getUnits()) {
            if (!u.alive() || u.doomed || !u.sinking) {
                continue;
            }
            u.sunk += 2;
            int height = u.isMek() ? (u.isLarge() ? 3 : 2) : 1;
            if (u.sunk > height) {
                u.doomed = true;
                report.add(ASMessages.getString("ASEngine.report.swallowed", u.name));
            } else {
                report.add(ASMessages.getString("ASEngine.report.sinks2", u.name, u.sunk));
            }
            u.sinking = false;
        }
    }

    /** Heat from special terrain where the unit stands [pp. 56, 59]: magma +1, deep snow -1 (only when hot). */
    private int terrainHeat(ASUnit u, int heat) {
        if (u.position == null) {
            return heat;
        }
        int h = board().index(u.position);
        if (board().hasSpecial(h, ASBoard.S_CRUST | ASBoard.S_MAGMA)) {
            heat += 1;
        }
        if (board().hasSpecial(h, ASBoard.S_DEEP_SNOW) && (heat > 0)) {
            heat -= 1;
        }
        return heat;
    }

    /**
     * Low gravity: a unit that used more Move than it normally has for a 3rd turn in a row takes an MP hit after
     * moving [p. 62].
     */
    private void gravityStrain(ASUnit unit, int dest, int mode, List<String> report) {
        if ((unit.gravityBonus <= 0) && (unit.gravityJumpBonus <= 0)) {
            return;
        }
        if ((mode == STAND) || (mode == IMMOBILE)) {
            unit.gravityTurns = 0;
            return;
        }
        int cost = -1;
        for (MoveOption m : legalMoves(unit)) {
            if ((m.dest() == dest) && (m.mode() == mode)) {
                cost = m.cost();
                break;
            }
        }
        if (cost < 0) {
            return;
        }
        int normal;
        if (mode == JUMP) {
            normal = rules().toHexes(Math.max(0, unit.jumpIn - unit.gravityJumpBonus));
        } else {
            double in = Math.max(0, unit.groundInches() - unit.gravityBonus);
            normal = rules().toHexes((mode == SPRINT) ? in * rules().sprintFactor : in);
        }
        if (cost > normal) {
            unit.gravityTurns++;
            if (unit.gravityTurns >= 3) {
                report.add(ASMessages.getString("ASEngine.report.gravityStrain", unit.name));
                unit.pendingCrits.add(C_MP);
                applyCrits(unit, report);
                unit.gravityTurns = 0;
            }
        } else {
            unit.gravityTurns = 0;
        }
    }

    /** True while {@link #checkTag} asks attackCore: the unit's own damage doesn't matter for TAG [p. 47]. */
    private boolean tagCheck;

    /**
     * Why this unit can't TAG that enemy (for the status line), or null if it can.
     *
     * @param att the unit with TAG / LTAG
     * @param tgt the enemy clicked
     *
     * @return the reason, or null
     */
    public String whyNoTag(ASUnit att, ASUnit tgt) {
        if ((tgt == null) || (att.position == null) || (tgt.position == null)) {
            return null;
        }
        if (game.sideOf(tgt) == game.sideOf(att)) {
            return ASMessages.getString("ASEngine.tag.friendly", tgt.name);
        }
        if (checkTag(att, tgt) != null) {
            return null;
        }
        ASBoard b = board();
        int aPos = b.index(att.position);
        int tPos = b.index(tgt.position);
        int band = rules().rangeBand(b.distance(aPos, tPos));
        int maxBand = att.has(F_TAG) ? 1 : 0;
        if ((band < 0) || (band > maxBand)) {
            return ASMessages.getString(att.has(F_TAG) ? "ASEngine.tag.range" : "ASEngine.tag.rangeLight", tgt.name);
        }
        if (!att.isInfantry() && (ASBoard.angleOff(att.facing, b.bearing(aPos, tPos)) > 90.01) && !att.has(F_TUR)) {
            return ASMessages.getString("ASEngine.tag.arc", tgt.name);
        }
        if (att.mode == SPRINT) {
            return ASMessages.getString("ASEngine.tag.sprint", att.name);
        }
        return ASMessages.getString("ASEngine.tag.los", tgt.name);
    }

    private AttackInfo attackCore(ASUnit att, int aPos, int aMode, int aFacing, ASUnit tgt, int tPos, int tMode,
          int tFacing, boolean physical, boolean rearWeapons) {
        if (att.shutdown || (att.stunned > 0) || (aMode == SPRINT) || (aPos == tPos)) {
            return null;
        }
        if (att.aboard() || tgt.aboard()) {
            return null;                            // units aboard a transport can't attack or be attacked [p. 38]
        }
        if (att.windPinned && (aMode != STAND) && (aMode != IMMOBILE)) {
            return null;                            // wind left it 2": it moved, so it can't attack [p. 63]
        }
        if (physical && att.isVehicle()) {
            return null;                            // vehicles only charge (not in yet) [p. 45]
        }
        boolean infantry = att.isInfantry();
        if (physical && infantry && (((att.kind & K_AM) == 0) || tgt.airborne)) {
            return null;                            // infantry: only the anti-'Mech attack, on units on the ground
        }
        ASBoard b = board();
        ASRules r = rules();
        boolean sheltered = sheltered(tgt, tPos);
        if (physical && sheltered) {
            return null;                            // infantry inside a building can't be attacked directly [p. 73]
        }
        int dist = b.distance(aPos, tPos);
        if (dist > r.rangeBands[2]) {
            return null;
        }
        // infantry fire all round (no facing) [p. 41]
        boolean outsideFront = !infantry && (ASBoard.angleOff(aFacing, b.bearing(aPos, tPos)) > 90.01);
        int arc = ARC_FRONT;
        if (rearWeapons) {
            if (!outsideFront) {
                return null;
            }
            arc = ARC_REAR;
        } else if (outsideFront) {
            if (physical || !att.has(F_TUR)) {
                return null;
            }
            arc = ARC_TURRET;                       // the turret fires all round, with its own damage [p. 80]
        }
        if (att.hullDown && att.isVehicle() && !physical) {
            if (rearWeapons || !att.has(F_TUR)) {
                return null;                        // a hull-down vehicle only fires its turret [p. 38]
            }
            arc = ARC_TURRET;
        }
        int band;
        double damage;
        if (physical) {
            int reach = att.has(F_MEL) ? 2 : 1;
            if ((dist != 1) || (Math.abs(b.base(aPos, att.stand()) - b.base(tPos, tgt.stand())) > reach)) {
                return null;
            }
            band = -1;
            // anti-'Mech: the infantry's Short damage [p. 46]; standard / melee: Size (+1) [p. 45]
            damage = infantry ? att.damageAt(0) : (att.size + (att.has(F_MEL) ? 1 : 0));
            damage = shelteredDamage(damage, b.absorption(tPos, false), tgt);
            if (damage <= 0) {
                return null;
            }
        } else {
            band = r.rangeBand(dist);
            if (band < 0) {
                return null;
            }
            if (!rearWeapons && (arc == ARC_FRONT) && (att.ifTimes2 > 0) && noLos(att, aPos, tgt, tPos)) {
                return indirect(att, aPos, aMode, tgt, tPos, tMode, tFacing, band, sheltered);
            }
            damage = switch (arc) {
                case ARC_TURRET -> att.turretDamageAt(band);
                case ARC_REAR -> att.rearDamageAt(band);
                default -> att.damageAt(band);
            };
            if ((arc == ARC_FRONT) && torpedoes(att, aPos, tgt, tPos)) {
                damage = combined(damage, att.torpedoAt(band));     // TOR: both in or on water [p. 79]
            }
            damage = att.hullDownDamage(damage);                    // hull down: weaker attacks [p. 38]
            if (sheltered) {
                damage = shelteredDamage(damage, b.infantryAbsorption(tPos));
            } else {
                damage = shelteredDamage(damage, b.absorption(tPos, false), tgt);
            }
            if ((damage <= 0) && !tagCheck) {
                return null;
            }
        }
        ASBoard.LOS los = b.los(aPos, tPos, att.stand(), tgt.stand());
        if (los.blocked() || largeBlocks(aPos, tPos, att.stand(), tgt.stand())) {
            return null;
        }
        int tn = att.skill;
        // (infantry don't use the jumped / stood still modifiers [p. 44])
        if (!infantry && (aMode == JUMP)) {
            tn += r.attackerJumped;
        } else if (!infantry && ((aMode == STAND) || (aMode == IMMOBILE))) {
            tn += r.attackerStoodStill;
        }
        tn += sheltered ? r.targetImmobile : tgt.tmmNow(tMode, r);
        if (los.woods()) {
            tn += r.woodsMod;
        }
        if (los.partial()) {
            tn += r.partialCoverMod;
        }
        if (!physical) {
            tn += r.fireControlMod * att.fcHits;
            tn += att.heat;
            tn += r.rangeMods[c3Band(att, tPos, band)];      // C3: the closest networked spotter's range [p. 80]
            tn += att.spotting() ? 1 : 0;                    // spotting for indirect fire this turn [p. 44]
        }
        tn += specialMods(att, tgt, tMode, physical, band, sheltered, null);
        tn += unitTypeMods(att, tgt, physical, sheltered, null);
        tn += environmentMod(att, tgt, tPos, physical);
        int lineMod = lineMods(aPos, tPos, tgt, null);
        if (lineMod < 0) {
            return null;                                // 12" of planted fields block the line of sight [p. 60]
        }
        tn += lineMod;
        if (arc == ARC_REAR) {
            tn += 1;
        }
        tn += sheltered ? 0 : hullDownMod(tgt, tPos, tFacing, aPos);
        tn += att.empMod();                                  // taser / TSEMP interference [pp. 90-91]
        if (tn > 12) {
            return null;
        }
        boolean rear = !tgt.isInfantry() && b.inRearArc(tPos, tFacing, aPos);  // infantry: always the front
        int maxOv = (physical || (arc == ARC_REAR)) ? 0 : att.maxOv(band);
        return new AttackInfo(tgt.getId(), physical, tn, band, damage, maxOv, rear, los.woods(), los.partial(), arc);
    }

    /** True if the unit is in water or on its surface (a WiGE in the air over water counts too) [p. 79]. */
    public boolean inWater(ASUnit u, int pos) {
        return (board().waterDepth(pos) >= 1) && (!u.airborne || (u.motive == MOT_WIGE));
    }

    /** True if the attacker can add its torpedoes (TOR): both units in or on water [p. 79]. */
    public boolean torpedoes(ASUnit att, int aPos, ASUnit tgt, int tPos) {
        return (att.torPacked != 0) && inWater(att, aPos) && inWater(tgt, tPos);
    }

    /** Two damage values added up ("0*" counts as 0 next to a real number, and stays "0*" alone). */
    public static double combined(double a, double b) {
        int whole = ((a >= 1) ? (int) a : 0) + ((b >= 1) ? (int) b : 0);
        return (whole > 0) ? whole : Math.max(a, b);
    }

    /**
     * True if a unit hit by a Narc / iNarc beacon takes +1 damage from this attack: an indirect attack or a weapon
     * attack by a unit with IF, LRM or SRM (not rear weapons), unless a friendly ECM bubble covers the target [p. 78].
     */
    public boolean narcBonus(ASUnit att, ASUnit tgt, AttackInfo info) {
        if (!tgt.narced || info.physical() || (info.arc() == ARC_REAR)
              || ((info.arc() != ARC_INDIRECT) && !att.has(F_MISSILE)) || (tgt.position == null)) {
            return false;
        }
        return !narcJammed(tgt);
    }

    /** True if a friendly ECM bubble (its own included) covers this unit, so a Narc beacon on it does nothing. */
    public boolean narcJammed(ASUnit tgt) {
        if (tgt.position == null) {
            return false;
        }
        int tPos = board().index(tgt.position);
        for (EcmBubble e : ecmBubbles()) {
            if ((game.sideOf(e.unit()) == game.sideOf(tgt)) && (board().distance(tPos, e.center()) <= e.radius())) {
                return true;
            }
        }
        return false;
    }

    /** True if this airborne target can take flak damage from a near miss (a VTOL or WiGE in the air) [p. 78]. */
    private static boolean flakTarget(ASUnit tgt) {
        return tgt.airborne && ((tgt.motive == MOT_VTOL) || (tgt.motive == MOT_WIGE));
    }

    /**
     * The special physical attack a unit can make after moving in this mode [pp. 45-46]: a charge after a ground move
     * ('Mechs and ground vehicles), death from above after a jump ('Mechs); 0 = none. ProtoMechs and infantry can't.
     *
     * @param att  the unit
     * @param mode its movement mode this turn
     *
     * @return CHARGE, DFA or 0
     */
    public int specialKind(ASUnit att, int mode) {
        if (att.isInfantry() || att.isProtoMek() || att.shutdown || (att.stunned > 0) || att.aboard() || att.airborne
              || att.isFlyer()) {
            return 0;
        }
        if (mode == GROUND) {
            return CHARGE;
        }
        return ((mode == JUMP) && !att.isVehicle()) ? DFA : 0;
    }

    /** "charge" or "death from above". */
    public static String specialName(int kind) {
        return ASMessages.getString((kind == DFA) ? "ASEngine.dfa" : "ASEngine.charge");
    }

    /**
     * Charge damage = inches moved x Size / 8, rounded normally; death from above 1 more [p. 46].
     *
     * @param kind   CHARGE or DFA
     * @param inches the inches moved
     * @param size   the attacker's Size
     *
     * @return the damage
     */
    public static int specialDamage(int kind, int inches, int size) {
        return (((inches * size) + 4) / 8) + ((kind == DFA) ? 1 : 0);
    }

    /**
     * What a special physical attack does to the attacker [p. 46]: a charge that hits 1 if the target is Size 3+;
     * death from above its own Size if it hits, Size + 1 if it misses.
     */
    public static int specialSelfDamage(int kind, boolean hit, ASUnit att, ASUnit tgt) {
        if (kind == DFA) {
            return att.size + (hit ? 0 : 1);
        }
        return (hit && (tgt.size >= 3)) ? 1 : 0;
    }

    /** The number of 2d6 results (of 36) that make this target number. */
    public static int ways(int tn) {
        int c = 0;
        for (int a = 1; a <= 6; a++) {
            for (int d = 1; d <= 6; d++) {
                if ((a + d) >= tn) {
                    c++;
                }
            }
        }
        return c;
    }

    /**
     * A charge or death from above on a unit next to the attacker [pp. 45-46]: the roll needed and the damage, or
     * null if it can't be made. The attacker's mode says which (GROUND = charge, JUMP = DFA). Charge: base-to-base
     * (the next hex, at most 1 level up or down), target movement, woods and cover as for other physical attacks,
     * +1. DFA: +1 and +2 for jumping, no terrain modifiers. Not on units in the air, aboard, or infantry inside a
     * building. Whether the target has moved yet and other declarations are checked in canDeclareSpecial.
     */
    public AttackInfo checkSpecial(ASUnit att, int aPos, int aMode, int inches, ASUnit tgt, int tPos, int tMode,
          int tFacing) {
        int kind = specialKind(att, aMode);
        if ((kind == 0) || tgt.aboard() || tgt.airborne || (game.sideOf(tgt) == game.sideOf(att))) {
            return null;
        }
        ASBoard b = board();
        if ((b.distance(aPos, tPos) != 1) || sheltered(tgt, tPos)) {
            return null;
        }
        ASRules r = rules();
        int tn = att.skill + 1 + tgt.tmmNow(tMode, r);
        boolean woods = false;
        boolean partial = false;
        if (kind == CHARGE) {
            if (Math.abs(b.base(aPos, att.stand()) - b.base(tPos, tgt.stand())) > 1) {
                return null;
            }
            ASBoard.LOS los = b.los(aPos, tPos, att.stand(), tgt.stand());
            if (los.blocked() || largeBlocks(aPos, tPos, att.stand(), tgt.stand())) {
                return null;
            }
            woods = los.woods();
            partial = los.partial();
            tn += (woods ? r.woodsMod : 0) + (partial ? r.partialCoverMod : 0);
        } else {
            tn += r.attackerJumped;                 // (death from above ignores terrain modifiers: hex map rules)
        }
        double damage = shelteredDamage(specialDamage(kind, inches, att.size), b.absorption(tPos, false), tgt);
        if (damage < 1) {
            return null;
        }
        tn += specialMods(att, tgt, tMode, true, -1, false, null);
        tn += unitTypeMods(att, tgt, true, false, null);
        tn += hullDownMod(tgt, tPos, tFacing, aPos);
        tn += att.empMod();
        if (tn > 12) {
            return null;
        }
        boolean rear = !tgt.isInfantry() && b.inRearArc(tPos, tFacing, aPos);
        return new AttackInfo(tgt.getId(), true, tn, (kind == DFA) ? -3 : -2, damage, 0, rear, woods, partial,
              ARC_FRONT);
    }

    /**
     * True if the unit, where it now is, may declare a charge / DFA on this enemy [p. 46]: the target has finished
     * its move, no one else has declared one on it this turn, and the attack is possible.
     */
    public boolean canDeclareSpecial(ASUnit unit, int inches, ASUnit t) {
        if (!t.alive() || t.doomed || !t.moved || (t.position == null) || (unit.position == null)
              || specialClaimed(t, unit)) {
            return false;
        }
        ASBoard b = board();
        return checkSpecial(unit, b.index(unit.position), unit.mode, inches, t, b.index(t.position), t.mode,
              t.facing) != null;
    }

    /** True if another unit already declared a charge / DFA on t this turn (one per target [p. 46]). */
    public boolean specialClaimed(ASUnit t, ASUnit except) {
        for (ASUnit u : game.getUnits()) {
            if ((u != except) && u.alive() && u.hasSpecial() && (u.specialTargetId() == t.getId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * For the bots: the enemy to charge / DFA after this move, or -1. It picks the special attack whose expected
     * damage, less half the damage the attacker expects to take, beats the best normal attack from there.
     *
     * @param unit   the unit (not moved yet)
     * @param dest   where it moves
     * @param mode   how (GROUND = charge, JUMP = DFA)
     * @param facing its facing there
     *
     * @return the target's id, or -1
     */
    public int pickSpecial(ASUnit unit, int dest, int mode, int facing) {
        int kind = specialKind(unit, mode);
        if ((kind == 0) || (unit.position == null)) {
            return -1;
        }
        ASBoard b = board();
        int inches = 2 * b.distance(b.index(unit.position), dest);
        int value = 0;
        for (ASUnit t : enemies(unit)) {
            if ((t.position == null) || t.doomed) {
                continue;
            }
            for (boolean physical : new boolean[] { false, true }) {
                AttackInfo info = checkAttack(unit, dest, mode, facing, t, b.index(t.position), t.mode, t.facing,
                      physical);
                if (info != null) {
                    value = Math.max(value, ways(info.tn()) * (int) (info.damage() * 2));
                }
            }
        }
        int pick = -1;
        for (ASUnit t : enemies(unit)) {
            if ((t.position == null) || t.doomed || !t.moved || specialClaimed(t, unit)) {
                continue;
            }
            AttackInfo info = checkSpecial(unit, dest, mode, inches, t, b.index(t.position), t.mode, t.facing);
            if (info == null) {
                continue;
            }
            int w = ways(info.tn());
            int self = (w * specialSelfDamage(kind, true, unit, t)) + ((36 - w) * specialSelfDamage(kind, false,
                  unit, t));
            int v = (w * (int) info.damage() * 2) - self;
            if (v > value) {
                value = v;
                pick = t.getId();
            }
        }
        return pick;
    }

    /** The declared charge / DFA, made in the Combat Phase instead of any other attack [p. 46]. */
    private List<String> applySpecial(ASUnit unit) {
        List<String> report = new ArrayList<>();
        unit.acted = true;
        ASBoard b = board();
        int kind = specialKind(unit, unit.mode);
        ASUnit tgt = game.getUnit(unit.specialTargetId());
        AttackInfo info = null;
        if ((tgt != null) && tgt.alive() && !tgt.doomed && (tgt.position != null) && (unit.position != null)) {
            info = checkSpecial(unit, b.index(unit.position), unit.mode, unit.specialInches, tgt,
                  b.index(tgt.position), tgt.mode, tgt.facing);
        }
        if (info == null) {
            report.add(ASMessages.getString("ASEngine.report.noSpecial", unit.name, specialName(kind)));
            return report;
        }
        int roll = roll2d6();
        boolean hit = roll >= info.tn();
        report.add(ASMessages.getString("ASEngine.report.attack", unit.name, tgt.name, specialName(kind), info.tn(),
              "", roll, ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss")));
        if (hit) {
            int damage = ((int) info.damage()) + bonusDamage(unit, tgt, info, report);
            damage = reducedDamage(unit, tgt, true, damage, report);
            damage = armorDamage(unit, tgt, damage, ARM_PHYSICAL, info, report);
            hit(tgt, damage, unit, roll == 12, report);
            if ((kind == DFA) && !tgt.doomed && !tgt.isInfantry()) {
                // death from above: one critical hit roll even with armor left [p. 49]
                report.add(ASMessages.getString("ASEngine.report.dfaCritical", tgt.name));
                critical(tgt, unit, report);
            }
            buildingAbsorbs(tgt, report);
        }
        int self = specialSelfDamage(kind, hit, unit, tgt);
        if (self > 0) {
            report.add(ASMessages.getString("ASEngine.report.specialSelf", unit.name, self, specialName(kind)));
            damage(unit, armorDamage(null, unit, self, ARM_PHYSICAL, null, report), null, false, true, report);
        }
        return report;
    }

    /**
     * True if a Large unit (LG, VLG, SLG) standing between the two hexes blocks the line of sight, as a hill of its
     * height would [pp. 64, 78].
     */
    public boolean largeBlocks(int aPos, int tPos, int sa, int st) {
        Map<Integer, Integer> tops = new java.util.HashMap<>();
        ASBoard b = board();
        for (ASUnit u : game.getUnits()) {
            if (u.isLarge() && u.alive() && !u.aboard() && (u.position != null)) {
                int i = b.index(u.position);
                tops.put(i, b.base(i, u.stand()) + ASBoard.tall(u.stand()));
            }
        }
        if (tops.isEmpty()) {
            return false;
        }
        return b.blockedBy(aPos, tPos, sa, st, i -> tops.getOrDefault(i, Integer.MIN_VALUE));
    }

    /**
     * True if the target is infantry inside a building (the "units can enter buildings" option): attacks aim at the
     * building, as an immobile target, and the building takes some of the damage [p. 73].
     */
    public boolean sheltered(ASUnit tgt, int tPos) {
        return tgt.isInfantry() && !tgt.airborne && board().isBuilding(tPos);
    }

    /** An attack's damage on infantry inside a building: less what the building absorbs (0* is all absorbed). */
    static double shelteredDamage(double damage, int absorbed) {
        return (damage >= 1) ? Math.max(0, ((int) damage) - absorbed) : 0;
    }

    /** The same for a unit other than infantry inside a building (nothing to absorb: the damage as it is). */
    private static double shelteredDamage(double damage, int absorbed, ASUnit tgt) {
        return ((absorbed <= 0) || tgt.isInfantry() || tgt.airborne) ? damage : shelteredDamage(damage, absorbed);
    }

    /**
     * The target movement modifier split into its parts for the to-hit breakdown: the card's TMM, +1 for jumping,
     * strong / weak jump jets and running hot ("target TMM +2, target jumped +1, target JMPS +1").
     */
    private List<String> tmmParts(ASUnit tgt, int total, ASRules r) {
        List<String> parts = new ArrayList<>();
        boolean moving = (tgt.mode != STAND) && (tgt.mode != MINIMUM) && (tgt.mode != IMMOBILE) && !tgt.shutdown;
        if (!moving) {
            parts.add(ASMessages.getString((total < 0) ? "ASEngine.mod.tmmImmobile" : "ASEngine.mod.tmm",
                  signed(total)));
            return parts;
        }
        int sum = tgt.tmm;
        parts.add(ASMessages.getString("ASEngine.mod.tmm", signed(tgt.tmm)));
        if (tgt.mode == JUMP) {
            sum += r.targetJumpedExtra + tgt.jmps - tgt.jmpw;
            parts.add(ASMessages.getString("ASEngine.mod.tmmJumped", signed(r.targetJumpedExtra)));
            if (tgt.jmps != 0) {
                parts.add(ASMessages.getString("ASEngine.mod.tmmJmps", signed(tgt.jmps)));
            }
            if (tgt.jmpw != 0) {
                parts.add(ASMessages.getString("ASEngine.mod.tmmJmpw", signed(-tgt.jmpw)));
            }
        }
        if (tgt.heat >= 2) {
            sum -= 1;
            parts.add(ASMessages.getString("ASEngine.mod.tmmHot", signed(-1)));
        }
        if (sum != total) {                // (the TMM can't go below 0: show the total instead)
            parts.clear();
            parts.add(ASMessages.getString("ASEngine.mod.tmm", signed(total)));
        }
        return parts;
    }

    /**
     * Plain-words answer to "can this unit shoot that one, and why that number?" for the window: either the roll
     * needed with each modifier ("needs 9+: skill 4, TMM +2, medium +2, woods +1") or why there's no attack.
     */
    public String explainAttack(ASUnit att, ASUnit tgt, boolean physical) {
        if (tgt.doomed || tgt.destroyed) {
            return ASMessages.getString("ASEngine.why.destroyed", tgt.name);
        }
        if ((att.position == null) || (tgt.position == null)) {
            return ASMessages.getString("ASEngine.why.notOnMap");
        }
        if (att.shutdown) {
            return ASMessages.getString("ASEngine.why.shutDown", att.name);
        }
        if (att.mode == SPRINT) {
            return ASMessages.getString("ASEngine.why.sprinted", att.name);
        }
        if (att.stunned > 0) {
            return ASMessages.getString("ASEngine.why.stunned", att.name);
        }
        if (att.aboard()) {
            return ASMessages.getString("ASEngine.why.aboard", att.name);
        }
        if (tgt.aboard()) {
            return ASMessages.getString("ASEngine.why.aboard", tgt.name);
        }
        if (physical && att.isVehicle()) {
            return ASMessages.getString("ASEngine.why.vehiclePhysical");
        }
        boolean infantry = att.isInfantry();
        if (physical && infantry && ((att.kind & K_AM) == 0)) {
            return ASMessages.getString("ASEngine.why.noAntiMek", att.name);
        }
        if (physical && infantry && tgt.airborne) {
            return ASMessages.getString("ASEngine.why.antiMekAirborne");
        }
        ASBoard b = board();
        ASRules r = rules();
        int aPos = b.index(att.position);
        int tPos = b.index(tgt.position);
        boolean sheltered = sheltered(tgt, tPos);
        if (physical && sheltered) {
            return ASMessages.getString("ASEngine.why.inBuilding", tgt.name);
        }
        int dist = b.distance(aPos, tPos);
        if (physical && (dist != 1)) {
            return ASMessages.getString("ASEngine.why.notAdjacent");
        }
        if (dist > r.rangeBands[2]) {
            return ASMessages.getString("ASEngine.why.outOfRange", dist, r.rangeBands[2]);
        }
        int arc = ARC_FRONT;
        if (!infantry && (ASBoard.angleOff(att.facing, b.bearing(aPos, tPos)) > 90.01)) {
            if (!physical && att.has(F_TUR)) {
                arc = ARC_TURRET;
            } else if (!physical && att.has(F_REAR) && !(att.hullDown && att.isVehicle())) {
                arc = ARC_REAR;
            } else {
                return ASMessages.getString("ASEngine.why.outsideArc", att.name);
            }
        }
        if (!physical && att.hullDown && att.isVehicle()) {
            if (!att.has(F_TUR)) {
                return ASMessages.getString("ASEngine.why.hullDownNoTurret", att.name);
            }
            arc = ARC_TURRET;                       // a hull-down vehicle only fires its turret [p. 38]
        }
        int band = physical ? -1 : r.rangeBand(dist);
        double armDamage = (band < 0) ? 0 : switch (arc) {
            case ARC_TURRET -> att.turretDamageAt(band);
            case ARC_REAR -> att.rearDamageAt(band);
            default -> att.damageAt(band);
        };
        boolean torpedo = !physical && (band >= 0) && (arc == ARC_FRONT) && torpedoes(att, aPos, tgt, tPos);
        if (torpedo) {
            armDamage = combined(armDamage, att.torpedoAt(band));
        }
        armDamage = att.hullDownDamage(armDamage);
        String armName = switch (arc) {
            case ARC_TURRET -> ASMessages.getString("ASEngine.turret");
            case ARC_REAR -> ASMessages.getString("ASEngine.rearWeapons");
            default -> "";
        };
        if (!physical && (arc == ARC_FRONT) && (band >= 0) && (att.ifTimes2 > 0) && noLos(att, aPos, tgt, tPos)) {
            return explainIndirect(att, tgt, aPos, tPos, band, sheltered);
        }
        if (!physical && sheltered && (armDamage > 0)
              && (shelteredDamage(armDamage, b.infantryAbsorption(tPos)) <= 0)) {
            return ASMessages.getString("ASEngine.why.buildingAbsorbs", tgt.name, b.infantryAbsorption(tPos));
        }
        if (physical && infantry && (att.damageAt(0) <= 0)) {
            return ASMessages.getString("ASEngine.why.noDamage", att.name,
                  ASMessages.getString("ASEngine.rangeName", bandName(0)));
        }
        if (!physical && ((band < 0) || (armDamage <= 0))) {
            String where = (band < 0) ? ASMessages.getString("ASEngine.thatRange")
                  : ASMessages.getString("ASEngine.rangeName", bandName(band));
            return armName.isEmpty() ? ASMessages.getString("ASEngine.why.noDamage", att.name, where)
                  : ASMessages.getString("ASEngine.why.noDamageArm", att.name, armName, where);
        }
        ASBoard.LOS los = b.los(aPos, tPos, att.stand(), tgt.stand());
        if (los.blocked()) {
            return ASMessages.getString("ASEngine.why.noLos", b.blockReason(aPos, tPos, att.stand(), tgt.stand()));
        }
        if (largeBlocks(aPos, tPos, att.stand(), tgt.stand())) {
            return ASMessages.getString("ASEngine.why.noLos", ASMessages.getString("ASEngine.why.largeInTheWay"));
        }
        int inside = (tgt.isInfantry() || tgt.airborne) ? 0 : b.absorption(tPos, false);
        if (inside > 0) {
            double left = physical ? shelteredDamage(att.size + (att.has(F_MEL) ? 1 : 0), inside)
                  : shelteredDamage(armDamage, inside);
            if (left <= 0) {
                return ASMessages.getString("ASEngine.why.buildingAbsorbs", tgt.name, inside);
            }
        }
        List<String> mods = new ArrayList<>();
        int tn = att.skill;
        mods.add(ASMessages.getString("ASEngine.mod.skill", att.skill));
        // (infantry don't use the jumped / stood still modifiers [p. 44])
        if (!infantry && (att.mode == JUMP) && (r.attackerJumped != 0)) {
            tn += r.attackerJumped;
            mods.add(ASMessages.getString("ASEngine.mod.jumped", signed(r.attackerJumped)));
        } else if (!infantry && ((att.mode == STAND) || (att.mode == IMMOBILE)) && (r.attackerStoodStill != 0)) {
            tn += r.attackerStoodStill;
            mods.add(ASMessages.getString("ASEngine.mod.stoodStill", signed(r.attackerStoodStill)));
        }
        if (sheltered) {
            tn += r.targetImmobile;
            mods.add(ASMessages.getString("ASEngine.mod.building", signed(r.targetImmobile),
                  b.infantryAbsorption(tPos)));
        } else {
            int tmm = tgt.tmmNow(tgt.mode, r);
            tn += tmm;
            mods.addAll(tmmParts(tgt, tmm, r));
        }
        if (los.woods()) {
            tn += r.woodsMod;
            mods.add(ASMessages.getString("ASEngine.mod.woods", signed(r.woodsMod)));
        }
        if (los.partial()) {
            tn += r.partialCoverMod;
            mods.add(ASMessages.getString("ASEngine.mod.partialCover", signed(r.partialCoverMod)));
        }
        if (!physical) {
            if (att.fcHits > 0) {
                tn += r.fireControlMod * att.fcHits;
                mods.add(ASMessages.getString("ASEngine.mod.fireControl", signed(r.fireControlMod * att.fcHits)));
            }
            if (att.heat > 0) {
                tn += att.heat;
                mods.add(ASMessages.getString("ASEngine.mod.heat", signed(att.heat)));
            }
            int modBand = c3Band(att, tPos, band);
            tn += r.rangeMods[modBand];
            if (modBand != band) {
                String spotter = c3Spotter(att, tPos, band).name;
                mods.add(ASMessages.getString("ASEngine.mod.rangeViaC3", bandName(modBand), spotter,
                      signed(r.rangeMods[modBand])));
            } else {
                mods.add(ASMessages.getString("ASEngine.mod.range", bandName(band), signed(r.rangeMods[band])));
            }
            if (att.spotting()) {
                tn += 1;
                mods.add(ASMessages.getString("ASEngine.mod.spotting"));
            }
        } else if (Math.abs(b.base(aPos, att.stand()) - b.base(tPos, tgt.stand())) > (att.has(F_MEL) ? 2 : 1)) {
            return ASMessages.getString("ASEngine.why.heightDifference");
        }
        tn += specialMods(att, tgt, tgt.mode, physical, band, sheltered, mods);
        tn += unitTypeMods(att, tgt, physical, sheltered, mods);
        int envMod = environmentMod(att, tgt, tPos, physical);
        if (envMod != 0) {
            tn += envMod;
            mods.add(ASMessages.getString("ASEngine.mod.environment", signed(envMod)));
        }
        int lineMod = lineMods(aPos, tPos, tgt, mods);
        if (lineMod < 0) {
            return ASMessages.getString("ASEngine.why.fields");
        }
        tn += lineMod;
        if (arc == ARC_REAR) {
            tn += 1;
            mods.add(ASMessages.getString("ASEngine.mod.rearWeapons"));
        } else if (arc == ARC_TURRET) {
            mods.add(ASMessages.getString("ASEngine.turret"));
        }
        tn += explainHullDown(att, tgt, aPos, tPos, physical, sheltered, mods);
        if (att.empMod() > 0) {
            tn += 1;
            mods.add(ASMessages.getString("ASEngine.mod.emp"));
        }
        String empShots = empNote(att, tgt, physical, arc, band);
        if (empShots != null) {
            mods.add(empShots);
        }
        String armor = armorNote(att, tgt, physical);
        if (armor != null) {
            mods.add(armor);
        }
        if (inside > 0) {
            mods.add(ASMessages.getString("ASEngine.mod.insideBuilding", inside));
        }
        int htHeat = physical ? (infantry ? att.heatAt(0) : 0) : ((arc == ARC_FRONT) ? att.heatAt(band) : 0);
        if (htHeat > 0) {
            String key = tgt.has(F_FR) ? "ASEngine.mod.heatFr" : "ASEngine.mod.heatAdd";
            mods.add(ASMessages.getString(tgt.usesHeat() ? key : "ASEngine.mod.heatDamage", htHeat));
        }
        if (torpedo && (att.torpedoAt(band) > 0)) {
            mods.add(ASMessages.getString("ASEngine.mod.torpedoes", damageText(att.torpedoAt(band))));
        }
        if (!physical && (arc != ARC_REAR) && tgt.narced) {
            String key = narcJammed(tgt) ? "ASEngine.mod.narcJammed"
                  : (att.has(F_MISSILE) ? "ASEngine.mod.narc" : "ASEngine.mod.narcNoMissile");
            mods.add(ASMessages.getString(key));
        }
        if (!physical && (arc == ARC_FRONT) && flakTarget(tgt) && (att.flakAt(band) > 0)) {
            mods.add(ASMessages.getString("ASEngine.mod.flak", damageText(att.flakAt(band))));
        }
        if (!physical && (arc == ARC_FRONT) && (att.narcCount() > 0) && (band <= att.narcBand()) && !tgt.narced) {
            mods.add(ASMessages.getString("ASEngine.mod.narcShot", att.narcCount()));
        }
        String text = ASMessages.getString("ASEngine.needs", tn, String.join(", ", mods));
        return (tn > 12) ? ASMessages.getString("ASEngine.cantHit", text) : text;
    }

    /** The to-hit window for an indirect fire attack (the attacker can't see the target) [pp. 41, 78]. */
    private String explainIndirect(ASUnit att, ASUnit tgt, int aPos, int tPos, int band, boolean sheltered) {
        ASBoard b = board();
        ASRules r = rules();
        String blocked = largeBlocks(aPos, tPos, att.stand(), tgt.stand())
              ? ASMessages.getString("ASEngine.why.largeInTheWay") : b.blockReason(aPos, tPos, att.stand(),
              tgt.stand());
        int absorbs = sheltered ? b.infantryAbsorption(tPos) : ((tgt.isInfantry() || tgt.airborne) ? 0
              : b.absorption(tPos, false));
        double damage = att.hullDownDamage(att.indirectDamage());
        if (damage <= 0) {
            return ASMessages.getString("ASEngine.why.noLos", blocked);
        }
        if ((absorbs > 0) && (shelteredDamage(damage, absorbs) <= 0)) {
            return ASMessages.getString("ASEngine.why.buildingAbsorbs", tgt.name, absorbs);
        }
        Spot spot = bestSpotter(att, tgt, tPos);
        if (spot == null) {
            return ASMessages.getString("ASEngine.why.noSpotter", blocked);
        }
        List<String> mods = new ArrayList<>();
        int tn = att.skill;
        mods.add(ASMessages.getString("ASEngine.mod.skill", att.skill));
        boolean infantry = att.isInfantry();
        if (!infantry && (att.mode == JUMP) && (r.attackerJumped != 0)) {
            tn += r.attackerJumped;
            mods.add(ASMessages.getString("ASEngine.mod.jumped", signed(r.attackerJumped)));
        } else if (!infantry && ((att.mode == STAND) || (att.mode == IMMOBILE)) && (r.attackerStoodStill != 0)) {
            tn += r.attackerStoodStill;
            mods.add(ASMessages.getString("ASEngine.mod.stoodStill", signed(r.attackerStoodStill)));
        }
        if (sheltered) {
            tn += r.targetImmobile;
            mods.add(ASMessages.getString("ASEngine.mod.building", signed(r.targetImmobile),
                  b.infantryAbsorption(tPos)));
        } else {
            int tmm = tgt.tmmNow(tgt.mode, r);
            tn += tmm;
            mods.addAll(tmmParts(tgt, tmm, r));
        }
        tn += 1;
        mods.add(ASMessages.getString("ASEngine.mod.indirect", spot.unit().name));
        if (spot.woods()) {
            tn += r.woodsMod;
            mods.add(ASMessages.getString("ASEngine.mod.woods", signed(r.woodsMod)));
        }
        if (spot.partial()) {
            tn += r.partialCoverMod;
            mods.add(ASMessages.getString("ASEngine.mod.partialCover", signed(r.partialCoverMod)));
        }
        if (spot.unit().acted) {
            tn += 1;
            mods.add(ASMessages.getString("ASEngine.mod.spotterAttacked"));
        }
        if (att.fcHits > 0) {
            tn += r.fireControlMod * att.fcHits;
            mods.add(ASMessages.getString("ASEngine.mod.fireControl", signed(r.fireControlMod * att.fcHits)));
        }
        if (att.heat > 0) {
            tn += att.heat;
            mods.add(ASMessages.getString("ASEngine.mod.heat", signed(att.heat)));
        }
        tn += r.rangeMods[band];
        mods.add(ASMessages.getString("ASEngine.mod.range", bandName(band), signed(r.rangeMods[band])));
        if (att.spotting()) {
            tn += 1;
            mods.add(ASMessages.getString("ASEngine.mod.spotting"));
        }
        tn += specialMods(att, tgt, tgt.mode, false, band, sheltered, mods);
        tn += unitTypeMods(att, tgt, false, sheltered, mods);
        tn += explainHullDown(att, tgt, aPos, tPos, false, sheltered, mods);
        if (att.empMod() > 0) {
            tn += 1;
            mods.add(ASMessages.getString("ASEngine.mod.emp"));
        }
        if (!sheltered && (absorbs > 0)) {
            mods.add(ASMessages.getString("ASEngine.mod.insideBuilding", absorbs));
        }
        String text = ASMessages.getString("ASEngine.needsIndirect", tn, (damage == 0.5) ? "0*"
              : String.valueOf((int) damage), String.join(", ", mods));
        return (tn > 12) ? ASMessages.getString("ASEngine.cantHit", text) : text;
    }

    private static final String[] BAND_KEYS = { "ASEngine.band.short", "ASEngine.band.medium", "ASEngine.band.long" };

    /** "short", "medium" or "long" for range band 0, 1 or 2. */
    /** Hull down lines for the to-hit window [p. 38]; returns the to-hit change. */
    private int explainHullDown(ASUnit att, ASUnit tgt, int aPos, int tPos, boolean physical, boolean sheltered,
          List<String> mods) {
        if (att.hullDown && !physical) {
            mods.add(ASMessages.getString(att.isVehicle() ? "ASEngine.mod.hullDownTurret"
                  : (att.usesHeat() ? "ASEngine.mod.hullDownMek" : "ASEngine.mod.hullDownHalf")));
        }
        if (!tgt.hullDown || sheltered) {
            return 0;
        }
        int mod = hullDownMod(tgt, tPos, tgt.facing, aPos);
        mods.add(ASMessages.getString((mod > 0) ? "ASEngine.mod.targetHullDown" : "ASEngine.mod.targetHullDownRear"));
        return mod;
    }

    private static String damageText(double d) {
        return (d == 0.5) ? "0*" : String.valueOf((int) d);
    }

    private static String bandName(int band) {
        return ASMessages.getString(BAND_KEYS[band]);
    }

    private static String signed(int v) {
        return (v >= 0) ? "+" + v : String.valueOf(v);
    }

    /** Every legal attack for a unit right now (combat phase). */
    public List<AttackInfo> attackOptions(ASUnit unit) {
        List<AttackInfo> out = new ArrayList<>();
        if (unit.acted || unit.shutdown || (unit.stunned > 0) || !unit.alive() || (unit.position == null)) {
            return out;
        }
        ASBoard b = board();
        int pos = b.index(unit.position);
        for (ASUnit t : enemies(unit)) {
            if ((t.position == null) || t.doomed) {
                continue;                       // (a unit destroyed this turn is no target any more)
            }
            for (boolean physical : new boolean[] { false, true }) {
                AttackInfo info = checkAttack(unit, pos, unit.mode, unit.facing, t, b.index(t.position), t.mode,
                      t.facing, physical);
                if (info != null) {
                    out.add(info);
                }
            }
        }
        return out;
    }

    /** Every legal REAR-weapons attack for a unit right now (targets outside its front arc). */
    public List<AttackInfo> rearOptions(ASUnit unit) {
        List<AttackInfo> out = new ArrayList<>();
        if (unit.acted || unit.shutdown || !unit.alive() || (unit.position == null) || !unit.has(F_REAR)) {
            return out;
        }
        ASBoard b = board();
        int pos = b.index(unit.position);
        for (ASUnit t : enemies(unit)) {
            if ((t.position != null) && !t.doomed) {
                AttackInfo info = checkRearAttack(unit, pos, unit.mode, unit.facing, t, b.index(t.position), t.mode,
                      t.facing);
                if (info != null) {
                    out.add(info);
                }
            }
        }
        return out;
    }

    /** Makes a unit's normal attack (target -1 = none); see the other applyAttack for rear weapons. */
    public List<String> applyAttack(ASUnit unit, int targetId, boolean physical, int ov) {
        return applyAttack(unit, targetId, physical, ov, -1);
    }

    /** Make an attack (target -1 = no attack) and/or a REAR attack (rearTargetId). Returns report lines. */
    public List<String> applyAttack(ASUnit unit, int targetId, boolean physical, int ov, int rearTargetId) {
        return applyAttack(unit, targetId, physical, ov, rearTargetId, ART_NONE);
    }

    /**
     * Make an attack (target -1 = no attack), a REAR attack (rearTargetId) and artillery attacks at artKey (a unit's
     * id, ART_HEX + hex, ART_NONE, or ART_AUTO for the bots' choice) [p. 47]. Returns report lines.
     */
    public List<String> applyAttack(ASUnit unit, int targetId, boolean physical, int ov, int rearTargetId,
          int artKey) {
        return applyAttack(unit, targetId, physical, ov, rearTargetId, artKey, false);
    }

    /**
     * The same, and holdEmp = true keeps the unit's tasers / TSEMPs quiet this turn (to save one-shot weapons)
     * [pp. 90-91].
     */
    public List<String> applyAttack(ASUnit unit, int targetId, boolean physical, int ov, int rearTargetId,
          int artKey, boolean holdEmp) {
        return applyAttack(unit, targetId, physical, ov, rearTargetId, artKey, holdEmp, 0);
    }

    /**
     * The same, with alternate munitions [p. 143]: ammoUse is one of ASAmmo.uses(unit) (0 = standard ammo).
     */
    public List<String> applyAttack(ASUnit unit, int targetId, boolean physical, int ov, int rearTargetId,
          int artKey, boolean holdEmp, int ammoUse) {
        return applyAttack(unit, targetId, physical, ov, rearTargetId, artKey, holdEmp, ammoUse, -1);
    }

    /**
     * The same, and the unit's TAG / LTAG paints tagTarget (an enemy's id, -1 = none) as an extra attack [p. 47].
     */
    public List<String> applyAttack(ASUnit unit, int targetId, boolean physical, int ov, int rearTargetId,
          int artKey, boolean holdEmp, int ammoUse, int tagTarget) {
        holdingEmp = holdEmp;
        ammoUse = ASAmmo.uses(unit).contains(ammoUse) ? ammoUse : 0;
        int ammoKind = ASAmmo.useKind(ammoUse);
        List<String> report;
        try {
            usingAmmo = ammoUse;
            report = mainAttack(unit, targetId, physical, ov, rearTargetId);
        } finally {
            holdingEmp = false;
            usingAmmo = 0;
            shot = null;
        }
        if ((tagTarget >= 0) && unit.alive() && !unit.hasSpecial()) {
            paint(unit, game.getUnit(tagTarget), report);
        }
        if ((artKey != ART_NONE) && (unit.artPackedNow() != 0) && unit.alive()) {
            int key = (artKey == ART_AUTO) ? pickArtillery(unit) : artKey;
            if (key >= 0) {
                artAmmo = (ammoKind == ASAmmo.ART) ? ASAmmo.get(unit.ammoNow(), ASAmmo.ART) : 0;
                try {
                    applyArtillery(unit, key, report);
                } finally {
                    artAmmo = 0;
                }
            }
        }
        return report;
    }

    /** The alternate ammo choice of the attack being made (ASAmmo.use; 0 = standard). */
    private int usingAmmo;
    /** The attack being made with alternate AC / LRM / SRM ammo (null = standard ammo). */
    private AmmoShot shot;
    /** The artillery ammo (ASAmmo.CLUSTER...) of the artillery attack being made (0 = standard). */
    private int artAmmo;

    /** True while an attack is made with the tasers / TSEMPs held back (see applyAttack). */
    private boolean holdingEmp;

    private List<String> mainAttack(ASUnit unit, int targetId, boolean physical, int ov, int rearTargetId) {
        if (unit.hasSpecial()) {
            return applySpecial(unit);        // a declared charge / DFA can't be changed [p. 46]
        }
        List<String> report = new ArrayList<>();
        unit.acted = true;
        ASBoard b = board();
        AttackInfo rearInfo = null;
        ASUnit rearTgt = (rearTargetId >= 0) ? game.getUnit(rearTargetId) : null;
        if ((rearTgt != null) && rearTgt.alive() && !rearTgt.doomed && (game.sideOf(rearTgt) != game.sideOf(unit))) {
            rearInfo = checkRearAttack(unit, b.index(unit.position), unit.mode, unit.facing, rearTgt,
                  b.index(rearTgt.position), rearTgt.mode, rearTgt.facing);
        }
        if ((rearTargetId >= 0) && (rearInfo == null)) {
            report.add(ASMessages.getString("ASEngine.report.noRearAttack", unit.name));
        }
        if ((targetId < 0) && (rearInfo == null)) {
            report.add(ASMessages.getString("ASEngine.report.holdsFire", unit.name));
            return report;
        }
        // REAR first: every point it can deal comes off the forward (or turret) attack [p. 79]
        int reduction = 0;
        if (rearInfo != null) {
            reduction = (int) rearInfo.damage();
            unit.fired = true;
            resolve(unit, rearTgt, rearInfo, 0, rearInfo.damage(), ASMessages.getString("ASEngine.rearWeapons"),
                  report);
        }
        if (targetId < 0) {
            return report;
        }
        ASUnit tgt = game.getUnit(targetId);
        AttackInfo info = null;
        if ((tgt != null) && tgt.alive() && !tgt.doomed && (game.sideOf(tgt) != game.sideOf(unit))) {
            info = checkAttack(unit, b.index(unit.position), unit.mode, unit.facing, tgt, b.index(tgt.position),
                  tgt.mode, tgt.facing, physical);
        }
        if (info == null) {
            report.add(ASMessages.getString("ASEngine.report.noAttack", unit.name));
            return report;
        }
        if (usingAmmo != 0) {
            int kind = ASAmmo.useKind(usingAmmo);
            if (kind <= ASAmmo.SRM) {
                AmmoShot s = ammoShot(unit, tgt, info, usingAmmo);
                if ((s == null) || (s.kind() < 0)) {
                    report.add(ASMessages.getString("ASEngine.report.ammoNotUsed", unit.name,
                          ASAmmo.useName(unit, usingAmmo), tgt.name));
                } else {
                    shot = s;
                    info = s.info();
                    report.add(ASMessages.getString("ASEngine.report.ammoUsed", unit.name,
                          ASAmmo.useName(unit, usingAmmo)));
                }
            } else if (kind == ASAmmo.NARC) {
                report.add(ASMessages.getString("ASEngine.report.ammoUsed", unit.name,
                      ASAmmo.useName(unit, usingAmmo)));
            }
        }
        double base = info.damage();
        if (!physical && (reduction > 0)) {
            base = Math.max(0, ((base >= 1) ? (int) base : 0) - reduction);
            if (base <= 0) {
                report.add(ASMessages.getString("ASEngine.report.noDamageLeft", unit.name, tgt.name));
                return report;
            }
        }
        ov = Math.max(0, Math.min(ov, info.maxOv()));
        if ((shot != null) && shot.specialOnly()) {
            ov = 0;                                  // (only the special fires: no overheating)
        }
        if (!physical) {
            unit.fired = true;
            unit.ovUsed = ov;
        }
        String how = physical ? physicalName(unit) : ((info.arc() == ARC_TURRET)
              ? ASMessages.getString("ASEngine.turret") : "");
        if (info.arc() == ARC_INDIRECT) {
            Spot spot = bestSpotter(unit, tgt, b.index(tgt.position));
            spot.unit().spotRef = tgt.getId() + 1;      // it spots this target for the rest of the turn [p. 41]
            how = ASMessages.getString("ASEngine.indirectBy", spot.unit().name);
        }
        resolve(unit, tgt, info, ov, base, how, report);
        if ((shot == null) || !shot.specialOnly()) {
            narc(unit, tgt, info, report);
            emp(unit, tgt, info, report);
        }
        return report;
    }

    // --- alternate munitions [pp. 143-151] -----------------------------------------------------------

    /**
     * A weapon attack with alternate AC / LRM / SRM ammo: the attack with its new to-hit number and damage, the ammo
     * kind (ASAmmo.AC...; -1 = the ammo does nothing here, standard ammo), its type, whether only the special fires,
     * and the special's damage at that range.
     */
    public record AmmoShot(AttackInfo info, int kind, int type, boolean specialOnly, double special) {}

    /**
     * The attack att would make at tgt with this alternate ammo choice (ASAmmo.use) [pp. 143-151]. Alternate ammo
     * only changes a normal (front arc, direct) weapon attack in which the special fires (its damage at that range
     * is more than 0). With the whole weapon attack the ammo changes its damage by what the book says; with only the
     * special, the special's damage is the attack's damage (no overheating, no HT heat, nothing else fires).
     *
     * @return the changed attack; kind -1 if the ammo does nothing in this attack (standard ammo); null if an
     *       attack with only the special can't be made (out of its range, or it would do nothing at all)
     */
    public AmmoShot ammoShot(ASUnit att, ASUnit tgt, AttackInfo info, int use) {
        int kind = ASAmmo.useKind(use);
        boolean only = ASAmmo.useSpecialOnly(use);
        AmmoShot none = new AmmoShot(info, -1, 0, false, 0);
        if ((kind < 0) || (kind > ASAmmo.SRM) || (info == null)) {
            return none;
        }
        int type = ASAmmo.get(att.ammoNow(), kind);
        if ((kind == ASAmmo.LRM) && (type == ASAmmo.SEMI_GUIDED) && (info.arc() == ARC_INDIRECT)) {
            return semiGuidedIndirect(att, tgt, info, only);
        }
        if ((type == 0) || info.physical() || (info.arc() != ARC_FRONT)) {
            return only ? null : none;
        }
        int band = info.band();
        double s = att.specialAt(kind, band);
        if (s <= 0) {
            return only ? null : none;           // the special doesn't fire at this range
        }
        double d = only ? s : info.damage();
        int tn = info.tn();
        boolean noEffect = false;                // true = the ammo changes nothing against this target
        boolean ci = tgt.isConventionalInfantry();
        if (kind == ASAmmo.AC) {
            switch (type) {
                case ASAmmo.AP -> {
                    if (tgt.isInfantry()) {
                        noEffect = true;         // treated as standard AC fire against infantry [p. 146]
                    } else {
                        tn += 1;
                        d = only ? ((s >= 2) ? s - 1 : s) : ((s >= 2) ? d - 1 : d);    // AC -1, minimum 1
                    }
                }
                case ASAmmo.PRECISION -> {
                    if (tgt.moveIn < 10) {
                        noEffect = true;         // only against a target with a Move of 10" or more [p. 146]
                    } else if (only) {
                        tn -= 2;
                    } else {
                        d = whole(d) + 1;
                    }
                }
                case ASAmmo.AC_FLECHETTE -> {
                    if (only) {
                        d = ci ? 2 * s : Math.floor(s / 2);
                    } else {
                        d = ci ? whole(d) + whole(s) : whole(d) - Math.floor(s / 2);
                    }
                }
                case ASAmmo.FLAK -> noEffect = !flakTarget(tgt);   // (only on a near miss on an airborne unit)
                default -> noEffect = true;
            }
        } else {
            switch (type) {
                case ASAmmo.HEAT_SEEKING -> {
                    if (!tgt.usesHeat() || (tgt.heat < 1)) {
                        noEffect = true;         // only against an overheating unit [p. 149]
                    } else if (only) {
                        tn -= 2;
                    } else {
                        d = whole(d) + 1;
                    }
                }
                case ASAmmo.MAG_PULSE -> d = only ? 0 : whole(d) - whole(s);   // no damage; interference [p. 149]
                case ASAmmo.DEAD_FIRE -> {
                    int last = (kind == ASAmmo.LRM) ? 2 : 1;                     // the range it loses [p. 149]
                    if (band >= last) {
                        if (only) {
                            return null;
                        }
                        d = whole(d) - whole(s);
                    } else {
                        d = only ? whole(s) + 1 : whole(d) + 1;
                    }
                }
                case ASAmmo.LISTEN_KILL -> tn -= 1;
                case ASAmmo.SEMI_GUIDED -> {
                    if (!tgt.painted) {
                        noEffect = true;         // only against a target painted by a friendly TAG [p. 150]
                    } else if (only) {
                        tn -= 2;
                    } else {
                        d = whole(d) + 1;
                    }
                }
                case ASAmmo.ANTI_TSM -> d = whole(d) - 1 + (tgt.tsmTarget ? 2 : 0);
                case ASAmmo.SWARM, ASAmmo.SWARM_I -> { }                     // (only when it misses)
                case ASAmmo.INFERNO -> {
                    if (!tgt.usesHeat()) {
                        noEffect = true;         // standard damage against units without a heat scale [p. 149]
                    } else {
                        d = only ? 0 : whole(d) - whole(s);
                    }
                }
                case ASAmmo.TANDEM -> {
                    if (ci) {
                        d = Math.max(0, whole(d) - 1);
                    } else if (tgt.isInfantry()) {
                        noEffect = true;         // standard SRM fire against battle armor [p. 150]
                    }
                }
                default -> noEffect = true;
            }
        }
        if (noEffect) {
            if (!only) {
                return none;
            }
            d = s;
        }
        d = Math.max(0, d);
        if (only) {
            int tPos = board().index(tgt.position);
            d = att.hullDownDamage(d);
            d = sheltered(tgt, tPos) ? shelteredDamage(d, board().infantryAbsorption(tPos))
                  : shelteredDamage(d, board().absorption(tPos, false), tgt);
        }
        boolean otherEffect = (type == ASAmmo.MAG_PULSE) && !ci
              || ((kind == ASAmmo.SRM) && (type == ASAmmo.INFERNO) && tgt.usesHeat());
        if (((d <= 0) && !otherEffect) || (tn > 12)) {
            return null;
        }
        AttackInfo changed = new AttackInfo(info.target(), false, tn, band, d, only ? 0 : info.maxOv(), info.rear(),
              info.woods(), info.partial(), info.arc());
        return new AmmoShot(changed, kind, type, only, s);
    }

    /**
     * Semi-guided LRMs fired indirectly [p. 150] at a target painted by a friendly TAG this turn: +1 damage, or
     * (LRM only) the LRM's Long damage instead of the IF damage and -2 to hit.
     */
    private AmmoShot semiGuidedIndirect(ASUnit att, ASUnit tgt, AttackInfo info, boolean only) {
        if (!tgt.painted) {
            return only ? null : new AmmoShot(info, -1, 0, false, 0);
        }
        double lrmLong = att.specialAt(ASAmmo.LRM, 2);
        double d = only ? lrmLong : whole(info.damage()) + 1;
        int tn = info.tn() - (only ? 2 : 0);
        if (d <= 0) {
            return null;
        }
        AttackInfo changed = new AttackInfo(info.target(), false, tn, info.band(), d, 0, info.rear(), info.woods(),
              info.partial(), info.arc());
        return new AmmoShot(changed, ASAmmo.LRM, ASAmmo.SEMI_GUIDED, only, lrmLong);
    }

    // --- TAG painting and homing rounds [p. 47] ------------------------------------------------------

    /**
     * Can att paint tgt with its TAG (Short / Medium) or LTAG (Short)? A painting attack is an extra attack, rolled
     * like a weapon attack at the target (it needs a line of sight) [p. 47].
     *
     * @return the painting attack (its to-hit number), or null
     */
    public AttackInfo checkTag(ASUnit att, ASUnit tgt) {
        if ((tgt == null) || (att.position == null) || (tgt.position == null) || tgt.doomed || !tgt.alive()
              || (game.sideOf(tgt) == game.sideOf(att)) || !(att.has(F_TAG) || att.has(F_LTAG))) {
            return null;
        }
        ASBoard b = board();
        AttackInfo info;
        tagCheck = true;            // TAG is its own attack: it works even if the unit's weapons do no damage there
        try {
            info = attackCore(att, b.index(att.position), att.mode, att.facing, tgt, b.index(tgt.position),
                  tgt.mode, tgt.facing, false, false);
        } finally {
            tagCheck = false;
        }
        int maxBand = att.has(F_TAG) ? 1 : 0;
        if ((info == null) || (info.arc() == ARC_INDIRECT) || (info.band() > maxBand)) {
            return null;
        }
        return info;
    }

    /** A TAG / LTAG painting attack: a hit paints the target for the rest of the turn [p. 47]. */
    private void paint(ASUnit unit, ASUnit tgt, List<String> report) {
        AttackInfo info = checkTag(unit, tgt);
        if (info == null) {
            report.add(ASMessages.getString("ASEngine.report.noTag", unit.name));
            return;
        }
        int roll = roll2d6();
        boolean hit = roll >= info.tn();
        report.add(ASMessages.getString("ASEngine.report.tag", unit.name, tgt.name, info.tn(), roll,
              ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss")));
        if (hit) {
            tgt.painted = true;
        }
    }

    /**
     * Homing rounds (Copperhead, homing Arrow IV) fired this turn come down at the end of the Combat Phase
     * [pp. 47, 145]: each strikes a unit painted by the firing side's TAG this turn within 42" of its point of
     * impact (the targeted unit if it is painted, otherwise the painted unit nearest the point) on a 4+, with no
     * modifiers and no area of effect; nothing painted, or a 3 or less, and it misses without scatter.
     * Copperhead: Long Tom 3, Sniper 2, Thumper 1 damage; homing Arrow IV: the Arrow IV's damage.
     */
    public List<String> resolveHoming() {
        List<String> report = new ArrayList<>();
        ASBoard b = board();
        for (ASUnit att : game.getUnits()) {
            if ((att.homingShots == null) || att.homingShots.isEmpty()) {
                continue;
            }
            for (int[] shotInfo : att.homingShots) {
                int type = shotInfo[0];
                int key = shotInfo[2];
                int poi = shotInfo[3];
                String name = ASMessages.getString("ASEngine.art." + type) + " ("
                      + ASAmmo.typeName(ASAmmo.ART, shotInfo[1]) + ")";
                ASUnit pick = null;
                int best = Integer.MAX_VALUE;
                for (ASUnit u : game.getUnits()) {
                    if (!u.painted || !u.alive() || u.doomed || u.aboard() || u.airborne || (u.position == null)
                          || (game.sideOf(u) == game.sideOf(att))) {
                        continue;
                    }
                    int d = b.distance(poi, b.index(u.position));
                    if (d > 21) {
                        continue;
                    }
                    int score = (u.getId() == key) ? -1 : d;
                    if (score < best) {
                        best = score;
                        pick = u;
                    }
                }
                if (pick == null) {
                    report.add(ASMessages.getString("ASEngine.report.homingNone", att.name, name));
                    continue;
                }
                int roll = roll2d6();
                boolean hit = roll >= 4;
                report.add(ASMessages.getString("ASEngine.report.homing", att.name, name, pick.name, roll,
                      ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss")));
                if (!hit) {
                    continue;
                }
                int dmg;
                if (shotInfo[1] == ASAmmo.COPPERHEAD) {
                    dmg = (type == 10) ? 3 : ((type == 9) ? 2 : 1);      // Long Tom / Sniper / Thumper
                } else {
                    dmg = ART_TABLE[type][0] / 2;
                }
                int pPos = b.index(pick.position);
                double left = sheltered(pick, pPos) ? shelteredDamage(dmg, b.infantryAbsorption(pPos))
                      : shelteredDamage(dmg, b.absorption(pPos, false), pick);
                hit(pick, armorDamage(att, pick, (int) left, ARM_AREA, null, report), att, false, report);
                buildingAbsorbs(pick, report);
            }
            att.homingShots.clear();
        }
        return report;
    }

    /** Whole damage points (a "0*" counts as 0 when ammo adds or takes away points). */
    private static double whole(double d) {
        return (d >= 1) ? Math.floor(d) : 0;
    }

    /** What alternate ammo does after its attack hits (crits, heat, interference) [pp. 146-150]. */
    private void ammoHit(ASUnit unit, ASUnit tgt, List<String> report) {
        int kind = shot.kind();
        int type = shot.type();
        boolean ap = (kind == ASAmmo.AC) && (type == ASAmmo.AP);
        boolean tandem = (kind == ASAmmo.SRM) && (type == ASAmmo.TANDEM);
        if ((ap || tandem) && !tgt.isInfantry() && !tgt.doomed) {
            if (tgt.hasKind(K_ABA)) {
                report.add(ASMessages.getString("ASEngine.report.ammoAblative", tgt.name));
            } else {
                int roll = roll2d6();        // armor-piercing / tandem-charge: 2d6, 10+ = a critical hit roll
                report.add(ASMessages.getString("ASEngine.report.ammoCritCheck", tgt.name, roll));
                if (roll >= 10) {
                    critical(tgt, unit, report);
                }
            }
        }
        if ((type == ASAmmo.ANTI_TSM) && (kind != ASAmmo.AC) && tgt.tsmTarget && !tgt.doomed) {
            report.add(ASMessages.getString("ASEngine.report.antiTsm", tgt.name));
            critical(tgt, unit, report);
        }
        if ((type == ASAmmo.MAG_PULSE) && (kind != ASAmmo.AC) && !tgt.isConventionalInfantry() && !tgt.doomed) {
            tgt.empPending = Math.max(tgt.empPending, 1);
            report.add(ASMessages.getString("ASEngine.report.magPulse", tgt.name));
        }
        if ((kind == ASAmmo.SRM) && (type == ASAmmo.INFERNO) && (tgt.position != null)) {
            fire().tryStart(board().index(tgt.position), true, 0, true, report);   // inferno sets fires [p. 166]
        }
        if ((kind == ASAmmo.SRM) && (type == ASAmmo.INFERNO) && tgt.usesHeat()) {
            int heat = Math.min(2 - tgt.infernoHeat, (int) shot.special());
            if (heat > 0) {
                if (tgt.has(F_FR)) {
                    report.add(ASMessages.getString("ASEngine.report.fireResistant", tgt.name));
                } else {
                    tgt.infernoHeat += heat;
                    tgt.incomingHeat += heat;
                    report.add(ASMessages.getString("ASEngine.report.inferno", tgt.name, heat));
                }
            }
        }
    }

    /**
     * Swarm / swarm-I LRMs [p. 150]: a missed attack goes on to a random other unit within 2" of the target (swarm-I:
     * only enemies), with a new roll; a hit deals the LRM damage only. Tried unit by unit until one is hit.
     */
    private void swarm(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        if ((shot.kind() != ASAmmo.LRM) || ((shot.type() != ASAmmo.SWARM) && (shot.type() != ASAmmo.SWARM_I))
              || (tgt.position == null)) {
            return;
        }
        ASBoard b = board();
        int tPos = b.index(tgt.position);
        List<ASUnit> near = new ArrayList<>();
        for (ASUnit u : game.getUnits()) {
            if ((u == tgt) || (u == unit) || !u.alive() || u.doomed || u.aboard() || (u.position == null)
                  || (b.distance(tPos, b.index(u.position)) > 1)) {
                continue;
            }
            if ((shot.type() == ASAmmo.SWARM_I) && (game.sideOf(u) == game.sideOf(unit))) {
                continue;
            }
            near.add(u);
        }
        while (!near.isEmpty()) {
            int pick = 0;
            if (near.size() > 1) {
                int n = Math.min(near.size(), 6);
                int die;
                do {
                    die = d6.getAsInt();
                } while (die > n);
                pick = die - 1;
            }
            ASUnit next = near.remove(pick);
            AttackInfo again = attackCore(unit, b.index(unit.position), unit.mode, unit.facing, next,
                  b.index(next.position), next.mode, next.facing, false, false);
            if ((again == null) || (again.arc() != ARC_FRONT)) {
                report.add(ASMessages.getString("ASEngine.report.swarmNoShot", next.name));
                continue;
            }
            double dmg = unit.specialAt(ASAmmo.LRM, again.band());
            if (dmg <= 0) {
                report.add(ASMessages.getString("ASEngine.report.swarmNoShot", next.name));
                continue;
            }
            int roll = roll2d6();
            boolean hit = roll >= again.tn();
            report.add(ASMessages.getString("ASEngine.report.swarm", unit.name, next.name, again.tn(), roll,
                  ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss")));
            if (!hit) {
                continue;
            }
            if (dmg == 0.5) {
                dmg = (d6.getAsInt() >= (rules().multipleDamageRolls ? 5 : 4)) ? 1 : 0;
            }
            int damage = (int) dmg;
            if (damage > 0) {
                damage = reducedDamage(unit, next, false, damage, report);
                damage = armorDamage(unit, next, damage, ARM_WEAPON, again, report);
            }
            hit(next, damage, unit, roll == 12, report);
            buildingAbsorbs(next, report);
            return;
        }
    }

    /**
     * Alternate Narc / iNarc pods [p. 148], fired with the weapon attack instead of beacons: every pod rolls at the
     * same to-hit number. Explosive: 1 damage for every 2 pods that hit. Haywire (iNarc): a hit gives the target +1
     * to its weapon attacks and keeps it from spotting for indirect fire through the next turn.
     */
    private void narcPods(ASUnit unit, ASUnit tgt, AttackInfo info, int pods, List<String> report) {
        int hits = 0;
        for (int k = 0; k < unit.narcCount(); k++) {
            int roll = roll2d6();
            boolean stuck = roll >= info.tn();
            report.add(ASMessages.getString("ASEngine.report.narcPod", unit.name, tgt.name,
                  ASAmmo.typeName(ASAmmo.NARC, pods), info.tn(), roll,
                  ASMessages.getString(stuck ? "ASEngine.report.hit" : "ASEngine.report.miss")));
            hits += stuck ? 1 : 0;
            if (stuck && (pods == ASAmmo.HAYWIRE)) {
                break;
            }
        }
        if (hits == 0) {
            return;
        }
        if (pods == ASAmmo.EXPLOSIVE) {
            int damage = hits / 2;
            report.add(ASMessages.getString("ASEngine.report.explosivePods", tgt.name, damage));
            if (damage > 0) {
                hit(tgt, armorDamage(unit, tgt, damage, ARM_WEAPON, info, report), unit, false, report);
            }
        } else if (pods == ASAmmo.HAYWIRE) {
            tgt.empPending = Math.max(tgt.empPending, 1);
            tgt.haywirePending = true;
            report.add(ASMessages.getString("ASEngine.report.haywire", tgt.name));
        }
    }

    /** "physical attack", or "anti-'Mech attack" for infantry. */
    private static String physicalName(ASUnit unit) {
        return ASMessages.getString(unit.isInfantry() ? "ASEngine.antiMekAttack" : "ASEngine.physicalAttack");
    }

    /** Rolls one attack and deals its damage. how = "", "turret", "rear weapons" or "physical attack". */
    private void resolve(ASUnit unit, ASUnit tgt, AttackInfo info, int ov, double baseDamage, String how,
          List<String> report) {
        boolean physical = info.physical();
        String kind = physical ? physicalName(unit)
              : ASMessages.getString("ASEngine.report.bandShort", "SML".charAt(info.band())) + (how.isEmpty() ? ""
              : ", " + how);
        String overheatText = (ov > 0) ? ASMessages.getString("ASEngine.report.overheat", ov) : "";
        if (rules().multipleAttackRolls && !physical && (baseDamage >= 1) && (shot == null)) {
            resolveMultiple(unit, tgt, info, ov, (int) baseDamage, kind, overheatText, report);
            return;
        }
        int roll = roll2d6();
        boolean hit = roll >= info.tn();
        String result = ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss");
        report.add(ASMessages.getString("ASEngine.report.attack", unit.name, tgt.name, kind, info.tn(), overheatText,
              roll, result));
        if (fire().on() && (tgt.position != null)) {
            int tHex = board().index(tgt.position);
            int htMod = unit.has(F_HT) ? -2 : 0;
            if (!hit && !physical && (info.arc() == ARC_INDIRECT)) {
                fire().tryStart(tHex, false, 1 + htMod, false, report);   // a missed indirect attack [p. 166]
            } else if (!physical && sheltered(tgt, tHex)) {
                fire().tryStart(tHex, false, htMod, false, report);       // an attack on a unit in a building
            }
        }
        if (!hit) {
            flak(unit, tgt, info, roll, report);
            if (isMain(info)) {
                swarm(unit, tgt, info, report);
            }
            return;
        }
        double dmg = baseDamage;
        if (dmg == 0.5) {
            // 0* = 1 point on a 4+ [p. 48] (also with Multiple Attack Rolls); 5+ with Multiple Damage Rolls [p. 175]
            int needed = rules().multipleDamageRolls ? 5 : 4;
            dmg = (d6.getAsInt() >= needed) ? 1 : 0;
        }
        int damage = (int) dmg;
        if (damage > 0) {
            damage += ov + bonusDamage(unit, tgt, info, report);
            if (rules().multipleDamageRolls && !physical && (baseDamage >= 1)) {
                damage = multipleDamage(damage, report);
            }
        }
        damage += heatAsDamage(unit, tgt, info, report);
        if (damage > 0) {
            damage = reducedDamage(unit, tgt, physical, damage, report);
            damage = armorDamage(unit, tgt, damage, physical ? ARM_PHYSICAL : ARM_WEAPON, info, report);
        }
        hit(tgt, damage, unit, roll == 12, report);
        boolean heated = addHeat(unit, tgt, info, report);
        if (physical && unit.isInfantry() && ((damage > 0) || heated) && !tgt.doomed && !tgt.isInfantry()) {
            // anti-'Mech attack: one critical hit roll even with armor left [pp. 46, 49]
            report.add(ASMessages.getString("ASEngine.report.antiMekCritical", tgt.name));
            critical(tgt, unit, report);
        }
        if (isMain(info)) {
            ammoHit(unit, tgt, report);
        }
        buildingAbsorbs(tgt, report);
    }

    /** True if this is the attack the alternate ammo is used for (not the REAR attack made with it). */
    private boolean isMain(AttackInfo info) {
        return (shot != null) && (shot.info() == info);
    }

    /**
     * Flak (FLK#/#/#): a weapon attack that misses an airborne VTOL or WiGE by 2 or less still deals the FLK damage at
     * that range [p. 78] ("0*": 1 point on a 4+, as for a hit).
     */
    private void flak(ASUnit unit, ASUnit tgt, AttackInfo info, int roll, List<String> report) {
        if (info.physical() || (info.arc() != ARC_FRONT) || !flakTarget(tgt) || (roll < info.tn() - 2)) {
            return;
        }
        double dmg = unit.flakAt(info.band());
        if (isMain(info) && (shot.kind() == ASAmmo.AC) && (shot.type() == ASAmmo.FLAK)) {
            dmg = Math.max(dmg, unit.specialAt(ASAmmo.AC, info.band()));     // flak AC ammo [p. 146]
        }
        if (dmg <= 0) {
            return;
        }
        if (dmg == 0.5) {
            dmg = (d6.getAsInt() >= (rules().multipleDamageRolls ? 5 : 4)) ? 1 : 0;
        }
        int damage = (int) dmg;
        report.add(ASMessages.getString("ASEngine.report.flak", unit.name, tgt.name, damage));
        if (damage > 0) {
            int dealt = reducedDamage(unit, tgt, false, damage, report);
            hit(tgt, armorDamage(unit, tgt, dealt, ARM_FLAK, info, report), unit, false, report);
        }
    }

    /**
     * Narc / iNarc beacons [p. 78]: after a weapon attack (front arc, not indirect) at Short range (CNARC) or up to
     * Medium (SNARC, INARC), each beacon rolls to hit with the same to-hit number until one sticks. A unit hit takes
     * +1 damage from IF, LRM and SRM attacks for the rest of the game.
     */
    private void narc(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        int pods = (ASAmmo.useKind(usingAmmo) == ASAmmo.NARC) ? ASAmmo.get(unit.ammoNow(), ASAmmo.NARC) : 0;
        if ((pods != 0) && (unit.narcCount() > 0) && !info.physical() && (info.arc() == ARC_FRONT)
              && (info.band() <= unit.narcBand()) && !tgt.doomed) {
            narcPods(unit, tgt, info, pods, report);
            return;
        }
        if ((unit.narcCount() == 0) || info.physical() || (info.arc() != ARC_FRONT) || (info.band() > unit.narcBand())
              || tgt.narced || tgt.doomed) {
            return;
        }
        for (int k = 0; k < unit.narcCount(); k++) {
            int roll = roll2d6();
            boolean stuck = roll >= info.tn();
            report.add(ASMessages.getString("ASEngine.report.narc", unit.name, tgt.name, info.tn(), roll,
                  ASMessages.getString(stuck ? "ASEngine.report.hit" : "ASEngine.report.miss")));
            if (stuck) {
                tgt.narced = true;
                return;
            }
        }
    }

    /** Can a taser (true) or TSEMP (false) affect this target at all [pp. 90-91]? */
    public static boolean empTarget(ASUnit tgt, boolean taser) {
        if (tgt.isConventionalInfantry() || (taser && ((tgt.kind & K_LG) != 0)) || (taser && tgt.hasKind(K_ABA))) {
            return false;                        // (tasers: not Large units; ablative armor ignores them)
        }
        return true;
    }

    /** True if the unit's tasers / TSEMPs fire along with this attack (front arc, in their range, target affected). */
    public boolean empShots(ASUnit att, ASUnit tgt, AttackInfo info) {
        if (info.physical() || (info.arc() != ARC_FRONT) || tgt.shutdown || (tgt.empPending == 2) || tgt.doomed) {
            return false;
        }
        boolean taser = (info.band() == 0) && ((att.mtas() > 0) || (att.btasLeft() > 0)) && empTarget(tgt, true);
        boolean tsemp = (info.band() <= 1) && ((att.tsemp() > 0) || (att.tsempOneShotsLeft() > 0))
              && empTarget(tgt, false);
        return taser || tsemp;
    }

    /**
     * Tasers and TSEMPs [pp. 90-91]: after a weapon attack (front arc, not indirect), each taser (Short) and TSEMP
     * (Short / Medium) rolls at the same to-hit number; one-shot weapons (BTAS, TSEMP-O) only while they last.
     * A hit: 2d6 (taser: -2 battle armor taser, -2 'Mech target, +2 battle armor target; TSEMP: -1 'Mech, -2 Large,
     * +2 support vehicle), 8+ = shut down, otherwise +1 to its attacks - from the End Phase through the next turn.
     */
    private void emp(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        if (info.physical() || (info.arc() != ARC_FRONT) || holdingEmp) {
            return;
        }
        for (int k = 0; k < 4; k++) {
            boolean taser = k < 2;
            boolean oneShot = (k % 2) == 1;
            int shots = switch (k) {
                case 0 -> unit.mtas();
                case 1 -> unit.btasLeft();
                case 2 -> unit.tsemp();
                default -> unit.tsempOneShotsLeft();
            };
            if (info.band() > (taser ? 0 : 1)) {
                continue;
            }
            for (int s = 0; s < shots; s++) {
                if (tgt.shutdown || (tgt.empPending == 2) || tgt.doomed || !empTarget(tgt, taser)) {
                    return;
                }
                if (oneShot) {
                    unit.oneShotsUsed += taser ? 1 : (1 << 8);
                }
                int roll = roll2d6();
                boolean hit = roll >= info.tn();
                String what = ASMessages.getString(taser ? "ASEngine.taser" : "ASEngine.tsemp");
                report.add(ASMessages.getString("ASEngine.report.emp", unit.name, what, tgt.name, info.tn(), roll,
                      ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss")));
                if (!hit) {
                    continue;
                }
                int effect = roll2d6();
                if (taser) {
                    effect += (oneShot ? -2 : 0) + (tgt.usesHeat() ? -2 : 0) + (tgt.isBattleArmor() ? 2 : 0);
                } else {
                    effect += (tgt.usesHeat() ? -1 : 0) + (((tgt.kind & K_LG) != 0) ? -2 : 0)
                          + (tgt.hasKind(K_SUPPORT) ? 2 : 0);
                }
                boolean shut = effect >= 8;
                tgt.empPending = shut ? 2 : Math.max(tgt.empPending, 1);
                report.add(ASMessages.getString(shut ? "ASEngine.report.empShut" : "ASEngine.report.empInterference",
                      tgt.name, effect));
            }
        }
    }

    /**
     * A booby trap [p. 84], instead of any attack: the unit blows itself up; every unit on the ground in its hex and
     * the hexes next to it takes Size x half its Move (in inches) as area-effect damage.
     */
    public List<String> boobyTrap(ASUnit unit) {
        List<String> report = new ArrayList<>();
        unit.acted = true;
        if (!unit.hasKind(K_BT) || !unit.alive() || unit.doomed || (unit.position == null) || unit.aboard()) {
            return report;
        }
        ASBoard b = board();
        int pos = b.index(unit.position);
        int dmg = unit.size * (unit.baseMove / 2);
        report.add(ASMessages.getString("ASEngine.report.boobyTrap", unit.name, dmg));
        unit.doomed = true;
        for (ASUnit u : game.getUnits()) {
            if ((u == unit) || !u.alive() || u.doomed || u.aboard() || u.airborne || (u.position == null)
                  || (b.distance(pos, b.index(u.position)) > 1)) {
                continue;
            }
            hit(u, armorDamage(unit, u, dmg, ARM_AREA, null, report), unit, false, report);
        }
        return report;
    }

    /** What the tasers / TSEMPs do with this attack, for the to-hit window (null = nothing). */
    private String empNote(ASUnit att, ASUnit tgt, boolean physical, int arc, int band) {
        if (physical || (arc != ARC_FRONT) || (band < 0)) {
            return null;
        }
        var info = new AttackInfo(tgt.getId(), false, 0, band, 0, 0, false, false, false, ARC_FRONT);
        return empShots(att, tgt, info) ? ASMessages.getString("ASEngine.mod.empShots") : null;
    }

    /**
     * The multiple attack rolls option: one 2d6 to-hit roll for every point of damage the attack can deal (overheat
     * and the other bonuses included); each roll that makes the to-hit number deals 1 point.
     */
    private void resolveMultiple(ASUnit unit, ASUnit tgt, AttackInfo info, int ov, int baseDamage, String kind,
          String overheatText, List<String> report) {
        List<String> bonusLines = new ArrayList<>();
        int points = baseDamage + ov + bonusDamage(unit, tgt, info, bonusLines);
        List<String> rolls = new ArrayList<>();
        int hits = 0;
        boolean natural12 = false;
        for (int i = 0; i < points; i++) {
            int roll = roll2d6();
            rolls.add(String.valueOf(roll));
            if (roll >= info.tn()) {
                hits++;
                natural12 |= (roll == 12);
            }
        }
        report.add(ASMessages.getString("ASEngine.report.attackMulti", unit.name, tgt.name, kind, info.tn(),
              overheatText, points, String.join(", ", rolls), hits));
        if (hits == 0) {
            return;
        }
        report.addAll(bonusLines);
        int damage = reducedDamage(unit, tgt, info.physical(), hits + heatAsDamage(unit, tgt, info, report), report);
        damage = armorDamage(unit, tgt, damage, ARM_WEAPON, info, report);
        hit(tgt, damage, unit, natural12, report);
        buildingAbsorbs(tgt, report);
        addHeat(unit, tgt, info, report);
    }

    /**
     * Variable Damage - Multiple Damage Rolls [p. 175]: 1d6 for each point, 3+ = 1 point; a hit always deals at
     * least 1.
     */
    private int multipleDamage(int points, List<String> report) {
        List<String> dice = new ArrayList<>();
        int dealt = 0;
        for (int i = 0; i < points; i++) {
            int die = d6.getAsInt();
            dice.add(String.valueOf(die));
            if (die >= 3) {
                dealt++;
            }
        }
        dealt = Math.max(1, dealt);
        report.add(ASMessages.getString("ASEngine.report.damageDice", String.join(", ", dice), dealt, points));
        return dealt;
    }

    /** Extra damage for a rear attack, a Narc beacon and TSM / industrial TSM physical attacks [pp. 78-79]. */
    private int bonusDamage(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        int bonus = info.rear() ? rules().rearDamageBonus : 0;
        boolean missileAmmo = isMain(info) && ((shot.kind() == ASAmmo.LRM) || (shot.kind() == ASAmmo.SRM));
        if (narcBonus(unit, tgt, info) && !missileAmmo) {
            bonus += 1;                          // Narc / iNarc beacon on the target [p. 78]
            report.add(ASMessages.getString("ASEngine.report.narcDamage", tgt.name));
        }
        if (info.physical() && ((unit.has(F_TSM) && (unit.heat >= 1)) || unit.has(F_ITSM))) {
            bonus += 1;                          // TSM (running hot) / industrial TSM [pp. 78-79]
            report.add(ASMessages.getString(unit.has(F_ITSM) ? "ASEngine.report.itsmDamage"
                  : "ASEngine.report.tsmDamage"));
        }
        return bonus;
    }

    /** Damage after AMS and shields [p. 76]. */
    private int reducedDamage(ASUnit unit, ASUnit tgt, boolean physical, int damage, List<String> report) {
        boolean fromFront = tgt.isInfantry() || !board().inRearArc(board().index(tgt.position), tgt.facing,
              board().index(unit.position));
        if (!physical && tgt.has(F_AMS) && unit.has(F_MISSILE) && (fromFront || tgt.has(F_TUR)) && (damage > 1)) {
            damage -= 1;                         // AMS: -1 (to a minimum of 1) vs missile units, front arc [p. 76]
            report.add(ASMessages.getString("ASEngine.report.ams", tgt.name));
        }
        if (tgt.has(F_SHLD)) {
            damage -= 1;                         // shield: -1 (to a minimum of 0) [p. 76]
            report.add(ASMessages.getString("ASEngine.report.shield", tgt.name));
        }
        return damage;
    }

    /**
     * The HT heat an attack brings: a normal (front) weapon attack's at its range, an anti-'Mech attack's at Short
     * range [p. 46]; none for other physical, turret and rear attacks [p. 78].
     */
    private static int attackHeat(ASUnit unit, AttackInfo info) {
        if (info.physical()) {
            return unit.isInfantry() ? unit.heatAt(0) : 0;
        }
        return (info.arc() == ARC_FRONT) ? unit.heatAt(info.band()) : 0;
    }

    /** HT against a unit without a heat scale (vehicles...): the heat is added to the damage instead [p. 78]. */
    private int heatAsDamage(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        if (tgt.usesHeat() || (isMain(info) && shot.specialOnly())) {
            return 0;
        }
        int heat = reflected(tgt, attackHeat(unit, info));
        if (heat > 0) {
            report.add(ASMessages.getString("ASEngine.report.heatAsDamage", heat, tgt.name));
        }
        return heat;
    }

    /** HT heat from the normal (front) attack [p. 78]. Returns true if heat was added. */
    private boolean addHeat(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        if (tgt.usesHeat() && !(isMain(info) && shot.specialOnly())) {
            int heat = reflected(tgt, attackHeat(unit, info));
            if ((heat != 0) && tgt.has(F_FR)) {
                report.add(ASMessages.getString("ASEngine.report.fireResistant", tgt.name));
            } else if (heat != 0) {
                tgt.incomingHeat += heat;
                report.add(ASMessages.getString("ASEngine.report.heatComing", tgt.name, heat));
                return true;
            }
        }
        return false;
    }

    // --- damage and crits [pp. 48-50] ---------------------------------------------------------------

    /**
     * The damage of a hit: on a unit carrying battle armor outside (MEC / XMEC), 1d6 first - on 5-6 the battle armor
     * takes it, and what it can't take goes on to the carrier [p. 48].
     */
    private void hit(ASUnit tgt, int amount, ASUnit source, boolean natural12, List<String> report) {
        ASUnit rider = (amount > 0) ? externalRider(tgt) : null;
        if (rider != null) {
            int die = d6.getAsInt();
            if (die >= 5) {
                int toRider = Math.min(amount, rider.armor + rider.structure);
                report.add(ASMessages.getString("ASEngine.report.riderHit", die, rider.name));
                damage(rider, toRider, source, false, true, report);
                damage(tgt, amount - toRider, source, natural12, true, report);
                return;
            }
            report.add(ASMessages.getString("ASEngine.report.riderMissed", die, tgt.name));
        }
        damage(tgt, amount, source, natural12, true, report);
    }

    /** Deals damage to a unit (armor first, then structure), with critical hit chances and destruction. */
    public void damage(ASUnit tgt, int amount, ASUnit source, boolean natural12, boolean canCrit,
          List<String> report) {
        if (amount <= 0) {
            return;
        }
        if (natural12 && canCrit) {
            report.add(ASMessages.getString("ASEngine.report.natural12"));
            critical(tgt, source, report);
        }
        int toArmor = Math.min(tgt.armor, amount);
        tgt.armor -= toArmor;
        int toStruct = Math.min(tgt.structure, amount - toArmor);
        tgt.structure -= toStruct;
        int leftOver = amount - toArmor - toStruct;
        tgt.damageTaken += toArmor + toStruct;
        if (source != null) {
            source.damageDealt += toArmor + toStruct;
        }
        report.add(ASMessages.getString("ASEngine.report.takes", tgt.name, amount, tgt.armor, tgt.structure));
        boolean dies = (leftOver > 0) || ((toStruct > 0) && (tgt.structure <= 0));
        int breach = (rules().env != null) ? rules().env.hullBreachRoll() : 0;
        if ((breach > 0) && !dies && !tgt.doomed && !tgt.isInfantry()) {
            int roll = roll2d6();                       // vacuum / trace atmosphere: hull breach [p. 61]
            report.add(ASMessages.getString(roll >= breach ? "ASEngine.report.breach" : "ASEngine.report.noBreach",
                  tgt.name, breach, roll));
            if (roll >= breach) {
                critical(tgt, source, report);
            }
        }
        if (dies) {
            if (!tgt.doomed) {
                tgt.doomed = true;
                if (source != null) {
                    source.kills++;
                }
                report.add(ASMessages.getString("ASEngine.report.destroyed", tgt.name));
            }
            return;
        }
        if (!canCrit) {
            return;
        }
        if (toStruct > 0) {
            critical(tgt, source, report);
            if (tgt.has(F_BAR)) {
                critical(tgt, source, report);
            }
        } else if (tgt.has(F_BAR)) {
            critical(tgt, source, report);
        }
        if (tgt.isVehicle()) {
            motiveDamage(tgt, report);
        }
    }

    /**
     * Motive Systems Damage Table [p. 50]: a vehicle that took damage rolls 2d6 (+1 wheeled / hover, +2 VTOL / WiGE);
     * the effect waits for the End Phase like a critical hit.
     *
     * @param tgt    the vehicle
     * @param report the battle log lines
     */
    public void motiveDamage(ASUnit tgt, List<String> report) {
        if (tgt.doomed) {
            return;
        }
        int mod = switch (tgt.motive) {
            case MOT_WHEELED, MOT_HOVER -> 1;
            case MOT_VTOL, MOT_WIGE -> 2;
            default -> 0;
        };
        int rolled = roll2d6();
        int roll = rolled + mod;
        int effect = (roll >= 12) ? C_MOTIVE_IMMOBILE : (roll == 11) ? C_MOTIVE_HALF : (roll >= 9) ? C_MOTIVE_2 : 0;
        if (effect != 0) {
            tgt.pendingCrits.add(effect);
        }
        String what = ASMessages.getString((effect == 0) ? "ASEngine.motive.none" : "ASEngine.motive." + effect);
        report.add(ASMessages.getString("ASEngine.report.motive", tgt.name, rolled,
              (mod > 0) ? " +" + mod : "", what));
    }

    /** Rolls on the critical hit table for a unit; the effect waits for the End Phase. */
    public void critical(ASUnit tgt, List<String> report) {
        critical(tgt, null, report);
    }

    /**
     * A critical hit roll; source (or null) is the attacker: re-engineered lasers make critical-resistant only -1.
     * Impact-resistant armor +1 and reflective armor +2 to the roll; above 12 is an engine hit [pp. 86-88].
     */
    public void critical(ASUnit tgt, ASUnit source, List<String> report) {
        if (tgt.doomed || tgt.isInfantry()) {
            return;                              // infantry and battle armor take no critical hits [p. 49]
        }
        if (tgt.has(F_ARM) && !tgt.armUsed) {
            tgt.armUsed = true;
            report.add(ASMessages.getString("ASEngine.report.armoredComponents", tgt.name));
            return;
        }
        int roll = roll2d6();
        int rolled = roll;
        if (tgt.has(F_CR)) {
            // critical-resistant [p. 86]: 1 or less = no critical (re-engineered lasers: only -1 [p. 88])
            roll -= ((source != null) && source.hasKind(K_REL)) ? 1 : 2;
        }
        roll += (tgt.hasKind(K_IRA) ? 1 : 0) + (tgt.hasKind(K_RFA) ? 2 : 0);
        int modified = roll;
        if (roll > 12) {
            roll = tgt.isProtoMek() ? 12 : 13;   // impact-resistant / reflective armor: above 12 = engine hit
        }
        int effect = tgt.isProtoMek() ? switch (roll) {
            case 2, 3, 11, 12 -> C_WEAPON;       // ProtoMech column [p. 49]
            case 4 -> C_FC;
            case 5, 7, 9 -> C_MP;
            case 10 -> C_DESTROYED;
            default -> 0;
        } : tgt.isVehicle() ? switch (roll) {
            case 2 -> C_AMMO;                    // Determining Critical Hits Table, vehicle column [p. 50]
            case 3 -> C_STUNNED;
            case 4, 5 -> C_FC;
            case 9, 10 -> C_WEAPON;
            case 11 -> C_CREW_KILLED;
            case 12, 13 -> C_ENGINE;
            default -> 0;
        } : switch (roll) {
            case 2 -> C_AMMO;
            case 3, 11, 13 -> C_ENGINE;
            case 4, 10 -> C_FC;
            case 6, 8 -> C_WEAPON;
            case 7 -> C_MP;
            case 12 -> C_DESTROYED;
            default -> 0;
        };
        String cr = (rolled != modified)
              ? ASMessages.getString("ASEngine.report.critModified", signed(modified - rolled)) : "";
        if (effect != 0) {
            tgt.pendingCrits.add(effect);
            String[] names = { "", "ammo", "engine", "fireControl", "weapon", "mp", "destroyed", "stunned",
                  "crewKilled" };
            report.add(ASMessages.getString("ASEngine.report.critical", tgt.name, rolled, cr,
                  ASMessages.getString("ASEngine.crit." + names[effect])));
        } else {
            // (the roll is shown even when it does nothing, so you can see it was made)
            report.add(ASMessages.getString("ASEngine.report.criticalNone", tgt.name, rolled, cr));
        }
    }

    /** How special armor takes a hit [pp. 82-91]: a weapon attack, a physical attack, an area attack or flak. */
    public static final int ARM_WEAPON = 0, ARM_PHYSICAL = 1, ARM_AREA = 2, ARM_FLAK = 3;

    /**
     * The damage a hit really does to a unit with special armor [pp. 82-91]:
     * reflective (RFA) - energy (ENE) attackers half (round down, at least 1), physical / area / flak double, other
     * attacks -1 (at least 1), re-engineered lasers (REL) ignore the reductions; reactive (RCA) - area / flak half
     * (at least 1), IF / LRM / SRM attackers -half their LRM or SRM value (round up; indirect: the IF value);
     * ballistic-reinforced (BRA) - AC / IATM / IF / LRM / SRM attackers half (the loss rounded up);
     * impact-resistant (IRA) - physical -1 (at least 1).
     *
     * @param att  the attacker (null for a unit's own charge / DFA damage)
     * @param how  ARM_WEAPON, ARM_PHYSICAL, ARM_AREA or ARM_FLAK
     * @param info the attack (null for area attacks and own damage)
     *
     * @return the damage dealt
     */
    public int armorDamage(ASUnit att, ASUnit tgt, int d, int how, AttackInfo info, List<String> report) {
        if (d <= 0) {
            return d;
        }
        int before = d;
        String what = null;
        if (tgt.hasKind(K_RFA)) {
            what = "RFA";
            if ((how == ARM_PHYSICAL) || (how == ARM_AREA) || (how == ARM_FLAK)) {
                d *= 2;
            } else if (!att.hasKind(K_REL)) {
                d = att.has(F_ENE) ? Math.max(1, d / 2) : Math.max(1, d - 1);
            }
        }
        if (tgt.hasKind(K_RCA)) {
            what = "RCA";
            if ((how == ARM_AREA) || (how == ARM_FLAK)) {
                d = Math.max(1, d / 2);
            } else if ((how == ARM_WEAPON) && att.has(F_MISSILE)) {
                double v = (info.arc() == ARC_INDIRECT) ? att.indirectDamage() : att.missileAt(info.band());
                int cut = (((v >= 1) ? (int) v : 0) + 1) / 2;
                d = (cut > 0) ? Math.max(1, d - cut) : d;
            }
        }
        if (tgt.hasKind(K_BRA) && (how == ARM_WEAPON) && (att.has(F_MISSILE) || att.hasKind(K_ACI))) {
            what = "BRA";
            d -= (d + 1) / 2;
        }
        if (tgt.hasKind(K_IRA) && (how == ARM_PHYSICAL)) {
            what = "IRA";
            d = Math.max(1, d - 1);
        }
        if (d != before) {
            report.add(ASMessages.getString("ASEngine.report.armor", tgt.name,
                  ASMessages.getString("ASEngine.armor." + what), before, d));
        }
        return d;
    }

    /** What the target's special armor does to this attack, for the to-hit window (null = nothing). */
    private String armorNote(ASUnit att, ASUnit tgt, boolean physical) {
        if (tgt.hasKind(K_RFA)) {
            String energy = att.has(F_ENE) ? "ASEngine.mod.rfaHalf" : "ASEngine.mod.rfaMinus";
            return ASMessages.getString(physical ? "ASEngine.mod.rfaDouble"
                  : (att.hasKind(K_REL) ? "ASEngine.mod.rfaRel" : energy));
        }
        if (tgt.hasKind(K_RCA) && !physical && att.has(F_MISSILE)) {
            return ASMessages.getString("ASEngine.mod.rca");
        }
        if (tgt.hasKind(K_BRA) && !physical && (att.has(F_MISSILE) || att.hasKind(K_ACI))) {
            return ASMessages.getString("ASEngine.mod.bra");
        }
        if (tgt.hasKind(K_IRA) && physical) {
            return ASMessages.getString("ASEngine.mod.ira");
        }
        return null;
    }

    /** HT heat on a unit with reflective armor: half (round down, at least 1) [p. 88]. */
    private static int reflected(ASUnit tgt, int heat) {
        return ((heat > 0) && tgt.hasKind(K_RFA)) ? Math.max(1, heat / 2) : heat;
    }

    private static int halve(int value, int minLoss) {
        int loss = Math.max(minLoss, (int) (value / 2.0 + 0.5));
        return Math.max(0, value - loss);
    }

    private void applyCrits(ASUnit u, List<String> report) {
        while (!u.pendingCrits.isEmpty()) {
            int effect = u.pendingCrits.remove(0);
            switch (effect) {
                case C_AMMO -> {
                    if (u.has(F_ENE) || u.has(F_CASEII)) {
                        continue;
                    }
                    if (u.has(F_CASE)) {
                        damage(u, 1, null, false, true, report);
                        continue;
                    }
                    u.doomed = true;
                    report.add(ASMessages.getString("ASEngine.report.ammoExplodes", u.name));
                }
                case C_ENGINE -> {
                    u.engineHits++;
                    if (u.engineHits >= 2) {
                        u.doomed = true;
                        report.add(ASMessages.getString("ASEngine.report.engineDestroyed", u.name));
                    } else if (u.isVehicle()) {
                        u.moveIn /= 2;           // vehicle engine hit: Move, TMM and damage -50%, round down [p. 50]
                        u.tmm /= 2;
                    }
                }
                case C_STUNNED -> {
                    u.stunned = 1;               // no moving or attacking next turn [p. 50]
                    report.add(ASMessages.getString("ASEngine.report.stunned", u.name));
                }
                case C_CREW_KILLED -> {
                    u.doomed = true;
                    report.add(ASMessages.getString("ASEngine.report.crewKilled", u.name));
                }
                case C_MOTIVE_2 -> {
                    u.motiveHits++;
                    u.motive2Hits++;
                    u.moveIn = Math.max(0, u.moveIn - 2);
                    u.tmm = Math.max(0, u.tmm - 1);
                }
                case C_MOTIVE_HALF -> {
                    u.motiveHits++;
                    u.motiveHalfHits++;
                    u.moveIn = Math.max(0, Math.min(u.moveIn / 2, u.moveIn - 2));
                    u.tmm = Math.max(0, Math.min(u.tmm / 2, u.tmm - 1));
                }
                case C_MOTIVE_IMMOBILE -> {
                    u.motiveHits++;
                    u.motiveOut = true;
                    u.moveIn = 0;
                    report.add(ASMessages.getString("ASEngine.report.immobilized", u.name));
                }
                case C_FC -> u.fcHits++;
                case C_WEAPON -> {
                    if ((u.damageAt(0) <= 0) && (u.damageAt(1) <= 0) && (u.damageAt(2) <= 0)) {
                        damage(u, 1, null, false, false, report);
                    } else {
                        u.weaponHits++;
                    }
                }
                case C_MP -> {
                    if ((u.moveIn <= 0) && (u.jumpIn <= 0)) {
                        damage(u, 1, null, false, false, report);
                    } else {
                        u.mpHits++;
                        u.moveIn = halve(u.moveIn, 2);
                        u.jumpIn = (u.jumpIn != 0) ? halve(u.jumpIn, 2) : 0;
                        u.tmm = halve(u.tmm, 1);
                    }
                }
                case C_DESTROYED -> u.doomed = true;
                default -> { }
            }
        }
    }

    // --- turn structure -------------------------------------------------------------------------------

    /** Rolls 2d6 for each side until they differ. Returns the winning side (team id) and writes the report. */
    public int rollInitiative(int sideA, int sideB, List<String> report) {
        int a;
        int bRoll;
        do {
            a = roll2d6();
            bRoll = roll2d6();
        } while (a == bRoll);
        int winner = (a > bRoll) ? sideA : sideB;
        report.add(ASMessages.getString("ASEngine.report.initiative", game.sideName(sideA), a, game.sideName(sideB),
              bRoll, game.sideName(winner)));
        return winner;
    }

    /** Which side moves at each step [p. 32]: pairs of moves, loser first. */
    public List<Integer> movementOrder(int loser, int winner) {
        return alternatingOrder(loser, winner, game.aliveCount(loser), game.aliveCount(winner));
    }

    /**
     * Deployment order: like movement, with the units that still have to be placed (loser of the setup roll first).
     *
     * @param loser  the side that lost the setup initiative roll
     * @param winner the side that won it
     *
     * @return the side of every placement step, in order
     */
    public List<Integer> deploymentOrder(int loser, int winner) {
        return alternatingOrder(loser, winner, unplacedCount(loser), unplacedCount(winner));
    }

    /** How many of a side's units still have to be placed on the map. */
    public int unplacedCount(int side) {
        int n = 0;
        for (ASUnit u : game.getUnits()) {
            if ((game.sideOf(u) == side) && u.alive() && (u.position == null)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Sides alternate one unit at a time, loser first; with uneven numbers the bigger side moves several units in a row
     * [p. 32]. Back loaded (standard): it moves k units once it has k times as many left. Front loaded: it moves its
     * extra units as early as possible (ceil(its units left / other side's units left) each time).
     */
    private List<Integer> alternatingOrder(int loser, int winner, int loserCount, int winnerCount) {
        Map<Integer, Integer> left = new LinkedHashMap<>();
        left.put(loser, loserCount);
        left.put(winner, winnerCount);
        List<Integer> order = new ArrayList<>();
        boolean front = rules().frontLoaded;
        while ((left.get(loser) > 0) || (left.get(winner) > 0)) {
            Map<Integer, Integer> counts = new LinkedHashMap<>();
            for (int s : new int[] { loser, winner }) {
                int other = left.get((s == loser) ? winner : loser);
                int mine = left.get(s);
                int c;
                if (other == 0) {
                    c = mine;
                } else if (front) {
                    c = (mine > other) ? ((mine + other - 1) / other) : 1;
                } else {
                    c = (mine >= (2 * other)) ? (mine / other) : 1;
                }
                counts.put(s, Math.min(c, mine));
            }
            for (int s : new int[] { loser, winner }) {
                for (int k = 0; k < counts.get(s); k++) {
                    order.add(s);
                }
                left.put(s, left.get(s) - counts.get(s));
            }
        }
        return order;
    }

    /** The initiative loser makes all its attacks, then the winner [p. 40]. */
    public List<Integer> combatOrder(int loser, int winner) {
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < game.aliveCount(loser); k++) {
            order.add(loser);
        }
        for (int k = 0; k < game.aliveCount(winner); k++) {
            order.add(winner);
        }
        return order;
    }

    /** Clears what every unit did last turn (moved, attacked, overheat...) at the start of a round. */
    public void startTurn() {
        for (ASUnit u : game.getUnits()) {
            if (u.alive()) {
                u.moved = u.acted = u.fired = false;
                u.specialRef = 0;
                u.specialInches = 0;
                u.spotRef = 0;
                u.mode = u.immobile() ? IMMOBILE : STAND;
                u.ovUsed = 0;
                u.incomingHeat = 0;
                u.infernoHeat = 0;
                u.fireHurt = false;
                u.painted = false;
            }
        }
    }

    /** End Phase [p. 53]: crits take effect, wrecks are removed, heat. Returns report lines. */
    public List<String> endPhase() {
        List<String> report = resolveHoming();          // homing rounds come down at the end of the Combat Phase
        ASRules r = rules();
        environmentEnd(report);
        fire().endPhase(report);
        terrainEnd(report);
        for (ASUnit u : game.getUnits()) {
            int back = u.hasKind(K_BHJ3) ? 2 : (u.hasKind(K_BHJ2) ? 1 : 0);
            if ((back > 0) && u.alive() && !u.doomed && (u.armor >= 1) && (u.armor < u.fullArmor)) {
                int was = u.armor;                       // HarJel II / III seal the armor [p. 84]
                u.armor = Math.min(u.fullArmor, u.armor + back);
                report.add(ASMessages.getString("ASEngine.report.harjel", u.name, u.armor - was));
            }
        }
        for (ASUnit u : game.getUnits()) {
            if (u.alive()) {
                u.stunned = Math.max(0, u.stunned - 1);     // a crew stunned last turn is back
                applyCrits(u, report);
            }
        }
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && !u.doomed && u.airborne && (u.moveIn <= 0) && (u.position != null)) {
                crash(u, report);            // an airborne VTOL / WiGE with no Move left falls [p. 50]
                applyCrits(u, report);
            }
        }
        for (ASUnit u : game.getUnits()) {
            if (u.alive() && u.doomed) {
                u.destroyed = true;
                report.add(ASMessages.getString("ASEngine.report.removed", u.name));
            }
        }
        unloadWrecks(report);
        for (ASUnit u : game.getUnits()) {
            if (!u.alive() || (u.position == null) || !u.usesHeat()) {
                continue;
            }
            boolean wasShutdown = u.shutdown;
            int heat = u.heat + u.ovUsed + ((u.fired && (u.engineHits != 0)) ? 1 : 0);
            if (board().waterDepth(board().index(u.position)) >= 1) {
                heat -= 1;
            }
            if (!u.fired) {
                heat = 0;
            }
            if (wasShutdown) {
                heat = 0;
                u.shutdown = false;
                report.add(ASMessages.getString("ASEngine.report.restarts", u.name));
            }
            if (u.incomingHeat > 0) {
                report.add(ASMessages.getString("ASEngine.report.heatTaken", u.name,
                      Math.min(u.incomingHeat, r.maxHtHeatPerTurn)));
            }
            heat += Math.min(u.incomingHeat, r.maxHtHeatPerTurn);
            if ((r.env != null) && (r.env.temperature > 0) && (u.ovUsed > 0) && u.fired) {
                heat += 1;                               // extreme heat: overheating costs 1 more [p. 63]
            }
            if ((r.env != null) && (r.env.temperature < 0) && (heat > 0)) {
                heat -= 1;                               // extreme cold: 1 heat less [p. 63]
            }
            heat = terrainHeat(u, heat);                 // magma +1, deep snow -1 [pp. 56, 59]
            if (u.fireHeat) {
                heat += 1;                               // went through fire this turn [p. 167]
                u.fireHeat = false;
            }
            u.heat = Math.max(0, Math.min(heat, r.shutdownHeat));
            coolant(u, report);
            if (u.heat >= r.shutdownHeat) {
                u.shutdown = true;
                report.add(ASMessages.getString("ASEngine.report.shutsDown", u.name));
            }
        }
        empEffects(report);
        switchStealth(report);
        switchLights(report);
        emergencyMasters(report);
        return report;
    }

    /**
     * Coolant flushes in the End Phase [p. 88], automatic: RISC emergency coolant (ECS) at heat 4 - 1d6, 2+ = -2 heat,
     * 1 = used up and an engine hit; then radical heat sinks (RHS) at heat 1+ - -1 heat, 1 on 1d6 = used up instead.
     */
    private void coolant(ASUnit u, List<String> report) {
        if (u.hasKind(K_ECS) && ((u.coolantOff & 2) == 0) && (u.heat >= rules().shutdownHeat)) {
            int die = d6.getAsInt();
            if (die >= 2) {
                u.heat -= 2;
                report.add(ASMessages.getString("ASEngine.report.ecs", u.name, die));
            } else {
                u.coolantOff |= 2;
                report.add(ASMessages.getString("ASEngine.report.ecsFails", u.name, die));
                u.pendingCrits.add(C_ENGINE);
                applyCrits(u, report);
            }
        }
        if (u.hasKind(K_RHS) && ((u.coolantOff & 1) == 0) && (u.heat >= 1)) {
            int die = d6.getAsInt();
            if (die >= 2) {
                u.heat -= 1;
                report.add(ASMessages.getString("ASEngine.report.rhs", u.name, die));
            } else {
                u.coolantOff |= 1;
                report.add(ASMessages.getString("ASEngine.report.rhsFails", u.name, die));
            }
        }
    }

    /**
     * Taser / TSEMP effects in the End Phase [pp. 90-91]: last turn's wear off (a shut-down unit starts again - a
     * 'Mech already did in the heat step), then this turn's hits take effect for the next turn.
     */
    private void empEffects(List<String> report) {
        for (ASUnit u : game.getUnits()) {
            if (u.empTurns > 0) {
                u.empTurns--;
                if (u.empTurns == 0) {
                    if (u.empShut && !u.usesHeat()) {
                        u.shutdown = false;
                    }
                    u.empShut = false;
                    report.add(ASMessages.getString("ASEngine.report.empOver", u.name));
                }
            }
            if ((u.empPending > 0) && u.alive() && !u.doomed) {
                u.empShut = u.empPending == 2;
                u.shutdown |= u.empShut;
                u.empTurns = 1;
                report.add(ASMessages.getString(u.empShut ? "ASEngine.report.empShutNow"
                      : "ASEngine.report.empInterferenceNow", u.name));
            }
            u.empPending = 0;
            if (u.haywireTurns > 0) {
                u.haywireTurns--;                        // haywire pods: no spotting for one turn [p. 148]
            }
            if (u.haywirePending && u.alive() && !u.doomed) {
                u.haywireTurns = 1;
            }
            u.haywirePending = false;
        }
    }

    /** Searchlights switched on or off in the End Phase, as asked during the turn [p. 62]. */
    private void switchLights(List<String> report) {
        for (ASUnit u : game.getUnits()) {
            if (u.lightSwitch && u.alive() && u.searchlight) {
                u.lightsOn = !u.lightsOn;
                report.add(ASMessages.getString(u.lightsOn ? "ASEngine.report.lightsOn" : "ASEngine.report.lightsOff",
                      u.name));
            }
            u.lightSwitch = false;
        }
    }

    /** Stealth switched off or back on in the End Phase, as asked during the turn [p. 79]. */
    private void switchStealth(List<String> report) {
        for (ASUnit u : game.getUnits()) {
            if (u.stealthSwitch && u.alive() && u.canSwitchStealth()) {
                u.stealthOff = !u.stealthOff;
                report.add(ASMessages.getString(u.stealthOff ? "ASEngine.report.stealthOff"
                      : "ASEngine.report.stealthOn", u.name));
            }
            u.stealthSwitch = false;
        }
    }

    /**
     * C3 emergency masters [p. 81]: one that is running counts down and burns out at the end of its second turn
     * (leaving the network for good); one that is waiting starts when it can't reach its master (destroyed, shut
     * down or cut off by ECM) and runs for the next 2 turns as the network's master.
     */
    private void emergencyMasters(List<String> report) {
        for (ASUnit u : game.getUnits()) {
            if (u.emergency > 0) {
                u.emergency--;
                if (u.emergency == 0) {
                    u.emergency = -1;
                    report.add(ASMessages.getString("ASEngine.report.emergencyOut", u.name));
                }
            }
        }
        List<ASUnit> starting = new ArrayList<>();
        for (ASUnit u : game.getUnits()) {
            if (u.has(F_C3EM) && (u.emergency == 0) && (u.c3Net >= 0) && (u.c3Type == C3_SLAVE) && active(u)
                  && (u.c3Parent >= 0) && (u.c3Parent != u.getId()) && !c3Connected(u)
                  && !selfJammed(ecmBubbles(), u)) {
                starting.add(u);
            }
        }
        for (ASUnit u : starting) {
            u.emergency = 2;
            report.add(ASMessages.getString("ASEngine.report.emergencyOn", u.name));
        }
    }

    /**
     * Riders of a transport destroyed this turn [p. 38]: everyone inside is lost; battle armor riding outside is put
     * down in the nearest free hex it can stand in (up to 3 hexes away, else it is lost too).
     */
    private void unloadWrecks(List<String> report) {
        ASBoard b = board();
        for (ASUnit p : game.getUnits()) {
            if (!p.alive() || !p.aboard()) {
                continue;
            }
            ASUnit t = game.getUnit(p.carrierId());
            if ((t != null) && t.alive()) {
                continue;
            }
            int from = b.index(p.position);
            int spot = -1;
            if (p.external && !p.doomed) {
                Map<Integer, ASUnit> occ = occupancy();
                for (int d = 1; (d <= 3) && (spot < 0); d++) {
                    for (int i = 0; (i < b.n) && (spot < 0); i++) {
                        if ((b.distance(from, i) == d) && !occupied(i, occ) && b.canStand(i, p.motive, p.kind)) {
                            spot = i;
                        }
                    }
                }
            }
            p.carrierRef = 0;
            p.external = false;
            if (spot >= 0) {
                p.position = b.coords(spot);
                report.add(ASMessages.getString("ASEngine.report.riderJumpsOff", p.name));
            } else {
                p.doomed = true;
                p.destroyed = true;
                report.add(ASMessages.getString("ASEngine.report.riderLost", p.name));
            }
        }
    }

    /** Share of the side's PV still fighting, weighted by remaining armor + structure. */
    public double score(int side) {
        double total = 0;
        double left = 0;
        for (ASUnit u : game.getUnits()) {
            if (game.sideOf(u) != side) {
                continue;
            }
            total += u.pv;
            if (u.alive()) {
                left += u.pv * (double) u.hp() / u.hpFull();
            }
        }
        return left / Math.max(total, 1);
    }

    /** Places a side's units in its deployment strip (3 hexes deep along its edge), facing the map center. */
    public void deploy(int side, int edge, java.util.Random rng) {
        ASBoard b = board();
        List<Integer> spots = new ArrayList<>();
        for (int i = 0; i < b.n; i++) {
            if (inStrip(edge, i) && (b.building[i] == 0) && (occupantAt(i) == null)) {
                spots.add(i);
            }
        }
        java.util.Collections.shuffle(spots, rng);
        int center = (b.height / 2) * b.width + b.width / 2;
        for (ASUnit u : game.getUnits()) {
            if ((game.sideOf(u) != side) || (u.position != null) || spots.isEmpty()) {
                continue;
            }
            int k = spots.size() - 1;
            while ((k >= 0) && !b.canStand(spots.get(k), u.motive, u.kind)) {
                k--;                              // (a hex this unit's movement type can be in)
            }
            if (k < 0) {
                continue;
            }
            int pos = spots.remove(k);
            u.position = b.coords(pos);
            u.alt = b.minClear(pos);
            u.heightAbove = u.alt - b.ground(pos);
            u.facing = b.faceToward(pos, center);
        }
    }

    // --- special abilities that change the roll [pp. 76-79] ------------------------------------------------------

    /** Target number changes from special abilities (adds plain-words notes to mods if it isn't null). */
    private int specialMods(ASUnit att, ASUnit tgt, int tMode, boolean physical, int band, boolean sheltered,
          List<String> mods) {
        int tn = 0;
        if (!physical) {
            // stealth: +1 Medium, +2 Long; battle armor +1 Short and Medium, +2 Long [p. 79]
            int stealth = tgt.isBattleArmor() ? ((band == 2) ? 2 : 1) : band;
            if (!sheltered && tgt.stealthOn() && (stealth >= 1)) {
                tn += stealth;
                note(mods, ASMessages.getString("ASEngine.mod.stealth", stealth));
            }
            if (!sheltered && (tgt.has(F_MAS) || tgt.has(F_LMAS)) && ((tMode == STAND) || (tMode == IMMOBILE))) {
                int m = tgt.has(F_MAS) ? 3 : 2;              // mimetic armor on a unit that stood still
                tn += m;
                note(mods, ASMessages.getString(tgt.has(F_MAS) ? "ASEngine.mod.mimetic" : "ASEngine.mod.lightMimetic",
                      m));
            }
            if (att.has(F_SHLD)) {
                tn += 1;
                note(mods, ASMessages.getString("ASEngine.mod.shield"));
            }
        } else if (att.has(F_ITSM)) {
            tn += 2;
            note(mods, ASMessages.getString("ASEngine.mod.itsm"));
        }
        return tn;
    }

    /**
     * Attack Modifiers Table [p. 44]: a support vehicle's fire control (BFC +1, neither AFC nor BFC +2) and an
     * IndustrialMech without AFC (+1) on weapon attacks; an airborne VTOL or WiGE target +1; a battle armor or
     * ProtoMech target +1; an anti-'Mech attack +1 (conventional infantry +3 more). Attacks on infantry inside a
     * building aim at the building: no target modifiers.
     */
    private int unitTypeMods(ASUnit att, ASUnit tgt, boolean physical, boolean sheltered, List<String> mods) {
        int tn = 0;
        if (physical && att.isInfantry()) {
            int m = att.isConventionalInfantry() ? 4 : 1;
            tn += m;
            note(mods, ASMessages.getString(att.isConventionalInfantry() ? "ASEngine.mod.antiMekInfantry"
                  : "ASEngine.mod.antiMek", signed(m)));
            if (passengers(tgt).stream().anyMatch(ASUnit::isBattleArmor)) {
                tn += 3;                             // the target carries battle armor [p. 44]
                note(mods, ASMessages.getString("ASEngine.mod.carriesBattleArmor", signed(3)));
            }
        }
        if (!sheltered && tgt.isLarge()) {
            tn -= 1;                                 // Large target -1 [p. 64]
            note(mods, ASMessages.getString("ASEngine.mod.large", signed(-1)));
        }
        if (physical && att.isLarge()) {
            tn += 1;                                 // physical attack by a Large unit +1 [p. 64]
            note(mods, ASMessages.getString("ASEngine.mod.largeAttacker", signed(1)));
        }
        if (!sheltered && (tgt.isBattleArmor() || tgt.isProtoMek())) {
            tn += 1;
            note(mods, ASMessages.getString(tgt.isBattleArmor() ? "ASEngine.mod.battleArmor"
                  : "ASEngine.mod.protoMek", signed(1)));
        }
        if (!physical && ((att.kind & (K_FC1 | K_FC2)) != 0)) {
            int m = ((att.kind & K_FC2) != 0) ? 2 : 1;
            tn += m;
            String key = att.isVehicle() ? "ASEngine.mod.svFireControl" : "ASEngine.mod.imFireControl";
            note(mods, ASMessages.getString(key, signed(m)));
        }
        if (tgt.airborne) {
            tn += 1;
            note(mods, ASMessages.getString("ASEngine.mod.airborne", signed(1)));
        }
        return tn;
    }

    private static void note(List<String> mods, String text) {
        if (mods != null) {
            mods.add(text);
        }
    }

    // --- ECM and C3 [pp. 77-82] ---------------------------------------------------------------------------------

    /** An active ECM bubble: who makes it, centre hex, radius in hexes, Angel? Nova? */
    public record EcmBubble(ASUnit unit, int center, int radius, boolean angel, boolean nova) { }

    /** A C3 link to draw: two units of the same network and whether data flows over it right now. */
    public record C3Link(ASUnit a, ASUnit b, boolean working) { }

    private long c3Key = Long.MIN_VALUE;
    private Map<Integer, Boolean> c3Cache = new java.util.HashMap<>();
    private List<EcmBubble> ecmCache = List.of();

    /** Working ECM bubbles: units with ECM that are on the map, not destroyed, not shut down, not in stealth. */
    public List<EcmBubble> ecmBubbles() {
        refreshC3();
        return ecmCache;
    }

    private static boolean active(ASUnit u) {
        return u.alive() && !u.shutdown && (u.position != null) && !u.aboard();
    }

    private List<EcmBubble> findBubbles() {
        List<EcmBubble> out = new ArrayList<>();
        for (ASUnit u : game.getUnits()) {
            if ((u.ecmRange > 0) && active(u) && !u.stealthOn()) {
                int factor = (rules().env != null) ? rules().env.ecmFactor() : 1;     // EMI: ECM range x2 [p. 62]
                out.add(new EcmBubble(u, board().index(u.position), u.ecmRange * factor, u.angelEcm, u.novaEcm));
            }
        }
        return out;
    }

    /** Is this hex inside an enemy (of side) ECM bubble that jams this kind of C3? */
    private boolean jammedAt(List<EcmBubble> ecm, int side, int hex, int c3Type, boolean boosted) {
        for (EcmBubble e : ecm) {
            if ((game.sideOf(e.unit()) == side) || (board().distance(hex, e.center()) > e.radius())) {
                continue;
            }
            if ((c3Type == C3_NOVA) ? e.nova() : (!boosted || e.angel())) {
                return true;
            }
        }
        return false;
    }

    /** Does the line between two hexes run into or through such a bubble? */
    private boolean jammedLine(List<EcmBubble> ecm, int side, int a, int b, int c3Type, boolean boosted) {
        for (int hex : board().line(a, b, 1.0)) {
            if ((hex >= 0) && jammedAt(ecm, side, hex, c3Type, boosted)) {
                return true;
            }
        }
        return false;
    }

    /** This unit is jammed where it stands (stealth units always are: they block their own emissions). */
    private boolean selfJammed(List<EcmBubble> ecm, ASUnit u) {
        // stealth works like a (standard) enemy ECM on itself: boosted C3 and Nova shrug that off
        boolean stealthJam = u.stealthOn() && (u.c3Type != C3_NOVA) && !u.c3Boosted;
        return stealthJam || jammedAt(ecm, game.sideOf(u), board().index(u.position), u.c3Type, u.c3Boosted);
    }

    /** Recomputes the bubbles and who is connected when units moved / died / shut down (cheap check first). */
    private void refreshC3() {
        long key = 17;
        for (ASUnit u : game.getUnits()) {
            key = key * 31 + u.getId();
            key = key * 31 + ((u.position == null) ? -1 : board().index(u.position));
            key = key * 31 + (active(u) ? 1 : 0) + (u.c3Net + 2) * 4L;
            key = key * 31 + (u.stealthOff ? 1 : 0) + (u.emergency + 1) * 2L;
        }
        if (key == c3Key) {
            return;
        }
        c3Key = key;
        ecmCache = findBubbles();
        c3Cache = new java.util.HashMap<>();
        Map<Integer, List<ASUnit>> nets = new LinkedHashMap<>();
        for (ASUnit u : game.getUnits()) {
            if ((u.c3Net >= 0) && (u.c3Type != C3_NONE)) {
                nets.computeIfAbsent(u.c3Net, k -> new ArrayList<>()).add(u);
            }
        }
        for (List<ASUnit> net : nets.values()) {
            boolean nonHierarchic = net.stream().anyMatch(u -> (u.c3Type == C3_IMPROVED) || (u.c3Type == C3_NOVA));
            if (nonHierarchic) {
                List<ASUnit> able = net.stream().filter(u -> active(u) && !selfJammed(ecmCache, u)).toList();
                for (ASUnit u : net) {
                    boolean ok = false;
                    if (able.contains(u)) {
                        for (ASUnit v : able) {
                            if ((v != u) && !jammedLine(ecmCache, game.sideOf(u), board().index(u.position),
                                  board().index(v.position), u.c3Type, false)) {
                                ok = true;
                                break;
                            }
                        }
                    }
                    c3Cache.put(u.getId(), ok);
                }
            } else {
                // a running emergency master [p. 81] stands in for the lost master: members link to it directly
                List<ASUnit> stand = net.stream().filter(u -> (u.emergency > 0) && active(u)
                      && !selfJammed(ecmCache, u)).toList();
                for (ASUnit u : net) {
                    boolean ok = linked(u, 0);
                    for (int k = 0; !ok && (k < stand.size()); k++) {
                        ASUnit m = stand.get(k);
                        ok = (m == u) || ((u.emergency >= 0) && active(u) && !selfJammed(ecmCache, u)
                              && !jammedLine(ecmCache, game.sideOf(u), board().index(u.position),
                              board().index(m.position), u.c3Type, u.c3Boosted && m.c3Boosted));
                    }
                    c3Cache.put(u.getId(), ok);
                }
            }
        }
    }

    /** Standard / boosted C3: connected if it isn't jammed and its line to a connected master isn't either. */
    private boolean linked(ASUnit u, int depth) {
        if ((depth > 12) || !active(u) || (u.emergency < 0) || selfJammed(ecmCache, u)) {
            return false;                                    // (a burnt-out emergency master has left the network)
        }
        if ((u.c3Parent < 0) || (u.c3Parent == u.getId())) {
            return true;                                     // the network's master
        }
        ASUnit master = game.getUnit(u.c3Parent);
        if ((master == null) || !linked(master, depth + 1)) {
            return false;                                    // master gone / jammed: its whole branch goes down
        }
        boolean boosted = u.c3Boosted && master.c3Boosted;  // a link is only as tough as its weaker end
        return !jammedLine(ecmCache, game.sideOf(u), board().index(u.position), board().index(master.position),
              u.c3Type, boosted);
    }

    /** Is this unit part of a working C3 network right now? */
    public boolean c3Connected(ASUnit u) {
        refreshC3();
        return c3Cache.getOrDefault(u.getId(), false);
    }

    /** The working members of this unit's network (including itself), or nothing if it isn't connected. */
    public List<ASUnit> c3Partners(ASUnit u) {
        if ((u.c3Net < 0) || !c3Connected(u)) {
            return List.of();
        }
        List<ASUnit> out = new ArrayList<>();
        for (ASUnit v : game.getUnits()) {
            if ((v.c3Net == u.c3Net) && c3Cache.getOrDefault(v.getId(), false)) {
                out.add(v);
            }
        }
        return (out.size() >= 2) ? out : List.of();
    }

    /** The range band used for the to-hit roll: the closest network member that can see the target [p. 80]. */
    private int c3Band(ASUnit att, int tPos, int band) {
        ASUnit spotter = c3Spotter(att, tPos, band);
        return (spotter == null) ? band : rules().rangeBand(board().distance(board().index(spotter.position), tPos));
    }

    /** The network member (not the attacker) that gives a better range band than the attacker's own, or null. */
    public ASUnit c3Spotter(ASUnit att, int tPos, int band) {
        ASUnit best = null;
        int bestBand = band;
        for (ASUnit m : c3Partners(att)) {
            if (m == att) {
                continue;
            }
            int mPos = board().index(m.position);
            int mb = rules().rangeBand(board().distance(mPos, tPos));
            if ((mb >= 0) && (mb < bestBand) && !board().los(mPos, tPos, m.stand(), standAt(tPos)).blocked()) {
                best = m;
                bestBand = mb;
            }
        }
        return best;
    }

    /** Every C3 link in the game, for drawing: master-member lines, or a star for C3i / Nova. */
    public List<C3Link> c3Links() {
        refreshC3();
        List<C3Link> out = new ArrayList<>();
        Map<Integer, ASUnit> firstOfNet = new LinkedHashMap<>();
        for (ASUnit u : game.getUnits()) {
            if ((u.c3Net < 0) || (u.c3Type == C3_NONE) || (u.position == null) || !u.alive()) {
                continue;
            }
            boolean ok = c3Cache.getOrDefault(u.getId(), false);
            if ((u.c3Type == C3_IMPROVED) || (u.c3Type == C3_NOVA)) {
                ASUnit hub = firstOfNet.putIfAbsent(u.c3Net, u);
                if (hub != null) {
                    out.add(new C3Link(hub, u, ok && c3Cache.getOrDefault(hub.getId(), false)));
                }
            } else if ((u.c3Parent >= 0) && (u.c3Parent != u.getId())) {
                ASUnit m = game.getUnit(u.c3Parent);
                if ((m != null) && (m.position != null) && m.alive()) {
                    out.add(new C3Link(m, u, ok));
                }
            }
        }
        return out;
    }

    /** Short C3 status for the window: "", "C3 master - linked (4 units)", "C3 slave - cut off". */
    public String c3Status(ASUnit u) {
        if (u.c3Type == C3_NONE) {
            return "";
        }
        String kind = c3Name(u.c3Type) + (u.c3Boosted ? ASMessages.getString("ASEngine.c3.boosted") : "");
        if (u.c3Net < 0) {
            return ASMessages.getString("ASEngine.c3.noNetwork", kind);
        }
        List<ASUnit> partners = c3Partners(u);
        if (!partners.isEmpty()) {
            return ASMessages.getString((u.emergency > 0) ? "ASEngine.c3.emergencyLinked" : "ASEngine.c3.linked",
                  kind, partners.size());
        }
        if (u.emergency < 0) {
            return ASMessages.getString("ASEngine.c3.burntOut", kind);
        }
        if (u.stealthOn() && (u.c3Type != C3_NOVA) && !u.c3Boosted) {
            return ASMessages.getString("ASEngine.c3.stealthOff", kind);
        }
        return active(u) ? ASMessages.getString("ASEngine.c3.cutOffEcm", kind)
              : ASMessages.getString("ASEngine.c3.cutOff", kind);
    }

    /** Deployment zone depth in hexes: within 10" of the home edge [p. 30] = 5 hexes. */
    public static final int DEPLOY_DEPTH = 5;

    private boolean inStrip(int edge, int i) {
        ASBoard b = board();
        int x = i % b.width;
        int y = i / b.width;
        return switch (edge) {
            case 0 -> y < DEPLOY_DEPTH;                        // north
            case 1 -> x >= (b.width - DEPLOY_DEPTH);           // east
            case 2 -> y >= (b.height - DEPLOY_DEPTH);          // south
            default -> x < DEPLOY_DEPTH;                       // west
        };
    }

    /**
     * The edge a side deploys on (0 N, 1 E, 2 S, 3 W), from its players' starting positions in the lobby (Configure
     * Player: N, NE... count by their first letter). "Any", "Edge" and "Center" give the default: the first side west,
     * the second east. Server and clients work it out the same way.
     *
     * @param side the side
     *
     * @return the edge
     */
    public int deployEdge(int side) {
        int edge = (game.sides().indexOf(side) == 0) ? 3 : 1;
        String[] names = megamek.common.interfaces.IStartingPositions.START_LOCATION_NAMES;
        for (megamek.common.Player p : game.getPlayersList()) {
            if (game.sideOfPlayer(p.getId()) != side) {
                continue;
            }
            String start = names[Math.max(0, Math.min(p.getStartingPos(), names.length - 1))];
            if (start.startsWith("N")) {
                edge = 0;
            } else if (start.startsWith("S")) {
                edge = 2;
            } else if (start.startsWith("E") && !start.startsWith("EDG")) {
                edge = 1;
            } else if (start.startsWith("W")) {
                edge = 3;
            }
        }
        return edge;
    }

    /** Can a unit of this side be set up in hex i during the Deployment Phase? */
    public boolean canDeployAt(int side, int i) {
        return inStrip(deployEdge(side), i) && board().passable(i) && (occupantAt(i) == null);
    }

    /**
     * Can this unit be set up in hex i during the Deployment Phase (its side's zone, a hex its movement type can be
     * in, nobody there)?
     *
     * @param unit the unit
     * @param i    the hex
     *
     * @return true if it can
     */
    public boolean canDeployAt(ASUnit unit, int i) {
        if (inStrip(deployEdge(game.sideOf(unit)), i) && (rideAt(unit, i) != null)) {
            return true;                         // set up aboard a transport placed there
        }
        return inStrip(deployEdge(game.sideOf(unit)), i) && board().canStand(i, unit.motive, unit.kind)
              && (occupantAt(i) == null);
    }

    /** How the unit in a hex stands for line of sight (a 'Mech if nobody is there). */
    private int standAt(int hex) {
        ASUnit u = occupantAt(hex);
        return (u == null) ? ASBoard.STAND_MEK : u.stand();
    }

    /**
     * Deployment Phase: places a unit that isn't on the map yet in hex i of its side's zone, with a facing.
     *
     * @param unit   the unit
     * @param i      the hex index
     * @param facing 0-5
     *
     * @return false (and nothing changes) if that isn't allowed
     */
    public boolean placeUnit(ASUnit unit, int i, int facing) {
        return placeUnit(unit, i, facing, -1);
    }

    /**
     * Deployment Phase: places a unit, with its air choice - free at set-up (see legalMoves; -1 = as the AI bots: a
     * VTOL just above the ground, a WiGE landed, a QuadVee in 'Mech mode).
     *
     * @param unit   the unit
     * @param i      the hex
     * @param facing the facing
     * @param air    VTOL height above the ground (0 = landed), WiGE 1 = in the air, QuadVee 1 = vehicle mode
     *
     * @return false if it can't go there
     */
    public boolean placeUnit(ASUnit unit, int i, int facing, int air) {
        if ((unit.position != null) || !canDeployAt(unit, i)) {
            return false;
        }
        ASBoard b = board();
        ASUnit ride = unit.isInfantry() ? rideAt(unit, i) : null;
        if (ride != null) {
            unit.external = carrierFit(ride, unit) == 2;
            unit.carrierRef = ride.getId() + 1;
            unit.position = b.coords(i);
            unit.facing = Math.floorMod(facing, 6);
            return true;
        }
        if (unit.motive == MOT_VTOL) {
            int h = (air < 0) ? (b.minClear(i) - b.ground(i)) : air;
            if ((h == 0) ? !b.canLandVtol(i, (unit.kind & K_AMP) != 0) : ((b.ground(i) + h) < b.minClear(i))) {
                return false;
            }
            unit.airborne = h > 0;
            unit.alt = b.ground(i) + h;
            unit.heightAbove = h;
        } else if (unit.motive == MOT_WIGE) {
            unit.airborne = air == 1;
            unit.alt = b.ground(i) + (unit.airborne ? 1 : 0);
            unit.heightAbove = unit.airborne ? 1 : 0;
        } else if (unit.isQuadVee()) {
            int vehicle = ((unit.kind & K_QV_T) != 0) ? MOT_TRACKED : MOT_WHEELED;
            if ((air == 1) && !b.canStand(i, vehicle, unit.kind)) {
                return false;
            }
            unit.vehicleMode = air == 1;
        }
        unit.position = b.coords(i);
        unit.facing = Math.floorMod(facing, 6);
        return true;
    }

    /** The facing that looks toward the middle of the map from hex i. */
    public int faceCenter(int i) {
        ASBoard b = board();
        int center = ((b.height / 2) * b.width) + (b.width / 2);
        return (i == center) ? 0 : b.faceToward(i, center);
    }
}
