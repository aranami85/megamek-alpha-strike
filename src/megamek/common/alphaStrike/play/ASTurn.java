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
package megamek.common.alphaStrike.play;

import megamek.common.alphaStrike.ASGame;
import megamek.common.game.AbstractPlayerTurn;
import megamek.common.game.IGame;
import megamek.common.game.InGameObject;

/**
 * One step of a phase: the given player places (Deployment Phase), moves (Movement Phase) or attacks with (Combat
 * Phase) ONE of their units that hasn't acted yet. Alpha Strike alternates sides unit by unit [ASCE p. 32, 40].
 */
public class ASTurn extends AbstractPlayerTurn {

    /** A turn for this player. */
    public ASTurn(int playerId) {
        super(playerId);
    }

    @Override
    public boolean isValidEntity(InGameObject unit, IGame game) {
        if (!(unit instanceof ASUnit u) || (u.getOwnerId() != playerId()) || !u.alive()) {
            return false;
        }
        return switch (game.getPhase()) {
            case DEPLOYMENT -> u.position == null;              // still has to be placed
            case MOVEMENT -> (u.position != null) && !u.moved;
            case FIRING -> (u.position != null) && !u.acted;
            default -> false;
        };
    }

    public boolean isValid(ASGame game) {
        return (game.getPlayer(playerId()) != null)
              && game.getUnits().stream().anyMatch(u -> isValidEntity(u, game));
    }
}
