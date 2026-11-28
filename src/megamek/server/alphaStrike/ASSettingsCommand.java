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

import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.play.ASLobbySupport;
import megamek.server.Server;
import megamek.server.commands.ServerCommand;

/**
 * Chat command for the Alpha Strike game settings in the lobby (sent by the AS Settings dialog):
 * <pre>/assettings rounds=15 order=back options=multiroll</pre>
 * rounds = game length (0 = until one side is destroyed), order = back (standard) or front loaded turn order for
 * uneven forces, options = the optional rules that are on (ASRules.OPTIONS keys, comma separated, or "none"). The new
 * settings are announced to everyone with ASLobbySupport.SETTINGS_TAG.
 */
public class ASSettingsCommand extends ServerCommand {

    private final ASHostGameManager host;

    /**
     * The command for this server and lobby.
     *
     * @param server the server
     * @param host   the Alpha Strike lobby that keeps the settings
     */
    public ASSettingsCommand(Server server, ASHostGameManager host) {
        super(server, "assettings", ASMessages.getString("ASSettingsCommand.help"));
        this.host = host;
    }

    @Override
    public void run(int connId, String[] args) {
        if (host.inBattle() || !canRunRestrictedCommand(connId)) {
            server.sendServerChat(connId, ASMessages.getString("ASSettingsCommand.notNow"));
            return;
        }
        int rounds = host.rounds();
        boolean front = host.frontLoaded();
        java.util.Set<String> options = host.options();
        String env = host.envSpec();
        for (String arg : args) {
            String a = arg.trim().toLowerCase();
            try {
                if (a.startsWith("rounds=")) {
                    rounds = Math.max(0, Math.min(999, Integer.parseInt(a.substring(7))));
                } else if (a.startsWith("order=")) {
                    front = a.substring(6).startsWith("front");
                } else if (a.startsWith("env=")) {
                    env = megamek.common.alphaStrike.play.ASEnvironment.encodeSpec(
                          megamek.common.alphaStrike.play.ASEnvironment.parseSpec(a.substring(4)));
                } else if (a.startsWith("options=")) {
                    options = new java.util.HashSet<>(java.util.List.of(a.substring(8).split(",")));
                    options.retainAll(megamek.common.alphaStrike.play.ASRules.OPTIONS);
                    for (java.util.List<String> group : megamek.common.alphaStrike.play.ASRules.EXCLUSIVE) {
                        group.stream().filter(options::contains).skip(1).forEach(options::remove);  // one of them
                    }
                }
            } catch (NumberFormatException ex) {
                server.sendServerChat(connId, ASMessages.getString("ASSettingsCommand.help"));
                return;
            }
        }
        host.setSettings(rounds, front, options, env);
        server.sendServerChat(ASLobbySupport.settingsLine(rounds, front, options, env));
    }
}
