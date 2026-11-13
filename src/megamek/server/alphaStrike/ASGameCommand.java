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

import java.io.File;
import java.util.List;
import java.util.function.Supplier;

import megamek.common.alphaStrike.ASMessages;
import megamek.server.Server;
import megamek.server.commands.ServerCommand;

/**
 * The Alpha Strike battle's chat commands (the game window's File and AI menus send them):
 * <ul>
 * <li>/assave [name or path] - save the battle to savegames/name.asgame (File - Save Game sends a path)</li>
 * <li>/asrestart - start the battle again from deployment (same forces and map)</li>
 * <li>/asrecord - write the game record so far (for the AI prediction report)</li>
 * </ul>
 */
public class ASGameCommand extends ServerCommand {

    private final Supplier<ASGameManager> battle;

    private ASGameCommand(Server server, String name, Supplier<ASGameManager> battle) {
        super(server, name, ASMessages.getString("ASGameCommand.help." + name));
        this.battle = battle;
    }

    /**
     * The commands for a server.
     *
     * @param server the server
     * @param battle the running battle (may give null while the lobby is still open)
     *
     * @return /assave, /asrestart and /asrecord
     */
    public static List<ServerCommand> commands(Server server, Supplier<ASGameManager> battle) {
        return List.of(new ASGameCommand(server, "assave", battle), new ASGameCommand(server, "asrestart", battle),
              new ASGameCommand(server, "asrecord", battle));
    }

    @Override
    public void run(int connId, String[] args) {
        ASGameManager gm = battle.get();
        if ((gm == null) || !gm.started() || (getName().equals("assave") && !gm.inBattle())) {
            server.sendServerChat(connId, ASMessages.getString("ASGameCommand.notInBattle"));
            return;
        }
        try {
            synchronized (gm) {
                switch (getName()) {
                    case "assave" -> {
                        String name = (args.length > 1) ? String.join(" ", List.of(args).subList(1, args.length))
                              : "battle " + java.time.LocalDateTime.now().format(
                              java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm"));
                        File file = gm.save(name);
                        server.sendServerChat(ASMessages.getString("ASGameCommand.saved", file.getPath()));
                    }
                    case "asrestart" -> {
                        if (!canRunRestrictedCommand(connId)) {
                            server.sendServerChat(connId, ASMessages.getString("ASGameCommand.notAllowed"));
                            return;
                        }
                        server.sendServerChat(ASMessages.getString("ASGameCommand.restarting"));
                        gm.restart();
                    }
                    default -> {
                        File file = gm.writeRecord();
                        server.sendServerChat(connId, (file == null) ? ASMessages.getString("ASGameCommand.noRecord")
                              : ASMessages.getString("ASGameCommand.recorded", file.getPath()));
                    }
                }
            }
        } catch (Exception ex) {
            server.sendServerChat(connId, ASMessages.getString("ASGameCommand.failed", ex.getMessage()));
        }
    }
}
