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
package megamek.client.ui.dialogs.advancedsearch;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.ASUnitType;
import megamek.common.alphaStrike.play.ASTournament;
import megamek.common.eras.Era;
import megamek.common.eras.Eras;

/**
 * Shows the list-building rules read from a tournament packet so the player can check and correct them before
 * they filter the unit list.
 */
public class ASTournamentDialog extends JDialog {

    private final JComboBox<Object> era = new JComboBox<>();
    private final JSpinner forcePv = spinner(9999);
    private final JSpinner maxUnits = spinner(99);
    private final JSpinner skillMin = spinner(8);
    private final JSpinner skillMax = spinner(8);
    private final JSpinner minUnitPv = spinner(999);
    private final Map<ASUnitType, JCheckBox> types = new EnumMap<>(ASUnitType.class);
    private final JCheckBox noExperimental = new JCheckBox(ASMessages.getString("ASTournamentDialog.noExperimental"));
    private final JTextField banned = new JTextField(24);
    private final JTextArea notes = new JTextArea(8, 60);
    private boolean accepted;

    /**
     * A window showing these rules.
     *
     * @param owner the window it belongs to
     * @param rules the rules (changed in place when the player clicks OK)
     */
    public ASTournamentDialog(Window owner, ASTournament rules) {
        super(owner, ASMessages.getString("ASTournamentDialog.title", rules.source), ModalityType.APPLICATION_MODAL);
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(3, 6, 3, 6);
        c.gridwidth = 2;
        c.gridy = 0;
        form.add(new JLabel(ASMessages.getString("ASTournamentDialog.intro")), c);
        c.gridwidth = 1;
        era.addItem(ASMessages.getString("ASFaction.anyEra"));
        for (Era e : Eras.getEras()) {
            if (e.mulId() >= 0) {
                era.addItem(e);
            }
        }
        era.setRenderer(megamek.client.ui.dialogs.unitSelectorDialogs.ASFactionFilter.eraRenderer());
        era.setSelectedItem((rules.era == null) ? era.getItemAt(0) : rules.era);
        row(form, c, "ASTournamentDialog.era", era);
        forcePv.setValue(rules.forcePv);
        row(form, c, "ASTournamentDialog.forcePv", withZeroNote(forcePv));
        maxUnits.setValue(rules.maxUnits);
        row(form, c, "ASTournamentDialog.maxUnits", withZeroNote(maxUnits));
        skillMin.setValue(rules.skillMin);
        row(form, c, "ASTournamentDialog.skillMin", withZeroNote(skillMin));
        skillMax.setValue(rules.skillMax);
        row(form, c, "ASTournamentDialog.skillMax", withZeroNote(skillMax));
        minUnitPv.setValue(rules.minUnitPv);
        row(form, c, "ASTournamentDialog.minUnitPv", withZeroNote(minUnitPv));
        JPanel typePanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        for (ASUnitType t : ASTournament.CHOICES) {
            JCheckBox box = new JCheckBox(t.name(), rules.allowedTypes.contains(t));
            types.put(t, box);
            typePanel.add(box);
        }
        row(form, c, "ASTournamentDialog.types", typePanel);
        noExperimental.setSelected(rules.noExperimental);
        c.gridx = 1;
        c.gridy++;
        form.add(noExperimental, c);
        banned.setText(rules.bannedAbilities);
        row(form, c, "ASTournamentDialog.banned", banned);
        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        form.add(new JLabel(ASMessages.getString("ASTournamentDialog.notes")), c);
        notes.setText(String.join("\n", rules.notes));
        notes.setLineWrap(true);
        notes.setWrapStyleWord(true);
        c.gridy++;
        c.fill = GridBagConstraints.BOTH;
        form.add(new JScrollPane(notes), c);

        JButton ok = new JButton(ASMessages.getString("ASSettingsDialog.ok"));
        JButton cancel = new JButton(ASMessages.getString("ASSettingsDialog.cancel"));
        ok.addActionListener(e -> {
            store(rules);
            accepted = true;
            dispose();
        });
        cancel.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(ok);
        buttons.add(cancel);
        getContentPane().setLayout(new BorderLayout());
        form.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        getContentPane().add(form, BorderLayout.CENTER);
        getContentPane().add(buttons, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(ok);
        pack();
        setLocationRelativeTo(owner);
    }

    /** True if the player clicked OK. */
    public boolean accepted() {
        return accepted;
    }

    private void store(ASTournament rules) {
        rules.era = (era.getSelectedItem() instanceof Era e) ? e : null;
        rules.forcePv = (Integer) forcePv.getValue();
        rules.maxUnits = (Integer) maxUnits.getValue();
        rules.skillMin = (Integer) skillMin.getValue();
        rules.skillMax = (Integer) skillMax.getValue();
        rules.minUnitPv = (Integer) minUnitPv.getValue();
        rules.allowedTypes = EnumSet.noneOf(ASUnitType.class);
        types.forEach((t, box) -> {
            if (box.isSelected()) {
                rules.allowedTypes.add(t);
            }
        });
        rules.noExperimental = noExperimental.isSelected();
        rules.bannedAbilities = banned.getText().trim();
        List<String> lines = new ArrayList<>();
        for (String line : notes.getText().split("\\R")) {
            if (!line.isBlank()) {
                lines.add(line.trim());
            }
        }
        rules.notes = lines;
    }

    private static JSpinner spinner(int max) {
        return new JSpinner(new SpinnerNumberModel(0, 0, max, 1));
    }

    private static JComponent withZeroNote(JSpinner spinner) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        p.add(spinner);
        p.add(new JLabel(ASMessages.getString("ASTournamentDialog.zero")));
        return p;
    }

    private static void row(JPanel form, GridBagConstraints c, String key, JComponent field) {
        c.gridy++;
        c.gridx = 0;
        form.add(new JLabel(ASMessages.getString(key)), c);
        c.gridx = 1;
        form.add(field, c);
    }
}
