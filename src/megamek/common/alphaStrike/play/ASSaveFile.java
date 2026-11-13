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

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import megamek.MMConstants;

/**
 * An Alpha Strike save file (".asgame", in savegames by default): the battle now, the battle as it was before
 * deployment (for "restart"), which bot played each bot player, and the game record so far. Also reads and writes
 * game records (".asrec").
 */
public class ASSaveFile implements Serializable {

    private static final long serialVersionUID = 1L;
    /** The folder for Alpha Strike saves. */
    public static final File SAVE_DIR = new File(MMConstants.SAVEGAME_DIR);
    /** The folder for game records. */
    public static final File RECORD_DIR = new File(new File(MMConstants.SAVEGAME_DIR, "alphastrike"), "records");
    public static final String SAVE_EXT = ".asgame";
    /** File - Quick Save (and Quick Load picks it when it is newer than MegaMek's quick save). */
    public static final File QUICKSAVE = new File(MMConstants.QUICKSAVE_PATH, MMConstants.QUICKSAVE_FILE + SAVE_EXT);
    public static final String RECORD_EXT = ".asrec";

    private final ASGameState state;
    private final ASGameState start;
    private final Map<String, String> botTypes = new HashMap<>();
    private final ASGameRecord record;

    /**
     * A save.
     *
     * @param state    the battle now
     * @param start    the battle before deployment (may be null)
     * @param botTypes bot player name -> bot type ("ai_v3", "scripted"...)
     * @param record   the game record so far (may be null)
     */
    public ASSaveFile(ASGameState state, ASGameState start, Map<String, String> botTypes, ASGameRecord record) {
        this.state = state;
        this.start = start;
        this.botTypes.putAll(botTypes);
        this.record = record;
    }

    /** @return the battle as it was saved */
    public ASGameState state() {
        return state;
    }

    /** @return the battle before deployment, or null */
    public ASGameState start() {
        return start;
    }

    /** @return bot player name -> bot type */
    public Map<String, String> botTypes() {
        return botTypes;
    }

    /** @return the game record so far, or null */
    public ASGameRecord record() {
        return record;
    }

    /**
     * Writes something serializable to a gzipped file (folders are made as needed).
     *
     * @param file the file
     * @param o    a save file or a game record
     *
     * @throws IOException if it can't be written
     */
    public static void write(File file, Serializable o) throws IOException {
        File dir = file.getAbsoluteFile().getParentFile();
        if ((dir != null) && !dir.exists() && !dir.mkdirs()) {
            throw new IOException("Can't make the folder " + dir);
        }
        try (ObjectOutputStream out = new ObjectOutputStream(new GZIPOutputStream(new BufferedOutputStream(
              new FileOutputStream(file))))) {
            out.writeObject(o);
        }
    }

    /**
     * Reads a save file or a game record.
     *
     * @param file the file
     *
     * @return what's in it
     *
     * @throws IOException if it can't be read
     */
    public static Object read(File file) throws IOException {
        try (ObjectInputStream in = new ObjectInputStream(new GZIPInputStream(new BufferedInputStream(
              new FileInputStream(file))))) {
            in.setObjectInputFilter(ASGameState.FILTER);
            return in.readObject();
        } catch (ClassNotFoundException ex) {
            throw new IOException("Not an Alpha Strike file: " + file, ex);
        }
    }

    /**
     * A file name from free text: letters, digits, spaces, - and _ only.
     *
     * @param name what the player typed
     *
     * @return a safe name ("save" if nothing is left)
     */
    public static String safeName(String name) {
        String s = (name == null) ? "" : name.replaceAll("[^A-Za-z0-9 _\\-]", "").trim();
        return s.isEmpty() ? "save" : s;
    }
}
