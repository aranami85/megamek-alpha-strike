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

    /**
     * The settings dialog.
     *
     * @param owner  the lobby window
     * @param client the client that sends the settings
     */
    public ASSettingsDialog(JFrame owner, Client client) {
        super(owner, msg("ASSettingsDialog.title"), true);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0;
        c.gridy = 0;
        form.add(new JLabel(msg("ASSettingsDialog.rounds")), c);
        c.gridx = 1;
        form.add(rounds, c);
        c.gridx = 2;
        form.add(new JLabel(msg("ASSettingsDialog.roundsHint")), c);
        c.gridx = 0;
        c.gridy++;
        c.anchor = GridBagConstraints.NORTHWEST;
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
        // optional rules, each switched on or off
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 1;
        form.add(new JLabel(msg("ASSettingsDialog.options")), c);
        JPanel optionPanel = new JPanel();
        optionPanel.setLayout(new javax.swing.BoxLayout(optionPanel, javax.swing.BoxLayout.Y_AXIS));
        java.util.Set<String> on = ASLobbySupport.settingsOptions();
        java.util.Set<String> grouped = new java.util.HashSet<>();
        for (java.util.List<String> exclusive : megamek.common.alphaStrike.play.ASRules.EXCLUSIVE) {
            // only one of these can be on: a choice with "off" first
            grouped.addAll(exclusive);
            optionPanel.add(new JLabel(msg("ASSettingsDialog.variableDamage")));
            ButtonGroup choice = new ButtonGroup();
            JRadioButton off = new JRadioButton(msg("ASSettingsDialog.optionOff"),
                  exclusive.stream().noneMatch(on::contains));
            choice.add(off);
            optionPanel.add(off);
            for (String key : exclusive) {
                JRadioButton button = new JRadioButton(msg("ASRules.option." + key), on.contains(key));
                choice.add(button);
                options.put(key, button);
                optionPanel.add(button);
                optionPanel.add(new JLabel(msg("ASSettingsDialog.optionHint." + key)));
            }
        }
        for (String key : megamek.common.alphaStrike.play.ASRules.OPTIONS) {
            if (grouped.contains(key)) {
                continue;
            }
            javax.swing.JCheckBox box = new javax.swing.JCheckBox(msg("ASRules.option." + key), on.contains(key));
            options.put(key, box);
            optionPanel.add(box);
            optionPanel.add(new JLabel(msg("ASSettingsDialog.optionHint." + key)));
        }
        c.gridx = 1;
        c.gridwidth = 2;
        form.add(optionPanel, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton ok = new JButton(msg("ASSettingsDialog.ok"));
        JButton cancel = new JButton(msg("ASSettingsDialog.cancel"));
        ok.addActionListener(e -> {
            String order = front.isSelected() ? "front" : "back";
            java.util.List<String> chosen = options.entrySet().stream().filter(e2 -> e2.getValue().isSelected())
                  .map(java.util.Map.Entry::getKey).toList();
            client.sendChat("/assettings rounds=" + rounds.getValue() + " order=" + order + " options="
                  + (chosen.isEmpty() ? "none" : String.join(",", chosen)));
            setVisible(false);
        });
        cancel.addActionListener(e -> setVisible(false));
        buttons.add(ok);
        buttons.add(cancel);
        getRootPane().setDefaultButton(ok);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(form, BorderLayout.CENTER);
        getContentPane().add(buttons, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(owner);
    }

    private static String msg(String key) {
        return ASMessages.getString(key);
    }
}
