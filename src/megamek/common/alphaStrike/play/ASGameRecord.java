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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A finished (or interrupted) battle, decision by decision, for the AI prediction report: for every move and attack
 * the situation the player decided in (as the AI engine reads it, see ASAIBot.decisionMessage) and what they did.
 * The map is stored once. Saved as a ".asrec" file in savegames/alphastrike/records.
 */
public class ASGameRecord implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * One decision.
     *
     * @param round      the round
     * @param phase      0 = movement, 1 = combat
     * @param playerName who decided
     * @param bot        true if a bot decided
     * @param unitName   the unit that acted
     * @param situation  the AI engine message (JSON, without the map)
     * @param actual     what they did: movement [unit id, dest hex, mode, facing]; combat [unit id, target id or -1,
     *                   0 weapon / 1 physical, overheat]
     * @param text       a short description for the report ("Atlas AS7-D moves to 0812")
     */
    public record Entry(int round, int phase, String playerName, boolean bot, String unitName, String situation,
          int[] actual, String text) implements Serializable { }

    private final String title;
    private final String started;
    private String mapJson = "[]";
    private int width;
    private int height;
    private final List<Entry> entries = new ArrayList<>();
    private final List<String> result = new ArrayList<>();
    private final Map<Integer, String> unitNames = new HashMap<>();

    /**
     * A new, empty record.
     *
     * @param title   e.g. "aranami vs Bot"
     * @param started when the battle started
     */
    public ASGameRecord(String title, String started) {
        this.title = title;
        this.started = started;
    }

    /**
     * The map, as the AI engine reads it.
     *
     * @param width    hexes across
     * @param height   hexes down
     * @param mapJson  the "hexes" array (JSON)
     */
    public void setMap(int width, int height, String mapJson) {
        this.width = width;
        this.height = height;
        this.mapJson = mapJson;
    }

    /** @return unit id -> name, for the report */
    public Map<Integer, String> unitNames() {
        return unitNames;
    }

    /** @param e one more decision */
    public void add(Entry e) {
        entries.add(e);
    }

    /** @param lines how the battle ended */
    public void setResult(List<String> lines) {
        result.clear();
        result.addAll(lines);
    }

    /** @return e.g. "aranami vs Bot" */
    public String title() {
        return title;
    }

    /** @return when the battle started */
    public String started() {
        return started;
    }

    /** @return the map (the AI engine's "hexes" array) */
    public String mapJson() {
        return mapJson;
    }

    /** @return hexes across */
    public int width() {
        return width;
    }

    /** @return hexes down */
    public int height() {
        return height;
    }

    /** @return every decision, in order */
    public List<Entry> entries() {
        return entries;
    }

    /** @return how the battle ended */
    public List<String> result() {
        return result;
    }
}
