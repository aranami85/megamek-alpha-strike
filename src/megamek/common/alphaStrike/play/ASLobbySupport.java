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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import megamek.common.alphaStrike.AlphaStrikeElement;
import megamek.common.alphaStrike.conversion.ASConverter;
import megamek.common.units.Entity;

/**
 * Helpers for an Alpha Strike game that is set up in MegaMek's normal lobby. The lobby still holds normal MegaMek
 * units (Entities, so the unit selector, forces, skills, camo, load/save force all work unchanged); when this is active
 * the lobby shows each unit's Alpha Strike values (converted with MegaMek's own ASConverter) and PV instead of BV.
 */
public final class ASLobbySupport {

    /** Server chat text that tells a client "this lobby is for an Alpha Strike game". */
    public static final String LOBBY_TAG = "[Alpha Strike game]";
    /** Server chat text that tells clients to switch from the lobby to the Alpha Strike game window. */
    public static final String SWITCH_TAG = "[Alpha Strike: starting the battle]";
    /** Server chat line with the game settings: SETTINGS_TAG rounds=15 order=back ... */
    public static final String SETTINGS_TAG = "[Alpha Strike settings]";

    private static volatile int settingsRounds = 15;
    private static volatile boolean settingsFrontLoaded = false;
    private static volatile java.util.Set<String> settingsOptions = ASRules.DEFAULT_OPTIONS;
    private static volatile String settingsEnv = ASEnvironment.DEFAULT_SPEC;

    /**
     * The chat line that announces the settings (the tag and values first, then the same in words).
     *
     * @param rounds      game length (0 = until one side is destroyed)
     * @param frontLoaded front loaded turn order for uneven forces
     * @param options     the optional rules that are on (ASRules.OPTIONS keys)
     *
     * @return the line
     */
    public static String settingsLine(int rounds, boolean frontLoaded, java.util.Collection<String> options) {
        return settingsLine(rounds, frontLoaded, options, ASEnvironment.DEFAULT_SPEC);
    }

    /**
     * The settings line with the battlefield conditions (the Battlefield tab: ASEnvironment spec).
     *
     * @param env the conditions (ASEnvironment.encodeSpec)
     */
    public static String settingsLine(int rounds, boolean frontLoaded, java.util.Collection<String> options,
          String env) {
        String length = (rounds == 0) ? ASMessages.getString("ASLobbySupport.untilDestroyed")
              : ASMessages.getString("ASLobbySupport.rounds", rounds);
        String order = ASMessages.getString(frontLoaded ? "ASLobbySupport.frontLoaded" : "ASLobbySupport.backLoaded");
        List<String> on = ASRules.OPTIONS.stream().filter(options::contains).toList();
        String names = on.isEmpty() ? ASMessages.getString("ASLobbySupport.noOptions")
              : String.join(", ", on.stream().map(o -> ASMessages.getString("ASRules.option." + o)).toList());
        String spec = ASEnvironment.encodeSpec(ASEnvironment.parseSpec(env));
        return SETTINGS_TAG + " rounds=" + rounds + " order=" + (frontLoaded ? "front" : "back") + " options="
              + (on.isEmpty() ? "none" : String.join(",", on)) + " env=" + spec + " - "
              + ASMessages.getString("ASLobbySupport.settingsWords", length, order, names)
              + " " + ASMessages.getString("ASLobbySupport.conditionsWords", ASEnvironment.specWords(spec));
    }

    /**
     * Remembers the settings from an announcement line (clients call this for every chat line that has the tag).
     *
     * @param message the chat line
     */
    public static void readSettings(String message) {
        settingsRounds = parseRounds(message, settingsRounds);
        settingsFrontLoaded = parseFrontLoaded(message);
        settingsOptions = parseOptions(message);
        settingsEnv = parseEnv(message);
        settingsListeners.forEach(Runnable::run);
    }

    /** The game length in a settings line (or the fallback if it has none). */
    public static int parseRounds(String message, int fallback) {
        java.util.regex.Matcher r = java.util.regex.Pattern.compile("rounds=(\\d+)").matcher(message);
        return r.find() ? Integer.parseInt(r.group(1)) : fallback;
    }

    /** True if a settings line has the front loaded turn order. */
    public static boolean parseFrontLoaded(String message) {
        return message.contains("order=front");
    }

    /** The optional rules in a settings line. */
    public static java.util.Set<String> parseOptions(String message) {
        java.util.regex.Matcher o = java.util.regex.Pattern.compile("options=([a-z0-9,]+)").matcher(message);
        return o.find() ? java.util.Set.of(o.group(1).split(",")) : java.util.Set.of();
    }

    /** The battlefield conditions in a settings line (ASEnvironment spec; the default if it has none). */
    public static String parseEnv(String message) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("env=([a-z0-9:,]+)").matcher(message);
        return ASEnvironment.encodeSpec(ASEnvironment.parseSpec(m.find() ? m.group(1) : null));
    }

    /** The battlefield conditions last announced in the lobby (ASEnvironment spec). */
    public static String settingsEnv() {
        return settingsEnv;
    }

    /** The alternate munitions in an ammo line: entity id -> loadout. */
    public static Map<Integer, Integer> parseAmmo(String message) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("ammo=(\\S+)").matcher(message);
        return m.find() ? ASAmmo.decode(m.group(1)) : Map.of();
    }

    /**
     * Key in a lobby save (MegaMek's .sav.gz made in an Alpha Strike lobby) under which the Alpha Strike settings
     * and ammo are stored; a save that contains it is loaded back into an Alpha Strike lobby.
     */
    public static final String SAVE_KEY = "alphaStrikeLobby";

    /** Server chat line with the lobby's alternate munitions: AMMO_TAG ammo=12=ac:1,srm:8;15=lrm:6 - ... */
    public static final String AMMO_TAG = "[Alpha Strike ammo]";

    private static volatile Map<Integer, Integer> lobbyAmmo = Map.of();
    private static final List<Runnable> settingsListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * The chat line that announces the alternate munitions of the lobby's units [p. 143].
     *
     * @param loadouts entity id -> loadout (ASAmmo)
     *
     * @return the line
     */
    public static String ammoLine(Map<Integer, Integer> loadouts) {
        long units = loadouts.values().stream().filter(v -> v != 0).count();
        return AMMO_TAG + " ammo=" + ASAmmo.encode(loadouts) + " - "
              + ASMessages.getString("ASLobbySupport.ammoWords", units);
    }

    /**
     * Remembers the alternate munitions from an announcement line (clients call this for every chat line that has
     * the tag).
     *
     * @param message the chat line
     */
    public static void readAmmo(String message) {
        lobbyAmmo = Map.copyOf(parseAmmo(message));
        settingsListeners.forEach(Runnable::run);
    }

    /** The alternate munitions last announced in the lobby: entity id -> loadout (ASAmmo). */
    public static Map<Integer, Integer> lobbyAmmo() {
        return lobbyAmmo;
    }

    /** Runs whenever new settings or ammo are announced (on the chat thread; the lobby greys buttons with it). */
    public static void addSettingsListener(Runnable listener) {
        settingsListeners.add(listener);
    }

    /** The optional rules last announced in the lobby (ASRules.OPTIONS keys). */
    public static java.util.Set<String> settingsOptions() {
        return settingsOptions;
    }

    /** The game length last announced in the lobby (0 = until one side is destroyed). */
    public static int settingsRounds() {
        return settingsRounds;
    }

    /** True if front loaded turn order was last announced in the lobby. */
    public static boolean settingsFrontLoaded() {
        return settingsFrontLoaded;
    }

    private static volatile boolean active;

    /** Small cache so the lobby doesn't convert the same unit object over and over (keyed by object identity). */
    private static final Map<Entity, Cached> cache = new WeakHashMap<>();

    private record Cached(Entity entity, int skillKey, AlphaStrikeElement element) {}

    /** Bot types for Alpha Strike games (what plays a bot player once the battle starts). */
    public static final String BOT_AI_V3 = "ai_v3";
    public static final String BOT_AI_NET = "ai";
    public static final String BOT_SCRIPTED = "scripted";
    /** Bot type -> text for the Add Bot dialog (add-on bots, see ASBotAddon, come first). */
    public static final Map<String, String> BOT_LABELS = new LinkedHashMap<>();
    private static final Map<String, String> SHORT_LABELS = new ConcurrentHashMap<>();
    private static final Map<String, String> DEFAULT_NAMES = new ConcurrentHashMap<>();

    static {
        for (String type : new String[] { BOT_AI_V3, BOT_AI_NET, BOT_SCRIPTED }) {
            BOT_LABELS.put(type, ASMessages.getString("ASLobbySupport.bot." + type));
            SHORT_LABELS.put(type, ASMessages.getString("ASLobbySupport.botShort." + type));
        }
        try {
            Class.forName("megamek.client.bot.alphaStrike.ASBots");    // loads add-on bot types, if any
        } catch (Throwable ignored) {
            // (no client classes, e.g. a dedicated server)
        }
    }

    /** An add-on bot type (called by ASBots for each ASBotAddon found). Listed before the built-in ones. */
    public static synchronized void registerBotType(String type, String label, String shortLabel, String defaultName) {
        Map<String, String> old = new LinkedHashMap<>(BOT_LABELS);
        BOT_LABELS.clear();
        BOT_LABELS.put(type, label);
        old.forEach(BOT_LABELS::putIfAbsent);
        SHORT_LABELS.put(type, shortLabel);
        if (defaultName != null) {
            DEFAULT_NAMES.put(type, defaultName);
        }
    }

    /** Suggested name for a new bot of this type, or null. */
    public static String defaultBotName(String type) {
        return DEFAULT_NAMES.get(type);
    }

    /** Bot player name -> bot type, for bots added on this computer. */
    private static final Map<String, String> botTypes = new ConcurrentHashMap<>();

    public static void setBotType(String botName, String type) {
        botTypes.put(botName, type);
    }

    /** The bot type chosen for this bot player (scripted if none was chosen). */
    public static String botType(String botName) {
        return botTypes.getOrDefault(botName, BOT_SCRIPTED);
    }

    /** True if a bot type was chosen for this bot player. */
    public static boolean hasBotType(String botName) {
        return botTypes.containsKey(botName);
    }

    /** The Add Bot dialog text for a bot type. */
    public static String botLabel(String type) {
        return BOT_LABELS.getOrDefault(type, type);
    }

    /** Short name for the lobby's player list. */
    public static String botShortLabel(String botName) {
        return SHORT_LABELS.getOrDefault(botType(botName), SHORT_LABELS.get(BOT_SCRIPTED));
    }

    private ASLobbySupport() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean isActive) {
        active = isActive;
    }

    /** True if MegaMek can make an Alpha Strike card for this unit. */
    public static boolean canConvert(Entity entity) {
        return ASConverter.canConvert(entity);
    }

    /** The unit's Alpha Strike element (card) including its pilot skill, or null if it can't be converted. */
    public static synchronized AlphaStrikeElement element(Entity entity) {
        if ((entity == null) || !ASConverter.canConvert(entity)) {
            return null;
        }
        int skillKey = (entity.getCrew() == null) ? -1
              : entity.getCrew().getGunnery() * 100 + entity.getCrew().getPiloting();
        Cached c = cache.get(entity);
        if ((c != null) && (c.entity() == entity) && (c.skillKey() == skillKey)) {
            return c.element();
        }
        try {
            AlphaStrikeElement element = ASConverter.convert(entity);
            element.setId(entity.getId());
            element.setOwnerId(entity.getOwnerId());
            cache.put(entity, new Cached(entity, skillKey, element));
            return element;
        } catch (Exception ex) {
            return null;
        }
    }

    /** Point Value of the unit (with skill), 0 if it can't be converted. */
    public static int pv(Entity entity) {
        AlphaStrikeElement e = element(entity);
        return (e == null) ? 0 : e.getPointValue();
    }

    /** The Alpha Strike point value of a lobby unit at its pilot skill (cached). */
    public static int pv(Collection<Entity> entities) {
        return entities.stream().mapToInt(ASLobbySupport::pv).sum();
    }
}
