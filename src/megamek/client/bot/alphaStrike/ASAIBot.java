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
package megamek.client.bot.alphaStrike;

import megamek.common.alphaStrike.ASMessages;
import java.util.List;
import java.util.Random;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.play.ASBoard;
import megamek.common.alphaStrike.play.ASEngine;
import megamek.common.alphaStrike.play.ASEngine.AttackInfo;
import megamek.common.alphaStrike.play.ASSituation;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.Player;
import megamek.common.enums.GamePhase;
import megamek.logging.MMLogger;

/**
 * Alpha Strike bot that asks the trained AI (as_ai_engine, via {@link ASAIBridge}) for every move and attack. Bot
 * types:
 * "ai_v3" = look-ahead (strongest), "ai" = the network alone. If the AI can't be reached, or it suggests something
 * the rules don't allow, the scripted bot's choice is used for that decision.
 */
public class ASAIBot extends ASScriptedBot {

    private static final MMLogger LOGGER = MMLogger.create(ASAIBot.class);

    private final String botType;
    private final Random seeds = new Random();
    private boolean warned;
    private int aiDecisions;
    private int fallbacks;

    /** How many decisions the AI made, and how many fell back to the scripted bot. */
    public int[] decisionCounts() {
        return new int[] { aiDecisions, fallbacks };
    }

    /** An AI bot of this type (ai_v3 or ai) connecting to the game server. */
    public ASAIBot(String name, String host, int port, String botType) {
        super(name, host, port);
        this.botType = botType;
        // start the helper now (loading the networks takes a few seconds) so the first turn isn't slow
        Thread warmUp = new Thread(() -> {
            try {
                ASAIBridge.get();
            } catch (Exception ex) {
                LOGGER.error(ex, "The AI could not be started - {} will play as the scripted bot", name);
            }
        }, "AI start");
        warmUp.setDaemon(true);
        warmUp.start();
    }

    @Override
    protected void chooseMove(ASGame game, ASEngine engine, List<ASUnit> ready) {
        try {
            JsonNode r = ask(game, ready, 0);
            ASUnit unit = game.getUnit(r.path("unit").asInt());
            int dest = r.path("a").asInt();
            int mode = r.path("b").asInt();
            int facing = r.path("c").asInt();
            boolean legal = (unit != null) && ready.contains(unit)
                  && engine.aiMoves(unit).stream().anyMatch(m -> (m.dest() == dest) && (m.mode() == mode));
            if (legal) {
                ASBoard b = game.asBoard();
                moveUnit(unit.getId(), dest % b.width, dest / b.width, mode, facing, -1,
                      engine.pickSpecial(unit, dest, mode, facing));
                aiDecisions++;
                return;
            }
            LOGGER.warn("The AI suggested an illegal move {}; using the scripted bot's move", r);
        } catch (Exception ex) {
            warnOnce(ex);
        }
        fallbacks++;
        super.chooseMove(game, engine, ready);
    }

    @Override
    protected void chooseAttack(ASGame game, ASEngine engine, List<ASUnit> ready) {
        try {
            JsonNode r = ask(game, ready, 1);
            ASUnit unit = game.getUnit(r.path("unit").asInt());
            int target = r.path("a").asInt();
            boolean physical = r.path("b").asInt() == 1;
            int ov = r.path("c").asInt();
            if ((unit != null) && ready.contains(unit)) {
                if (target < 0) {
                    attack(unit.getId(), -1, false, 0);
                    aiDecisions++;
                    return;
                }
                for (AttackInfo info : engine.attackOptions(unit)) {
                    if ((info.target() == target) && (info.physical() == physical)) {
                        attack(unit.getId(), target, physical, Math.max(0, Math.min(ov, info.maxOv())),
                              rearPick(game, engine, unit, info));
                        aiDecisions++;
                        return;
                    }
                }
            }
            LOGGER.warn("The AI suggested an illegal attack {}; using the scripted bot's attack", r);
        } catch (Exception ex) {
            warnOnce(ex);
        }
        fallbacks++;
        super.chooseAttack(game, engine, ready);
    }

    private void warnOnce(Exception ex) {
        if (!warned) {
            warned = true;
            LOGGER.error(ex, "The AI is unavailable - {} uses the scripted bot instead", getName());
            sendChat(ASMessages.getString("ASAIBot.unavailable", ex.getMessage()));
        }
    }

    /** Sends the whole situation to the AI and returns its answer (unit, a, b, c). */
    private JsonNode ask(ASGame game, List<ASUnit> ready, int phase) throws Exception {
        ObjectNode msg = decisionMessage(game, getLocalPlayerNumber(), phase, ready, true);
        msg.put("cmd", "decide");
        msg.put("bot", botType);
        msg.put("seed", 1.0 + seeds.nextInt(1_000_000));
        return ASAIBridge.get().request(msg);
    }

    /**
     * See {@link ASSituation#decisionMessage}.
     *
     * @param game     the game
     * @param playerId the player deciding
     * @param phase    0 = movement, 1 = combat
     * @param ready    the player's units that can act now
     * @param withMap  include the map
     *
     * @return the message
     */
    public static ObjectNode decisionMessage(ASGame game, int playerId, int phase, List<ASUnit> ready,
          boolean withMap) {
        return ASSituation.decisionMessage(game, playerId, phase, ready, withMap);
    }

    /**
     * See {@link ASSituation#putSituation}.
     *
     * @param msg  the message
     * @param game the game
     */
    public static void putSituation(ObjectNode msg, ASGame game) {
        ASSituation.putSituation(msg, game);
    }
}
