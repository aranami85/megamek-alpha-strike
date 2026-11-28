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
import java.util.ArrayList;
import java.util.List;

import megamek.common.Hex;
import megamek.common.board.Board;
import megamek.common.board.Coords;
import megamek.common.units.Terrains;

/**
 * The hex map as Alpha Strike sees it (ASCE "Converting Alpha Strike to Hex Maps", pp. 68-71): 1 hex = 2", 1 level
 * = 1". Hexes are numbered i = y * width + x (MegaMek's odd-columns-down layout). Holds what the rules need per hex
 * (level, woods, water depth, rough, building height), distances, hex lines and line of sight.
 *
 * This is a straight port of the Python Alpha Strike simulator (as_hexmap.py / as_core board.rs), so both give the
 * same answers.
 */
public class ASBoard {

    public static final int TABLE_RANGE = 21;
    public static final int WOODS_BLOCK_AT = 3;

    public final int width;
    public final int height;
    public final int n;
    final int[] elev;
    final int[] woods;
    final int[] water;
    final boolean[] rough;
    /** Rough proper (wheeled and naval units can't enter it), as opposed to rubble, swamp, sand... [p. 34]. */
    final boolean[] roughProper;
    final int[] building;
    /** Special terrain [pp. 56-60]: S_* bits (deep snow, ice, jungle, magma, mud, swamp, quicksand...). */
    final int[] special;
    /** Depth of the water under ice (0 = none): units walk on the ice, and fall in when it breaks [p. 59]. */
    final int[] iceDepth;
    /** Fire and smoke [pp. 166-167]: burning hexes, smoke 0 / 1 light / 2 heavy; planted fields; paved / road. */
    final boolean[] burning;
    final int[] smoke;
    final boolean[] fields;
    final boolean[] paved;

    public static final int S_DEEP_SNOW = 1, S_ICE = 2, S_JUNGLE = 4, S_CRUST = 8, S_MAGMA = 16, S_MUD = 32,
          S_SWAMP = 64, S_QUICKSAND = 128, S_TUNDRA = 256, S_SAND = 512, S_ULTRA_ROUGH = 1024,
          S_ULTRA_RUBBLE = 2048, S_HAZARD = 4096, S_INDUSTRIAL = 8192;
    /** Terrain a unit can get stuck in (Bogging Down) [p. 60]. */
    public static final int S_BOG = S_DEEP_SNOW | S_CRUST | S_MAGMA | S_MUD | S_SWAMP | S_QUICKSAND | S_TUNDRA
          | S_SAND;
    /** Building type (MegaMek's BUILDING terrain level): 1 light, 2 medium, 3 heavy, 4 hardened; 0 = none. */
    final int[] buildingType;
    /** The building's construction factor left, Alpha Strike scale (MegaMek's BLDG_CF / 10, rounded up) [p. 73]. */
    final int[] buildingCf;
    /**
     * Optional rule "units can enter buildings" (AS Settings), set by the engine from the game's rules: infantry may
     * go into building hexes. Off = buildings are solid terrain for every unit.
     */
    public boolean infantryBuildings;
    private final int[] cubeQ;
    private final int[] cubeR;
    private final byte[] losCache; // n*n, -1 = not worked out yet; else blocked*4 + woods*2 + partial
    /** Line of sight between other unit heights than 'Mech to 'Mech: (a * n + b, stand a, stand b) -> code. */
    private final java.util.Map<Long, Byte> losOther = new java.util.concurrent.ConcurrentHashMap<>();

    /** How a unit stands in a hex for line of sight: 'Mechs are 2 levels tall, on the floor (bottom of water). */
    public static final int STAND_MEK = 4;
    /** Vehicles are 1 level tall and stay on the surface (also on water: hover, naval) [p. 70]. */
    public static final int STAND_VEHICLE = 3;
    /** A hull-down 'Mech: 1 level tall, on the floor [p. 38]. */
    public static final int STAND_MEK_LOW = 2;
    /** Superheavy 'Mechs are 3 levels tall, on the floor; large support vehicles 2 levels, on the surface [p. 71]. */
    public static final int STAND_SUPERHEAVY = 6;
    public static final int STAND_LARGE_VEHICLE = 5;
    /** A unit in the air (VTOL, WiGE): STAND_AIR + the level of its bottom; 1 level tall [p. 71]. */
    public static final int STAND_AIR = 1000;

    /**
     * How a unit in the air stands for line of sight.
     *
     * @param alt the level of the unit's bottom
     *
     * @return STAND_AIR + alt
     */
    public static int airStand(int alt) {
        return STAND_AIR + alt;
    }

    private static boolean air(int stand) {
        return stand >= (STAND_AIR - 500);
    }

    /** Height of a unit in levels for line of sight. */
    public static int tall(int stand) {
        return air(stand) ? 1 : (stand / 2);
    }

    /** True if the unit is on the surface (or in the air), so water doesn't cover it. */
    private static boolean onSurface(int stand) {
        return air(stand) || ((stand & 1) != 0);
    }

    /** The board as Alpha Strike sees it (levels, woods, water, rough, buildings), read from a MegaMek board. */
    public ASBoard(Board board) {
        this(board, true);
    }

    /**
     * The board as Alpha Strike sees it.
     *
     * @param specialTerrain false = the optional special terrain rules are off: mud, swamp, snow, ice, sand,
     *                       tundra, magma... count as rough terrain (and ice-covered water as water), jungle as woods
     */
    public ASBoard(Board board, boolean specialTerrain) {
        width = board.getWidth();
        height = board.getHeight();
        n = width * height;
        elev = new int[n];
        woods = new int[n];
        water = new int[n];
        rough = new boolean[n];
        roughProper = new boolean[n];
        building = new int[n];
        special = new int[n];
        iceDepth = new int[n];
        burning = new boolean[n];
        smoke = new int[n];
        fields = new boolean[n];
        paved = new boolean[n];
        buildingType = new int[n];
        buildingCf = new int[n];
        cubeQ = new int[n];
        cubeR = new int[n];
        for (int i = 0; i < n; i++) {
            int x = i % width;
            int y = i / width;
            cubeQ[i] = x;
            cubeR[i] = y - (x - (x & 1)) / 2;
            Hex hex = board.getHex(x, y);
            if (hex == null) {
                continue;
            }
            elev[i] = hex.getLevel();
            int w = Math.max(hex.terrainLevel(Terrains.WOODS), hex.terrainLevel(Terrains.JUNGLE));
            woods[i] = Math.max(0, Math.min(w, 3));
            water[i] = Math.max(0, hex.terrainLevel(Terrains.WATER));
            if (hex.containsTerrain(Terrains.BRIDGE)) {
                water[i] = 0;                   // a bridge: ground units cross the water on it
            }
            // special terrain [pp. 56-60]
            int sp = 0;
            sp |= (hex.terrainLevel(Terrains.SNOW) >= 2) ? S_DEEP_SNOW : 0;        // (thin snow: no effect in AS)
            sp |= (hex.containsTerrain(Terrains.ICE) || hex.containsTerrain(Terrains.BLACK_ICE)) ? S_ICE : 0;
            sp |= hex.containsTerrain(Terrains.JUNGLE) ? S_JUNGLE : 0;
            int magma = hex.terrainLevel(Terrains.MAGMA);
            sp |= (magma == 1) ? S_CRUST : ((magma >= 2) ? S_MAGMA : 0);
            sp |= hex.containsTerrain(Terrains.MUD) ? S_MUD : 0;
            int swamp = hex.terrainLevel(Terrains.SWAMP);
            sp |= (swamp == 1) ? S_SWAMP : ((swamp >= 2) ? S_QUICKSAND : 0);
            sp |= hex.containsTerrain(Terrains.TUNDRA) ? S_TUNDRA : 0;
            sp |= hex.containsTerrain(Terrains.SAND) ? S_SAND : 0;
            sp |= (hex.terrainLevel(Terrains.ROUGH) >= 2) ? S_ULTRA_ROUGH : 0;
            sp |= (hex.terrainLevel(Terrains.RUBBLE) >= 6) ? S_ULTRA_RUBBLE : 0;
            sp |= hex.containsTerrain(Terrains.HAZARDOUS_LIQUID) ? S_HAZARD : 0;
            sp |= hex.containsTerrain(Terrains.INDUSTRIAL) ? S_INDUSTRIAL : 0;
            if (!specialTerrain) {
                boolean roughish = ((sp & ~(S_JUNGLE | S_INDUSTRIAL)) != 0) || hex.containsTerrain(Terrains.SNOW);
                sp = 0;                         // (special terrain off: rough-type hexes, as before 0.9.1)
                rough[i] = roughish;
            }
            special[i] = sp;
            burning[i] = hex.containsTerrain(Terrains.FIRE);
            int sm = hex.terrainLevel(Terrains.SMOKE);
            smoke[i] = ((sm == 1) || (sm == 3)) ? 1 : (((sm == 2) || (sm == 4)) ? 2 : 0);
            fields[i] = specialTerrain && hex.containsTerrain(Terrains.FIELDS);
            paved[i] = hex.containsTerrain(Terrains.PAVEMENT) || hex.containsTerrain(Terrains.ROAD);
            if (((sp & S_ICE) != 0) && (water[i] > 0)) {
                iceDepth[i] = water[i];         // ice: the water's surface counts as clear ground [p. 59]
                water[i] = 0;
            }
            if (((sp & S_HAZARD) != 0) && (water[i] == 0) && (hex.terrainLevel(Terrains.HAZARDOUS_LIQUID) > 1)) {
                water[i] = 1;                   // (a hazardous pool without water terrain: as water, depth 1)
            }
            // rough and rubble +1" per inch; ultra rough / rubble have their own costs; rapids as rough
            rough[i] = rough[i] || (hex.containsTerrain(Terrains.ROUGH) && ((sp & S_ULTRA_ROUGH) == 0))
                  || (hex.containsTerrain(Terrains.RUBBLE) && ((sp & S_ULTRA_RUBBLE) == 0))
                  || hex.containsTerrain(Terrains.RAPIDS);
            roughProper[i] = hex.containsTerrain(Terrains.ROUGH);
            if (hex.containsTerrain(Terrains.BUILDING)) {
                building[i] = Math.max(1, hex.terrainLevel(Terrains.BLDG_ELEV));
                buildingType[i] = Math.max(1, Math.min(4, hex.terrainLevel(Terrains.BUILDING)));
                buildingCf[i] = asCf(hex.terrainLevel(Terrains.BLDG_CF), buildingType[i]);
            }
        }
        losCache = new byte[n * n];
        java.util.Arrays.fill(losCache, (byte) -1);
    }

    // --- coordinates ---------------------------------------------------------------

    /**
     * The hex as the simulator stores it: {elevation, woods, water depth, rough (0 no, 1 rubble / swamp / sand...,
     * 2 rough proper), building height + 100 x building type + 1000 x construction factor}.
     */
    public int[] hexRecord(int i) {
        boolean extra = rough[i] || ((special[i] & (S_DEEP_SNOW | S_ICE | S_MUD | S_SWAMP | S_QUICKSAND | S_SAND
              | S_ULTRA_ROUGH | S_ULTRA_RUBBLE | S_MAGMA)) != 0);
        return new int[] { elev[i], woods[i], water[i], roughProper[i] ? 2 : (extra ? 1 : 0),
                           building[i] + (100 * buildingType[i]) + (1000 * buildingCf[i]) };
    }

    /**
     * A building's construction factor on the Alpha Strike scale from MegaMek's (Total Warfare) one: a tenth, rounded
     * up; without one, the Alpha Strike default for the type (light 2, medium 3, heavy 4, hardened 16) [p. 73].
     */
    public static int asCf(int megamekCf, int type) {
        if (megamekCf > 0) {
            return (megamekCf + 9) / 10;
        }
        return switch (type) {
            case 1 -> 2;
            case 2 -> 3;
            case 3 -> 4;
            default -> 16;
        };
    }

    /** The construction factor left in a building hex (Alpha Strike scale; 0 = no building). */
    public int buildingCf(int i) {
        return (building[i] == 0) ? 0 : buildingCf[i];
    }

    /** Building type 1 light, 2 medium, 3 heavy, 4 hardened (0 = none). */
    public int buildingType(int i) {
        return (building[i] == 0) ? 0 : buildingType[i];
    }

    /** Height of the building in levels (0 = none). */
    public int buildingHeight(int i) {
        return building[i];
    }

    /**
     * Damage the building takes instead of a unit inside it (Alpha Strike Buildings Table, p. 73): infantry 1 / 2 / 3
     * / 4, other units 0 / 1 / 2 / 3 for light / medium / heavy / hardened.
     */
    public int absorption(int i, boolean infantry) {
        if (building[i] == 0) {
            return 0;
        }
        return infantry ? Math.max(1, buildingType[i]) : Math.max(0, buildingType[i] - 1);
    }

    /** Extra hexes of Move to go into this building hex: infantry 0, ProtoMechs 1, others 1-4 by type [p. 72]. */
    public int buildingCost(int i, int kind) {
        if ((building[i] == 0) || ((kind & ASUnit.K_INF) != 0)) {
            return 0;
        }
        return ((kind & ASUnit.K_PROTO) != 0) ? 1 : buildingType[i];
    }

    /** True if there is a building in this hex. */
    public boolean isBuilding(int i) {
        return building[i] != 0;
    }

    /**
     * How much damage the building in this hex takes instead of the infantry inside: the Infantry column of the Alpha
     * Strike Buildings Table [p. 73] (light 1, medium 2, heavy 3, hardened 4).
     */
    public int infantryAbsorption(int i) {
        return (building[i] == 0) ? 0 : Math.max(1, buildingType[i]);
    }

    /** The hex index (y * width + x) of a position. */
    public int index(Coords c) {
        return c.getY() * width + c.getX();
    }

    /** The position of a hex index. */
    public Coords coords(int i) {
        return new Coords(i % width, i / width);
    }

    /** True if x/y is on the board. */
    public boolean contains(int x, int y) {
        return (x >= 0) && (x < width) && (y >= 0) && (y < height);
    }

    /** The level a unit stands on in this hex (ground level minus water depth). */
    public int floor(int i) {
        return elev[i] - water[i];
    }

    /** The height of the solid things in this hex (ground plus buildings), for line of sight. */
    public int top(int i) {
        return elev[i] + building[i];
    }

    /** True if ground units can enter this hex. */
    public boolean passable(int i) {
        return (building[i] == 0) && (water[i] <= 1);
    }

    /** The level a unit stands on: the floor ('Mechs), or the surface (vehicles, also on water). */
    public int base(int i, int stand) {
        if (air(stand)) {
            return stand - STAND_AIR;
        }
        return ((stand & 1) != 0) ? elev[i] : floor(i);
    }

    /** The ground level of a hex (for water: its surface). */
    public int ground(int i) {
        return elev[i];
    }

    /** How far the woods or a building rise above the ground in this hex (woods 2 levels) [p. 71]. */
    public int obstacle(int i) {
        return Math.max(building[i], (woods[i] != 0) ? 2 : 0);
    }

    /** The lowest level a VTOL can fly at over this hex (just above the woods or roof). */
    public int minClear(int i) {
        return elev[i] + obstacle(i) + 1;
    }

    /** Can a VTOL land here? Not in woods or on a building; water only if amphibious [p. 36]. */
    public boolean canLandVtol(int i, boolean amphibious) {
        return (building[i] == 0) && (woods[i] == 0) && ((water[i] == 0) || amphibious);
    }

    /** Can a WiGE land here? Clear (or paved) terrain only, anything else is a crash [p. 36]. */
    public boolean canLandWige(int i) {
        return (building[i] == 0) && (woods[i] == 0) && (water[i] == 0) && !rough[i];
    }

    /** Can an airborne WiGE fly into b from a? Around woods and buildings, at most 2 levels up or down per hex. */
    public Integer wigeFlyCost(int a, int b, ASRules rules) {
        if ((building[b] != 0) || (woods[b] != 0)) {
            return null;
        }
        int change = Math.abs(elev[b] - elev[a]);
        return (change > rules.vehicleMaxLevelChange) ? null : (rules.costClear + (change * rules.vehicleCostPerLevel));
    }

    /**
     * True if a unit with this movement type can be in this hex at all (end a move or be placed there) [p. 34].
     *
     * @param motive ASUnit.MOT_* movement type
     * @param kind   ASUnit.K_* bits (amphibious...)
     */
    public boolean canStand(int i, int motive, int kind) {
        boolean small = (kind & (ASUnit.K_INF | ASUnit.K_PROTO)) != 0;
        if (building[i] != 0) {
            // only with the "units can enter buildings" rule [p. 72]: ground units on legs, tracks, wheels or hover;
            // not Large units (the building would collapse under them)
            boolean ground = (motive == ASUnit.MOT_LEGS) || (motive == ASUnit.MOT_TRACKED)
                  || (motive == ASUnit.MOT_WHEELED) || (motive == ASUnit.MOT_HOVER);
            return infantryBuildings && ground && ((kind & ASUnit.K_LG) == 0);
        }
        if (!specialAllows(i, motive, kind)) {
            return false;
        }
        int depth = water[i];
        if (small && (motive == ASUnit.MOT_LEGS)) {
            // infantry: no water (UMU isn't in yet); ProtoMechs like 'Mechs, depth 1 at most [p. 34]
            return ((kind & ASUnit.K_INF) != 0) ? (depth == 0) : (depth <= 1);
        }
        return switch (motive) {
            case ASUnit.MOT_NAVAL, ASUnit.MOT_SUB -> depth > 0;
            case ASUnit.MOT_VTOL -> true;                            // (in the air; see canLandVtol)
            case ASUnit.MOT_HOVER, ASUnit.MOT_WIGE -> woods[i] == 0;
            case ASUnit.MOT_TRACKED -> (depth == 0) || ((kind & ASUnit.K_AMP) != 0);
            case ASUnit.MOT_WHEELED, ASUnit.MOT_RAIL -> ((depth == 0) || ((kind & ASUnit.K_AMP) != 0))
                  && (woods[i] == 0) && !roughProper[i];
            default -> depth <= 1;
        };
    }

    /** Distance in hexes between two hexes. */
    public int distance(int a, int b) {
        int dq = Math.abs(cubeQ[a] - cubeQ[b]);
        int dr = Math.abs(cubeR[a] - cubeR[b]);
        int ds = Math.abs((cubeQ[a] + cubeR[a]) - (cubeQ[b] + cubeR[b]));
        return Math.max(dq, Math.max(dr, ds));
    }

    private int fromCube(int q, int r) {
        int x = q;
        int y = r + Math.floorDiv(x - (x & 1), 2);
        return contains(x, y) ? y * width + x : -1;
    }

    /** Neighbor in direction 0-5 (0 = north, clockwise), -1 = off the map. */
    public int neighbor(int i, int dir) {
        int x = i % width;
        int y = i / width;
        int odd = x & 1;
        int[][] steps = { { 0, -1 }, { 1, -1 + odd }, { 1, odd }, { 0, 1 }, { -1, odd }, { -1, -1 + odd } };
        int nx = x + steps[dir][0];
        int ny = y + steps[dir][1];
        return contains(nx, ny) ? ny * width + nx : -1;
    }

    /** Every hex within radius of center (same order as the Python simulator). */
    public List<Integer> within(int center, int radius) {
        List<Integer> out = new ArrayList<>();
        int q0 = cubeQ[center];
        int r0 = cubeR[center];
        for (int dq = -radius; dq <= radius; dq++) {
            int lo = Math.max(-radius, -dq - radius);
            int hi = Math.min(radius, -dq + radius);
            for (int dr = lo; dr <= hi; dr++) {
                int i = fromCube(q0 + dq, r0 + dr);
                if (i >= 0) {
                    out.add(i);
                }
            }
        }
        return out;
    }

    // --- facing ----------------------------------------------------------------------

    /** Angle from hex a to hex b in degrees, 0 = north (up), clockwise. */
    public double bearing(int a, int b) {
        double xa = 1.5 * (a % width);
        double ya = Math.sqrt(3) * ((a / width) + 0.5 * ((a % width) & 1));
        double xb = 1.5 * (b % width);
        double yb = Math.sqrt(3) * ((b / width) + 0.5 * ((b % width) & 1));
        double deg = Math.toDegrees(Math.atan2(xb - xa, -(yb - ya)));
        return pyMod(deg, 360.0);
    }

    static double pyMod(double a, double b) {
        double r = a % b;
        if ((r != 0) && ((r < 0) != (b < 0))) {
            r += b;
        }
        return r;
    }

    /** How far (in degrees) a bearing is from a facing; more than 90 means outside the front arc. */
    public static double angleOff(int facing, double bearing) {
        double d = pyMod(bearing - facing * 60, 360.0);
        return (d <= 180) ? d : 360 - d;
    }

    /** Front arc = the forward half (180 degrees). */
    public boolean inFrontArc(int a, int facing, int b) {
        return angleOff(facing, bearing(a, b)) <= 90.01;
    }

    /** Rear arc = the 60-degree wedge behind the unit (its rear hexside). */
    public boolean inRearArc(int a, int facing, int b) {
        return angleOff(facing, bearing(a, b)) >= 149.99;
    }

    /** The facing (0-5) that points from one hex toward another. */
    public int faceToward(int a, int b) {
        return (int) Math.floorMod((long) Math.floor((bearing(a, b) + 30) / 60), 6L);
    }

    // --- hex lines and line of sight ---------------------------------------------------

    private static double roundEven(double x) {
        return Math.rint(x); // Java rint = round half to even, like Python's round()
    }

    /** Hexes from a to b (both included), nudged a hair to one side; -1 = off the map. */
    public int[] line(int a, int b, double nudge) {
        int dist = distance(a, b);
        int[] out = new int[dist + 1];
        out[0] = a;
        if (dist == 0) {
            return out;
        }
        double fq = cubeQ[a] + 1e-6 * nudge;
        double fr = cubeR[a] + 2e-6 * nudge;
        double dq = (cubeQ[b] - cubeQ[a]) / (double) dist;
        double dr = (cubeR[b] - cubeR[a]) / (double) dist;
        int len = 1;
        for (int k = 1; k <= dist; k++) {
            double q = fq + dq * k;
            double r = fr + dr * k;
            double s = -q - r;
            double rq = roundEven(q);
            double rr = roundEven(r);
            double rs = roundEven(s);
            double eq = Math.abs(rq - q);
            double er = Math.abs(rr - r);
            double es = Math.abs(rs - s);
            if ((eq > er) && (eq > es)) {
                rq = -rr - rs;
            } else if (er > es) {
                rr = -rq - rs;
            }
            int iq = (int) rq;
            int ir = (int) rr;
            int y = ir + Math.floorDiv(iq - (iq & 1), 2);
            int i = contains(iq, y) ? y * width + iq : -1;
            if ((out[len - 1] != i) || (i < 0)) {
                out[len++] = i;
            }
        }
        return (len == out.length) ? out : java.util.Arrays.copyOf(out, len);
    }

    /** Both nudged lines from a to b (worked out from the lower hex number, then turned to run from a). */
    public int[][] lines(int a, int b) {
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        int[] l1 = line(lo, hi, 1.0);
        int[] l2 = line(lo, hi, -1.0);
        if (a != lo) {
            reverse(l1);
            reverse(l2);
        }
        return new int[][] { l1, l2 };
    }

    /**
     * True if something standing in a hex between a and b (not a or b) blocks the line of sight like a hill would:
     * topAt gives its top level in a hex (Integer.MIN_VALUE = nothing there). Used for Large units [p. 64]. When the
     * line runs along a hexside the defender picks, so either line being blocked is enough.
     */
    public boolean blockedBy(int a, int b, int sa, int st, java.util.function.IntUnaryOperator topAt) {
        int aTop = base(a, sa) + tall(sa);
        int tTop = base(b, st) + tall(st);
        for (int[] l : lines(a, b)) {
            int nn = l.length - 1;
            for (int k = 1; k < nn; k++) {
                if ((l[k] >= 0) && intervenes(topAt.applyAsInt(l[k]), aTop, tTop, k == 1, k == (nn - 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The first of the two nudged lines from a to b (always worked out from the lower hex number). */
    public int[] firstLine(int a, int b) {
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        int[] l = line(lo, hi, 1.0);
        if (a != lo) {
            reverse(l);
        }
        return l;
    }

    private static void reverse(int[] l) {
        for (int i = 0, j = l.length - 1; i < j; i++, j--) {
            int t = l[i];
            l[i] = l[j];
            l[j] = t;
        }
    }

    /** Line of sight result. */
    public record LOS(boolean blocked, boolean woods, boolean partial) {
        int code() {
            return (blocked ? 4 : 0) + (woods ? 2 : 0) + (partial ? 1 : 0);
        }

        static LOS of(int code) {
            return new LOS((code & 4) != 0, (code & 2) != 0, (code & 1) != 0);
        }
    }

    private LOS losOne(int a, int b, int[] line, int sa, int st) {
        int aTop = base(a, sa) + tall(sa);
        int tFloor = base(b, st);
        int tTop = tFloor + tall(st);
        if ((!onSurface(sa) && (water[a] >= 2)) || (!onSurface(st) && (water[b] >= 2))) {
            return new LOS(true, false, false);
        }
        int nn = line.length - 1;
        int woodsCount = 0;
        boolean woodsMod = cover(b) && !air(st);
        boolean partial = !onSurface(st) && (water[b] == 1);
        if (nn <= 1) {
            return new LOS(false, woodsMod, partial);
        }
        for (int k = 1; k < nn; k++) {
            int i = line[k];
            if (i < 0) {
                continue;
            }
            boolean nextA = k == 1;
            boolean nextT = k == nn - 1;
            int solid = top(i);
            if (intervenes(solid, aTop, tTop, nextA, nextT)) {
                return new LOS(true, false, false);
            }
            if (cover(i) && intervenes(elev[i] + 2, aTop, tTop, nextA, nextT)) {
                woodsCount++;
                woodsMod = true;
                if (woodsCount >= WOODS_BLOCK_AT) {
                    return new LOS(true, false, false);
                }
            }
            if (nextT && (solid >= tFloor + 1) && (aTop <= tTop)) {
                partial = true;
            }
        }
        return new LOS(false, woodsMod, partial);
    }

    /** Why the line of sight from a to b is blocked, in plain words (for the window; "" if it isn't). */
    public String blockReason(int a, int b) {
        return blockReason(a, b, STAND_MEK, STAND_MEK);
    }

    /**
     * Why the line of sight is blocked, for units of these heights (see STAND_MEK / STAND_VEHICLE).
     *
     * @param a  the attacker's hex
     * @param b  the target's hex
     * @param sa how the attacker stands
     * @param st how the target stands
     *
     * @return the reason ("" if it isn't blocked)
     */
    public String blockReason(int a, int b, int sa, int st) {
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        java.util.List<String> reasons = new java.util.ArrayList<>();
        for (double side : new double[] { 1.0, -1.0 }) {
            int[] line = line(lo, hi, side);
            if (a != lo) {
                reverse(line);
            }
            String why = blockReasonOne(a, b, line, sa, st);
            if (!why.isEmpty() && !reasons.contains(why)) {
                reasons.add(why);
            }
        }
        return String.join("; or ", reasons);
    }

    private String blockReasonOne(int a, int b, int[] line, int sa, int st) {
        if ((!onSurface(sa) && (water[a] >= 2)) || (!onSurface(st) && (water[b] >= 2))) {
            return ASMessages.getString("ASBoard.los.deepWater");
        }
        int aTop = base(a, sa) + tall(sa);
        int tTop = base(b, st) + tall(st);
        int nn = line.length - 1;
        java.util.List<String> woodsHexes = new java.util.ArrayList<>();
        for (int k = 1; k < nn; k++) {
            int i = line[k];
            if (i < 0) {
                continue;
            }
            boolean nextA = k == 1;
            boolean nextT = k == nn - 1;
            if (intervenes(top(i), aTop, tTop, nextA, nextT)) {
                return ASMessages.getString((building[i] > 0) ? "ASBoard.los.building" : "ASBoard.los.higherGround",
                      name(i));
            }
            if (cover(i) && intervenes(elev[i] + 2, aTop, tTop, nextA, nextT)) {
                woodsHexes.add(name(i));
                if (woodsHexes.size() >= WOODS_BLOCK_AT) {
                    return ASMessages.getString("ASBoard.los.woods", WOODS_BLOCK_AT, String.join(", ", woodsHexes));
                }
            }
        }
        return "";
    }

    private String name(int i) {
        return String.format("%02d%02d", i % width + 1, i / width + 1);
    }

    private static boolean intervenes(int level, int aTop, int tTop, boolean nextA, boolean nextT) {
        return ((level >= aTop) && (level >= tTop)) || (nextA && (level >= aTop)) || (nextT && (level >= tTop));
    }

    private static int score(LOS r) {
        return (r.blocked ? 100 : 0) + (r.woods ? 1 : 0) + (r.partial ? 1 : 0);
    }

    /** ASCE hex LOS between 'Mechs (2 levels tall). When the line runs along a hexside, the defender picks. */
    public LOS los(int a, int b) {
        return los(a, b, STAND_MEK, STAND_MEK);
    }

    /**
     * ASCE hex LOS between units of these heights [pp. 68-70]; when the line runs along a hexside, the defender picks.
     *
     * @param a  the attacker's hex
     * @param b  the target's hex
     * @param sa how the attacker stands (STAND_MEK, STAND_VEHICLE)
     * @param st how the target stands
     *
     * @return the line of sight
     */
    public LOS los(int a, int b, int sa, int st) {
        boolean meks = (sa == STAND_MEK) && (st == STAND_MEK);
        long key = ((((long) a * n) + b) << 24) | ((long) (sa & 0xFFF) << 12) | (st & 0xFFF);
        int code = meks ? losCache[a * n + b] : losOther.getOrDefault(key, (byte) -1);
        if (code >= 0) {
            return LOS.of(code);
        }
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        int[] l1 = line(lo, hi, 1.0);
        int[] l2 = line(lo, hi, -1.0);
        boolean same = java.util.Arrays.equals(l1, l2);
        if (a != lo) {
            reverse(l1);
            reverse(l2);
        }
        LOS r1 = losOne(a, b, l1, sa, st);
        LOS result = r1;
        if (!same) {
            LOS r2 = losOne(a, b, l2, sa, st);
            if (score(r2) > score(r1)) {
                result = r2;
            }
        }
        if (meks) {
            losCache[a * n + b] = (byte) result.code();
        } else {
            losOther.put(key, (byte) result.code());
        }
        return result;
    }

    /**
     * Hexes of Move for a unit with this movement type to step from a into b (null = not allowed) [pp. 34-36]:
     * the Movement Cost Table. Vehicles climb at most 1" per 1" and pay +4" per 1" of level change; hover and naval
     * units move on the surface of water like clear terrain.
     *
     * @param motive ASUnit.MOT_* movement type
     * @param kind   ASUnit.K_* bits (amphibious, wheeled support vehicle without off-road)
     */
    public Integer enterCost(int a, int b, ASRules rules, int motive, int kind) {
        boolean small = (kind & (ASUnit.K_INF | ASUnit.K_PROTO)) != 0;
        if ((motive == ASUnit.MOT_LEGS) && small) {
            return smallCost(a, b, rules, kind);
        }
        if ((motive == ASUnit.MOT_LEGS) || !canStand(b, motive, kind)) {
            return (motive == ASUnit.MOT_LEGS) ? enterCost(a, b, rules, kind) : null;
        }
        int change = Math.abs(elev[b] - elev[a]);             // (vehicles stay on the surface)
        if (change > rules.vehicleMaxLevelChange) {
            return null;
        }
        int cost = rules.costClear + change * rules.vehicleCostPerLevel;
        boolean onWater = water[b] > 0;
        if (rough[b] && !onWater && ((kind & ASUnit.K_LG) == 0)) {
            cost += rules.costRough;                          // (Large units: 1" less, p. 64)
        }
        if ((woods[b] != 0) && ((kind & (ASUnit.K_INF | ASUnit.K_LG)) == 0)) {
            cost += rules.costWoods;                          // (tracked only: the others can't enter woods;
        }                                                     // infantry pay 1" less: +0 [p. 34])
        if (onWater && ((motive == ASUnit.MOT_TRACKED) || (motive == ASUnit.MOT_WHEELED))) {
            cost += rules.costWater1;                         // amphibious: +1" on the water surface
        }
        if ((kind & ASUnit.K_NO_ORO) != 0) {
            cost += rules.costClear;                          // wheeled support vehicle without ORO: +1" per inch
        }
        return cost + buildingCost(b, kind) + specialCost(b, motive, kind);
    }

    /**
     * Hexes of Move for infantry on foot and ProtoMechs [pp. 34, 72]: at most 1" of level change per 1" moved (2
     * levels a hex); infantry pay +4" per 1" of level change (2 hexes a level) and nothing extra in woods or
     * buildings, ProtoMechs +2" (1 hex) like 'Mechs. Infantry stay out of water; ProtoMechs go into depth 1 (+1).
     */
    private Integer smallCost(int a, int b, ASRules rules, int kind) {
        if (!canStand(b, ASUnit.MOT_LEGS, kind)) {
            return null;
        }
        boolean infantry = (kind & ASUnit.K_INF) != 0;
        int change = infantry ? Math.abs(elev[b] - elev[a]) : Math.abs(floor(b) - floor(a));
        if (change > rules.vehicleMaxLevelChange) {
            return null;
        }
        int cost = rules.costClear + change * (infantry ? rules.vehicleCostPerLevel : rules.costPerLevel);
        if (rough[b]) {
            cost += rules.costRough;
        }
        if ((woods[b] != 0) && !infantry) {
            cost += rules.costWoods;
        }
        if (water[b] == 1) {
            cost += rules.costWater1;
        }
        return cost + buildingCost(b, kind) + specialCost(b, ASUnit.MOT_LEGS, kind);
    }

    /** Hexes of Move for a 'Mech to step from a into b (null = not allowed) [p. 34]. */
    public Integer enterCost(int a, int b, ASRules rules) {
        return enterCost(a, b, rules, 0);
    }

    /** As above; Large units (K_LG) pay nothing extra in woods and rough-type terrain (1" less, p. 64). */
    private Integer enterCost(int a, int b, ASRules rules, int kind) {
        boolean large = (kind & ASUnit.K_LG) != 0;
        if (!passable(b) && !((building[b] != 0) && canStand(b, ASUnit.MOT_LEGS, kind))) {
            return null;
        }
        if (!specialAllows(b, ASUnit.MOT_LEGS, kind)) {
            return null;
        }
        int change = Math.abs(floor(b) - floor(a));
        if (change > rules.maxLevelChange) {
            return null;
        }
        int cost = rules.costClear + change * rules.costPerLevel;
        if (rough[b] && !large) {
            cost += rules.costRough;
        }
        if ((woods[b] != 0) && !large) {
            cost += rules.costWoods;
        }
        if (water[b] == 1) {
            cost += rules.costWater1;
        }
        return cost + buildingCost(b, kind) + specialCost(b, ASUnit.MOT_LEGS, kind);
    }

    // --- special terrain [pp. 56-60] -------------------------------------------------------------

    /** The special terrain bits (S_*) of a hex. */
    public int special(int i) {
        return special[i];
    }

    /** True if the hex has this special terrain (an S_* bit). */
    public boolean hasSpecial(int i, int bits) {
        return (special[i] & bits) != 0;
    }

    /** True if the hex is on fire [p. 166]. */
    public boolean burning(int i) {
        return burning[i];
    }

    /** Smoke in the hex: 0 none, 1 light, 2 heavy [p. 167]. */
    public int smoke(int i) {
        return smoke[i];
    }

    /** True for planted fields (with the special terrain rule) [p. 60]. */
    public boolean fields(int i) {
        return fields[i];
    }

    /** True for pavement or a road (doesn't burn) [p. 166]. */
    public boolean paved(int i) {
        return paved[i];
    }

    /** Woods level (1 light, 2 heavy, 3 ultra; jungle counts too), 0 = none. */
    public int woodsLevel(int i) {
        return woods[i];
    }

    /** True for rough or rubble (not ultra). */
    public boolean rough(int i) {
        return rough[i];
    }

    /** Water under the ice of this hex (0 = no ice over water). */
    public int iceDepth(int i) {
        return iceDepth[i];
    }

    /** True if a hex blocks sight like woods: woods, jungle or heavy industrial terrain [p. 58]. */
    private boolean cover(int i) {
        return (woods[i] != 0) || ((special[i] & S_INDUSTRIAL) != 0);
    }

    /** True for a 'Mech (or a QuadVee as a 'Mech): legs, not infantry or a ProtoMech. */
    private static boolean mek(int motive, int kind) {
        return (motive == ASUnit.MOT_LEGS) && ((kind & (ASUnit.K_INF | ASUnit.K_PROTO | ASUnit.K_VEHICLE)) == 0);
    }

    /**
     * Additional Terrain Movement Cost Table, prohibited units [p. 59]: deep snow - wheeled; ice - naval; jungle -
     * vehicles; magma crust - infantry, naval, rail, wheeled; liquid magma - all but 'Mechs; ultra rough - naval,
     * rail, wheeled; the others - naval and rail. VTOLs (in the air) ignore it.
     */
    private boolean specialAllows(int i, int motive, int kind) {
        int sp = special[i];
        if ((sp == 0) || (motive == ASUnit.MOT_VTOL)) {
            return true;
        }
        boolean infantry = (kind & ASUnit.K_INF) != 0;
        boolean vehicle = (kind & ASUnit.K_VEHICLE) != 0;
        boolean wheeled = motive == ASUnit.MOT_WHEELED;
        boolean naval = (motive == ASUnit.MOT_NAVAL) || (motive == ASUnit.MOT_SUB);
        boolean rail = motive == ASUnit.MOT_RAIL;
        if ((naval || rail) && ((sp & ~S_ICE) != 0) && ((sp & S_HAZARD) == 0)) {
            return false;
        }
        if (naval && ((sp & S_ICE) != 0)) {
            return false;
        }
        if (((sp & S_DEEP_SNOW) != 0) && wheeled) {
            return false;
        }
        if (((sp & S_JUNGLE) != 0) && vehicle) {
            return false;
        }
        if (((sp & S_CRUST) != 0) && (infantry || wheeled)) {
            return false;
        }
        if (((sp & S_MAGMA) != 0) && !mek(motive, kind)) {
            return false;
        }
        return ((sp & S_ULTRA_ROUGH) == 0) || !wheeled;
    }

    /**
     * Extra hexes of Move to enter special terrain [p. 59] (each +1" per inch = +1 a hex): deep snow, ice (not hover
     * or WiGE), mud, liquid magma +1; jungle, ultra rough / rubble +2 (Large 'Mechs 1 less); swamp +1 for 'Mechs
     * and ProtoMechs, +2 for the others; sand +1 for infantry and wheeled units without DUN; heavy industrial +1 for
     * 'Mechs; tundra and magma crust +0.
     */
    public int specialCost(int i, int motive, int kind) {
        int sp = special[i];
        if ((sp == 0) || (motive == ASUnit.MOT_VTOL)) {
            return 0;
        }
        boolean infantry = (kind & ASUnit.K_INF) != 0;
        boolean proto = (kind & ASUnit.K_PROTO) != 0;
        boolean mek = mek(motive, kind);
        boolean floats = (motive == ASUnit.MOT_HOVER) || (motive == ASUnit.MOT_WIGE);
        boolean large = mek && ((kind & ASUnit.K_LG) != 0);
        int extra = 0;
        extra += ((sp & S_DEEP_SNOW) != 0) ? 1 : 0;
        extra += (((sp & S_ICE) != 0) && !floats) ? 1 : 0;
        extra += ((sp & S_MUD) != 0) ? 1 : 0;
        extra += ((sp & S_MAGMA) != 0) ? 1 : 0;
        extra += ((sp & S_JUNGLE) != 0) ? 2 - ((woods[i] != 0) ? 1 : 0) : 0;   // (woods +1 already paid)
        extra += ((sp & (S_ULTRA_ROUGH | S_ULTRA_RUBBLE)) != 0) ? (large ? 1 : 2) : 0;
        extra += ((sp & (S_SWAMP | S_QUICKSAND)) != 0) ? ((mek || proto) ? 1 : 2) : 0;
        extra += (((sp & S_SAND) != 0) && (infantry || ((motive == ASUnit.MOT_WHEELED)
              && ((kind & ASUnit.K_DUN) == 0)))) ? 1 : 0;
        extra += (((sp & S_INDUSTRIAL) != 0) && mek) ? 1 : 0;
        return extra;
    }

    /**
     * True if this unit could get stuck in the hex (Bogging Down) [p. 60]: mud, swamp / quicksand, tundra, deep snow,
     * magma (wheeled without DUN in sand); never hover or WiGE units (or VTOLs in the air).
     */
    public boolean canBogDown(int i, int motive, int kind) {
        int sp = special[i] & S_BOG;
        if ((sp == 0) || (motive == ASUnit.MOT_HOVER) || (motive == ASUnit.MOT_WIGE) || (motive == ASUnit.MOT_VTOL)) {
            return false;
        }
        if (sp == S_SAND) {
            return (motive == ASUnit.MOT_WHEELED) && ((kind & ASUnit.K_DUN) == 0);
        }
        return true;
    }

    /** Bog down target number modifier [p. 60]: +1 in tundra, magma crust, deep snow and mud. */
    public int bogMod(int i) {
        return ((special[i] & (S_TUNDRA | S_CRUST | S_DEEP_SNOW | S_MUD)) != 0) ? 1 : 0;
    }

    /** Height of the solid stuff (or woods) in a hex, for jumping over it. */
    public int terrainTop(int i) {
        return Math.max(elev[i] + building[i], (woods[i] != 0) ? elev[i] + 2 : elev[i]);
    }

    public boolean isWoods(int i) {
        return woods[i] != 0;
    }

    /** Water depth in this hex (0 = no water). */
    public int waterDepth(int i) {
        return water[i];
    }
}
