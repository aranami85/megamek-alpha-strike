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
package megamek.client.ui.panels.phaseDisplay.lobby;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.AlphaStrikeElement;
import megamek.common.alphaStrike.play.ASAmmo;
import megamek.common.alphaStrike.play.ASLobbySupport;
import megamek.common.alphaStrike.play.ASRules;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.game.Game;
import megamek.common.units.Entity;

/**
 * "Alternate Ammo" in the lobby [pp. 143-151]: every unit of yours that can use alternate munitions, with a box for
 * each of its AC, LRM, SRM, Narc and artillery specials to pick the ammo it carries (standard, or one alternate
 * type each). In the battle you then choose, attack by attack, whether to fire standard ammo or one of these.
 * Infantry and battle armor can't use alternate ammo. Only open while the optional rule is on (AS Settings).
 */
public class ASAmmoDialog extends JDialog {

    private record Row(Entity entity, ASUnit unit, Map<Integer, JComboBox<String>> boxes,
          Map<Integer, List<Integer>> types) { }

    private final List<Row> rows = new ArrayList<>();

    /**
     * The window for the local player's units.
     *
     * @param owner    the lobby window
     * @param game     the lobby's game
     * @param playerId the local player's id (whose units are listed)
     * @param sendChat sends a chat line (the /asammo command) to the server
     */
    public ASAmmoDialog(JFrame owner, Game game, int playerId, Consumer<String> sendChat) {
        super(owner, msg("ASAmmoDialog.title"), true);
        Set<String> options = ASLobbySupport.settingsOptions();
        boolean narcOn = options.contains(ASRules.OPT_NARC);
        boolean artOn = options.contains(ASRules.OPT_ARTILLERY);
        Map<Integer, Integer> current = ASLobbySupport.lobbyAmmo();
        JPanel grid = new JPanel(new GridBagLayout());
        grid.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 4, 3, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridy = 0;
        c.gridx = 0;
        grid.add(new JLabel("<html><b>" + msg("ASAmmoDialog.unit") + "</b></html>"), c);
        for (int kind = 0; kind < ASAmmo.KINDS; kind++) {
            c.gridx = kind + 1;
            grid.add(new JLabel("<html><b>" + ASAmmo.kindName(kind) + "</b></html>"), c);
        }
        for (Entity entity : game.getEntitiesVector()) {
            if (entity.getOwnerId() != playerId) {
                continue;
            }
            AlphaStrikeElement element = ASLobbySupport.element(entity);
            if (element == null) {
                continue;
            }
            ASUnit unit = new ASUnit(element);
            Map<Integer, JComboBox<String>> boxes = new LinkedHashMap<>();
            Map<Integer, List<Integer>> types = new LinkedHashMap<>();
            for (int kind : ASAmmo.kinds(unit)) {
                if (((kind == ASAmmo.NARC) && !narcOn) || ((kind == ASAmmo.ART) && !artOn)) {
                    continue;
                }
                List<Integer> list = new ArrayList<>();
                list.add(0);
                list.addAll(ASAmmo.types(unit, kind));
                JComboBox<String> box = new JComboBox<>();
                for (int type : list) {
                    box.addItem(ASAmmo.typeName(kind, type));
                }
                int now = ASAmmo.get(current.getOrDefault(entity.getId(), 0), kind);
                box.setSelectedIndex(Math.max(0, list.indexOf(now)));
                final int k = kind;
                box.addActionListener(e -> tip(box, k, list));
                tip(box, kind, list);
                boxes.put(kind, box);
                types.put(kind, list);
            }
            if (boxes.isEmpty()) {
                continue;
            }
            rows.add(new Row(entity, unit, boxes, types));
            c.gridy++;
            c.gridx = 0;
            grid.add(new JLabel(entity.getShortName()), c);
            for (Map.Entry<Integer, JComboBox<String>> b : boxes.entrySet()) {
                c.gridx = b.getKey() + 1;
                grid.add(b.getValue(), c);
            }
        }
        if (rows.isEmpty()) {
            c.gridy++;
            c.gridx = 0;
            c.gridwidth = ASAmmo.KINDS + 1;
            grid.add(new JLabel(msg("ASAmmoDialog.none")), c);
        }
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        south.add(new JLabel(msg("ASAmmoDialog.tip")));
        JButton ok = new JButton(msg("ASSettingsDialog.ok"));
        JButton cancel = new JButton(msg("ASSettingsDialog.cancel"));
        ok.addActionListener(e -> {
            if (!rows.isEmpty()) {
                sendChat.accept("/asammo " + command());
            }
            setVisible(false);
        });
        cancel.addActionListener(e -> setVisible(false));
        ok.setEnabled(!rows.isEmpty());
        south.add(ok);
        south.add(cancel);
        getRootPane().setDefaultButton(ok);
        getContentPane().setLayout(new BorderLayout());
        JScrollPane scroll = new JScrollPane(grid);
        scroll.setBorder(null);
        getContentPane().add(scroll, BorderLayout.CENTER);
        getContentPane().add(south, BorderLayout.SOUTH);
        pack();
        setSize(Math.min(getWidth() + 20, 1100), Math.min(getHeight() + 20, 700));
        setLocationRelativeTo(owner);
    }

    /** The picked ammo of every row, as "12=ac:1,srm:8;15=none". */
    String command() {
        List<String> parts = new ArrayList<>();
        for (Row row : rows) {
            int loadout = 0;
            for (Map.Entry<Integer, JComboBox<String>> b : row.boxes().entrySet()) {
                int kind = b.getKey();
                int i = b.getValue().getSelectedIndex();
                loadout = ASAmmo.with(loadout, kind, row.types().get(kind).get(Math.max(0, i)));
            }
            String one = ASAmmo.encode(Map.of(row.entity().getId(), loadout));
            parts.add("none".equals(one) ? row.entity().getId() + "=none" : one);
        }
        return String.join(";", parts);
    }

    /** The box's tooltip: what the picked ammo does. */
    private static void tip(JComboBox<String> box, int kind, List<Integer> types) {
        int type = types.get(Math.max(0, box.getSelectedIndex()));
        String[] keys = { "ac", "lrm", "srm", "narc", "art" };
        box.setToolTipText((type == 0) ? msg("ASAmmoDialog.standardTip")
              : ASMessages.getString("ASAmmo.tip." + keys[kind] + "." + type));
    }

    private static String msg(String key) {
        return ASMessages.getString(key);
    }
}
