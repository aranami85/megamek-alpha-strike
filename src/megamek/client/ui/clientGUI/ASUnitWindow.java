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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingConstants;

import megamek.client.ui.panels.alphaStrike.ASDamageCardPanel;
import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.play.ASUnit;

/**
 * A floating window for one unit in the Alpha Strike game (like MegaMek's unit display): a header with its picture
 * and name, a "General" tab with armor / structure / heat as pip bars plus its numbers, specials and everything
 * affecting it right now (ECM, C3, Narc, TAG, EMP, hull down, stealth, ammo...), and an "AS Card" tab with its card,
 * damage and critical hits marked off. Several can be open at once; they follow the game until closed.
 */
public class ASUnitWindow extends JDialog {

    private int unitId;
    /** "Ammo" in the header: its tooltip lists the unit's alternate ammo and what each does (empty = none). */
    private final JLabel ammo = new JLabel();
    private final JLabel picture = new JLabel();
    private final JLabel title = new JLabel();
    private final PipBar armorBar = new PipBar(new Color(70, 160, 230));
    private final PipBar structureBar = new PipBar(new Color(225, 150, 40));
    private final PipBar heatBar = new PipBar(new Color(230, 60, 40));
    private final JLabel general = new JLabel();
    private final ASDamageCardPanel card = new ASDamageCardPanel();
    private String shownCardKey = "";

    /**
     * A window for this unit (filled in with {@link #update}).
     *
     * @param owner  the game window
     * @param unitId the unit's id
     */
    public ASUnitWindow(JFrame owner, int unitId) {
        super(owner, false);
        this.unitId = unitId;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setFocusableWindowState(false);            // (it never takes the keyboard from the map)
        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        picture.setPreferredSize(new Dimension(84, 72));
        picture.setHorizontalAlignment(SwingConstants.CENTER);
        header.add(picture, BorderLayout.WEST);
        title.setVerticalAlignment(SwingConstants.TOP);
        header.add(title, BorderLayout.CENTER);
        ammo.setVerticalAlignment(SwingConstants.TOP);
        ammo.setForeground(new Color(70, 140, 230));
        header.add(ammo, BorderLayout.EAST);

        JPanel bars = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 4, 2, 4);
        c.anchor = GridBagConstraints.WEST;
        String[] names = { msg("ASUnitWindow.armor"), msg("ASUnitWindow.structure"), msg("ASUnitWindow.heat") };
        PipBar[] pipBars = { armorBar, structureBar, heatBar };
        for (int i = 0; i < 3; i++) {
            c.gridy = i;
            c.gridx = 0;
            c.fill = GridBagConstraints.NONE;
            c.weightx = 0;
            bars.add(new JLabel(names[i]), c);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            bars.add(pipBars[i], c);
        }
        JPanel generalTab = new JPanel(new BorderLayout());
        generalTab.add(bars, BorderLayout.NORTH);
        general.setVerticalAlignment(SwingConstants.TOP);
        general.setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 8));
        JScrollPane scroll = new JScrollPane(general);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        generalTab.add(scroll, BorderLayout.CENTER);

        card.setScale(0.42f);
        JPanel cardTab = new JPanel(new BorderLayout());
        cardTab.add(card, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(msg("ASUnitWindow.general"), generalTab);
        tabs.addTab(msg("ASUnitWindow.card"), cardTab);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(header, BorderLayout.NORTH);
        getContentPane().add(tabs, BorderLayout.CENTER);
        setSize(new Dimension(Math.max(470, Math.round(1050 * 0.42f) + 30), 560));
    }

    /** The unit this window shows. */
    public int unitId() {
        return unitId;
    }

    /** Shows another unit (the Unit Display follows the selected unit); call {@link #update} next. */
    public void setUnitId(int unitId) {
        this.unitId = unitId;
    }

    /**
     * The "Ammo" note in the header.
     *
     * @param text    the label ("" = hide it)
     * @param tooltip what the ammo does (html), or null
     */
    public void setAmmo(String text, String tooltip) {
        ammo.setText(text);
        ammo.setToolTipText(tooltip);
    }

    /**
     * Shows the unit as it is now.
     *
     * @param unit        the unit
     * @param image       its picture (or null)
     * @param titleHtml   the header text (html)
     * @param generalHtml the General tab's text (html)
     */
    public void update(ASUnit unit, BufferedImage image, String titleHtml, String generalHtml) {
        setTitle(unit.name);
        picture.setIcon((image == null) ? null : new ImageIcon(image));
        title.setText(titleHtml);
        armorBar.set(unit.armor, unit.fullArmor);
        structureBar.set(unit.structure, unit.fullStructure);
        heatBar.set(unit.heat, 4);
        heatBar.setVisible(unit.usesHeat());
        general.setText(generalHtml);
        String key = unit.armor + ":" + unit.structure + ":" + unit.heat + ":" + unit.engineHits + ":" + unit.fcHits
              + ":" + unit.mpHits + ":" + unit.weaponHits + ":" + unit.moveIn + ":" + unit.jumpIn + ":" + unit.tmm
              + ":" + unit.motiveHits + ":" + unit.destroyed;
        if (!key.equals(shownCardKey)) {
            shownCardKey = key;
            unit.getElement().setCurrentArmor(unit.armor);
            unit.getElement().setCurrentStructure(unit.structure);
            card.setUnit(unit);
            card.repaint();
        }
    }

    private static String msg(String key) {
        return ASMessages.getString(key);
    }

    /** A row of pips: filled for what is left, empty (outlined) for what is gone. */
    static final class PipBar extends JComponent {
        private final Color color;
        private int now;
        private int full;

        PipBar(Color color) {
            this.color = color;
            setPreferredSize(new Dimension(300, 16));
        }

        void set(int now, int full) {
            this.now = Math.max(0, now);
            this.full = Math.max(0, full);
            setToolTipText(now + " / " + full);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int n = Math.max(1, full);
            int size = Math.min(14, Math.max(4, (getWidth() - 2) / n - 2));
            int y = (getHeight() - size) / 2;
            for (int i = 0; i < full; i++) {
                int x = 1 + i * (size + 2);
                if (i < now) {
                    g.setColor(color);
                    g.fillOval(x, y, size, size);
                }
                g.setColor(color.darker());
                g.drawOval(x, y, size, size);
            }
            g.dispose();
        }
    }

    /** A picture scaled down to fit (keeps the proportions). */
    static Image scaled(BufferedImage image, int w, int h) {
        if (image == null) {
            return null;
        }
        double f = Math.min((double) w / image.getWidth(), (double) h / image.getHeight());
        return image.getScaledInstance(Math.max(1, (int) (image.getWidth() * f)),
              Math.max(1, (int) (image.getHeight() * f)), Image.SCALE_SMOOTH);
    }
}
