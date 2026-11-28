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
package megamek.client.ui.dialogs.unitSelectorDialogs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import megamek.client.ratgenerator.FactionRecord;
import megamek.client.ratgenerator.RATGenerator;
import megamek.common.eras.Era;
import megamek.common.loaders.MekSummary;

/**
 * Which units a faction has in an era, from MegaMek's RAT Generator availability data (the same data as the unit
 * window's Availability tab - close to, but not always the same as, the Master Unit List).
 */
public final class ASFactionFilter {

    private static final Map<String, Set<String>> CACHE = new HashMap<>();

    private ASFactionFilter() {
    }

    /** True when the RAT Generator data is loaded (it loads in the background when MegaMek starts). */
    public static boolean ready() {
        return RATGenerator.getInstance().isInitialized();
    }

    /** The RAT Generator years whose tables cover part of the era (all of them for no era). */
    static List<Integer> years(Era era) {
        List<Integer> all = new ArrayList<>(RATGenerator.getInstance().getEraSet());
        if (era == null) {
            return all;
        }
        int start = era.start().getYear();
        int end = (era.end().getYear() > 100000) ? Integer.MAX_VALUE : era.end().getYear();
        List<Integer> out = new ArrayList<>();
        for (int k = 0; k < all.size(); k++) {
            int y = all.get(k);
            int next = (k + 1 < all.size()) ? all.get(k + 1) : Integer.MAX_VALUE;
            if ((y <= end) && (next > start)) {         // this table is in use for part of the era
                out.add(y);
            }
        }
        return out;
    }

    /** The factions active in the era (all for no era), by name. */
    public static List<FactionRecord> factions(Era era) {
        RATGenerator rg = RATGenerator.getInstance();
        List<FactionRecord> out = new ArrayList<>();
        int from = (era == null) ? Integer.MIN_VALUE : era.start().getYear();
        int to = ((era == null) || (era.end().getYear() > 100000)) ? 3200 : era.end().getYear();
        for (FactionRecord f : rg.getFactionList()) {
            boolean active = (era == null);
            for (int y = Math.max(from, 2000); !active && (y <= to); y++) {
                active = f.isActiveInYear(y);
            }
            if (active && (f.getName() != null)) {
                out.add(f);
            }
        }
        out.sort(Comparator.comparing(f -> name(f, era), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /** The faction's name in the era ("Clan Sea Fox" rather than "Clan Diamond Shark" in the ilClan era). */
    public static String name(FactionRecord f, Era era) {
        String n = (era == null) ? f.getName() : f.getName(Math.min(era.start().getYear() + 1, 3200));
        return (n == null) ? f.getKey() : n;
    }

    /**
     * The units (chassis + model) the faction has in the era. Slow the first time for each faction and era (it
     * reads the RAT Generator tables), quick after that.
     */
    public static synchronized Set<String> available(String factionKey, Era era, MekSummary[] units) {
        String key = factionKey + "@" + ((era == null) ? "any" : era.code());
        Set<String> got = CACHE.get(key);
        if (got != null) {
            return got;
        }
        RATGenerator rg = RATGenerator.getInstance();
        List<Integer> years = years(era);
        for (int y : years) {
            if (!rg.eraIsLoaded(y)) {
                rg.loadYear(y);
            }
        }
        Set<String> out = new HashSet<>();
        for (MekSummary ms : units) {
            String model = modelKey(ms);
            if (rg.getModelRecord(model) == null) {
                continue;                               // (no availability data for this unit)
            }
            for (int y : years) {
                if (rg.findModelAvailabilityRecord(y, model, factionKey) != null) {
                    out.add(model);
                    break;
                }
            }
        }
        got = Collections.unmodifiableSet(out);
        CACHE.put(key, got);
        return got;
    }

    /** Shows eras by name in a list (an Era's own text is "Era: name"). */
    public static javax.swing.ListCellRenderer<Object> eraRenderer() {
        return new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value,
                  int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list, (value instanceof Era e) ? e.name() : value, index,
                      selected, focus);
            }
        };
    }

    /** The RAT Generator's name for a unit: chassis and model. */
    public static String modelKey(MekSummary ms) {
        return (ms.getChassis() + " " + ms.getModel()).trim();
    }
}
