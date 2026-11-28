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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.swing.JComponent;

import com.squareup.gifencoder.GifEncoder;
import com.squareup.gifencoder.ImageOptions;
import megamek.client.ui.dialogs.minimap.MinimapPanel;
import megamek.common.Player;
import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.board.Board;
import megamek.common.board.Coords;

/**
 * The Alpha Strike minimap: MegaMek's own minimap picture of the terrain with the units drawn on top (a marker in the
 * owner's colour with a letter for its type / size and a tick for its facing), and lines for where units moved since
 * the last picture. Used for the minimap window (click = center the map there) and for the battle GIF: one frame
 * after every Movement and Combat Phase, saved at the end of the battle.
 */
public class ASMinimap extends JComponent {

    /** MegaMek's minimap zoom (0-6) used here; 4 is what MegaMek uses for its game summary. */
    private static final int ZOOM = 4;
    private static final int[] HEX_SIDE = { 2, 3, 5, 6, 8, 10, 12 };
    private static final int[] HEX_SIDE_BY_COS30 = { 2, 3, 4, 5, 7, 9, 10 };
    private static final int[] HEX_SIDE_BY_SIN30 = { 1, 2, 2, 3, 4, 5, 6 };
    private static final int MARGIN = 3;
    private static final int CAPTION = 16;

    private Board terrainBoard;
    private BufferedImage terrain;
    private BufferedImage shown;
    private Consumer<Coords> onClick = c -> { };

    /** The minimap as a component (see {@link #show}). */
    public ASMinimap() {
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                Coords c = hexAt(e.getPoint());
                if (c != null) {
                    onClick.accept(c);
                }
            }
        });
    }

    /** What happens when a hex is clicked (the game window centers its map there). */
    public void setOnClick(Consumer<Coords> onClick) {
        this.onClick = onClick;
    }

    /** Shows this picture (from {@link #render}). */
    public void show(BufferedImage image) {
        shown = image;
        if (image != null) {
            setPreferredSize(new Dimension(image.getWidth(), image.getHeight()));
        }
        revalidate();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (shown != null) {
            g.drawImage(shown, 0, 0, null);
        }
    }

    /** The hex under a point of the picture, or null. */
    private Coords hexAt(Point p) {
        if (terrainBoard == null) {
            return null;
        }
        Coords best = null;
        double bestD = Double.MAX_VALUE;
        for (int x = 0; x < terrainBoard.getWidth(); x++) {
            for (int y = 0; y < terrainBoard.getHeight(); y++) {
                Point c = center(x, y);
                double d = c.distance(p);
                if (d < bestD) {
                    bestD = d;
                    best = new Coords(x, y);
                }
            }
        }
        return (bestD <= HEX_SIDE[ZOOM] * 1.2) ? best : null;
    }

    /** The middle of hex (x, y) in the picture (same layout as MegaMek's minimap). */
    static Point center(int x, int y) {
        int px = (x * (HEX_SIDE[ZOOM] + HEX_SIDE_BY_SIN30[ZOOM])) + MARGIN + HEX_SIDE_BY_SIN30[ZOOM]
              + (HEX_SIDE[ZOOM] / 2);
        int py = (((2 * y) + 1 + (x % 2)) * HEX_SIDE_BY_COS30[ZOOM]) + MARGIN;
        return new Point(px, py);
    }

    /**
     * A picture of the battle now: terrain, units, and lines from where units stood in the previous picture.
     *
     * @param game     the game
     * @param previous unit id -> where it stood in the previous picture (updated to now); null = no lines
     * @param caption  text at the bottom ("Round 3 - Movement"), or null
     *
     * @return the picture
     */
    public BufferedImage render(ASGame game, Map<Integer, Coords> previous, String caption) {
        Board board = game.getBoard(0);
        terrain = MinimapPanel.getMinimapImage(board, ZOOM);    // (fresh each time: buildings can collapse)
        terrainBoard = board;
        if (terrain == null) {           // (no screen to draw on: a plain background of the right size)
            terrain = new BufferedImage(board.getWidth() * (HEX_SIDE[ZOOM] + HEX_SIDE_BY_SIN30[ZOOM])
                  + HEX_SIDE_BY_SIN30[ZOOM] + 2 * MARGIN, (2 * board.getHeight() + 1) * HEX_SIDE_BY_COS30[ZOOM]
                  + 2 * MARGIN, BufferedImage.TYPE_INT_RGB);
        }
        int w = terrain.getWidth();
        int h = terrain.getHeight() + ((caption != null) ? CAPTION : 0);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(30, 30, 34));
        g.fillRect(0, 0, w, h);
        g.drawImage(terrain, 0, 0, null);
        // movement lines first, then the units on top
        if (previous != null) {
            g.setStroke(new BasicStroke(1.6f));
            for (ASUnit u : game.getUnits()) {
                Coords before = previous.get(u.getId());
                if ((before != null) && (u.position != null) && !before.equals(u.position)) {
                    Point a = center(before.getX(), before.getY());
                    Point b = center(u.position.getX(), u.position.getY());
                    g.setColor(ownerColour(game, u).brighter());
                    g.drawLine(a.x, a.y, b.x, b.y);
                }
            }
        }
        int r = 6;
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
        for (ASUnit u : game.getUnits()) {
            if ((u.position == null) || u.aboard()) {
                continue;
            }
            Point c = center(u.position.getX(), u.position.getY());
            Color colour = ownerColour(game, u);
            boolean gone = !u.alive() || u.doomed;
            if (gone) {
                colour = new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 70);
            }
            g.setColor(colour);
            g.fillRoundRect(c.x - r, c.y - r, 2 * r, 2 * r, 4, 4);
            g.setColor(gone ? new Color(0, 0, 0, 70) : Color.BLACK);
            g.drawRoundRect(c.x - r, c.y - r, 2 * r, 2 * r, 4, 4);
            if (!gone) {
                double angle = Math.toRadians(60 * u.facing - 90);     // facing 0 = north
                g.drawLine(c.x + (int) (r * Math.cos(angle)), c.y + (int) (r * Math.sin(angle)),
                      c.x + (int) ((r + 4) * Math.cos(angle)), c.y + (int) ((r + 4) * Math.sin(angle)));
                String letter = letter(u);
                g.setColor(Color.WHITE);
                g.drawString(letter, c.x - (g.getFontMetrics().stringWidth(letter) / 2), c.y + 4);
            }
        }
        if (previous != null) {
            previous.clear();
            for (ASUnit u : game.getUnits()) {
                if (u.position != null) {
                    previous.put(u.getId(), u.position);
                }
            }
        }
        if (caption != null) {
            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            g.drawString(caption, 5, h - 4);
        }
        g.dispose();
        return img;
    }

    /** L / M / H / A for 'Mechs by size, V vehicle, I infantry, B battle armor, P ProtoMek, F VTOL / WiGE. */
    private static String letter(ASUnit u) {
        if (u.isBattleArmor()) {
            return "B";
        } else if (u.isInfantry()) {
            return "I";
        } else if (u.isProtoMek()) {
            return "P";
        } else if (u.isFlyer()) {
            return "F";
        } else if (u.isVehicle()) {
            return "V";
        }
        return switch (u.size) {
            case 1 -> "L";
            case 2 -> "M";
            case 3 -> "H";
            default -> "A";
        };
    }

    private static Color ownerColour(ASGame game, ASUnit u) {
        Player owner = game.getPlayer(u.getOwnerId());
        return (owner != null) ? owner.getColour().getColour() : Color.GRAY;
    }

    /** The battle GIF: frames kept in memory (small pictures), written when the battle is saved. */
    public static final class Recording {
        private final List<BufferedImage> frames = new ArrayList<>();
        private final Map<Integer, Coords> previous = new HashMap<>();

        /** Adds a picture of the battle now (all frames must be the same size; others are dropped). */
        public void add(ASMinimap renderer, ASGame game, String caption) {
            BufferedImage frame = renderer.render(game, previous, caption);
            if (frames.isEmpty() || ((frames.get(0).getWidth() == frame.getWidth())
                  && (frames.get(0).getHeight() == frame.getHeight()))) {
                frames.add(frame);
            }
        }

        /** True if there is anything to save. */
        public boolean hasFrames() {
            return frames.size() > 1;
        }

        /** Writes the GIF (each frame shown 0.8 s, the last 3 s; loops). */
        public void save(File file) throws IOException {
            if (frames.isEmpty()) {
                return;
            }
            int w = frames.get(0).getWidth();
            int h = frames.get(0).getHeight();
            try (OutputStream out = new FileOutputStream(file)) {
                GifEncoder encoder = new GifEncoder(out, w, h, 0);
                for (int i = 0; i < frames.size(); i++) {
                    int[] rgb = frames.get(i).getRGB(0, 0, w, h, null, 0, w);
                    long delay = (i == frames.size() - 1) ? 3000 : 800;
                    encoder.addImage(rgb, w, new ImageOptions().setDelay(delay, TimeUnit.MILLISECONDS));
                }
                encoder.finishEncoding();
            }
        }
    }
}
