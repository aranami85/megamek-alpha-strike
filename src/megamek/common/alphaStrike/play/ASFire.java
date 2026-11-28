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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.ASMessages;
import megamek.common.units.Terrains;

/**
 * Fire and smoke [pp. 166-167] (optional rule "Smoke and fire" in AS Settings). Fires start from inferno ammo,
 * artillery, missed indirect attacks and attacks on units inside buildings (2d6 against the Fire Tables); they burn,
 * spread downwind, make smoke that drifts downwind and dissipates, and burn out. Fires and smoke are put on the
 * MegaMek map as FIRE / SMOKE terrain (so they show on the map); what the rules need to remember (timers, terrain
 * factor left) is in the conditions (ASEnvironment.fires / smokeLeft), which are saved with the battle.
 */
final class ASFire {

    /** "Cannot burn" in the Fire Tables. */
    static final int NA = 99;

    private final ASEngine engine;
    private final ASGame game;

    ASFire(ASEngine engine, ASGame game) {
        this.engine = engine;
        this.game = game;
    }

    private ASBoard board() {
        return game.asBoard();
    }

    private ASEnvironment env() {
        return game.getRules().env;
    }

    /** True if the optional rule is on. */
    boolean on() {
        return game.getRules().smokeFire && (env() != null);
    }

    private static String msg(String key, Object... args) {
        return (args.length == 0) ? ASMessages.getString(key) : ASMessages.getString(key, args);
    }

    /**
     * The base number to start a fire in a hex [p. 166] (intentional / accidental): building 9/10, heavy industrial
     * 4/6, magma 4/6, jungle 7/10, woods 6/9, rough 12/12, clear 11/11; water and pavement can't burn (NA).
     */
    int baseTarget(int hex, boolean intentional) {
        ASBoard b = board();
        if (b.waterDepth(hex) > 0) {
            return NA;
        }
        if (b.isBuilding(hex)) {
            return intentional ? 9 : 10;
        }
        if (b.hasSpecial(hex, ASBoard.S_INDUSTRIAL | ASBoard.S_CRUST | ASBoard.S_MAGMA)) {
            return intentional ? 4 : 6;
        }
        if (b.hasSpecial(hex, ASBoard.S_JUNGLE)) {
            return intentional ? 7 : 10;
        }
        if (b.woodsLevel(hex) > 0) {
            return intentional ? 6 : 9;
        }
        if (b.paved(hex)) {
            return NA;
        }
        if (b.rough(hex) || b.hasSpecial(hex, ASBoard.S_ULTRA_ROUGH | ASBoard.S_ULTRA_RUBBLE)) {
            return 12;
        }
        return 11;
    }

    /**
     * Fire Starting Target Modifiers [p. 166]: terrain (deep snow +3, ice +4, mud +5, swamp +5, tundra +0, planted
     * fields -2), atmosphere (trace +5, thin +3, thick -2, very thick -4; vacuum NA), temperature (cold +1, hot -2),
     * wind (force 2 +1, 3 +2, 4 +4; tornado NA), rain +1 / +2, snow, hail, sleet +1, blizzard +2.
     *
     * @param timed set [0] true if the fire would burn out by itself after 1D6 turns (the * conditions)
     */
    int conditionMods(int hex, boolean[] timed) {
        ASBoard b = board();
        ASEnvironment e = env();
        int mod = 0;
        if (b.hasSpecial(hex, ASBoard.S_DEEP_SNOW)) {
            mod += 3;
            timed[0] = true;
        }
        if (b.hasSpecial(hex, ASBoard.S_ICE)) {
            mod += 4;
            timed[0] = true;
        }
        if (b.hasSpecial(hex, ASBoard.S_MUD | ASBoard.S_SWAMP | ASBoard.S_QUICKSAND)) {
            mod += 5;
            timed[0] = true;
        }
        if (b.hasSpecial(hex, ASBoard.S_TUNDRA)) {
            timed[0] = true;
        }
        if (b.fields(hex)) {
            mod -= 2;
        }
        switch (e.atmosphere) {
            case ASEnvironment.VACUUM -> mod += NA;
            case ASEnvironment.TRACE -> mod += 5;
            case ASEnvironment.THIN -> mod += 3;
            case ASEnvironment.THICK -> mod -= 2;
            case ASEnvironment.VERY_THICK -> mod -= 4;
            default -> { }
        }
        mod += (e.temperature < 0) ? 1 : ((e.temperature > 0) ? -2 : 0);
        if (e.tornado > 0) {
            mod += NA;
        } else {
            mod += switch (e.wind) {
                case 2 -> 1;
                case 3 -> 2;
                case 4 -> 4;
                default -> 0;
            };
        }
        mod += e.rain + e.snow;
        return mod;
    }

    /**
     * Tries to start a fire in a hex [p. 166]: 2d6 against the base number + modifiers; inferno ammo starts one
     * automatically (not in a vacuum, under water or in rapids; even on water and pavement).
     *
     * @param hex         the hex
     * @param intentional an intentional fire (spreading fires use it too)
     * @param extra       other modifiers (IF +1, HT -2, spreading +1)
     * @param inferno     set by inferno ammo
     * @param report      the battle log
     *
     * @return true if it burns now
     */
    boolean tryStart(int hex, boolean intentional, int extra, boolean inferno, List<String> report) {
        if (!on() || (hex < 0) || board().burning(hex) || env().fires.containsKey(hex)) {
            return false;
        }
        ASBoard b = board();
        boolean[] timed = { false };
        int mods = conditionMods(hex, timed);
        String where = b.coords(hex).getBoardNum();
        if (inferno) {
            if ((env().atmosphere == ASEnvironment.VACUUM) || (b.waterDepth(hex) > 1)) {
                return false;
            }
            report.add(msg("ASEngine.report.fireInferno", where));
            ignite(hex, true, false);
            return true;
        }
        int base = baseTarget(hex, intentional);
        if ((base >= NA) || (mods >= NA / 2)) {
            return false;
        }
        int tn = base + mods + extra;
        if (tn > 12) {
            return false;
        }
        int roll = engine.roll2d6();
        boolean lit = roll >= tn;
        report.add(msg(lit ? "ASEngine.report.fireStarts" : "ASEngine.report.fireNot", where, tn, roll));
        if (lit) {
            ignite(hex, false, timed[0]);
        }
        return lit;
    }

    /** Sets a hex on fire: the timer (1D6 turns in the * conditions), what is there to burn (terrain factor). */
    private void ignite(int hex, boolean inferno, boolean timed) {
        ASBoard b = board();
        int turns = -1;
        if (inferno && (env().tornado > 0)) {
            turns = 1;                                 // inferno in a tornado: out after 1 turn
        } else if (timed && !inferno) {
            turns = 1 + engine.d6();                  // (counted down from the End Phase it starts in)
        }
        int tf = terrainFactor(hex);
        boolean heavy = inferno || (b.woodsLevel(hex) >= 3) || (b.buildingType(hex) >= 3);
        env().fires.put(hex, new int[] { turns, tf, inferno ? 1 : 0, heavy ? 1 : 0, game.getCurrentRound() });
        engine.setTerrain(hex, Terrains.FIRE, inferno ? 2 : 1);
    }

    /**
     * Terrain Factor of what burns [p. 173]: woods 20, jungle 25, planted fields 9, tundra 21, a building its
     * construction factor (fire takes 2 a turn from it); -1 = nothing to burn (out after 1 turn).
     */
    int terrainFactor(int hex) {
        ASBoard b = board();
        if (b.isBuilding(hex)) {
            return 0;                                  // (buildings: the CF itself goes down, see endPhase)
        }
        if (b.hasSpecial(hex, ASBoard.S_JUNGLE)) {
            return 25;
        }
        if (b.woodsLevel(hex) > 0) {
            return 20;
        }
        if (b.hasSpecial(hex, ASBoard.S_TUNDRA)) {
            return 21;
        }
        if (b.fields(hex)) {
            return 9;
        }
        return -1;
    }

    /** Puts a fire out: no FIRE terrain, no record (its smoke stays 2 more turns). */
    void extinguish(int hex, List<String> report, String why) {
        if (env().fires.remove(hex) != null) {
            engine.setTerrain(hex, Terrains.FIRE, 0);
            env().smokeLeft.put(hex, 2);
            report.add(msg(why, board().coords(hex).getBoardNum()));
        }
    }

    /**
     * A unit goes into a burning hex [p. 167]: a unit with a heat scale builds up 1 heat in the End Phase, others take
     * 1 damage; fire resistant (FR) units ignore it.
     *
     * @return true if it was affected
     */
    boolean entersFire(ASUnit u, int hex, List<String> report) {
        if (!on() || !board().burning(hex) || u.has(ASUnit.F_FR) || u.airborne) {
            return false;
        }
        if (u.usesHeat()) {
            if (!u.fireHeat) {
                u.fireHeat = true;
                report.add(msg("ASEngine.report.fireHeat", u.name));
            }
        } else if (!u.fireHurt) {
            u.fireHurt = true;
            report.add(msg("ASEngine.report.fireHurts", u.name));
            engine.damage(u, 1, null, false, true, report);
        }
        return true;
    }

    /**
     * The fire and smoke steps of the End Phase [p. 166]: 1 smoke dissipates, 2 smoke drifts, 3 fires spread, 4 fires
     * make new smoke, 5 fires burn out.
     */
    void endPhase(List<String> report) {
        if (!on()) {
            return;
        }
        ASEnvironment e = env();
        ASBoard b = board();
        int round = game.getCurrentRound();
        // 1. dissipation: smoke not over a fire, 2d6 + wind (2 +1, 3 +2, 4 +5, tornado +10); 10+ = one step lighter
        int windMod = (e.tornado > 0) ? 10 : switch (e.wind) {
            case 2 -> 1;
            case 3 -> 2;
            case 4 -> 5;
            default -> 0;
        };
        for (int hex = 0; hex < b.n; hex++) {
            int level = b.smoke(hex);
            if ((level == 0) || b.burning(hex)) {
                continue;
            }
            int left = e.smokeLeft.getOrDefault(hex, 2) - 1;
            int roll = engine.roll2d6() + windMod;
            if ((roll >= 10) || (left <= 0)) {
                level = (left <= 0) ? 0 : level - 1;
            }
            setSmoke(hex, level);
            if (level == 0) {
                e.smokeLeft.remove(hex);
            } else {
                e.smokeLeft.put(hex, left);
            }
        }
        // 3. spreading: each fire that started before this turn tries the 3 hexes downwind (120 degrees), +1
        boolean calm = (e.wind == 0) && (e.tornado == 0);
        if (!calm) {
            for (Map.Entry<Integer, int[]> f : new ArrayList<>(e.fires.entrySet())) {
                if (f.getValue()[4] >= round) {
                    continue;
                }
                for (int turn = -1; turn <= 1; turn++) {
                    int n = b.neighbor(f.getKey(), Math.floorMod(e.windDir + turn, 6));
                    if ((n >= 0) && !e.fires.containsKey(n)) {
                        if (tryStart(n, true, 1, false, report)) {
                            report.add(msg("ASEngine.report.fireSpreads", b.coords(n).getBoardNum()));
                            e.fires.get(n)[4] = round;        // (a new fire doesn't spread this turn)
                        }
                    }
                }
            }
        }
        // 2 + 4. smoke over every fire, drifting downwind 2" x wind force (at most 6" = 3 hexes)
        int drift = calm ? 0 : Math.min(3, Math.max(1, e.wind));
        for (Map.Entry<Integer, int[]> f : e.fires.entrySet()) {
            int level = (f.getValue()[3] == 1) ? 2 : 1;
            int hex = f.getKey();
            raiseSmoke(hex, level);
            for (int k = 0; (k < drift) && (hex >= 0); k++) {
                hex = b.neighbor(hex, e.windDir);
                if (hex >= 0) {
                    raiseSmoke(hex, level);
                    e.smokeLeft.put(hex, 2);
                }
            }
        }
        // 5. burning out: the timer, or the terrain factor (2 a turn; at 0 the terrain is gone), or nothing to burn
        for (Map.Entry<Integer, int[]> f : new ArrayList<>(e.fires.entrySet())) {
            int hex = f.getKey();
            int[] st = f.getValue();
            if (st[0] > 0) {
                st[0]--;
                if (st[0] == 0) {
                    extinguish(hex, report, "ASEngine.report.fireOut");
                    continue;
                }
            }
            if (b.isBuilding(hex)) {
                engine.damageBuilding(hex, 2, report);
                if (!game.asBoard().isBuilding(hex)) {
                    extinguish(hex, report, "ASEngine.report.fireOut");
                }
                continue;
            }
            if (st[1] < 0) {
                if (st[4] < round) {
                    extinguish(hex, report, "ASEngine.report.fireOut");   // nothing to burn: out after 1 turn
                }
                continue;
            }
            st[1] -= 2;
            if (st[1] <= 0) {
                burnedAway(hex, report);
                extinguish(hex, report, "ASEngine.report.fireOut");
            }
        }
    }

    /** Terrain Factor gone [p. 173]: woods, jungle, planted fields and tundra become rough. */
    private void burnedAway(int hex, List<String> report) {
        for (int t : new int[] { Terrains.WOODS, Terrains.JUNGLE, Terrains.FIELDS, Terrains.TUNDRA,
              Terrains.FOLIAGE_ELEV }) {
            engine.setTerrain(hex, t, 0);
        }
        engine.setTerrain(hex, Terrains.ROUGH, 1);
        report.add(msg("ASEngine.report.burnedAway", board().coords(hex).getBoardNum()));
    }

    private void raiseSmoke(int hex, int level) {
        if (board().smoke(hex) < level) {
            setSmoke(hex, level);
        }
    }

    private void setSmoke(int hex, int level) {
        if (board().smoke(hex) != level) {
            engine.setTerrain(hex, Terrains.SMOKE, level);
        }
    }

    /**
     * Area-effect damage of 4 or more puts out fires in the area [p. 167]; less may start them (accidental fires).
     *
     * @param hexes  the area
     * @param damage the damage (Alpha Strike points)
     */
    void areaEffect(List<Integer> hexes, int damage, List<String> report) {
        if (!on()) {
            return;
        }
        if (damage >= 4) {
            for (int hex : hexes) {
                extinguish(hex, report, "ASEngine.report.fireBlownOut");
            }
            return;
        }
        for (int hex : hexes) {
            tryStart(hex, false, 0, false, report);
        }
    }
}
