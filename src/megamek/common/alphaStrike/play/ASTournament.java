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

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.ASUnitType;
import megamek.common.alphaStrike.BattleForceSUA;
import megamek.common.eras.Era;
import megamek.common.eras.Eras;
import megamek.common.loaders.MekSummary;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * List-building rules from a tournament packet (a PDF): the era, the force's PV, unit count and skill limits, the
 * unit types allowed, the smallest PV a unit may have, no experimental units, banned special abilities. The unit
 * selector only lists units these rules allow; the force-wide limits are shown as notes. The packet is read with a
 * keyword reader (no AI), and the player checks and corrects the result before it is used.
 */
public class ASTournament {

    /** The ground unit types, the ones a packet usually allows. */
    public static final Set<ASUnitType> GROUND = EnumSet.of(ASUnitType.BM, ASUnitType.IM, ASUnitType.PM,
          ASUnitType.CV, ASUnitType.SV, ASUnitType.CI, ASUnitType.BA);
    /** The types the review window offers (ground units, then aerospace). */
    public static final List<ASUnitType> CHOICES = List.of(ASUnitType.BM, ASUnitType.IM, ASUnitType.PM,
          ASUnitType.CV, ASUnitType.SV, ASUnitType.CI, ASUnitType.BA, ASUnitType.AF, ASUnitType.CF);

    private static volatile ASTournament current;

    /** The packet file's name. */
    public String source = "";
    /** The era the units must come from (null = any). */
    public Era era;
    /** The force's Point Value limit (0 = not given). */
    public int forcePv;
    /** At most this many units (0 = not given). */
    public int maxUnits;
    /** Skill range (0 = not given). */
    public int skillMin;
    public int skillMax;
    /** No unit below this PV (0 = no limit). */
    public int minUnitPv;
    /** The unit types allowed (Alpha Strike unit types). */
    public Set<ASUnitType> allowedTypes = EnumSet.copyOf(GROUND);
    /** No experimental or unofficial units (rules level in the chosen era). */
    public boolean noExperimental;
    /** Special abilities a unit must not have, as letter codes ("ECM, DRO"). */
    public String bannedAbilities = "";
    /** Force-wide limits and other list rules, as written in the packet (shown, not checked). */
    public List<String> notes = new ArrayList<>();

    /** @return the rules in use, or null when no packet is loaded */
    public static ASTournament current() {
        return current;
    }

    /** Puts these rules in use (null = none). */
    public static void setCurrent(ASTournament rules) {
        current = rules;
    }

    /**
     * Reads the text of a PDF.
     *
     * @param file the PDF
     *
     * @return its text, page after page
     *
     * @throws IOException if it can't be read
     */
    public static String readPdf(File file) throws IOException {
        try (PDDocument doc = Loader.loadPDF(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(doc);
        }
    }

    /**
     * Reads a tournament packet's list-building rules from its text.
     *
     * @param text   the packet's text
     * @param source the file name (for the window)
     *
     * @return the rules found (fields not found are left at "not given")
     */
    public static ASTournament parse(String text, String source) {
        ASTournament t = new ASTournament();
        t.source = source;
        String flat = text.replace('\u00A0', ' ').replaceAll("[\u200B\u200C\u200D\u2060]", "");
        String lower = flat.toLowerCase(Locale.ROOT);
        t.era = findEra(lower);
        t.forcePv = firstInt(lower, "point allotment[^0-9]{0,20}(\\d{2,4})\\s*pv", "up to (\\d{2,4})\\s*(?:pv|points)",
              "(\\d{2,4})\\s*pv\\b");
        t.maxUnits = firstInt(lower, "no more than (\\d{1,2}) units", "maximum of (\\d{1,2}) units",
              "up to (\\d{1,2}) units", "(\\d{1,2}) units? maximum");
        t.skillMin = firstInt(lower, "skills? (?:levels? )?(?:may )?(?:only )?(?:go )?as low as (\\d)",
              "minimum skill (?:of |level )?(\\d)", "skills? (\\d)\\s*(?:-|to)\\s*\\d");
        t.skillMax = firstInt(lower, "as high as (\\d)", "maximum skill (?:of |level )?(\\d)",
              "skills? \\d\\s*(?:-|to)\\s*(\\d)");
        t.minUnitPv = firstInt(lower, "no units? (?:with )?(?:less|fewer|lower) than (\\d{1,3})\\s*pv",
              "minimum (?:of )?(\\d{1,3})\\s*pv per unit", "units? must be at least (\\d{1,3})\\s*pv");
        t.noExperimental = find(lower, "no units? (?:that (?:is|are) )?(?:of )?experimental")
              || find(lower, "experimental[^.\\n]{0,40}(?:not allowed|not permitted|barred|banned)");
        t.allowedTypes = findTypes(lower);
        t.bannedAbilities = findBannedAbilities(flat);
        t.notes = findNotes(flat);
        return t;
    }

    /** The era named most often, counting "X era" / "era: X" five times. */
    private static Era findEra(String lower) {
        Era best = null;
        int bestScore = 0;
        for (Era e : Eras.getEras()) {
            if (e.mulId() < 0) {
                continue;
            }
            String name = e.name().toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>(List.of(name));
            if (name.endsWith("s")) {
                names.add(name.substring(0, name.length() - 1));          // "Dark Age" for "Dark Ages"
            }
            int score = 0;
            for (String n : names) {
                String q = Pattern.quote(n);
                score += count(lower, "(?<![a-z])" + q + "(?![a-z])");
                score += 4 * count(lower, "(?<![a-z])" + q + "\\s+era|era\\s*:?\\s*" + q + "(?![a-z])");
            }
            if (score > bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static final Map<String, Set<ASUnitType>> TYPE_WORDS = new LinkedHashMap<>();

    static {
        TYPE_WORDS.put("superheavy", EnumSet.of(ASUnitType.BM));
        TYPE_WORDS.put("omnimech", EnumSet.of(ASUnitType.BM));
        TYPE_WORDS.put("battlemech", EnumSet.of(ASUnitType.BM));
        TYPE_WORDS.put("industrial ?mech", EnumSet.of(ASUnitType.IM));
        TYPE_WORDS.put("protomech", EnumSet.of(ASUnitType.PM));
        TYPE_WORDS.put("combat vehicle", EnumSet.of(ASUnitType.CV));
        TYPE_WORDS.put("support vehicle", EnumSet.of(ASUnitType.SV));
        TYPE_WORDS.put("conventional infantry", EnumSet.of(ASUnitType.CI));
        TYPE_WORDS.put("battle ?armou?r", EnumSet.of(ASUnitType.BA));
        TYPE_WORDS.put("aerospace", EnumSet.of(ASUnitType.AF, ASUnitType.CF));
        TYPE_WORDS.put("conventional fighter", EnumSet.of(ASUnitType.CF));
    }

    /**
     * The unit types allowed: the ones listed under "Allowed Units" (all ground types if there is no such list),
     * less any "No X" line.
     */
    private static Set<ASUnitType> findTypes(String lower) {
        Set<ASUnitType> allowed = EnumSet.noneOf(ASUnitType.class);
        Matcher m = Pattern.compile("allowed units?\\s*:?").matcher(lower);
        if (m.find()) {
            // the list after the heading, up to the next heading ("barred units", a line ending in ":"...)
            String rest = lower.substring(m.end());
            Matcher end = Pattern.compile("\\n\\s*[a-z][a-z /,'\"]{3,60}:\\s*\\n|barred|not allowed|restricted")
                  .matcher(rest);
            String section = end.find() ? rest.substring(0, end.start()) : rest.substring(0, Math.min(800,
                  rest.length()));
            for (Map.Entry<String, Set<ASUnitType>> e : TYPE_WORDS.entrySet()) {
                if (find(section, e.getKey())) {
                    allowed.addAll(e.getValue());
                }
            }
        }
        if (allowed.isEmpty()) {
            allowed.addAll(GROUND);
        }
        for (Map.Entry<String, Set<ASUnitType>> e : TYPE_WORDS.entrySet()) {
            if (find(lower, "\\bno\\s+" + e.getKey())) {
                allowed.removeAll(e.getValue());
            }
        }
        if (allowed.isEmpty()) {
            allowed.addAll(GROUND);
        }
        return allowed;
    }

    /**
     * Special abilities units must not have: "No units with ECM", "units with DRO are not allowed". A packet that
     * only switches an ability off ("allowed but ... do not function") bans nothing.
     */
    private static String findBannedAbilities(String text) {
        List<String> codes = new ArrayList<>();
        Matcher m = Pattern.compile("(?i)no units? with (?:the )?(?:an? )?([A-Z0-9#\\-/, ]{2,60}?)(?:\\s+special)?"
              + "(?:\\s+abilit(?:y|ies))?\\s*(?:[.;\\n(]|are|is|may|$)").matcher(text);
        while (m.find()) {
            for (String part : m.group(1).split("[,/]|\\s+or\\s+|\\s+and\\s+")) {
                String code = part.trim().replaceAll("[#\\-]+$", "").replaceAll("\\s+", "");
                if (code.matches("[A-Z][A-Z0-9\\-]{1,7}") && !codes.contains(code)) {
                    codes.add(code);
                }
            }
        }
        return String.join(", ", codes);
    }

    /**
     * Force-wide list rules worth showing (unit counts, skills, copies, heat...): the packet's bullet points and
     * sentences that state a limit, before the scoring / scenario part. Wrapped lines are joined.
     */
    private static List<String> findNotes(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        // from the list-building part (its last mention: the first is often the table of contents)...
        Matcher begin = Pattern.compile("force selection|list building|force construction|army construction|"
              + "force list restrictions|list restrictions").matcher(lower);
        int from = 0;
        while (begin.find()) {
            from = begin.start();
        }
        // ...to the scoring / scenarios
        Matcher stop = Pattern.compile("\\n\\s*(scoring|scenarios?\\b|tournament organi[sz]ation|"
              + "battlefield support|other event information)").matcher(lower);
        String part = stop.find(from) ? text.substring(from, stop.start()) : text.substring(from);
        List<String> items = new ArrayList<>();
        StringBuilder item = new StringBuilder();
        for (String line : part.split("\\R")) {
            String t = line.trim();
            boolean bullet = t.matches("^[\u25CF\u2022\u25CB*\\-].*");
            if (t.isEmpty() || bullet) {
                if (!item.isEmpty()) {
                    items.add(item.toString());
                    item.setLength(0);
                }
            }
            if (!t.isEmpty()) {
                item.append(item.isEmpty() ? "" : " ").append(t.replaceAll("^[\u25CF\u2022\u25CB*\\-]+\\s*", ""));
            }
        }
        if (!item.isEmpty()) {
            items.add(item.toString());
        }
        Pattern rule = Pattern.compile("(?i)(no more than|maximum of|at most|only have|cannot share|may only go|"
              + "total heat|jmps|same chassis|same variant|in any list|per force)");
        List<String> out = new ArrayList<>();
        for (String it : items) {
            if ((it.length() > 12) && (it.length() < 300) && rule.matcher(it).find()) {
                out.add(it);
            }
        }
        return out;
    }

    /**
     * True if the packet allows this unit (era is checked with the faction filter, not here).
     *
     * @param ms the unit
     *
     * @return true if allowed
     */
    public boolean allows(MekSummary ms) {
        if (!allowedTypes.contains(ms.getASUnitType())) {
            return false;
        }
        if ((minUnitPv > 0) && (ms.getPointValue() < minUnitPv)) {
            return false;
        }
        for (Code c : codes(bannedAbilities)) {
            if (hasAny(ms, c.abilities())) {
                return false;
            }
        }
        if (noExperimental) {
            String level = (era != null) ? ms.getLevel(levelYear()) : ms.getLevel();
            if ("4".equals(level) || "5".equals(level)) {        // experimental, unofficial
                return false;
            }
        }
        return true;
    }

    /** The year a unit's rules level is taken at: the start of the era (+1). */
    public int levelYear() {
        return (era == null) ? 3151 : (era.start().getYear() + 1);
    }

    /** A short line for the search window ("Battle For The Bay: ilClan, 351 PV, ..."). */
    public String summary() {
        List<String> parts = new ArrayList<>();
        parts.add((era == null) ? ASMessages.getString("ASTournament.anyEra") : era.name());
        if (forcePv > 0) {
            parts.add(forcePv + " PV");
        }
        if (maxUnits > 0) {
            parts.add(ASMessages.getString("ASTournament.maxUnits", maxUnits));
        }
        if ((skillMin > 0) || (skillMax > 0)) {
            parts.add(ASMessages.getString("ASTournament.skills", (skillMin > 0) ? skillMin : "?",
                  (skillMax > 0) ? skillMax : "?"));
        }
        if (minUnitPv > 0) {
            parts.add(ASMessages.getString("ASTournament.minPv", minUnitPv));
        }
        List<String> types = new ArrayList<>();
        for (ASUnitType u : CHOICES) {
            if (allowedTypes.contains(u)) {
                types.add(u.name());
            }
        }
        parts.add(String.join("/", types));
        if (noExperimental) {
            parts.add(ASMessages.getString("ASTournament.noExperimental"));
        }
        if (!bannedAbilities.isBlank()) {
            parts.add(ASMessages.getString("ASTournament.banned", bannedAbilities));
        }
        return String.join(", ", parts);
    }

    /**
     * One code typed in a special-ability field: the abilities it stands for ("ART" = every artillery type), and
     * whether units with it are left out ("-ECM").
     *
     * @param text      what was typed
     * @param abilities the abilities (empty if the code is unknown)
     * @param exclude   true for "-CODE"
     */
    public record Code(String text, Set<BattleForceSUA> abilities, boolean exclude) {}

    /**
     * Reads special-ability codes separated by commas ("HT, ECM, -DRO"). Case and trailing numbers or # don't
     * matter (IF2 = IF, ARTX-# = any artillery); "-" or "!" in front means "without".
     *
     * @param text the codes
     *
     * @return one entry per code (unknown codes have no abilities)
     */
    public static List<Code> codes(String text) {
        List<Code> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String raw : text.split("[,;]")) {
            String t = raw.trim();
            if (t.isEmpty()) {
                continue;
            }
            boolean exclude = t.startsWith("-") || t.startsWith("!");
            String code = t.replaceAll("^[-!\\s]+", "").toUpperCase(Locale.ROOT).replace(" ", "");
            out.add(new Code(t, abilitiesFor(code), exclude));
        }
        return out;
    }

    /** The abilities a code names: exact (name or card text), else a family by prefix ("ART", "C3"). */
    static Set<BattleForceSUA> abilitiesFor(String code) {
        String full = code.replaceAll("[#]+", "").replaceAll("-$", "").replace("-", "");
        String noNumber = code.replaceAll("[#]+", "").replaceAll("(?<=[A-Z])-?\\d+(/\\d+)*$", "")
              .replaceAll("-$", "").replace("-", "");
        for (String plain : List.of(full, noNumber)) {
            Set<BattleForceSUA> out = EnumSet.noneOf(BattleForceSUA.class);
            for (BattleForceSUA s : BattleForceSUA.values()) {
                if ((s != BattleForceSUA.UNKNOWN) && (s.name().equalsIgnoreCase(plain)
                      || s.toString().replace("-", "").replace(" ", "").equalsIgnoreCase(plain))) {
                    out.add(s);
                }
            }
            if (!out.isEmpty()) {
                return out;
            }
        }
        // a family by prefix: "ART" / "ARTX" = every artillery type, "C3" = every C3 system
        for (String plain : List.of(full, noNumber)) {
            String prefix = plain.endsWith("X") ? plain.substring(0, plain.length() - 1) : plain;
            Set<BattleForceSUA> out = EnumSet.noneOf(BattleForceSUA.class);
            if (prefix.length() >= 2) {
                for (BattleForceSUA s : BattleForceSUA.values()) {
                    if ((s != BattleForceSUA.UNKNOWN) && s.name().toUpperCase(Locale.ROOT).startsWith(prefix)) {
                        out.add(s);
                    }
                }
            }
            if (!out.isEmpty()) {
                return out;
            }
        }
        return EnumSet.noneOf(BattleForceSUA.class);
    }

    /** True if the unit has any of these abilities (on the unit or, for large craft, on an arc). */
    public static boolean hasAny(MekSummary ms, Set<BattleForceSUA> abilities) {
        for (BattleForceSUA s : abilities) {
            if (ms.getSpecialAbilities().hasSUA(s) || (ms.usesArcs() && (ms.getLeftArc().hasSUA(s)
                  || ms.getRightArc().hasSUA(s) || ms.getFrontArc().hasSUA(s) || ms.getRearArc().hasSUA(s)))) {
                return true;
            }
        }
        return false;
    }

    private static int firstInt(String text, String... patterns) {
        for (String p : patterns) {
            Matcher m = Pattern.compile(p).matcher(text);
            if (m.find()) {
                try {
                    return Integer.parseInt(m.group(1));
                } catch (NumberFormatException ignored) {
                    // try the next pattern
                }
            }
        }
        return 0;
    }

    private static boolean find(String text, String pattern) {
        return Pattern.compile(pattern).matcher(text).find();
    }

    private static int count(String text, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
