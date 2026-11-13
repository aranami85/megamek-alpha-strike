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

    /** One place a unit can end its move. */
    public record MoveOption(int dest, int mode, int cost, int air) {
        /** A move without an air choice. */
        public MoveOption(int dest, int mode, int cost) {
            this(dest, mode, cost, 0);
        }
    }

    /** An engine working on this game, with this die (a supplier of 1-6 rolls, so tests can fix the rolls). */
    public ASEngine(ASGame game, IntSupplier d6) {
        this.game = game;
        this.d6 = d6;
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
        return report;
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
        int groundIn = Math.max(0, unit.groundInches() - xmecLoad(unit));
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
        int jump = r.toHexes(jumpIn);
        if ((jump > 0) && (b.waterDepth(pos) == 0)) {          // can't jump out of water [p. 38]
            int ceiling = b.floor(pos) + Math.floorDiv(jumpIn, 2);
            for (int dest : b.within(pos, jump)) {
                boolean land = unit.isSmall() ? b.canStand(dest, motive, unit.kind) : b.passable(dest);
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

    private AttackInfo attackCore(ASUnit att, int aPos, int aMode, int aFacing, ASUnit tgt, int tPos, int tMode,
          int tFacing, boolean physical, boolean rearWeapons) {
        if (att.shutdown || (att.stunned > 0) || (aMode == SPRINT) || (aPos == tPos)) {
            return null;
        }
        if (att.aboard() || tgt.aboard()) {
            return null;                            // units aboard a transport can't attack or be attacked [p. 38]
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
            if (damage <= 0) {
                return null;
            }
        } else {
            band = r.rangeBand(dist);
            if (band < 0) {
                return null;
            }
            damage = switch (arc) {
                case ARC_TURRET -> att.turretDamageAt(band);
                case ARC_REAR -> att.rearDamageAt(band);
                default -> att.damageAt(band);
            };
            if (sheltered) {
                damage = shelteredDamage(damage, b.infantryAbsorption(tPos));
            }
            if (damage <= 0) {
                return null;
            }
        }
        ASBoard.LOS los = b.los(aPos, tPos, att.stand(), tgt.stand());
        if (los.blocked()) {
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
        }
        tn += specialMods(att, tgt, tMode, physical, band, sheltered, null);
        tn += unitTypeMods(att, tgt, physical, sheltered, null);
        if (arc == ARC_REAR) {
            tn += 1;
        }
        if (tn > 12) {
            return null;
        }
        boolean rear = !tgt.isInfantry() && b.inRearArc(tPos, tFacing, aPos);  // infantry: always the front
        int maxOv = (physical || (arc == ARC_REAR)) ? 0 : att.maxOv(band);
        return new AttackInfo(tgt.getId(), physical, tn, band, damage, maxOv, rear, los.woods(), los.partial(), arc);
    }

    /**
     * True if the target is infantry inside a building (the "units can enter buildings" option): attacks aim at the
     * building, as an immobile target, and the building takes some of the damage [p. 73].
     */
    public boolean sheltered(ASUnit tgt, int tPos) {
        return tgt.isInfantry() && board().isBuilding(tPos);
    }

    /** An attack's damage on infantry inside a building: less what the building absorbs (0* is all absorbed). */
    static double shelteredDamage(double damage, int absorbed) {
        return (damage >= 1) ? Math.max(0, ((int) damage) - absorbed) : 0;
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
            } else if (!physical && att.has(F_REAR)) {
                arc = ARC_REAR;
            } else {
                return ASMessages.getString("ASEngine.why.outsideArc", att.name);
            }
        }
        int band = physical ? -1 : r.rangeBand(dist);
        double armDamage = (band < 0) ? 0 : switch (arc) {
            case ARC_TURRET -> att.turretDamageAt(band);
            case ARC_REAR -> att.rearDamageAt(band);
            default -> att.damageAt(band);
        };
        String armName = switch (arc) {
            case ARC_TURRET -> ASMessages.getString("ASEngine.turret");
            case ARC_REAR -> ASMessages.getString("ASEngine.rearWeapons");
            default -> "";
        };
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
        } else if (Math.abs(b.base(aPos, att.stand()) - b.base(tPos, tgt.stand())) > (att.has(F_MEL) ? 2 : 1)) {
            return ASMessages.getString("ASEngine.why.heightDifference");
        }
        tn += specialMods(att, tgt, tgt.mode, physical, band, sheltered, mods);
        tn += unitTypeMods(att, tgt, physical, sheltered, mods);
        if (arc == ARC_REAR) {
            tn += 1;
            mods.add(ASMessages.getString("ASEngine.mod.rearWeapons"));
        } else if (arc == ARC_TURRET) {
            mods.add(ASMessages.getString("ASEngine.turret"));
        }
        String text = ASMessages.getString("ASEngine.needs", tn, String.join(", ", mods));
        return (tn > 12) ? ASMessages.getString("ASEngine.cantHit", text) : text;
    }

    private static final String[] BAND_KEYS = { "ASEngine.band.short", "ASEngine.band.medium", "ASEngine.band.long" };

    /** "short", "medium" or "long" for range band 0, 1 or 2. */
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
        double base = info.damage();
        if (!physical && (reduction > 0)) {
            base = Math.max(0, ((base >= 1) ? (int) base : 0) - reduction);
            if (base <= 0) {
                report.add(ASMessages.getString("ASEngine.report.noDamageLeft", unit.name, tgt.name));
                return report;
            }
        }
        ov = Math.max(0, Math.min(ov, info.maxOv()));
        if (!physical) {
            unit.fired = true;
            unit.ovUsed = ov;
        }
        String how = physical ? physicalName(unit) : ((info.arc() == ARC_TURRET)
              ? ASMessages.getString("ASEngine.turret") : "");
        resolve(unit, tgt, info, ov, base, how, report);
        return report;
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
        if (rules().multipleAttackRolls && !physical && (baseDamage >= 1)) {
            resolveMultiple(unit, tgt, info, ov, (int) baseDamage, kind, overheatText, report);
            return;
        }
        int roll = roll2d6();
        boolean hit = roll >= info.tn();
        String result = ASMessages.getString(hit ? "ASEngine.report.hit" : "ASEngine.report.miss");
        report.add(ASMessages.getString("ASEngine.report.attack", unit.name, tgt.name, kind, info.tn(), overheatText,
              roll, result));
        if (!hit) {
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
            damage += ov + bonusDamage(unit, info, report);
            if (rules().multipleDamageRolls && !physical && (baseDamage >= 1)) {
                damage = multipleDamage(damage, report);
            }
        }
        damage += heatAsDamage(unit, tgt, info, report);
        if (damage > 0) {
            damage = reducedDamage(unit, tgt, physical, damage, report);
        }
        hit(tgt, damage, unit, roll == 12, report);
        boolean heated = addHeat(unit, tgt, info, report);
        if (physical && unit.isInfantry() && ((damage > 0) || heated) && !tgt.doomed && !tgt.isInfantry()) {
            // anti-'Mech attack: one critical hit roll even with armor left [pp. 46, 49]
            report.add(ASMessages.getString("ASEngine.report.antiMekCritical", tgt.name));
            critical(tgt, report);
        }
    }

    /**
     * The multiple attack rolls option: one 2d6 to-hit roll for every point of damage the attack can deal (overheat
     * and the other bonuses included); each roll that makes the to-hit number deals 1 point.
     */
    private void resolveMultiple(ASUnit unit, ASUnit tgt, AttackInfo info, int ov, int baseDamage, String kind,
          String overheatText, List<String> report) {
        List<String> bonusLines = new ArrayList<>();
        int points = baseDamage + ov + bonusDamage(unit, info, bonusLines);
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
        hit(tgt, damage, unit, natural12, report);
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

    /** Extra damage for a rear attack and TSM / industrial TSM physical attacks [pp. 78-79]. */
    private int bonusDamage(ASUnit unit, AttackInfo info, List<String> report) {
        int bonus = info.rear() ? rules().rearDamageBonus : 0;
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
        if (tgt.usesHeat()) {
            return 0;
        }
        int heat = attackHeat(unit, info);
        if (heat > 0) {
            report.add(ASMessages.getString("ASEngine.report.heatAsDamage", heat, tgt.name));
        }
        return heat;
    }

    /** HT heat from the normal (front) attack [p. 78]. Returns true if heat was added. */
    private boolean addHeat(ASUnit unit, ASUnit tgt, AttackInfo info, List<String> report) {
        if (tgt.usesHeat()) {
            int heat = attackHeat(unit, info);
            if ((heat != 0) && tgt.has(F_FR)) {
                report.add(ASMessages.getString("ASEngine.report.fireResistant", tgt.name));
            } else if (heat != 0) {
                tgt.incomingHeat += heat;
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
            critical(tgt, report);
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
        if ((leftOver > 0) || ((toStruct > 0) && (tgt.structure <= 0))) {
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
            critical(tgt, report);
            if (tgt.has(F_BAR)) {
                critical(tgt, report);
            }
        } else if (tgt.has(F_BAR)) {
            critical(tgt, report);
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
            roll -= 2;                           // critical-resistant [p. 86]: 1 or less = no critical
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
            case 12 -> C_ENGINE;
            default -> 0;
        } : switch (roll) {
            case 2 -> C_AMMO;
            case 3, 11 -> C_ENGINE;
            case 4, 10 -> C_FC;
            case 6, 8 -> C_WEAPON;
            case 7 -> C_MP;
            case 12 -> C_DESTROYED;
            default -> 0;
        };
        String cr = (rolled != roll) ? ASMessages.getString("ASEngine.report.criticalResistant") : "";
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
                u.mode = u.immobile() ? IMMOBILE : STAND;
                u.ovUsed = 0;
                u.incomingHeat = 0;
            }
        }
    }

    /** End Phase [p. 53]: crits take effect, wrecks are removed, heat. Returns report lines. */
    public List<String> endPhase() {
        List<String> report = new ArrayList<>();
        ASRules r = rules();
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
            heat += Math.min(u.incomingHeat, r.maxHtHeatPerTurn);
            u.heat = Math.max(0, Math.min(heat, r.shutdownHeat));
            if (u.heat >= r.shutdownHeat) {
                u.shutdown = true;
                report.add(ASMessages.getString("ASEngine.report.shutsDown", u.name));
            }
        }
        return report;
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
            if (!sheltered && tgt.has(F_STL) && (stealth >= 1)) {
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
            if ((u.ecmRange > 0) && active(u) && !u.has(F_STL)) {
                out.add(new EcmBubble(u, board().index(u.position), u.ecmRange, u.angelEcm, u.novaEcm));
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
        boolean stealthJam = u.has(F_STL) && (u.c3Type != C3_NOVA) && !u.c3Boosted;
        return stealthJam || jammedAt(ecm, game.sideOf(u), board().index(u.position), u.c3Type, u.c3Boosted);
    }

    /** Recomputes the bubbles and who is connected when units moved / died / shut down (cheap check first). */
    private void refreshC3() {
        long key = 17;
        for (ASUnit u : game.getUnits()) {
            key = key * 31 + u.getId();
            key = key * 31 + ((u.position == null) ? -1 : board().index(u.position));
            key = key * 31 + (active(u) ? 1 : 0) + (u.c3Net + 2) * 4L;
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
                for (ASUnit u : net) {
                    c3Cache.put(u.getId(), linked(u, 0));
                }
            }
        }
    }

    /** Standard / boosted C3: connected if it isn't jammed and its line to a connected master isn't either. */
    private boolean linked(ASUnit u, int depth) {
        if ((depth > 12) || !active(u) || selfJammed(ecmCache, u)) {
            return false;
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
            return ASMessages.getString("ASEngine.c3.linked", kind, partners.size());
        }
        if (u.has(F_STL) && (u.c3Type != C3_NOVA) && !u.c3Boosted) {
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
