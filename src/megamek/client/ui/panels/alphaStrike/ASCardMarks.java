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
package megamek.client.ui.panels.alphaStrike;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import megamek.common.alphaStrike.ASDamageVector;
import megamek.common.alphaStrike.AlphaStrikeElement;
import megamek.common.alphaStrike.AlphaStrikeHelper;
import megamek.common.alphaStrike.cardDrawer.ASCard;
import megamek.common.alphaStrike.cardDrawer.ASHeatTrackingCard;
import megamek.common.alphaStrike.play.ASUnit;

/**
 * Marks a unit's battle damage on MegaMek's Alpha Strike card, the way a player marks a paper card: lost armor and
 * structure bubbles crossed out, critical hit boxes filled, the heat scale lit, lowered Move / TMM / damage struck out
 * with the value now next to them, a "CREW STUNNED" stamp and a big X for a destroyed unit. The card layout is
 * MegaMek's own (ASCard and its subclasses), so the marks are drawn at the same places it draws the boxes.
 */
public final class ASCardMarks {

    private static final Color RED = new Color(200, 20, 20);
    private static final Color LOST = new Color(90, 90, 90);

    private ASCardMarks() {
    }

    /**
     * The card image of a unit with its damage marked on it.
     *
     * @param unit the unit in the battle
     *
     * @return the image (ASCard.WIDTH x ASCard.HEIGHT)
     */
    public static BufferedImage cardImage(ASUnit unit) {
        AlphaStrikeElement element = unit.getElement();
        ASCard card = ASCard.createCard(element);
        BufferedImage img = card.getCardImage();
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Font header = font(card, "headerFont", new Font(Font.SANS_SERIF, Font.BOLD, 32));
        Font value = font(card, "valueFont", new Font(Font.SANS_SERIF, Font.BOLD, 38));
        boolean heatCard = card instanceof ASHeatTrackingCard;
        String kind = card.getClass().getSimpleName();
        // the box positions of ASCard (heat tracking cards use a tighter layout)
        int baseInfoH = heatCard ? 84 : 99;
        int damageY = heatCard ? 268 : 287;
        int damageH = heatCard ? 88 : 104;
        int armorY = heatCard ? 442 : 410;
        int armorH = heatCard ? 79 : 94;

        int headerWidth = g.getFontMetrics(header).stringWidth("A:") + 12;
        markPips(g, 44 + headerWidth, armorY + (armorH / 2) - 18, unit.fullArmor, unit.armor);
        markPips(g, 44 + headerWidth, armorY + (armorH / 2) + 18, unit.fullStructure, unit.structure);

        int upperY = 170 + (baseInfoH / 2) - 20;
        if (unit.tmm != unit.baseTmm) {
            strike(g, value, 380, upperY, String.valueOf(element.getTMM()), String.valueOf(unit.tmm), false);
        }
        if ((unit.moveIn != unit.baseMove) || (unit.jumpIn != unit.baseJump)) {
            strike(g, value, 505, upperY, AlphaStrikeHelper.getMovementAsString(element), moveText(unit), false);
        }
        ASDamageVector d = element.getStandardDamage();
        String[] printed = { d.S().toStringWithZero(), d.M().toStringWithZero(), d.L().toStringWithZero() };
        int lowerY = damageY + (damageH / 2) + 22;
        for (int band = 0; band < 3; band++) {
            if (unit.damageAt(band) != unit.baseDamage(band)) {
                strike(g, value, 150 + (195 * band), lowerY, printed[band], damageText(unit.damageAt(band)), true);
            }
        }
        if (kind.equals("ASMekCard")) {
            fill(g, 509, Math.min(unit.engineHits, 1));
            fill(g, 538, Math.min(unit.fcHits, 4));
            fill(g, 565, Math.min(unit.mpHits, 4));
            fill(g, 593, Math.min(unit.weaponHits, 4));
        } else if (kind.equals("ASProtoMekCard")) {
            fill(g, 510, Math.min(unit.fcHits, 4));
            fill(g, 552, Math.min(unit.mpHits, 4));
            fill(g, 593, Math.min(unit.weaponHits, 4));
        } else if (kind.equals("ASVehicleCard")) {
            fill(g, 509, Math.min(unit.engineHits, 1));
            fill(g, 538, Math.min(unit.fcHits, 4));
            fill(g, 565, Math.min(unit.weaponHits, 4));
            int[] minus2 = { 673, 700 };
            for (int k = 0; k < Math.min(unit.motive2Hits, 2); k++) {
                pip(g, minus2[k], 593);
            }
            int[] half = { 793, 820 };
            for (int k = 0; k < Math.min(unit.motiveHalfHits, 2); k++) {
                pip(g, half[k], 593);
            }
            if (unit.motiveOut) {
                pip(g, 919, 593);
            }
        }
        if (heatCard && ((unit.heat > 0) || unit.shutdown)) {
            markHeat(g, header, unit.shutdown ? 4 : unit.heat);
        }
        if (unit.stunned > 0) {
            stamp(g, header);
        }
        if (unit.destroyed || unit.doomed) {
            destroyed(g, header);
        }
        g.dispose();
        return img;
    }

    /** The card's font (it's protected in ASCard), or a stand-in. */
    private static Font font(ASCard card, String field, Font fallback) {
        try {
            java.lang.reflect.Field f = ASCard.class.getDeclaredField(field);
            f.setAccessible(true);
            Object v = f.get(card);
            return (v instanceof Font font) ? font : fallback;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return fallback;
        }
    }

    /** Move as the card writes it, with the values now: 5"j, 8"/6"j, 6"t. */
    private static String moveText(ASUnit u) {
        String code = u.getElement().getPrimaryMovementMode();
        code = ((code == null) || code.equals("j")) ? "" : code;
        if ((u.baseJump > 0) && (u.baseJump == u.baseMove) && code.isEmpty()) {
            return (u.jumpIn == u.moveIn) ? (u.moveIn + "\"j") : (u.moveIn + "\"/" + u.jumpIn + "\"j");
        }
        String ground = u.moveIn + "\"" + code;
        return (u.baseJump > 0) ? (ground + "/" + u.jumpIn + "\"j") : ground;
    }

    private static String damageText(double d) {
        return (d == 0.5) ? "0*" : String.valueOf((int) d);
    }

    /** Lost bubbles (from the right): greyed and crossed out. Same layout as ASCard.paintPipLines. */
    private static void markPips(Graphics2D g, int leftX, int y, int full, int left) {
        int perLine = (531 - leftX) / 22;
        int size = 22;
        if (full > perLine) {
            size = 20;
            y -= 22 / 3;
        }
        g.setStroke(new BasicStroke(3f));
        for (int i = Math.max(left, 0); i < full; i++) {
            int row = (i < perLine) ? 0 : 1;
            int x = (row == 0) ? (leftX + (i * 23)) : (leftX + 11 + ((i - perLine) * 23));
            int top = (y + (row * size)) - (size / 2);
            g.setColor(LOST);
            g.fillOval(x, top, size, size);
            g.setColor(RED);
            g.drawLine(x + 3, top + 3, (x + size) - 3, (top + size) - 3);
            g.drawLine((x + size) - 3, top + 3, x + 3, (top + size) - 3);
        }
    }

    /** Strikes out a printed value and writes the value now next to it, in red. */
    private static void strike(Graphics2D g, Font font, int x, int y, String printed, String now, boolean centered) {
        FontMetrics fm = g.getFontMetrics(font);
        int w = fm.stringWidth(printed);
        int left = centered ? (x - (w / 2)) : x;
        int base = y + 12;
        g.setColor(RED);
        g.setStroke(new BasicStroke(4f));
        g.drawLine(left - 4, base + 4, left + w + 4, base - 10);
        g.setFont(font.deriveFont(font.getSize2D() * 0.85f));
        g.drawString(now, left + w + 8, base - 18);
    }

    /** Fills the first n critical hit boxes of a row (boxes at x = 728, 755, 782, 809). */
    private static void fill(Graphics2D g, int y, int n) {
        for (int k = 0; k < n; k++) {
            pip(g, 728 + (27 * k), y);
        }
    }

    private static void pip(Graphics2D g, int x, int y) {
        g.setColor(RED);
        g.fillOval(x + 3, y - 6, 12, 12);
    }

    /** Lights the heat scale boxes 1..heat (4 = S, shutdown). */
    private static void markHeat(Graphics2D g, Font header, int heat) {
        int[] boxX = { 36 + 377, 36 + 429, 36 + 482, 36 + 535 };
        String[] labels = { "1", "2", "3", "S" };
        for (int h = 0; h < Math.min(heat, 4); h++) {
            g.setColor((h < 2) ? new Color(230, 140, 0, 190) : new Color(220, 0, 0, 200));
            g.fillRect(boxX[h] + 2, 372 + 8, 50, 54 - 16);
            g.setColor(Color.WHITE);
            g.setFont(header);
            int w = g.getFontMetrics().stringWidth(labels[h]);
            g.drawString(labels[h], boxX[h] + 27 - (w / 2), 372 + 38);
        }
    }

    private static void stamp(Graphics2D g, Font header) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.rotate(-0.25, 800, 300);
        g2.setColor(new Color(200, 20, 20, 210));
        g2.setStroke(new BasicStroke(6f));
        g2.drawRoundRect(640, 260, 330, 76, 20, 20);
        g2.setFont(header.deriveFont(42f));
        int w = g2.getFontMetrics().stringWidth("CREW STUNNED");
        g2.drawString("CREW STUNNED", 805 - (w / 2), 314);
        g2.dispose();
    }

    private static void destroyed(Graphics2D g, Font header) {
        g.setColor(new Color(200, 20, 20, 170));
        g.setStroke(new BasicStroke(26f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(60, 60, ASCard.WIDTH - 60, ASCard.HEIGHT - 60);
        g.drawLine(ASCard.WIDTH - 60, 60, 60, ASCard.HEIGHT - 60);
        g.setFont(header.deriveFont(80f));
        g.setColor(new Color(160, 0, 0));
        int w = g.getFontMetrics().stringWidth("DESTROYED");
        g.drawString("DESTROYED", (ASCard.WIDTH - w) / 2, 400);
    }
}
