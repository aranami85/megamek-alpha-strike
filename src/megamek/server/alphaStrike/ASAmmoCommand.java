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
package megamek.server.alphaStrike;

import java.util.Map;

import megamek.common.Player;
import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.play.ASAmmo;
import megamek.common.alphaStrike.play.ASLobbySupport;
import megamek.common.units.Entity;
import megamek.server.Server;
import megamek.server.commands.ServerCommand;

/**
 * /asammo - sets the alternate munitions of lobby units (sent by the Alternate Ammo window) [p. 143]:
 * <pre>/asammo 12=ac:1,srm:8;15=none</pre>
 * Each player can only change the ammo of their own units (a game master: of any unit). The new loadouts of
 * every unit are then announced to everyone with ASLobbySupport.AMMO_TAG.
 */
public class ASAmmoCommand extends ServerCommand {

    private final ASHostGameManager host;

    /**
     * The command for this server and lobby.
     *
     * @param server the server
     * @param host   the Alpha Strike lobby that keeps the loadouts
     */
    public ASAmmoCommand(Server server, ASHostGameManager host) {
        super(server, "asammo", ASMessages.getString("ASAmmoCommand.help"));
        this.host = host;
    }

    @Override
    public void run(int connId, String[] args) {
        if (host.inBattle()) {
            server.sendServerChat(connId, ASMessages.getString("ASSettingsCommand.notNow"));
            return;
        }
        Player player = host.lobbyGame().getPlayer(connId);
        if (player == null) {
            return;
        }
        String text = String.join("", java.util.Arrays.copyOfRange(args, 1, args.length));
        int changed = 0;
        for (String unit : text.split(";")) {
            String[] idAndParts = unit.split("=", 2);
            if (idAndParts.length != 2) {
                continue;
            }
            int id;
            try {
                id = Integer.parseInt(idAndParts[0].trim());
            } catch (NumberFormatException ex) {
                continue;
            }
            Entity entity = host.lobbyGame().getEntity(id);
            if ((entity == null) || ((entity.getOwnerId() != connId) && !player.isGameMaster())) {
                continue;                       // only your own units
            }
            Map<Integer, Integer> one = ASAmmo.decode(id + "=" + idAndParts[1]);
            if (one.isEmpty()) {
                host.ammo().remove(id);
            } else {
                host.ammo().put(id, one.get(id));
            }
            changed++;
        }
        if (changed > 0) {
            server.sendServerChat(ASLobbySupport.ammoLine(host.ammo()));
        }
    }
}
