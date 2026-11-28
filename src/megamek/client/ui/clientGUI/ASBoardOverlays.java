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
package megamek.client.ui.clientGUI;

import java.awt.Font;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import megamek.client.ui.clientGUI.boardview.BoardView;
import megamek.client.ui.clientGUI.boardview.overlay.AbstractBoardViewOverlay;
import megamek.common.preference.PreferenceChangeEvent;

/**
 * The see-through boxes on the Alpha Strike map, drawn like MegaMek's own overlays (same colours, fading, and the
 * same View menu switches): the battle box at the top right (where MegaMek shows the planetary conditions), the
 * keyboard help at the top left (Ctrl+K) and the incoming chat messages at the bottom left.
 */
public final class ASBoardOverlays {

    private ASBoardOverlays() {
    }

    /** The base: text lines from the game window, refreshed with {@link #update()}. */
    abstract static class Lines extends AbstractBoardViewOverlay {
        private Supplier<List<String>> source;

        Lines(BoardView boardView) {
            super(boardView, new Font("SansSerif", Font.PLAIN, 13));
        }

        /** Where the lines come from (set right after creating the overlay). */
        void setSource(Supplier<List<String>> source) {
            this.source = source;
            setDirty();
        }

        /** Redraw with the current lines. */
        void update() {
            setDirty();
        }

        @Override
        protected List<String> assembleTextLines() {
            List<String> result = new ArrayList<>();
            List<String> body = (source == null) ? List.of() : source.get();
            if ((body == null) || body.isEmpty()) {
                return result;
            }
            addHeader(result);
            result.addAll(body);
            return result;
        }
    }

    /** Top right: round, phase, turn, map and the optional rules in use. View - Planetary Conditions switches it. */
    static final class Info extends Lines {
        Info(BoardView boardView) {
            super(boardView);
        }

        @Override
        protected String getHeaderText() {
            return ASMessagesBridge.msg("ASClientGUI.overlay.battle");
        }

        @Override
        protected boolean getVisibilityGUIPreference() {
            return GUIP.getShowPlanetaryConditionsOverlay();
        }

        @Override
        protected int getDistTop(Rectangle clipBounds, int overlayHeight) {
            return 30;
        }

        @Override
        protected int getDistSide(Rectangle clipBounds, int overlayWidth) {
            return clipBounds.width - (overlayWidth + 100);
        }

        @Override
        public void preferenceChange(PreferenceChangeEvent e) {
            if (e.getName().equals(GUIPreferences.SHOW_PLANETARY_CONDITIONS_OVERLAY)) {
                setVisible((boolean) e.getNewValue());
                scheduleBoardViewRepaint();
            }
            super.preferenceChange(e);
        }
    }

    /** Top left: the Alpha Strike keys and mouse clicks for this phase. View - Keyboard Shortcuts / Ctrl+K. */
    static final class Help extends Lines {
        Help(BoardView boardView) {
            super(boardView);
        }

        @Override
        protected String getHeaderText() {
            return ASMessagesBridge.msg("ASClientGUI.overlay.keys");
        }

        @Override
        protected boolean getVisibilityGUIPreference() {
            return GUIP.getShowKeybindsOverlay();
        }

        @Override
        protected int getDistTop(Rectangle clipBounds, int overlayHeight) {
            return 30;
        }

        @Override
        protected int getDistSide(Rectangle clipBounds, int overlayWidth) {
            return besideStrip();
        }

        @Override
        public void preferenceChange(PreferenceChangeEvent e) {
            if (e.getName().equals(GUIPreferences.SHOW_KEYBINDS_OVERLAY)) {
                setVisible((boolean) e.getNewValue());
                scheduleBoardViewRepaint();
            }
            super.preferenceChange(e);
        }
    }

    /** Bottom left: the last chat messages and game notes (Enter to write). Switched in View - Chat Messages. */
    static final class Chat extends Lines {
        private static final java.util.prefs.Preferences PREFS =
              java.util.prefs.Preferences.userNodeForPackage(ASClientGUI.class);

        Chat(BoardView boardView) {
            super(boardView);
        }

        static boolean shown() {
            return PREFS.getBoolean("as.showChat", true);
        }

        /** Shows or hides it (remembered between games). */
        void show(boolean on) {
            PREFS.putBoolean("as.showChat", on);
            setVisible(on);
            scheduleBoardViewRepaint();
        }

        @Override
        protected String getHeaderText() {
            return ASMessagesBridge.msg("ASClientGUI.overlay.chat");
        }

        @Override
        protected boolean getVisibilityGUIPreference() {
            return shown();
        }

        @Override
        protected int getDistTop(Rectangle clipBounds, int overlayHeight) {
            return clipBounds.height - overlayHeight - 20;
        }

        @Override
        protected int getDistSide(Rectangle clipBounds, int overlayWidth) {
            return besideStrip();
        }
    }

    /** Left edge for the boxes on the left: next to the unit pictures when they are shown. */
    static int besideStrip() {
        return GUIPreferences.getInstance().getShowUnitOverview() ? ASUnitStrip.stripWidth() + 25 : 30;
    }

    /** (The message lookup, kept in one place.) */
    static final class ASMessagesBridge {
        private ASMessagesBridge() {
        }

        static String msg(String key, Object... args) {
            return (args.length == 0) ? megamek.common.alphaStrike.ASMessages.getString(key)
                  : megamek.common.alphaStrike.ASMessages.getString(key, args);
        }
    }
}
