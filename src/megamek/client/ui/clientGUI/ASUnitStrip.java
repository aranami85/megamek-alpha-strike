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

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

import megamek.common.alphaStrike.play.ASUnit;

/**
 * The strip of unit pictures down the right edge of the map (like MegaMek's): your units, each with its armor and
 * structure as bars and its name; the selected one is framed, units that have already acted this phase are dimmed.
 * Click = select (as in the unit list), double-click = open its unit window.
 */
public class ASUnitStrip extends JPanel {

    private final JPanel column = new JPanel();
    private final IntConsumer onClick;
    private final IntConsumer onDoubleClick;

    /**
     * The strip.
     *
     * @param onClick       gets the id of a clicked unit
     * @param onDoubleClick gets the id of a double-clicked unit
     */
    public ASUnitStrip(IntConsumer onClick, IntConsumer onDoubleClick) {
        super(new java.awt.BorderLayout());
        this.onClick = onClick;
        this.onDoubleClick = onDoubleClick;
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        // no panel, border or scroll bar: just the tiles, floating over the map (like MegaMek's unit overview);
        // the mouse wheel scrolls when there are more than fit
        setOpaque(false);
        column.setOpaque(false);
        JScrollPane scroll = new JScrollPane(column);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        add(scroll, java.awt.BorderLayout.CENTER);
    }

    /** Just as tall as the tiles (the map places it and cuts it to the window). */
    @Override
    public Dimension getPreferredSize() {
        return new Dimension(Tile.W, Math.max(1, column.getPreferredSize().height));
    }

    /** The strip's width (for placing the map boxes next to it). */
    public static int stripWidth() {
        return Tile.W;
    }

    /**
     * Shows these units.
     *
     * @param units    the units (in order)
     * @param images   a unit's picture (or null)
     * @param selected the selected unit's id (-1 = none)
     * @param done     true for a unit that has acted this phase
     */
    public void show(List<ASUnit> units, Function<ASUnit, BufferedImage> images, int selected,
          java.util.function.Predicate<ASUnit> done) {
        column.removeAll();
        for (ASUnit u : units) {
            Tile t = new Tile(u, images.apply(u), u.getId() == selected, done.test(u));
            column.add(t);
            column.add(Box.createVerticalStrut(3));
        }
        column.revalidate();
        column.repaint();
        if (getParent() != null) {
            getParent().revalidate();
            getParent().repaint();
        }
    }

    /**
     * One unit, drawn like MegaMek's unit overview: no background (the map shows through), a thin frame, armor and
     * structure bars on top, a heat bar on the right, the picture and its model name. Units that already acted this
     * phase are dimmed; destroyed units stay in the list, crossed out.
     */
    private final class Tile extends JComponent {
        static final int W = 66;
        static final int H = 70;
        private static final Color FRAME = Color.DARK_GRAY;      // (MegaMek's unit overview frame)
        private static final Color SELECTED = new Color(255, 220, 60);
        private static final Color CROSS = new Color(235, 165, 70);
        private final ASUnit unit;
        private final Image picture;
        private final boolean selected;
        private final boolean done;

        Tile(ASUnit unit, BufferedImage image, boolean selected, boolean done) {
            this.unit = unit;
            this.picture = ASUnitWindow.scaled(image, W - 14, 38);
            this.selected = selected;
            this.done = done;
            setOpaque(false);
            Dimension d = new Dimension(W, H);
            setPreferredSize(d);
            setMaximumSize(d);
            setMinimumSize(d);
            setToolTipText("<html><b>" + unit.name + "</b><br>A " + unit.armor + "/" + unit.fullArmor + "  S "
                  + unit.structure + "/" + unit.fullStructure + (unit.usesHeat() ? "  heat " + unit.heat : "")
                  + (unit.alive() ? "" : "<br>destroyed") + "</html>");
            int id = unit.getId();
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() >= 2) {
                        onDoubleClick.accept(id);
                    } else {
                        onClick.accept(id);
                    }
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean dead = !unit.alive();
            // bars: armor (green -> yellow -> red as it goes), structure (orange); heat on the right
            float a = (unit.fullArmor > 0) ? Math.max(0, unit.armor) / (float) unit.fullArmor : 0;
            Color armorColor = (a > 0.5f) ? new Color(90, 220, 60) : ((a > 0.25f) ? new Color(235, 210, 60)
                  : new Color(230, 90, 60));
            bar(g, 4, unit.armor, unit.fullArmor, armorColor);
            bar(g, 9, unit.structure, unit.fullStructure, new Color(230, 150, 50));
            if (unit.usesHeat()) {
                int top = 4;
                int h = 44;
                g.setColor(new Color(230, 230, 230, 200));
                g.fillRect(W - 7, top, 3, h);
                if (unit.heat > 0) {
                    int hh = Math.round(h * Math.min(4, unit.heat) / 4f);
                    g.setColor(new Color(240, 90, 40));
                    g.fillRect(W - 7, top + h - hh, 3, hh);
                }
            }
            if (picture != null) {
                java.awt.Composite old = g.getComposite();
                if (done || dead) {
                    g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.45f));
                }
                g.drawImage(picture, (W - 8 - picture.getWidth(null)) / 2 + 1, 14, null);
                g.setComposite(old);
            }
            // the model name, with a dark outline so it reads on any terrain
            g.setFont(g.getFont().deriveFont(java.awt.Font.BOLD, 10f));
            String name = shortName(unit);
            while ((g.getFontMetrics().stringWidth(name) > W - 6) && (name.length() > 3)) {
                name = name.substring(0, name.length() - 1);
            }
            int tx = (W - g.getFontMetrics().stringWidth(name)) / 2;
            int ty = H - 5;
            g.setColor(new Color(0, 0, 0, 200));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    g.drawString(name, tx + dx, ty + dy);
                }
            }
            g.setColor(done || dead ? new Color(200, 200, 200) : Color.WHITE);
            g.drawString(name, tx, ty);
            if (dead) {
                g.setColor(CROSS);
                g.setStroke(new java.awt.BasicStroke(3f, java.awt.BasicStroke.CAP_ROUND,
                      java.awt.BasicStroke.JOIN_ROUND));
                g.drawLine(8, 14, W - 10, H - 18);
                g.drawLine(W - 10, 14, 8, H - 18);
            }
            // thin frame (thicker and yellow for the selected unit)
            if (selected) {
                g.setColor(SELECTED);
                g.setStroke(new java.awt.BasicStroke(2f));
                g.drawRect(1, 1, W - 3, H - 3);
            } else {
                g.setColor(FRAME);
                g.setStroke(new java.awt.BasicStroke(1f));
                g.drawRect(0, 0, W - 1, H - 1);
            }
            g.dispose();
        }

        private void bar(Graphics2D g, int y, int now, int full, Color color) {
            int w = W - 16;
            g.setColor(new Color(40, 40, 40, 170));
            g.fillRect(4, y, w, 3);
            if (full > 0) {
                g.setColor(color);
                g.fillRect(4, y, Math.round(w * (float) Math.max(0, now) / full), 3);
            }
        }
    }

    /** The model ("AS7-D"), as MegaMek's unit overview shows it; the whole name if there is no model. */
    static String shortName(ASUnit u) {
        String model = u.getElement().getModel();
        return ((model == null) || model.isBlank()) ? u.name : model;
    }
}
