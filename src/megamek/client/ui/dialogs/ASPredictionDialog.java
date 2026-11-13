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
package megamek.client.ui.dialogs;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Frame;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import megamek.client.bot.alphaStrike.ASAIBridge;
import megamek.common.alphaStrike.ASMessages;
import megamek.common.alphaStrike.play.ASGameRecord;
import megamek.common.alphaStrike.play.ASSaveFile;
import megamek.common.alphaStrike.play.ASSituation;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.logging.MMLogger;

/**
 * "How predictable was I?": goes through a game record and, for every move and attack a human player made, asks the
 * AI engine what its network expected (the same network AI v3 uses to guess the other side's replies while it looks
 * ahead). Shows how often the player's choice was the AI's first guess or in its top 3, and the biggest surprises.
 * The report is also saved as a .txt next to the record.
 */
public class ASPredictionDialog extends JDialog {

    private static final MMLogger LOGGER = MMLogger.create(ASPredictionDialog.class);

    private final JTextArea text = new JTextArea();
    private final JLabel status = new JLabel(" ");

    /** One rated decision. */
    private record Rated(ASGameRecord.Entry entry, JsonNode answer) { }

    /**
     * Opens the window and starts the analysis.
     *
     * @param owner  the game window
     * @param record the record file
     */
    public ASPredictionDialog(Frame owner, File record) {
        super(owner, ASMessages.getString("ASPredictionDialog.title"), false);
        text.setEditable(false);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        text.setLineWrap(false);
        JScrollPane scroll = new JScrollPane(text);
        scroll.setPreferredSize(new java.awt.Dimension(900, 600));
        JButton close = new JButton(ASMessages.getString("ASPredictionDialog.close"));
        close.addActionListener(e -> setVisible(false));
        JPanel south = new JPanel(new BorderLayout());
        status.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        south.add(status, BorderLayout.CENTER);
        south.add(close, BorderLayout.EAST);
        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(scroll, BorderLayout.CENTER);
        getContentPane().add(south, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(owner);
        analyze(record);
    }

    /**
     * The newest game record, if there is one.
     *
     * @return the file or null
     */
    public static File newestRecord() {
        File[] files = ASSaveFile.RECORD_DIR.listFiles((d, n) -> n.endsWith(ASSaveFile.RECORD_EXT));
        if ((files == null) || (files.length == 0)) {
            return null;
        }
        return Arrays.stream(files).max(Comparator.comparingLong(File::lastModified)).orElse(null);
    }

    private void analyze(File file) {
        status.setText(ASMessages.getString("ASPredictionDialog.working", file.getName()));
        new SwingWorker<String, Integer>() {
            @Override
            protected String doInBackground() throws Exception {
                ASGameRecord record = (ASGameRecord) ASSaveFile.read(file);
                JsonNode map = ASSituation.JSON.readTree(record.mapJson());
                List<Rated> rated = new ArrayList<>();
                int done = 0;
                int todo = (int) record.entries().stream().filter(e -> !e.bot()).count();
                for (ASGameRecord.Entry e : record.entries()) {
                    if (e.bot()) {
                        continue;
                    }
                    ObjectNode msg = (ObjectNode) ASSituation.JSON.readTree(e.situation());
                    msg.put("cmd", "rank");
                    msg.put("w", record.width());
                    msg.put("h", record.height());
                    msg.set("hexes", map);
                    ObjectNode act = msg.putObject("actual");
                    act.put("unit", e.actual()[0]);
                    act.put("a", e.actual()[1]);
                    act.put("b", e.actual()[2]);
                    act.put("c", e.actual()[3]);
                    JsonNode answer = ASAIBridge.get().request(msg);
                    if (answer.path("ok").asBoolean()) {
                        rated.add(new Rated(e, answer));
                    } else {
                        LOGGER.warn("The AI couldn't rate {}: {}", e.text(), answer.path("error").asText());
                    }
                    done++;
                    int shown = done;
                    SwingUtilities.invokeLater(() -> status.setText(ASMessages.getString("ASPredictionDialog.progress",
                          String.valueOf(shown), String.valueOf(todo))));
                }
                String report = report(record, rated);
                File txt = new File(file.getPath().replace(ASSaveFile.RECORD_EXT, ".txt"));
                Files.writeString(txt.toPath(), report, StandardCharsets.UTF_8);
                return report + "\n" + ASMessages.getString("ASPredictionDialog.savedAs", txt.getPath());
            }

            @Override
            protected void done() {
                try {
                    text.setText(get());
                    text.setCaretPosition(0);
                    status.setText(" ");
                } catch (Exception ex) {
                    LOGGER.error(ex, "Prediction report failed");
                    Throwable cause = (ex.getCause() != null) ? ex.getCause() : ex;
                    status.setText(ASMessages.getString("ASPredictionDialog.failed", cause.getMessage()));
                }
            }
        }.execute();
    }

    // --- the report text ------------------------------------------------------------------------------------

    private static String hex(int i, int width) {
        return String.format("%02d%02d", (i % width) + 1, (i / width) + 1);
    }

    private static String pct(int part, int whole) {
        return (whole == 0) ? "-" : Math.round(100.0 * part / whole) + "%";
    }

    /** A move option [dest, mode, facing, -] as text. */
    private static String moveText(JsonNode v, int width) {
        return ASUnit.modeName(v.get(1).asInt()) + " " + hex(v.get(0).asInt(), width);
    }

    /** An attack option [unit, target, kind, ov] as text. */
    private static String attackText(JsonNode v, Map<Integer, String> names) {
        String unit = names.getOrDefault(v.get(0).asInt(), "?");
        int target = v.get(1).asInt();
        if (target < 0) {
            return ASMessages.getString("ASPredictionDialog.holdFire", unit);
        }
        String how = (v.get(2).asInt() == 1) ? ASMessages.getString("ASPredictionDialog.physical") : "";
        String ov = (v.get(3).asInt() > 0) ? " OV" + v.get(3).asInt() : "";
        return unit + " -> " + names.getOrDefault(target, "?") + how + ov;
    }

    private static final class Tally {
        int n;
        int first;
        int top3;
        int top10;
        double rankSum;
        double optionsSum;

        void add(JsonNode r) {
            int rank = r.path("rank").asInt();
            if (rank <= 0) {
                return;
            }
            n++;
            first += (rank == 1) ? 1 : 0;
            top3 += (rank <= 3) ? 1 : 0;
            top10 += (rank <= 10) ? 1 : 0;
            rankSum += rank;
            optionsSum += r.path("options").asInt();
        }
    }

    static String report(ASGameRecord record, List<Rated> rated) {
        StringBuilder sb = new StringBuilder();
        sb.append(ASMessages.getString("ASPredictionDialog.header", record.title(), record.started()))
              .append('\n');
        record.result().forEach(r -> sb.append(r.replaceAll("<[^>]+>", "")).append('\n'));
        sb.append('\n').append(wrap(ASMessages.getString("ASPredictionDialog.explain"), 100)).append("\n\n");
        Map<String, List<Rated>> byPlayer = new LinkedHashMap<>();
        for (Rated r : rated) {
            if (chosen(r).path("rank").asInt() <= 0) {
                continue;                       // (nothing to choose: no attack was possible)
            }
            byPlayer.computeIfAbsent(r.entry().playerName(), k -> new ArrayList<>()).add(r);
        }
        if (byPlayer.isEmpty()) {
            sb.append(ASMessages.getString("ASPredictionDialog.nothing")).append('\n');
        }
        int w = record.width();
        Map<Integer, String> names = record.unitNames();
        for (var en : byPlayer.entrySet()) {
            Tally moves = new Tally();
            Tally order = new Tally();
            Tally facing = new Tally();
            Tally attacks = new Tally();
            for (Rated r : en.getValue()) {
                JsonNode a = r.answer();
                if (r.entry().phase() == 0) {
                    moves.add(a.path("move"));
                    order.add(a.path("order"));
                    facing.add(a.path("facing"));
                } else {
                    attacks.add(a.path("attack"));
                }
            }
            sb.append(ASMessages.getString("ASPredictionDialog.player", en.getKey(), String.valueOf(moves.n),
                  String.valueOf(attacks.n))).append('\n');
            sb.append(ASMessages.getString("ASPredictionDialog.moves", pct(moves.first, moves.n),
                  pct(moves.top3, moves.n), pct(moves.top10, moves.n),
                  String.valueOf(Math.round((moves.n == 0) ? 0 : moves.optionsSum / moves.n)))).append('\n');
            if (order.n > 0) {
                sb.append(ASMessages.getString("ASPredictionDialog.order", pct(order.first, order.n),
                      String.valueOf(order.n))).append('\n');
            }
            if (facing.n > 0) {
                sb.append(ASMessages.getString("ASPredictionDialog.facing", pct(facing.first, facing.n)))
                      .append('\n');
            }
            sb.append(ASMessages.getString("ASPredictionDialog.attacks", pct(attacks.first, attacks.n),
                  pct(attacks.top3, attacks.n))).append("\n\n");

            // the biggest surprises: the moves and attacks the AI gave the lowest chance
            List<Rated> surprises = new ArrayList<>(en.getValue());
            surprises.sort(Comparator.comparingDouble(r -> chosen(r).path("prob").asDouble(1)));
            sb.append(ASMessages.getString("ASPredictionDialog.surprises")).append('\n');
            int shown = 0;
            for (Rated r : surprises) {
                JsonNode c = chosen(r);
                if ((shown >= 8) || (c.path("rank").asInt() <= 1)) {
                    break;
                }
                sb.append(line(r, w, names)).append('\n');
                shown++;
            }
            if (shown == 0) {
                sb.append(ASMessages.getString("ASPredictionDialog.noSurprises")).append('\n');
            }
            sb.append('\n').append(ASMessages.getString("ASPredictionDialog.everything")).append('\n');
            for (Rated r : en.getValue()) {
                sb.append(line(r, w, names)).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static JsonNode chosen(Rated r) {
        return r.answer().path((r.entry().phase() == 0) ? "move" : "attack");
    }

    private static String line(Rated r, int w, Map<Integer, String> names) {
        JsonNode c = chosen(r);
        boolean move = r.entry().phase() == 0;
        String guess = "";
        JsonNode top = c.path("top");
        if (top.size() > 0) {
            JsonNode t = top.get(0);
            guess = move ? moveText(t, w) : attackText(t, names);
            guess += " (" + Math.round(100 * t.get(4).asDouble()) + "%)";
        }
        String rank = (c.path("rank").asInt() <= 0) ? "?" : c.path("rank").asInt() + "/" + c.path("options").asInt();
        return String.format("  R%-2d %-48s  AI rank %-7s %5.1f%%   %s", r.entry().round(),
              shorten(r.entry().text(), 48), rank, 100 * c.path("prob").asDouble(),
              (c.path("rank").asInt() == 1) ? ASMessages.getString("ASPredictionDialog.firstGuess")
                    : ASMessages.getString("ASPredictionDialog.expected", guess));
    }

    private static String wrap(String text, int width) {
        StringBuilder out = new StringBuilder();
        int col = 0;
        for (String word : text.split(" ")) {
            if ((col > 0) && (col + word.length() + 1 > width)) {
                out.append('\n');
                col = 0;
            } else if (col > 0) {
                out.append(' ');
                col++;
            }
            out.append(word);
            col += word.length();
        }
        return out.toString();
    }

    private static String shorten(String s, int n) {
        return (s.length() <= n) ? s : s.substring(0, n - 1) + ".";
    }
}
