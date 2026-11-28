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
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

import megamek.client.Client;
import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.play.ASLobbySupport;

/**
 * "AS Settings" in an Alpha Strike lobby: game length in rounds (0 = until one side is destroyed), the turn order
 * for uneven forces (back loaded = the standard rule, or front loaded) and the optional rules. Sent to the server
 * as a chat command (ASSettingsCommand), which announces the new settings to everyone.
 */
public class ASSettingsDialog extends JDialog {

    private final JSpinner rounds = new JSpinner(new SpinnerNumberModel(ASLobbySupport.settingsRounds(), 0, 999, 1));
    private final JRadioButton back = new JRadioButton(msg("ASSettingsDialog.back"));
    private final JRadioButton front = new JRadioButton(msg("ASSettingsDialog.front"));
    private final java.util.Map<String, javax.swing.AbstractButton> options = new java.util.LinkedHashMap<>();

    /** Battlefield tab: a choice per condition (ASEnvironment.ITEMS), earthquakes, variable winds. */
    private final java.util.Map<String, javax.swing.JComboBox<String>> conditions = new java.util.LinkedHashMap<>();
    private final javax.swing.JComboBox<String> quake = new javax.swing.JComboBox<>();
    private final JSpinner quakeRound = new JSpinner(new SpinnerNumberModel(3, 1, 999, 1));
    private final javax.swing.JCheckBox variableWind = new javax.swing.JCheckBox(msg("ASSettingsDialog.variableWind"));

    /**
     * The settings dialog: Game (length, uneven forces, variable damage), Weapons and abilities (alternate ammo,
     * optional special abilities) and Battlefield (buildings, special terrain, smoke and fire, conditions) tabs.
     *
     * @param owner  the lobby window
     * @param client the client that sends the settings
     */
    public ASSettingsDialog(JFrame owner, Client client) {
        super(owner, msg("ASSettingsDialog.title"), true);
        java.util.Set<String> on = ASLobbySupport.settingsOptions();
        javax.swing.JTabbedPane tabs = new javax.swing.JTabbedPane();
        tabs.addTab(msg("ASSettingsDialog.tab.game"), gameTab(on));
        tabs.addTab(msg("ASSettingsDialog.tab.weapons"), weaponsTab(on));
        tabs.addTab(msg("ASSettingsDialog.tab.battlefield"), battlefieldTab(on));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton ok = new JButton(msg("ASSettingsDialog.ok"));
        JButton cancel = new JButton(msg("ASSettingsDialog.cancel"));
        ok.addActionListener(e -> {
            String order = front.isSelected() ? "front" : "back";
            java.util.List<String> chosen = options.entrySet().stream().filter(e2 -> e2.getValue().isSelected())
                  .map(java.util.Map.Entry::getKey).toList();
            client.sendChat("/assettings rounds=" + rounds.getValue() + " order=" + order + " options="
                  + (chosen.isEmpty() ? "none" : String.join(",", chosen)) + " env=" + envSpec());
            setVisible(false);
        });
        cancel.addActionListener(e -> setVisible(false));
        buttons.add(ok);
        buttons.add(cancel);
        getRootPane().setDefaultButton(ok);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(tabs, BorderLayout.CENTER);
        getContentPane().add(buttons, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(owner);
    }

    /** A tab's panel: rows of label + content, top-left. */
    private static JPanel tabPanel() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        return form;
    }

    private static GridBagConstraints row(int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.NORTHWEST;
        c.gridx = 0;
        c.gridy = y;
        return c;
    }

    /** Pushes the rows to the top of the tab. */
    private static void fill(JPanel form, int y) {
        GridBagConstraints c = row(y);
        c.weighty = 1;
        c.weightx = 1;
        c.gridwidth = 3;
        form.add(new JLabel(" "), c);
    }

    /** Game: game length, turn order for uneven forces, variable damage. */
    private JPanel gameTab(java.util.Set<String> on) {
        JPanel form = tabPanel();
        int y = 0;
        GridBagConstraints c = row(y);
        form.add(new JLabel(msg("ASSettingsDialog.rounds")), c);
        c.gridx = 1;
        form.add(rounds, c);
        c.gridx = 2;
        form.add(new JLabel(msg("ASSettingsDialog.roundsHint")), c);
        c = row(++y);
        form.add(new JLabel(msg("ASSettingsDialog.order")), c);
        JPanel orders = new JPanel();
        orders.setLayout(new javax.swing.BoxLayout(orders, javax.swing.BoxLayout.Y_AXIS));
        ButtonGroup group = new ButtonGroup();
        group.add(back);
        group.add(front);
        orders.add(back);
        orders.add(new JLabel(msg("ASSettingsDialog.backHint")));
        orders.add(front);
        orders.add(new JLabel(msg("ASSettingsDialog.frontHint")));
        (ASLobbySupport.settingsFrontLoaded() ? front : back).setSelected(true);
        c.gridx = 1;
        c.gridwidth = 2;
        form.add(orders, c);
        for (java.util.List<String> exclusive : megamek.common.alphaStrike.play.ASRules.EXCLUSIVE) {
            // only one of these can be on: a choice with "off" first
            c = row(++y);
            form.add(new JLabel(msg("ASSettingsDialog.variableDamage")), c);
            JPanel choicePanel = new JPanel();
            choicePanel.setLayout(new javax.swing.BoxLayout(choicePanel, javax.swing.BoxLayout.Y_AXIS));
            ButtonGroup choice = new ButtonGroup();
            JRadioButton off = new JRadioButton(msg("ASSettingsDialog.optionOff"),
                  exclusive.stream().noneMatch(on::contains));
            choice.add(off);
            choicePanel.add(off);
            for (String key : exclusive) {
                JRadioButton button = new JRadioButton(msg("ASRules.option." + key), on.contains(key));
                choice.add(button);
                options.put(key, button);
                choicePanel.add(button);
                choicePanel.add(new JLabel(msg("ASSettingsDialog.optionHint." + key)));
            }
            c.gridx = 1;
            c.gridwidth = 2;
            form.add(choicePanel, c);
        }
        fill(form, ++y);
        return form;
    }

    /** Weapons and abilities: alternate munitions, the optional special abilities. */
    private JPanel weaponsTab(java.util.Set<String> on) {
        JPanel form = tabPanel();
        JPanel list = new JPanel();
        list.setLayout(new javax.swing.BoxLayout(list, javax.swing.BoxLayout.Y_AXIS));
        addOption(list, megamek.common.alphaStrike.play.ASRules.OPT_ALT_AMMO, on);
        list.add(javax.swing.Box.createVerticalStrut(8));
        list.add(new JLabel(msg("ASSettingsDialog.abilities")));
        for (String key : megamek.common.alphaStrike.play.ASRules.ABILITIES) {
            addOption(list, key, on);
        }
        GridBagConstraints c = row(0);
        form.add(list, c);
        fill(form, 1);
        return form;
    }

    /**
     * Battlefield: units in buildings, special terrain, smoke and fire, then a drop-down per condition (the first
     * choice has no effect on the game; Random is rolled when the battle starts), earthquakes, variable winds.
     */
    private JPanel battlefieldTab(java.util.Set<String> on) {
        JPanel form = tabPanel();
        JPanel list = new JPanel();
        list.setLayout(new javax.swing.BoxLayout(list, javax.swing.BoxLayout.Y_AXIS));
        for (String key : megamek.common.alphaStrike.play.ASRules.BATTLEFIELD) {
            addOption(list, key, on);
        }
        GridBagConstraints c = row(0);
        c.gridwidth = 3;
        form.add(list, c);
        c = row(1);
        c.gridwidth = 3;
        form.add(new JLabel(msg("ASSettingsDialog.conditions")), c);
        java.util.Map<String, String> spec = megamek.common.alphaStrike.play.ASEnvironment.parseSpec(
              ASLobbySupport.settingsEnv());
        int y = 2;
        for (String item : megamek.common.alphaStrike.play.ASEnvironment.ITEMS) {
            java.util.List<String> codes = new java.util.ArrayList<>(
                  megamek.common.alphaStrike.play.ASEnvironment.choices(item));
            codes.add(megamek.common.alphaStrike.play.ASEnvironment.RANDOM);
            javax.swing.JComboBox<String> box = new javax.swing.JComboBox<>(codes.toArray(new String[0]));
            box.setRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override
                public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> l, Object value,
                      int index, boolean selected, boolean focus) {
                    String text = megamek.common.alphaStrike.play.ASEnvironment.choiceName(item, (String) value);
                    return super.getListCellRendererComponent(l, text, index, selected, focus);
                }
            });
            box.setSelectedItem(spec.get(item));
            box.setToolTipText(msg("ASSettingsDialog.conditionTip." + item));
            conditions.put(item, box);
            c = row(y);
            form.add(new JLabel(msg("ASEnvironment.item." + item) + ":"), c);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            form.add(box, c);
            y++;
        }
        // earthquakes: off, random (2d6 = 12 in an End Phase), or in a given round
        quake.addItem(msg("ASSettingsDialog.quakeOff"));
        quake.addItem(msg("ASSettingsDialog.quakeRandom"));
        quake.addItem(msg("ASSettingsDialog.quakeRound"));
        String q = spec.get("quake");
        if (q.matches("[0-9]+")) {
            quake.setSelectedIndex(2);
            quakeRound.setValue(Math.max(1, Integer.parseInt(q)));
        } else {
            quake.setSelectedIndex(q.equals(megamek.common.alphaStrike.play.ASEnvironment.RANDOM) ? 1 : 0);
        }
        quakeRound.setEnabled(quake.getSelectedIndex() == 2);
        quake.addActionListener(e -> quakeRound.setEnabled(quake.getSelectedIndex() == 2));
        quake.setToolTipText(msg("ASSettingsDialog.conditionTip.quake"));
        c = row(y);
        form.add(new JLabel(msg("ASEnvironment.item.quake") + ":"), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(quake, c);
        c.gridx = 2;
        c.fill = GridBagConstraints.NONE;
        form.add(quakeRound, c);
        y++;
        variableWind.setSelected("1".equals(spec.get("varwind")));
        variableWind.setToolTipText(msg("ASSettingsDialog.conditionTip.varwind"));
        c = row(y);
        c.gridx = 1;
        c.gridwidth = 2;
        form.add(variableWind, c);
        y++;
        c = row(y);
        c.gridwidth = 3;
        form.add(new JLabel(msg("ASSettingsDialog.randomHint")), c);
        fill(form, ++y);
        return form;
    }

    /** A check box for an optional rule, with its hint below. */
    private void addOption(JPanel list, String key, java.util.Set<String> on) {
        javax.swing.JCheckBox box = new javax.swing.JCheckBox(msg("ASRules.option." + key), on.contains(key));
        options.put(key, box);
        list.add(box);
        list.add(new JLabel(msg("ASSettingsDialog.optionHint." + key)));
    }

    /** The Battlefield tab's conditions as text (ASEnvironment spec). */
    String envSpec() {
        java.util.Map<String, String> spec = new java.util.LinkedHashMap<>();
        conditions.forEach((item, box) -> spec.put(item, (String) box.getSelectedItem()));
        spec.put("quake", switch (quake.getSelectedIndex()) {
            case 1 -> megamek.common.alphaStrike.play.ASEnvironment.RANDOM;
            case 2 -> String.valueOf(quakeRound.getValue());
            default -> "off";
        });
        spec.put("varwind", variableWind.isSelected() ? "1" : "0");
        return megamek.common.alphaStrike.play.ASEnvironment.encodeSpec(spec);
    }

    private static String msg(String key) {
        return ASMessages.getString(key);
    }
}
