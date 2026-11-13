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

import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.swing.JComponent;

import megamek.common.alphaStrike.cardDrawer.ASCard;
import megamek.common.alphaStrike.play.ASUnit;

/** A unit's Alpha Strike card with its battle damage marked (see ASCardMarks), for the game window. */
public class ASDamageCardPanel extends JComponent {

    private float scale = 1f;
    private BufferedImage image;

    /**
     * Shows a unit's card as it is now.
     *
     * @param unit the unit (null = no card)
     */
    public void setUnit(ASUnit unit) {
        image = (unit == null) ? null : ASCardMarks.cardImage(unit);
        repaint();
    }

    /**
     * The size of the card on screen.
     *
     * @param scale 1 = 1050 x 750 pixels
     */
    public void setScale(float scale) {
        this.scale = scale;
        revalidate();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(Math.round(ASCard.WIDTH * scale), Math.round(ASCard.HEIGHT * scale));
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (image == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.drawImage(image, 0, 0, getWidth(), getHeight(), null);
        g2.dispose();
    }
}
