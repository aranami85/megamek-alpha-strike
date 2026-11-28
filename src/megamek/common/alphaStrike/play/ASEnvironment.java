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
import java.util.ArrayList;
import java.util.List;

import megamek.common.alphaStrike.ASMessages;
import megamek.common.planetaryConditions.Atmosphere;
import megamek.common.planetaryConditions.Light;
import megamek.common.planetaryConditions.PlanetaryConditions;
import megamek.common.planetaryConditions.Weather;
import megamek.common.planetaryConditions.Wind;

/**
 * The battlefield's environmental conditions in Alpha Strike terms [pp. 58-63]: darkness, rain, snow and hail, fog,
 * blowing sand, wind, gravity, temperature, atmosphere, EMI and earthquakes. They are picked in MegaMek's Planetary
 * Conditions window in the lobby and turned into these categories when the battle starts ({@link #from}).
 */
public class ASEnvironment implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Darkness [p. 62]: 0 day, 1 dusk / dawn (+1), 2 night (+2), 3 moonless night (+3), 4 pitch black (+4). */
    public int light;
    /** Rainfall: 0 none, 1 light to heavy (+1), 2 torrential downpour (+2). */
    public int rain;
    /** Snowfall and hail: 0 none, 1 light to heavy / sleet (+1), 2 blizzard (+2). */
    public int snow;
    /** Heavy fog (+1). */
    public boolean heavyFog;
    /** Blowing sand (+2). */
    public boolean blowingSand;
    /** Wind force category 0-4 [p. 63]. */
    public int wind;
    /** Tornado: 0 none, 1 F1-F3 (+2), 2 F4 (+3), 3 F5 (+4). */
    public int tornado;
    /** Gravity in G (1.0 = standard) [p. 62]. */
    public double gravity = 1.0;
    /** Temperature [p. 62]: -1 extreme cold (below -30 C), 0 normal, 1 extreme heat (above 50 C). */
    public int temperature;
    /** Atmosphere [p. 61]: 0 vacuum, 1 trace, 2 thin, 3 standard, 4 thick, 5 very thick. */
    public int atmosphere = 3;
    /** Electromagnetic interference over the whole battlefield (+2 to weapon attacks, ECM range x2) [p. 62]. */
    public boolean emi;

    // the optional parts, switched in AS Settings
    /** Earthquakes may happen: 2d6 = 12 in an End Phase starts one [p. 62]. */
    public boolean earthquakes;
    /** Variable winds: the wind force is rolled again (1D6, Prevailing Winds Table) every End Phase [p. 63]. */
    public boolean variableWind;

    // state during the battle
    /** Strength (2d6) of the earthquake shaking the battlefield this turn, 0 = none. */
    public int quake;
    /** Strength of an earthquake that starts next turn (rolled in the End Phase), 0 = none. */
    public int quakeNext;

    /** An earthquake starts in this round (set in AS Settings), 0 = none / random. */
    public int quakeRound;
    /** The direction the wind blows toward (hex direction 0-5, 0 = north), rolled with 1D6 [p. 63]. */
    public int windDir;
    /**
     * Fires burning [p. 166]: hex -> {turns left (-1 = no timer), terrain factor left (-1 = nothing to burn),
     * inferno (0/1), heavy smoke (0/1), round it started}.
     */
    public java.util.Map<Integer, int[]> fires = new java.util.HashMap<>();
    /** Smoke not over a fire [p. 167]: hex -> turns it stays (it goes 2 turns after its fire is out). */
    public java.util.Map<Integer, Integer> smokeLeft = new java.util.HashMap<>();

    public static final int VACUUM = 0, TRACE = 1, THIN = 2, STANDARD = 3, THICK = 4, VERY_THICK = 5;

    // --- the Battlefield tab of AS Settings: a choice per condition, "r" = random -------------------------

    /** The conditions in AS Settings, in the dialog's order. */
    public static final List<String> ITEMS = List.of("light", "precip", "fog", "sand", "wind", "grav", "temp", "atmo",
          "emi");
    /** The settings when nothing is changed: no effect on the game. */
    public static final String DEFAULT_SPEC = "light:0,precip:0,fog:0,sand:0,wind:0,grav:100,temp:n,atmo:3,emi:0,"
          + "quake:off,varwind:0";
    /** Random. */
    public static final String RANDOM = "r";

    /** The choices for a condition (codes; the first is "no effect"); RANDOM is always offered as well. */
    public static List<String> choices(String item) {
        return switch (item) {
            case "light" -> List.of("0", "1", "2", "3", "4");
            case "precip" -> List.of("0", "1", "2", "3", "4");
            case "fog", "sand", "emi" -> List.of("0", "1");
            case "wind" -> List.of("0", "1", "2", "3", "4", "5", "6", "7");
            case "grav" -> List.of("100", "20", "50", "70", "80", "90", "110", "120", "150", "200");
            case "temp" -> List.of("n", "c", "h");
            case "atmo" -> List.of("3", "0", "1", "2", "4", "5");
            default -> List.of("0");
        };
    }

    /** The settings as a map (missing or unknown values: no effect). */
    public static java.util.Map<String, String> parseSpec(String spec) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (String part : DEFAULT_SPEC.split(",")) {
            String[] kv = part.split(":");
            out.put(kv[0], kv[1]);
        }
        if (spec == null) {
            return out;
        }
        for (String part : spec.split(",")) {
            String[] kv = part.split(":");
            if ((kv.length != 2) || !out.containsKey(kv[0])) {
                continue;
            }
            String key = kv[0];
            String value = kv[1].trim().toLowerCase();
            boolean ok = switch (key) {
                case "quake" -> value.equals("off") || value.equals(RANDOM) || value.matches("[0-9]{1,3}");
                case "varwind" -> value.equals("0") || value.equals("1");
                default -> value.equals(RANDOM) || choices(key).contains(value);
            };
            if (ok) {
                out.put(key, value);
            }
        }
        return out;
    }

    /** The settings as text (for the chat command and the lobby line; no spaces). */
    public static String encodeSpec(java.util.Map<String, String> spec) {
        List<String> parts = new ArrayList<>();
        spec.forEach((k, v) -> parts.add(k + ":" + v));
        return String.join(",", parts);
    }

    /** True if the settings change nothing. */
    public static boolean isDefaultSpec(String spec) {
        return parseSpec(spec).equals(parseSpec(DEFAULT_SPEC));
    }

    /** "Night, rain, wind: random, earthquakes" - the settings that aren't "no effect", for the lobby. */
    public static String specWords(String spec) {
        java.util.Map<String, String> s = parseSpec(spec);
        java.util.Map<String, String> d = parseSpec(DEFAULT_SPEC);
        List<String> words = new ArrayList<>();
        for (String item : ITEMS) {
            String v = s.get(item);
            if (!v.equals(d.get(item))) {
                words.add(ASMessages.getString("ASEnvironment.item." + item) + ": " + choiceName(item, v));
            }
        }
        String q = s.get("quake");
        if (!q.equals("off")) {
            words.add(q.equals(RANDOM) ? msg("ASEnvironment.quakeRandom") : msg("ASEnvironment.quakeRound", q));
        }
        if (s.get("varwind").equals("1")) {
            words.add(msg("ASEnvironment.variableWind"));
        }
        return words.isEmpty() ? msg("ASEnvironment.noConditions") : String.join(", ", words);
    }

    /** A choice's name in the dialog ("Night", "Random"...). */
    public static String choiceName(String item, String code) {
        if (RANDOM.equals(code)) {
            return msg("ASEnvironment.random");
        }
        if (item.equals("grav")) {
            return String.format(java.util.Locale.ROOT, "%.1f G", Integer.parseInt(code) / 100.0);
        }
        return msg("ASEnvironment.choice." + item + "." + code);
    }

    /**
     * The battle's conditions from the AS Settings, random ones rolled now [pp. 61-64]: atmosphere first (it limits
     * the weather), the wind on the Prevailing Winds Table with the atmosphere's modifier (tornadoes: Tornado Force
     * Rating Table). The rulebook has no tables for the other conditions; for them a 2d6 roll mostly gives "no
     * effect" (see the house tables in the code), within what the atmosphere allows.
     *
     * @param spec  the settings
     * @param d6    the die
     * @param notes what was rolled (lines for the lobby chat)
     *
     * @return the conditions
     */
    public static ASEnvironment fromSpec(String spec, java.util.function.IntSupplier d6, List<String> notes) {
        java.util.Map<String, String> s = parseSpec(spec);
        ASEnvironment env = new ASEnvironment();
        // atmosphere (house table: 2 trace, 3 thin, 4-10 standard, 11 thick, 12 very thick; never vacuum)
        env.atmosphere = pick(s.get("atmo"), d6, notes, "atmo", new int[] { TRACE, THIN, STANDARD, STANDARD,
              STANDARD, STANDARD, STANDARD, STANDARD, STANDARD, THICK, VERY_THICK }, Integer::parseInt);
        boolean airless = env.atmosphere == VACUUM;
        boolean trace = env.atmosphere == TRACE;
        // temperature (house: 2-3 cold, 4-11 normal, 12 hot)
        int t = pick(s.get("temp"), d6, notes, "temp", new int[] { -1, -1, 0, 0, 0, 0, 0, 0, 0, 0, 1 },
              v -> v.equals("c") ? -1 : (v.equals("h") ? 1 : 0));
        env.temperature = t;
        // light (house: 2-6 day, 7-8 dusk / dawn, 9-10 night, 11 moonless, 12 pitch black)
        env.light = pick(s.get("light"), d6, notes, "light", new int[] { 0, 0, 0, 0, 0, 1, 1, 2, 2, 3, 4 },
              Integer::parseInt);
        // precipitation (house: 2-7 none, 8-9 rain / snow, 10 downpour, 11 snow, 12 blizzard)
        int precip = pick(s.get("precip"), d6, notes, "precip", new int[] { 0, 0, 0, 0, 0, 0, 1, 1, 2, 3, 4 },
              Integer::parseInt);
        if (RANDOM.equals(s.get("precip"))) {
            if ((t < 0) && (precip == 1 || precip == 2)) {
                precip += 2;                             // (cold: snow instead of rain)
            } else if ((t > 0) && (precip >= 3)) {
                precip -= 2;                             // (hot: rain instead of snow)
            }
        }
        if (trace && ((precip == 2) || (precip == 4))) {
            precip -= 1;                                 // trace atmosphere: no heavy rain / snow [p. 61]
        }
        env.rain = (precip == 1) ? 1 : ((precip == 2) ? 2 : 0);
        env.snow = (precip == 3) ? 1 : ((precip == 4) ? 2 : 0);
        env.heavyFog = pick(s.get("fog"), d6, notes, "fog", new int[] { 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1 },
              Integer::parseInt) == 1;
        env.blowingSand = (pick(s.get("sand"), d6, notes, "sand", new int[] { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1 },
              Integer::parseInt) == 1) && (precip == 0);
        // gravity (house: 2 0.5, 3 0.7, 4 0.8, 5-9 1.0, 10 1.2, 11 1.5, 12 2.0)
        env.gravity = pick(s.get("grav"), d6, notes, "grav", new int[] { 50, 70, 80, 100, 100, 100, 100, 100, 120,
              150, 200 }, Integer::parseInt) / 100.0;
        env.emi = pick(s.get("emi"), d6, notes, "emi", new int[] { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1 },
              Integer::parseInt) == 1;
        // wind: picked, or the Prevailing Winds Table [p. 63]
        String w = s.get("wind");
        if (RANDOM.equals(w)) {
            int die = d6.getAsInt();
            env.wind = env.rollWind(die);
            if (env.tornado > 0) {
                env.tornado = tornadoRating(d6.getAsInt() + d6.getAsInt());
            }
            notes.add(msg("ASEnvironment.rolledWind", die, env.tornado > 0 ? choiceName("wind",
                  String.valueOf(4 + env.tornado)) : choiceName("wind", String.valueOf(env.wind))));
        } else {
            int code = Integer.parseInt(w);
            env.wind = Math.min(code, 4);
            env.tornado = Math.max(0, code - 4);
        }
        if ((env.atmosphere == THIN) && (env.tornado > 1)) {
            env.tornado = 1;                             // thin atmosphere: no tornado above F3 [p. 61]
        }
        if (trace) {
            env.tornado = 0;
            env.wind = Math.min(env.wind, 4);
        }
        if (airless) {
            env.rain = env.snow = env.wind = env.tornado = 0;
            env.heavyFog = env.blowingSand = false;
        }
        if ((env.wind > 0) || (env.tornado > 0) || s.get("varwind").equals("1")) {
            env.windDir = d6.getAsInt() - 1;              // wind direction: 1D6 on the AoE template [p. 63]
        }
        String q = s.get("quake");
        env.earthquakes = q.equals(RANDOM);
        env.quakeRound = q.matches("[0-9]+") ? Integer.parseInt(q) : 0;
        env.variableWind = s.get("varwind").equals("1") && !airless;
        return env;
    }

    /** Tornado Force Rating Table [p. 63]: 2-3 F1, 4-6 F2, 7-10 F3 (all "F1-F3" here), 11 F4, 12 F5. */
    static int tornadoRating(int roll2d6) {
        return (roll2d6 >= 12) ? 3 : ((roll2d6 == 11) ? 2 : 1);
    }

    /** A setting's value, or a 2d6 roll on its house table when it is random (the result goes to the notes). */
    private static int pick(String value, java.util.function.IntSupplier d6, List<String> notes, String item,
          int[] table, java.util.function.ToIntFunction<String> parse) {
        if (!RANDOM.equals(value)) {
            return parse.applyAsInt(value);
        }
        int roll = d6.getAsInt() + d6.getAsInt();
        int result = table[roll - 2];
        String code = switch (item) {
            case "temp" -> (result < 0) ? "c" : ((result > 0) ? "h" : "n");
            default -> String.valueOf(result);
        };
        notes.add(msg("ASEnvironment.rolled", msg("ASEnvironment.item." + item), roll, choiceName(item, code)));
        return result;
    }

    /** True if nothing unusual is set (the standard battlefield). */
    public boolean isStandard() {
        return (light == 0) && (rain == 0) && (snow == 0) && !heavyFog && !blowingSand && (wind == 0)
              && (tornado == 0) && (gravity == 1.0) && (temperature == 0) && (atmosphere == STANDARD) && !emi
              && !earthquakes && !variableWind && (quakeRound == 0);
    }

    /**
     * The conditions from MegaMek's planetary conditions (the lobby's Planetary Conditions window).
     *
     * @param pc the planetary conditions
     *
     * @return the Alpha Strike conditions
     */
    public static ASEnvironment from(PlanetaryConditions pc) {
        ASEnvironment env = new ASEnvironment();
        if (pc == null) {
            return env;
        }
        Light l = pc.getLight();
        env.light = switch (l) {
            case DUSK -> 1;
            case FULL_MOON -> 2;
            case MOONLESS -> 3;
            case PITCH_BLACK -> 4;
            default -> 0;            // daylight, glare and solar flare: no darkness modifier
        };
        Weather w = pc.getWeather();
        Wind wind = pc.getWind();
        env.wind = switch (wind) {
            case LIGHT_GALE -> 1;
            case MOD_GALE -> 2;
            case STRONG_GALE -> 3;
            case STORM, TORNADO_F1_TO_F3, TORNADO_F4 -> 4;
            default -> 0;
        };
        env.tornado = (wind == Wind.TORNADO_F1_TO_F3) ? 1 : ((wind == Wind.TORNADO_F4) ? 2 : 0);
        switch (w) {
            case LIGHT_RAIN, MOD_RAIN, HEAVY_RAIN, GUSTING_RAIN, LIGHTNING_STORM -> env.rain = 1;
            case DOWNPOUR -> env.rain = 2;
            case LIGHT_SNOW, MOD_SNOW, SNOW_FLURRIES, SLEET, LIGHT_HAIL, HEAVY_HAIL -> env.snow = 1;
            case HEAVY_SNOW -> env.snow = (env.wind >= 3) ? 2 : 1;      // heavy snow in a strong gale = blizzard
            case ICE_STORM -> env.snow = 2;
            default -> { }
        }
        env.heavyFog = pc.getFog() == megamek.common.planetaryConditions.Fog.FOG_HEAVY;
        env.blowingSand = pc.isBlowingSand();
        env.gravity = Math.round(pc.getGravity() * 100) / 100.0;
        if (env.gravity <= 0) {
            env.gravity = 1.0;
        }
        int t = pc.getTemperature();
        env.temperature = (t < -30) ? -1 : ((t > 50) ? 1 : 0);
        Atmosphere a = pc.getAtmosphere();
        env.atmosphere = switch (a) {
            case VACUUM -> VACUUM;
            case TRACE -> TRACE;
            case THIN -> THIN;
            case HIGH -> THICK;
            case VERY_HIGH -> VERY_THICK;
            default -> STANDARD;
        };
        if (env.atmosphere == VACUUM) {
            // no wind or weather in a vacuum [p. 61]
            env.rain = env.snow = env.wind = env.tornado = 0;
            env.heavyFog = env.blowingSand = false;
        }
        env.emi = pc.isEMI();
        return env;
    }

    /** The darkness modifier (0-4). */
    public int darknessMod() {
        return light;
    }

    /**
     * The environment's to-hit modifier for an attack [p. 58]: darkness (unless ignored), rain, snow / hail, heavy fog,
     * blowing sand, wind (or tornado), an earthquake (its strength / 2) and EMI (weapon attacks, not conventional
     * infantry).
     *
     * @param ignoreDarkness  true if darkness doesn't count (attacker is a BattleMech or has a searchlight, or the
     *                        target is lit by a searchlight)
     * @param weaponAttack    true for a weapon attack (false for a physical one)
     * @param infantryShooter true if the attacker is conventional infantry
     *
     * @return the modifier
     */
    public int attackMod(boolean ignoreDarkness, boolean weaponAttack, boolean infantryShooter) {
        int mod = ignoreDarkness ? 0 : light;
        mod += rain + snow + (heavyFog ? 1 : 0) + (blowingSand ? 2 : 0);
        if (tornado > 0) {
            mod += tornado + 1;                      // F1-F3 +2, F4 +3, F5 +4
        } else if (wind >= 3) {
            mod += wind - 2;                         // wind force 3 +1, 4 +2
        }
        mod += quake / 2;
        if (emi && weaponAttack && !infantryShooter) {
            mod += 2;
        }
        return mod;
    }

    /**
     * Move lost to the wind this turn [pp. 63-64]: force 1 - conventional foot infantry 2"; force 2 - conventional
     * foot and jump infantry 2"; force 3 - battle armor 2", conventional infantry 4"; force 4 - battle armor 2"
     * (conventional infantry can't operate: see {@link #windHurts}).
     *
     * @param u the unit
     *
     * @return the inches lost
     */
    public int windMoveLoss(ASUnit u) {
        if (!u.isInfantry() || u.airborne) {
            return 0;
        }
        String code = u.getElement().getPrimaryMovementMode();
        boolean foot = (code == null) || code.isEmpty() || "f".equals(code);
        boolean jump = "j".equals(code);
        boolean conventional = u.isConventionalInfantry();
        return switch (wind) {
            case 1 -> (conventional && foot) ? 2 : 0;
            case 2 -> (conventional && (foot || jump)) ? 2 : 0;
            case 3 -> conventional ? 4 : 2;
            case 4 -> conventional ? 4 : 2;
            default -> 0;
        };
    }

    /** True if storm winds hurt this unit every turn (conventional infantry outside a building, wind force 4). */
    public boolean windHurts(ASUnit u) {
        return (wind >= 4) && u.isConventionalInfantry();
    }

    /**
     * Ground Move in this environment, worked out once when the battle starts: gravity (Move / G, rounded, at least
     * 1"), thin (-4") or thick (+2") atmosphere for VTOL / WiGE / hover, extreme heat (-2" for units without a heat
     * scale, not infantry) [pp. 61-63].
     *
     * @param u      the unit
     * @param inches its Move on the card
     *
     * @return its Move here
     */
    public int adjustMove(ASUnit u, int inches) {
        if (inches <= 0) {
            return inches;
        }
        int m = inches;
        if (gravity != 1.0) {
            m = Math.max(1, (int) Math.round(m / gravity));
        }
        int motive = u.motive;
        boolean light = (motive == ASUnit.MOT_VTOL) || (motive == ASUnit.MOT_WIGE) || (motive == ASUnit.MOT_HOVER);
        if (light && (atmosphere == THIN)) {
            m -= 4;
        } else if (light && (atmosphere == THICK)) {
            m += 2;
        }
        if ((temperature > 0) && !u.usesHeat() && !u.isInfantry()) {
            m -= 2;
        }
        return Math.max(0, m);
    }

    /** Jump Move in this environment (gravity only) [p. 62]. */
    public int adjustJump(int inches) {
        if ((inches <= 0) || (gravity == 1.0)) {
            return inches;
        }
        return Math.max(1, (int) Math.round(inches / gravity));
    }

    /**
     * Why this unit can't take part in the battle here, or null if it can [p. 61]: in a vacuum or trace atmosphere,
     * non-'Mechs without SOA or SEAL, units with EE, and VTOL / WiGE / hover / airship vehicles can't operate.
     */
    public String cannotOperate(ASUnit u) {
        if (atmosphere > TRACE) {
            return null;
        }
        var e = u.getElement();
        boolean mek = e.isMek();
        boolean sealed = e.hasSUA(megamek.common.alphaStrike.BattleForceSUA.SOA)
              || e.hasSUA(megamek.common.alphaStrike.BattleForceSUA.SEAL);
        boolean ee = e.hasSUA(megamek.common.alphaStrike.BattleForceSUA.EE);
        int motive = u.motive;
        boolean air = (motive == ASUnit.MOT_VTOL) || (motive == ASUnit.MOT_WIGE) || (motive == ASUnit.MOT_HOVER);
        if (ee || air || (!mek && !sealed)) {
            return ASMessages.getString("ASEnvironment.cantOperate", u.name,
                  ASMessages.getString("ASEnvironment.atmosphere." + atmosphere));
        }
        return null;
    }

    /** The 2d6 roll a damaged unit needs for a hull breach (critical hit roll) [p. 61]; 0 = no hull breach rule. */
    public int hullBreachRoll() {
        return (atmosphere == VACUUM) ? 8 : ((atmosphere == TRACE) ? 10 : 0);
    }

    /** ECM range factor (EMI doubles it) [p. 62]. */
    public int ecmFactor() {
        return emi ? 2 : 1;
    }

    /**
     * Prevailing Winds Table [p. 63]: the wind force for a 1D6 roll, with the atmosphere modifier (trace -2, thin -1,
     * thick +1, very thick +2; 7+ in a very thick atmosphere = tornado).
     *
     * @param die the 1D6 roll
     *
     * @return the wind force (0-4; a tornado is force 4 and sets {@link #tornado})
     */
    public int rollWind(int die) {
        if (atmosphere == VACUUM) {
            tornado = 0;
            return 0;
        }
        int mod = switch (atmosphere) {
            case TRACE -> -2;
            case THIN -> -1;
            case THICK -> 1;
            case VERY_THICK -> 2;
            default -> 0;
        };
        int roll = die + mod;
        int max = (atmosphere == VERY_THICK) ? 8 : 6;
        roll = Math.max(1, Math.min(max, roll));
        tornado = (roll >= 7) ? 1 : 0;
        if (roll >= 7) {
            return 4;
        }
        return switch (roll) {
            case 3 -> 1;
            case 4 -> 2;
            case 5 -> 3;
            case 6 -> 4;
            default -> 0;
        };
    }

    /** One line per condition that isn't standard (for the battle box on the map and the log). */
    public List<String> describe() {
        List<String> out = new ArrayList<>();
        if (light > 0) {
            out.add(msg("ASEnvironment.light." + light, light));
        }
        if (rain > 0) {
            out.add(msg("ASEnvironment.rain." + rain, rain));
        }
        if (snow > 0) {
            out.add(msg("ASEnvironment.snow." + snow, snow));
        }
        if (heavyFog) {
            out.add(msg("ASEnvironment.fog"));
        }
        if (blowingSand) {
            out.add(msg("ASEnvironment.sand"));
        }
        if (tornado > 0) {
            out.add(msg("ASEnvironment.tornado." + tornado, tornado + 1));
        } else if (wind > 0) {
            out.add(msg("ASEnvironment.wind." + wind, Math.max(0, wind - 2)));
        }
        if ((wind > 0) || (tornado > 0)) {
            out.add(msg("ASEnvironment.windDir", msg("ASEnvironment.dir." + windDir)));
        }
        if ((fires != null) && !fires.isEmpty()) {
            out.add(msg("ASEnvironment.fires", fires.size()));
        }
        if (variableWind) {
            out.add(msg("ASEnvironment.variableWind"));
        }
        if (gravity != 1.0) {
            out.add(msg("ASEnvironment.gravity", String.format(java.util.Locale.ROOT, "%.2f", gravity)));
        }
        if (temperature != 0) {
            out.add(msg(temperature < 0 ? "ASEnvironment.cold" : "ASEnvironment.hot"));
        }
        if (atmosphere != STANDARD) {
            out.add(msg("ASEnvironment.atmosphereLine", msg("ASEnvironment.atmosphere." + atmosphere)));
        }
        if (emi) {
            out.add(msg("ASEnvironment.emi"));
        }
        if (quake > 0) {
            out.add(msg("ASEnvironment.quakeNow", quake, quake / 2));
        } else if (earthquakes) {
            out.add(msg("ASEnvironment.earthquakes"));
        } else if (quakeRound > 0) {
            out.add(msg("ASEnvironment.quakeRound", quakeRound));
        }
        return out;
    }

    /** Conditions saved before 0.9.3 have no fire records. */
    private Object readResolve() {
        if (fires == null) {
            fires = new java.util.HashMap<>();
        }
        if (smokeLeft == null) {
            smokeLeft = new java.util.HashMap<>();
        }
        return this;
    }

    /** A copy (the rules are copied for the clients). */
    public ASEnvironment copy() {
        ASEnvironment c = new ASEnvironment();
        c.light = light;
        c.rain = rain;
        c.snow = snow;
        c.heavyFog = heavyFog;
        c.blowingSand = blowingSand;
        c.wind = wind;
        c.tornado = tornado;
        c.gravity = gravity;
        c.temperature = temperature;
        c.atmosphere = atmosphere;
        c.emi = emi;
        c.earthquakes = earthquakes;
        c.variableWind = variableWind;
        c.quake = quake;
        c.quakeNext = quakeNext;
        c.quakeRound = quakeRound;
        c.windDir = windDir;
        c.fires = new java.util.HashMap<>();
        if (fires != null) {
            fires.forEach((k, v) -> c.fires.put(k, v.clone()));
        }
        c.smokeLeft = (smokeLeft != null) ? new java.util.HashMap<>(smokeLeft) : new java.util.HashMap<>();
        return c;
    }

    private static String msg(String key, Object... args) {
        return (args.length == 0) ? ASMessages.getString(key) : ASMessages.getString(key, args);
    }
}
