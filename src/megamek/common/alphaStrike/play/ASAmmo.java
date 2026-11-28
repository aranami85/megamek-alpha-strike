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
import java.util.TreeMap;

import megamek.common.alphaStrike.ASMessages;

/**
 * Alternate munitions [pp. 143-151], an optional rule. Before the battle each unit can load one kind of alternate
 * ammo for each of its AC, LRM, SRM, Narc and artillery specials (its "loadout", kept in {@link ASUnit#ammo} as 4
 * bits per kind: 0 = standard). In each Combat Phase the player then picks one of them for that turn's attack - or
 * standard ammo - and, for AC / LRM / SRM ammo, whether the whole weapon attack is made or only the special
 * ("AC only" etc.). Infantry and battle armor can't use alternate ammo. The bots always use standard ammo.
 * <p>
 * In: AC armor-piercing, precision, flechette, flak; LRM / SRM heat-seeking, magnetic pulse, dead-fire,
 * Listen-Kill, anti-TSM (damage part); LRM swarm / swarm-I; SRM inferno, tandem-charge; Narc explosive and (iNarc)
 * haywire pods; LRM semi-guided; artillery cluster, flechette, Copperhead and homing Arrow IV (these two home in
 * on units painted by TAG this turn). Not yet: tracer (darkness), smoke, Thunder, mine clearance, illumination,
 * Inferno IV (smoke, fire, mines), iNarc ECM pods.
 */
public final class ASAmmo {

    /** Ammo kinds: which special the ammo is for (also the shift / 4 in the loadout). */
    public static final int AC = 0, LRM = 1, SRM = 2, NARC = 3, ART = 4;
    public static final int KINDS = 5;

    // AC ammo
    public static final int AP = 1, PRECISION = 2, AC_FLECHETTE = 3, FLAK = 4;
    // LRM / SRM ammo (shared codes; some only for one of them)
    public static final int HEAT_SEEKING = 1, MAG_PULSE = 2, DEAD_FIRE = 3, LISTEN_KILL = 4, ANTI_TSM = 5,
          SWARM = 6, SWARM_I = 7, INFERNO = 8, TANDEM = 9, SEMI_GUIDED = 10;
    // Narc pods
    public static final int EXPLOSIVE = 1, HAYWIRE = 2;
    // artillery ammo
    public static final int CLUSTER = 1, ART_FLECHETTE = 2, COPPERHEAD = 3, HOMING = 4;

    /** Artillery types (ASUnit.ART_TYPES order, 1-13) that can fire cluster: AIS, AC, Thumper, Sniper, Long Tom. */
    private static final List<Integer> CLUSTER_TYPES = List.of(1, 2, 8, 9, 10);
    /** Artillery types that can fire flechette and Copperhead: Thumper, Sniper, Long Tom. */
    private static final List<Integer> FLECHETTE_TYPES = List.of(8, 9, 10);
    /** Artillery types that can fire homing rounds: Arrow IV (IS, Clan). */
    private static final List<Integer> HOMING_TYPES = List.of(1, 2);

    private static final String[] KIND_KEYS = { "ac", "lrm", "srm", "narc", "art" };

    private ASAmmo() {
    }

    /** The ammo of this kind in a loadout (0 = standard). */
    public static int get(int loadout, int kind) {
        return (loadout >> (4 * kind)) & 0xF;
    }

    /** The loadout with this kind's ammo set (0 = standard). */
    public static int with(int loadout, int kind, int type) {
        return (loadout & ~(0xF << (4 * kind))) | ((type & 0xF) << (4 * kind));
    }

    /** "AC", "LRM"... */
    public static String kindName(int kind) {
        return ASMessages.getString("ASAmmo.kind." + KIND_KEYS[kind]);
    }

    /** "armor-piercing", "inferno"... (type 0 = "standard"). */
    public static String typeName(int kind, int type) {
        return ASMessages.getString((type == 0) ? "ASAmmo.standard" : "ASAmmo." + KIND_KEYS[kind] + "." + type);
    }

    /** The kinds of ammo this unit could load (empty for infantry, battle armor, or no fitting special). */
    public static List<Integer> kinds(ASUnit u) {
        List<Integer> out = new ArrayList<>();
        if (u.isInfantry()) {
            return out;                       // infantry and battle armor can't use alternate ammo [p. 143]
        }
        for (int kind = 0; kind < KINDS; kind++) {
            if (!types(u, kind).isEmpty()) {
                out.add(kind);
            }
        }
        return out;
    }

    /** The alternate ammo types of this kind the unit can load (not counting standard). */
    public static List<Integer> types(ASUnit u, int kind) {
        List<Integer> out = new ArrayList<>();
        if (u.isInfantry()) {
            return out;
        }
        switch (kind) {
            case AC -> {
                if (u.hasAc()) {
                    out.addAll(List.of(AP, PRECISION, AC_FLECHETTE, FLAK));
                }
            }
            case LRM -> {
                if (u.hasLrm()) {
                    out.addAll(List.of(HEAT_SEEKING, MAG_PULSE, DEAD_FIRE, LISTEN_KILL, ANTI_TSM, SWARM, SWARM_I,
                          SEMI_GUIDED));
                }
            }
            case SRM -> {
                if (u.hasSrm()) {
                    out.addAll(List.of(HEAT_SEEKING, MAG_PULSE, DEAD_FIRE, LISTEN_KILL, ANTI_TSM, INFERNO, TANDEM));
                }
            }
            case NARC -> {
                if ((u.narcPacked & 0xF) > 0) {
                    out.add(EXPLOSIVE);
                    if (u.iNarc) {
                        out.add(HAYWIRE);
                    }
                }
            }
            case ART -> {
                for (int t : u.artTypesAll()) {
                    if (CLUSTER_TYPES.contains(t) && !out.contains(CLUSTER)) {
                        out.add(CLUSTER);
                    }
                    if (FLECHETTE_TYPES.contains(t) && !out.contains(ART_FLECHETTE)) {
                        out.add(ART_FLECHETTE);
                        out.add(COPPERHEAD);
                    }
                    if (HOMING_TYPES.contains(t) && !out.contains(HOMING)) {
                        out.add(HOMING);
                    }
                }
                out.sort(null);
            }
            default -> { }
        }
        return out;
    }

    /** True for artillery ammo that homes in on a TAG-painted unit (Copperhead, homing Arrow IV) [pp. 47, 145]. */
    public static boolean isHoming(int artAmmo) {
        return (artAmmo == COPPERHEAD) || (artAmmo == HOMING);
    }

    /** True if this artillery type (1-13) can fire this artillery ammo. */
    public static boolean artCanFire(int artType, int ammo) {
        return switch (ammo) {
            case CLUSTER -> CLUSTER_TYPES.contains(artType);
            case ART_FLECHETTE, COPPERHEAD -> FLECHETTE_TYPES.contains(artType);
            case HOMING -> HOMING_TYPES.contains(artType);
            default -> false;
        };
    }

    /** The loadout with everything this unit can't load taken out. */
    public static int valid(ASUnit u, int loadout) {
        int out = 0;
        for (int kind : kinds(u)) {
            int type = get(loadout, kind);
            if (types(u, kind).contains(type)) {
                out = with(out, kind, type);
            }
        }
        return out;
    }

    // --- one attack's choice ----------------------------------------------------------------------

    /**
     * A choice for one attack, as an int: 0 = standard ammo; otherwise (kind + 1) | (specialOnly ? 16 : 0) - the
     * unit's loaded ammo of that kind, with the whole weapon attack or (AC / LRM / SRM) with only that special.
     */
    public static int use(int kind, boolean specialOnly) {
        return (kind + 1) | (specialOnly ? 16 : 0);
    }

    /** The kind a choice uses (-1 = standard ammo). */
    public static int useKind(int use) {
        return (use & 15) - 1;
    }

    /** True if the choice is an attack with only the special (AC, LRM or SRM). */
    public static boolean useSpecialOnly(int use) {
        return (use & 16) != 0;
    }

    /** The choices this unit has for an attack (the first is 0 = standard ammo). */
    public static List<Integer> uses(ASUnit u) {
        List<Integer> out = new ArrayList<>();
        out.add(0);
        for (int kind = 0; kind < KINDS; kind++) {
            int type = get(u.ammoNow(), kind);
            if (type == 0) {
                continue;
            }
            if ((kind == NARC) && u.narcOff) {
                continue;
            }
            if ((kind == ART) && (u.artPackedNow() == 0)) {
                continue;
            }
            out.add(use(kind, false));
            if ((kind <= SRM) && specialOnlyMakesSense(kind, type)) {
                out.add(use(kind, true));
            }
        }
        return out;
    }

    /** Ammo whose rules say something about an attack made with only the special. */
    private static boolean specialOnlyMakesSense(int kind, int type) {
        if (kind == AC) {
            return type != FLAK;
        }
        return true;
    }

    /** "standard ammo", "AC armor-piercing", "SRM inferno (SRM only)"... for a choice. */
    public static String useName(ASUnit u, int use) {
        int kind = useKind(use);
        if (kind < 0) {
            return ASMessages.getString("ASAmmo.standardAmmo");
        }
        String name = kindName(kind) + " " + typeName(kind, get(u.ammo, kind));
        return useSpecialOnly(use) ? ASMessages.getString("ASAmmo.only", name, kindName(kind)) : name;
    }

    // --- the lobby's loadouts (entity id -> loadout), sent as one chat line --------------------------

    /** "12=AC:1,SRM:8;15=LRM:6" for a map of entity id -> loadout (empty loadouts left out). */
    public static String encode(Map<Integer, Integer> loadouts) {
        List<String> units = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : new TreeMap<>(loadouts).entrySet()) {
            List<String> parts = new ArrayList<>();
            for (int kind = 0; kind < KINDS; kind++) {
                int type = get(e.getValue(), kind);
                if (type != 0) {
                    parts.add(KIND_KEYS[kind] + ":" + type);
                }
            }
            if (!parts.isEmpty()) {
                units.add(e.getKey() + "=" + String.join(",", parts));
            }
        }
        return units.isEmpty() ? "none" : String.join(";", units);
    }

    /** The map back from {@link #encode} (bad parts are skipped). */
    public static Map<Integer, Integer> decode(String text) {
        Map<Integer, Integer> out = new TreeMap<>();
        if ((text == null) || text.isBlank() || "none".equals(text.trim())) {
            return out;
        }
        for (String unit : text.trim().split(";")) {
            String[] idAndParts = unit.split("=", 2);
            if (idAndParts.length != 2) {
                continue;
            }
            try {
                int id = Integer.parseInt(idAndParts[0].trim());
                int loadout = 0;
                for (String part : idAndParts[1].split(",")) {
                    String[] kt = part.split(":");
                    if (kt.length != 2) {
                        continue;
                    }
                    int kind = List.of(KIND_KEYS).indexOf(kt[0].trim().toLowerCase());
                    int type = Integer.parseInt(kt[1].trim());
                    if ((kind >= 0) && (type > 0) && (type < 16)) {
                        loadout = with(loadout, kind, type);
                    }
                }
                if (loadout != 0) {
                    out.put(id, loadout);
                }
            } catch (NumberFormatException ignored) {
                // (skip it)
            }
        }
        return out;
    }

    /** "AC armor-piercing, SRM inferno" for a loadout ("standard ammo" if none). */
    public static String describe(int loadout) {
        List<String> parts = new ArrayList<>();
        for (int kind = 0; kind < KINDS; kind++) {
            int type = get(loadout, kind);
            if (type != 0) {
                parts.add(kindName(kind) + " " + typeName(kind, type));
            }
        }
        return parts.isEmpty() ? ASMessages.getString("ASAmmo.standardAmmo") : String.join(", ", parts);
    }
}
