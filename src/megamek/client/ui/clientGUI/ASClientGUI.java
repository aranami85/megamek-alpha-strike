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

import megamek.common.alphaStrike.ASMessages;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Point;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import megamek.client.ASClient;
import megamek.client.event.BoardViewEvent;
import megamek.client.event.BoardViewListenerAdapter;
import megamek.client.ui.clientGUI.boardview.BoardView;
import megamek.client.ui.clientGUI.boardview.sprite.MovementEnvelopeSprite;
import megamek.client.ui.clientGUI.boardview.sprite.Sprite;
import megamek.client.ui.clientGUI.boardview.sprite.alphaStrike.ASC3LinkSprite;
import megamek.client.ui.clientGUI.boardview.sprite.alphaStrike.ASEcmSprite;
import megamek.client.ui.clientGUI.boardview.sprite.alphaStrike.ASUnitSprite;
import megamek.client.ui.clientGUI.boardview.toolTip.BoardViewTooltipProvider;
import megamek.client.ui.panels.alphaStrike.ASDamageCardPanel;
import megamek.client.ui.widget.MegaMekButton;
import megamek.common.Player;
import megamek.common.alphaStrike.ASGame;
import megamek.common.alphaStrike.play.ASBoard;
import megamek.common.alphaStrike.play.ASEngine;
import megamek.common.alphaStrike.play.ASEngine.AttackInfo;
import megamek.common.alphaStrike.play.ASEngine.MoveOption;
import megamek.common.alphaStrike.play.ASRules;
import megamek.common.alphaStrike.play.ASUnit;
import megamek.common.board.Coords;
import megamek.common.enums.GamePhase;
import megamek.common.event.board.GameBoardNewEvent;
import megamek.client.ui.util.MegaMekController;
import megamek.common.event.GameListenerAdapter;
import megamek.common.event.GamePhaseChangeEvent;
import megamek.common.event.GameTurnChangeEvent;
import megamek.common.event.UnitChangedGameEvent;
import megamek.common.event.entity.GameEntityChangeEvent;
import megamek.common.game.Game;
import megamek.logging.MMLogger;

/**
 * The game window for an Alpha Strike game: MegaMek's own board view (map, hexes, zoom, tooltips) with Alpha Strike
 * unit counters, the selected unit's Alpha Strike card on the right with a battle log, and a button bar at the bottom
 * for the current phase. Built like the SBF client GUI.
 *
 * Movement: click one of your units (or "Next unit"); the hexes it can reach light up (sprint and jump in their own
 * colours). Click a hex, turn with the arrow buttons, then "Move". Combat: pick your unit, click a lit-up enemy (the
 * number is what you need on 2d6), add overheat if you like, then "Fire" - or "Hold fire".
 */
public class ASClientGUI extends AbstractClientGUI {

    private static final MMLogger LOGGER = MMLogger.create(ASClientGUI.class);

    private final ASClient client;
    private final MegaMekController controller;
    private final Game bvGame = new Game();
    private BoardView bv;
    private final List<Sprite> currentSprites = new ArrayList<>();
    private final JPanel clientGuiPanel = new JPanel(new BorderLayout());
    private final ASDamageCardPanel cardPanel = new ASDamageCardPanel();
    private final JLabel unitStatus = new JLabel(" ");
    private final JEditorPane log = new JEditorPane("text/html", "");
    private final JLabel statusBar = new JLabel(" ");
    private final JPanel buttonBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));
    protected final CommonMenuBar menuBar = CommonMenuBar.getMenuBarForGame();

    // what the player is doing right now
    private int selectedUnit = -1;
    /** A unit picked just to look at (its card and a cyan outline on the map); -1 = show the selected unit. */
    private int viewedUnit = -1;
    private String shownCardKey = "";
    private ASUnitListPanel unitList;
    private final JEditorPane chatView = new JEditorPane("text/html", "");
    private final javax.swing.JTextField chatInput = new javax.swing.JTextField();
    private final List<String> chatLines = new ArrayList<>();
    private Coords plannedDest;
    private int plannedMode = -1;
    private int plannedFacing;
    private boolean jumpMode;
    /** The air choice for the planned move or placement (VTOL height, WiGE up/down, QuadVee mode); -1 = automatic. */
    private int plannedAir = -1;
    private int targetId = -1;
    private int rearTargetId = -1;      // target for the REAR weapons (-1 = none)
    private boolean physical;
    private int overheat;
    private String targetNote;
    // map overlays (remembered between games)
    private static final java.util.prefs.Preferences PREFS =
          java.util.prefs.Preferences.userNodeForPackage(ASClientGUI.class);
    private final javax.swing.JCheckBox showEcm = new javax.swing.JCheckBox(msg("ASClientGUI.showEcm"),
          PREFS.getBoolean("as.showEcm", true));
    private final javax.swing.JCheckBox showC3 = new javax.swing.JCheckBox(msg("ASClientGUI.showC3"),
          // why the clicked enemy can't be attacked (Combat Phase), or null
          PREFS.getBoolean("as.showC3", true));

    /** The Alpha Strike game window for this client. */
    public ASClientGUI(ASClient client, MegaMekController controller) {
        super(client);
        this.client = client;
        this.controller = controller;
    }

    @Override
    public ASClient getClient() {
        return client;
    }

    private ASGame game() {
        return client.getGame();
    }

    private ASEngine engine() {
        return new ASEngine(game(), () -> 1);
    }

    // --- window ------------------------------------------------------------------------------------

    @Override
    public void initialize() {
        super.initialize();
        frame.setTitle(msg("ASClientGUI.title", client.getName()));
        frame.setJMenuBar(menuBar);
        menuBar.addActionListener(this::menuAction);
        addRestartToFileMenu();
        menuBar.add(aiMenu());
        setMenuPhase(game().getPhase());
        frame.getContentPane().setLayout(new BorderLayout());
        frame.getContentPane().add(clientGuiPanel, BorderLayout.CENTER);
        try {
            bvGame.setBoard(0, game().getBoard(0));
            bv = new BoardView(bvGame, MegaMekGUI.getKeyDispatcher(), null, 0);
            bv.setTooltipProvider(new Tooltips());
            boardViews.put(0, bv);
            boardViewsContainer.updateMapTabs();
            bv.addBoardViewListener(new Clicks());
        } catch (Exception ex) {
            LOGGER.fatal(ex, "Could not create the board view");
            die();
            return;
        }
        // right side: card, unit status, battle log
        JPanel side = new JPanel(new BorderLayout());
        side.setPreferredSize(new Dimension(420, 400));
        cardPanel.setScale(0.38f);
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        // The card sits in a fixed-size holder so showing / changing / hiding it never re-lays out the window
        // (a layout pass under the map left paint artifacts on the board until you zoomed).
        JPanel cardHolder = new JPanel(new BorderLayout());
        Dimension cardSize = new Dimension(Math.round(1050 * 0.38f) + 4, Math.round(750 * 0.38f) + 4);
        cardHolder.setPreferredSize(cardSize);
        cardHolder.setMinimumSize(cardSize);
        cardHolder.setMaximumSize(cardSize);
        cardHolder.add(cardPanel, BorderLayout.CENTER);
        cardPanel.setVisible(false);
        top.add(cardHolder);
        unitStatus.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        top.add(unitStatus);
        side.add(top, BorderLayout.NORTH);
        log.setEditable(false);
        chatView.setEditable(false);
        JPanel chatPanel = new JPanel(new BorderLayout());
        chatPanel.setBorder(BorderFactory.createTitledBorder(msg("ASClientGUI.chat")));
        chatPanel.add(new JScrollPane(chatView), BorderLayout.CENTER);
        chatPanel.add(chatInput, BorderLayout.SOUTH);
        chatInput.setToolTipText(msg("ASClientGUI.chatTip"));
        chatInput.addActionListener(e -> {
            String text = chatInput.getText().trim();
            if (!text.isEmpty()) {
                client.sendChat(text);
                chatInput.setText("");
            }
        });
        javax.swing.JSplitPane logAndChat = new javax.swing.JSplitPane(javax.swing.JSplitPane.VERTICAL_SPLIT,
              new JScrollPane(log), chatPanel);
        logAndChat.setResizeWeight(0.65);
        side.add(logAndChat, BorderLayout.CENTER);
        side.setMinimumSize(new Dimension(420, 200));
        Component boardPanel = boardViewsContainer.getPanel();
        boardPanel.setMinimumSize(new Dimension(200, 200));
        boardPanel.setPreferredSize(new Dimension(900, 700));
        clientGuiPanel.add(boardPanel, BorderLayout.CENTER);
        clientGuiPanel.add(side, BorderLayout.EAST);
        unitList = new ASUnitListPanel(this::listClicked);
        clientGuiPanel.add(unitList, BorderLayout.WEST);
        // bottom: status + buttons
        JPanel bottom = new JPanel(new BorderLayout());
        statusBar.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        statusBar.setFont(statusBar.getFont().deriveFont(Font.BOLD, 14f));
        bottom.add(statusBar, BorderLayout.WEST);
        bottom.add(buttonBar, BorderLayout.EAST);
        clientGuiPanel.add(bottom, BorderLayout.SOUTH);
        // top: overlay switches
        JPanel overlays = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 0));
        overlays.add(new javax.swing.JLabel(msg("ASClientGUI.showOnMap")));
        for (javax.swing.JCheckBox box : new javax.swing.JCheckBox[] { showEcm, showC3 }) {
            box.setFocusable(false);
            box.addActionListener(e -> {
                PREFS.putBoolean("as.showEcm", showEcm.isSelected());
                PREFS.putBoolean("as.showC3", showC3.isSelected());
                refresh();
            });
            overlays.add(box);
        }
        showEcm.setToolTipText(msg("ASClientGUI.showEcmTip"));
        showC3.setToolTipText(msg("ASClientGUI.showC3Tip"));
        clientGuiPanel.add(overlays, BorderLayout.NORTH);

        game().addGameListener(new GameListenerAdapter() {
            @Override
            public void gamePhaseChange(GamePhaseChangeEvent e) {
                SwingUtilities.invokeLater(() -> {
                    setMenuPhase(e.getNewPhase());
                    resetPlan();
                    refresh();
                });
            }

            @Override
            public void gameTurnChange(GameTurnChangeEvent e) {
                SwingUtilities.invokeLater(() -> {
                    resetPlan();
                    autoSelect();
                    if (myTurn()) {
                        viewedUnit = -1;
                    }
                    refresh();
                    ASUnit sel = selected();
                    if (myTurn() && (sel != null) && (sel.position != null) && (bv != null)) {
                        bv.centerOnHex(sel.position);   // bring the unit whose turn it is into view
                    }
                });
            }

            @Override
            public void gamePlayerChat(megamek.common.event.player.GamePlayerChatEvent e) {
                SwingUtilities.invokeLater(() -> addChat(e.getMessage()));
            }

            @Override
            public void gameBoardNew(GameBoardNewEvent e) {
                SwingUtilities.invokeLater(() -> {
                    syncBoard();
                    refresh();
                });
            }

            @Override
            public void gameEntityChange(GameEntityChangeEvent e) {
                SwingUtilities.invokeLater(ASClientGUI.this::refresh);
            }

            @Override
            public void gameUnitChange(megamek.common.event.GameEvent e) {
                SwingUtilities.invokeLater(ASClientGUI.this::refresh);
            }
        });
        client.addReportListener(() -> SwingUtilities.invokeLater(this::updateLog));
        frame.setVisible(true);
        refresh();
    }

    @Override
    public JComponent turnTimerComponent() {
        return menuBar;
    }

    @Override
    public void setChatBoxActive(boolean active) {
    }

    @Override
    public void clearChatBox() {
    }

    /** File - Save Game (and the "save first?" question when the window closes): pick a file, the host saves it. */
    @Override
    protected boolean saveGame() {
        if (game().getPhase().isVictory()) {
            return true;                  // nothing left to save (the game record is already written)
        }
        java.io.File dir = megamek.common.alphaStrike.play.ASSaveFile.SAVE_DIR;
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser(dir.exists() ? dir : null);
        fc.setDialogTitle(msg("ASClientGUI.menu.saveTitle"));
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(msg("ASClientGUI.menu.saves"),
              "asgame"));
        fc.setSelectedFile(new java.io.File(dir, "battle " + java.time.LocalDateTime.now().format(
              java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm")) + ".asgame"));
        if ((fc.showSaveDialog(frame) != javax.swing.JFileChooser.APPROVE_OPTION) || (fc.getSelectedFile() == null)) {
            return false;
        }
        client.sendChat("/assave " + fc.getSelectedFile().getAbsolutePath());
        return true;
    }

    /** Updates the menus for a new phase; Load Game and Quick Load stay on during the battle. */
    private void setMenuPhase(GamePhase phase) {
        menuBar.setPhase(phase);
        javax.swing.JMenu file = menuBar.getMenu(0);
        for (int i = 0; i < file.getItemCount(); i++) {
            javax.swing.JMenuItem item = file.getItem(i);
            if ((item != null) && (ClientGUI.FILE_GAME_LOAD.equals(item.getActionCommand())
                  || ClientGUI.FILE_GAME_QUICK_LOAD.equals(item.getActionCommand()))) {
                item.setEnabled(true);
            }
        }
    }

    /**
     * File - Load Game during the battle: pick a save (Alpha Strike or MegaMek), then this battle closes (its server
     * too, if you host it) and the save is loaded as from the main menu.
     */
    private void loadGame() {
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser(megamek.common.alphaStrike.play.ASSaveFile.SAVE_DIR);
        fc.setDialogTitle(msg("ASClientGUI.menu.loadTitle"));
        fc.setFileFilter(new javax.swing.filechooser.FileFilter() {
            @Override
            public boolean accept(java.io.File f) {
                String name = f.getName();
                return f.isDirectory() || name.endsWith(megamek.common.alphaStrike.play.ASSaveFile.SAVE_EXT)
                      || name.endsWith(megamek.MMConstants.SAVE_FILE_EXT)
                      || name.endsWith(megamek.MMConstants.SAVE_FILE_GZ_EXT);
            }

            @Override
            public String getDescription() {
                return msg("ASClientGUI.menu.loadFiles");
            }
        });
        if ((fc.showOpenDialog(frame) != javax.swing.JFileChooser.APPROVE_OPTION) || (fc.getSelectedFile() == null)) {
            return;
        }
        java.io.File file = fc.getSelectedFile();
        leaveAndThen(mmg -> mmg.loadGameFile(file));
    }

    /**
     * Closes this battle (after asking) and then runs something in the main menu.
     *
     * @param then what to do once the main menu is back
     */
    private void leaveAndThen(java.util.function.Consumer<MegaMekGUI> then) {
        int ok = javax.swing.JOptionPane.showConfirmDialog(frame, msg("ASClientGUI.menu.loadSure"),
              msg("ASClientGUI.menu.loadTitle"), javax.swing.JOptionPane.OK_CANCEL_OPTION,
              javax.swing.JOptionPane.WARNING_MESSAGE);
        if (ok != javax.swing.JOptionPane.OK_OPTION) {
            return;
        }
        MegaMekController ctl = (controller != null) ? controller : MegaMekGUI.getKeyDispatcher();
        if ((ctl != null) && (ctl.megaMekGUI != null)) {
            MegaMekGUI mmg = ctl.megaMekGUI;
            ctl.setPostUnlaunchAction(() -> then.accept(mmg));
        }
        client.die();
        die();
    }

    /** The File menu items that MegaMek's game window would handle: save, load, quick save / load. */
    private void menuAction(java.awt.event.ActionEvent e) {
        switch (e.getActionCommand()) {
            case ClientGUI.FILE_GAME_SAVE -> saveGame();
            case ClientGUI.FILE_GAME_LOAD -> loadGame();
            case ClientGUI.FILE_GAME_QUICK_LOAD -> leaveAndThen(MegaMekGUI::quickLoadGame);
            case ClientGUI.FILE_GAME_QUICK_SAVE -> client.sendChat("/assave "
                  + megamek.common.alphaStrike.play.ASSaveFile.QUICKSAVE.getAbsolutePath());
            case ClientGUI.FILE_GAME_SAVE_SERVER -> {
                String name = (String) javax.swing.JOptionPane.showInputDialog(frame,
                      msg("ASClientGUI.menu.saveAs"), msg("ASClientGUI.menu.saveTitle"),
                      javax.swing.JOptionPane.QUESTION_MESSAGE, null, null, "battle");
                if ((name != null) && !name.isBlank()) {
                    client.sendChat("/assave " + megamek.common.alphaStrike.play.ASSaveFile.safeName(name));
                }
            }
            default -> { }
        }
    }

    // --- state helpers -----------------------------------------------------------------------------

    private boolean myTurn() {
        return client.isMyTurn();
    }

    private ASUnit selected() {
        return (selectedUnit < 0) ? null : game().getUnit(selectedUnit);
    }

    /** Deployment Phase: sends the planned placement of the selected unit (its turn then passes on). */
    private void sendPlacement() {
        ASUnit sel = selected();
        if ((sel == null) || (plannedDest == null)) {
            return;
        }
        client.moveUnit(sel.getId(), plannedDest.getX(), plannedDest.getY(), ASUnit.STAND,
              Math.floorMod(plannedFacing, 6), plannedAir);
        selectedUnit = -1;
        resetPlan();
        refresh();
    }

    private boolean isEligible(ASUnit u) {
        return (u != null) && myTurn() && (game().getTurn() != null) && game().getTurn().isValidEntity(u, game());
    }

    private void resetPlan() {
        plannedDest = null;
        plannedMode = -1;
        jumpMode = false;
        plannedAir = -1;
        targetId = -1;
        rearTargetId = -1;
        physical = false;
        overheat = 0;
        targetNote = null;
    }

    private void autoSelect() {
        if (!isEligible(selected())) {
            selectedUnit = -1;
            List<ASUnit> eligible = game().eligibleUnits(client.getLocalPlayerNumber());
            if (!eligible.isEmpty()) {
                selectedUnit = eligible.get(0).getId();
            }
        }
    }

    private void selectNext() {
        List<ASUnit> eligible = game().eligibleUnits(client.getLocalPlayerNumber());
        if (eligible.isEmpty()) {
            return;
        }
        int idx = 0;
        for (int i = 0; i < eligible.size(); i++) {
            if (eligible.get(i).getId() == selectedUnit) {
                idx = (i + 1) % eligible.size();
            }
        }
        selectedUnit = eligible.get(idx).getId();
        resetPlan();
        refresh();
        if (eligible.get(idx).position != null) {
            bv.centerOnHex(eligible.get(idx).position);
        }
    }

    private String playerName(int playerId) {
        Player p = game().getPlayer(playerId);
        return (p != null) ? p.getName() : "?";
    }

    // --- drawing ----------------------------------------------------------------------------------

    private void refresh() {
        if (bv == null) {
            return;
        }
        if (bvGame.getBoard(0) != game().getBoard(0)) {
            syncBoard();          // the map view missed the board (only the background showed): catch up now
        }
        if (game().getPhase().usesTurns() && myTurn() && (selected() == null)) {
            autoSelect();
        }
        updateSprites();
        updateSidePanel();
        updateButtons();
        if (unitList != null) {
            unitList.update(game(), client.getLocalPlayerNumber(), (viewedUnit >= 0) ? viewedUnit : selectedUnit);
        }
    }

    /** Shows the game's current board in the map view. */
    private void syncBoard() {
        if (bv == null) {
            return;
        }
        bvGame.setBoard(0, game().getBoard(0));
        // MegaMek only resizes the map's scroll area when you zoom: do it now, or the map is stuck at the window's
        // size (can't scroll, and old pictures stay on screen until you zoom)
        bv.updateBoard();
        bv.getPanel().revalidate();
        bv.getPanel().repaint();
    }

    private void addChat(String message) {
        if (message == null) {
            return;
        }
        String safe = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        String line;
        if (safe.startsWith("***")) {
            line = "<span style='color:#909090'>" + safe + "</span>";
        } else {
            int colon = safe.indexOf(':');
            line = (colon > 0) ? "<b>" + safe.substring(0, colon) + ":</b>" + safe.substring(colon + 1) : safe;
        }
        chatLines.add(line);
        while (chatLines.size() > 200) {
            chatLines.remove(0);
        }
        chatView.setText("<html><body style='font-family:sans-serif;font-size:10px'>" + String.join("<br>", chatLines)
              + "</body></html>");
        chatView.setCaretPosition(chatView.getDocument().getLength());
    }

    private void updateSprites() {
        bv.removeSprites(currentSprites);
        currentSprites.clear();
        ASUnit sel = selected();
        Map<Integer, String> targetTexts = new HashMap<>();
        GamePhase phase = game().getPhase();
        if ((sel != null) && phase.isFiring() && isEligible(sel)) {
            for (AttackInfo info : engine().attackOptions(sel)) {
                String text = info.tn() + "+" + (info.physical() ? "P" : "") + ((info.arc() == ASEngine.ARC_TURRET)
                      ? "T" : "");
                targetTexts.merge(info.target(), text, (a, b) -> a + " " + b);
            }
            for (AttackInfo info : engine().rearOptions(sel)) {
                targetTexts.merge(info.target(), "R" + info.tn() + "+", (a, b) -> a + " " + b);
            }
        }
        // ECM halos and C3 links
        ASEngine overlayEngine = engine();
        if (showEcm.isSelected()) {
            ASBoard eb = game().asBoard();
            for (ASEngine.EcmBubble e : overlayEngine.ecmBubbles()) {
                java.util.Set<Coords> area = new java.util.HashSet<>();
                for (int i = 0; i < eb.n; i++) {
                    if (eb.distance(i, e.center()) <= e.radius()) {
                        area.add(eb.coords(i));
                    }
                }
                Player owner = game().getPlayer(e.unit().getOwnerId());
                Color c = (owner != null) ? owner.getColour().getColour() : Color.GRAY;
                currentSprites.add(new ASEcmSprite(bv, area, c, e.angel()));
            }
        }
        if (showC3.isSelected()) {
            for (ASEngine.C3Link link : overlayEngine.c3Links()) {
                Player owner = game().getPlayer(link.a().getOwnerId());
                Color c = (owner != null) ? owner.getColour().getColour().brighter() : Color.LIGHT_GRAY;
                currentSprites.add(new ASC3LinkSprite(bv, link.a().position, link.b().position, c, link.working()));
            }
        }
        // deployment strip
        if (phase.isDeployment() && myTurn()) {
            int side = game().sideOfPlayer(client.getLocalPlayerNumber());
            ASBoard b = game().asBoard();
            ASEngine eng = engine();
            ASUnit placing = selected();
            java.util.Set<Coords> zone = new java.util.HashSet<>();
            for (int i = 0; i < b.n; i++) {
                if ((placing != null) ? eng.canDeployAt(placing, i) : eng.canDeployAt(side, i)) {
                    zone.add(b.coords(i));
                }
            }
            for (Coords c : zone) {
                int edges = 0;
                for (int dir = 0; dir < 6; dir++) {
                    if (!zone.contains(c.translated(dir))) {
                        edges += 1 << dir;
                    }
                }
                currentSprites.add(new MovementEnvelopeSprite(bv, GUIP.getMoveDefaultColor(), c, edges));
            }
        }
        // movement envelope
        if ((sel != null) && phase.isMovement() && isEligible(sel)) {
            Map<Coords, Color> colors = new HashMap<>();
            for (MoveOption m : plannedMoves(sel)) {
                boolean isJump = m.mode() == ASUnit.JUMP;
                if ((isJump != jumpMode) && (m.mode() != ASUnit.STAND)) {
                    continue;
                }
                Coords c = game().asBoard().coords(m.dest());
                Color color = switch (m.mode()) {
                    case ASUnit.SPRINT -> GUIP.getMoveSprintColor();
                    case ASUnit.JUMP -> GUIP.getMoveJumpColor();
                    case ASUnit.STAND -> GUIP.getMoveDefaultColor();
                    default -> GUIP.getMoveDefaultColor();
                };
                colors.merge(c, color, (a, b) -> a.equals(GUIP.getMoveDefaultColor()) ? a : b);
            }
            for (Map.Entry<Coords, Color> e : colors.entrySet()) {
                int edges = 0;
                for (int dir = 0; dir < 6; dir++) {
                    Color adj = colors.get(e.getKey().translated(dir));
                    if (!e.getValue().equals(adj)) {
                        edges += 1 << dir;
                    }
                }
                currentSprites.add(new MovementEnvelopeSprite(bv, e.getValue(), e.getKey(), edges));
            }
        }
        if (phase.isDeployment() && (sel != null) && (sel.position == null) && (plannedDest != null)) {
            ASUnitSprite placing = new ASUnitSprite(bv, sel, game().getPlayer(sel.getOwnerId()), plannedDest,
                  plannedFacing, false);
            placing.setSelected(true);
            currentSprites.add(placing);      // the unit being placed, shown where it will go
        }
        for (ASUnit u : game().getUnits()) {
            if (u.position == null) {
                continue;
            }
            Player owner = game().getPlayer(u.getOwnerId());
            boolean planned = (u.getId() == selectedUnit) && (plannedDest != null);
            if (u.aboard()) {                         // riders aren't on the map: only where they'd get off
                if (planned && !plannedDest.equals(u.position)) {
                    ASUnitSprite ghost = new ASUnitSprite(bv, u, owner, plannedDest, plannedFacing, true);
                    ghost.setSelected(true);
                    currentSprites.add(ghost);
                }
                continue;
            }
            ASUnitSprite s = new ASUnitSprite(bv, u, owner, u.position, u.facing, false);
            s.setRiders(engine().passengers(u).size());
            s.setSelected((u.getId() == selectedUnit) && !planned);
            s.setViewed((u.getId() == viewedUnit) && (u.getId() != selectedUnit));
            s.setDone((phase.isMovement() && u.moved) || (phase.isFiring() && u.acted));
            if (targetTexts.containsKey(u.getId())) {
                s.setTargetInfo(targetTexts.get(u.getId()), (u.getId() == targetId) || (u.getId() == rearTargetId));
            }
            currentSprites.add(s);
            if (planned) {
                ASUnitSprite ghost = new ASUnitSprite(bv, u, owner, plannedDest, plannedFacing, true);
                ghost.setSelected(true);
                currentSprites.add(ghost);
            }
        }
        currentSprites.forEach(Sprite::prepare);
        bv.addSprites(currentSprites);
        bv.repaint();
    }

    private void updateSidePanel() {
        ASUnit sel = (viewedUnit >= 0) ? game().getUnit(viewedUnit) : selected();
        if (sel == null) {
            if (cardPanel.isVisible()) {
                cardPanel.setVisible(false);
                shownCardKey = "";
                repaintAll();
            }
            unitStatus.setText(" ");
            return;
        }
        sel.getElement().setCurrentArmor(sel.armor);
        sel.getElement().setCurrentStructure(sel.structure);
        String key = sel.getId() + ":" + sel.armor + ":" + sel.structure + ":" + sel.heat + ":" + sel.engineHits
              + ":" + sel.fcHits + ":" + sel.mpHits + ":" + sel.weaponHits + ":" + sel.moveIn + ":" + sel.jumpIn + ":"
              + sel.tmm + ":" + sel.stunned + ":" + sel.motiveHits + ":" + sel.shutdown + ":" + sel.doomed + ":"
              + sel.destroyed;
        if (!key.equals(shownCardKey)) {              // only redraw the card when something on it changed
            shownCardKey = key;
            cardPanel.setUnit(sel);
            cardPanel.setVisible(true);
            repaintAll();
        }
        StringBuilder sb = new StringBuilder("<html>").append(msg("ASClientGUI.status.unit", sel.name,
              playerName(sel.getOwnerId()), sel.armor, sel.fullArmor, sel.structure, sel.fullStructure, sel.heat));
        if ((sel.engineHits + sel.fcHits + sel.mpHits + sel.weaponHits) > 0) {
            sb.append("<br>").append(msg("ASClientGUI.status.crits", sel.engineHits, sel.fcHits, sel.mpHits,
                  sel.weaponHits));
        }
        if (sel.isFlyer()) {
            sb.append("<br>").append(sel.airborne ? msg("ASClientGUI.status.flying", sel.heightAbove)
                  : msg("ASClientGUI.status.landed"));
        } else if (sel.isQuadVee()) {
            sb.append("<br>").append(sel.vehicleMode ? msg("ASClientGUI.status.qvVehicle",
                  ((sel.kind & ASUnit.K_QV_T) != 0) ? "tracked" : "wheeled") : msg("ASClientGUI.status.qvMek"));
        }
        if ((sel.motiveHits > 0) || (sel.stunned > 0)) {
            sb.append("<br>").append(msg("ASClientGUI.status.vehicle", sel.motiveHits,
                  (sel.stunned > 0) ? msg("ASClientGUI.status.stunned") : ""));
        }
        sb.append("<br>").append(msg("ASClientGUI.status.move", sel.groundInches(),
              (sel.jumpIn > 0) ? msg("ASClientGUI.status.jump", sel.jumpIn) : "", sel.tmm));
        String c3 = engine().c3Status(sel);
        if (!c3.isEmpty()) {
            sb.append("<br>").append(c3);
        }
        unitStatus.setText(sb.append("</html>").toString());
    }

    /** File - Restart battle from deployment (works during the battle and after it is over). */
    private void addRestartToFileMenu() {
        javax.swing.JMenuItem restart = new javax.swing.JMenuItem(msg("ASClientGUI.menu.restart"));
        restart.addActionListener(e -> {
            int ok = javax.swing.JOptionPane.showConfirmDialog(frame, msg("ASClientGUI.menu.restartSure"),
                  msg("ASClientGUI.menu.restart"), javax.swing.JOptionPane.OK_CANCEL_OPTION);
            if (ok == javax.swing.JOptionPane.OK_OPTION) {
                client.sendChat("/asrestart");
            }
        });
        javax.swing.JMenu file = menuBar.getMenu(0);
        file.addSeparator();
        file.add(restart);
    }

    /** The "AI" menu: the AI prediction report. */
    private javax.swing.JMenu aiMenu() {
        javax.swing.JMenu menu = new javax.swing.JMenu(msg("ASClientGUI.menu"));
        javax.swing.JMenuItem report = new javax.swing.JMenuItem(msg("ASClientGUI.menu.report"));
        report.addActionListener(e -> {
            client.sendChat("/asrecord");             // write the record so far, then read the newest one
            javax.swing.Timer t = new javax.swing.Timer(1500, ev -> {
                java.io.File rec = megamek.client.ui.dialogs.ASPredictionDialog.newestRecord();
                if (rec == null) {
                    javax.swing.JOptionPane.showMessageDialog(frame, msg("ASClientGUI.menu.noRecord"));
                } else {
                    new megamek.client.ui.dialogs.ASPredictionDialog(frame, rec).setVisible(true);
                }
            });
            t.setRepeats(false);
            t.start();
        });
        javax.swing.JMenuItem older = new javax.swing.JMenuItem(msg("ASClientGUI.menu.reportFile"));
        older.addActionListener(e -> {
            javax.swing.JFileChooser fc = new javax.swing.JFileChooser(
                  megamek.common.alphaStrike.play.ASSaveFile.RECORD_DIR);
            fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(msg("ASClientGUI.menu.records"),
                  "asrec"));
            if (fc.showOpenDialog(frame) == javax.swing.JFileChooser.APPROVE_OPTION) {
                new megamek.client.ui.dialogs.ASPredictionDialog(frame, fc.getSelectedFile()).setVisible(true);
            }
        });
        menu.add(report);
        menu.add(older);
        return menu;
    }

    /** Repaint the whole window (and the map) after the side panel changed, so nothing stale stays on screen. */
    private void repaintAll() {
        SwingUtilities.invokeLater(() -> {
            frame.getContentPane().repaint();
            if (bv != null) {
                bv.repaint();
            }
        });
    }

    private void updateLog() {
        List<String> lines = new ArrayList<>();
        for (int round = 1; round <= Math.max(game().getCurrentRound(), 1); round++) {
            lines.addAll(game().getReports(round));
        }
        lines.addAll(client.getCombatLog());
        log.setText("<html><body style='font-family:sans-serif;font-size:10px'>" + String.join("<br>", lines)
              + "</body></html>");
        log.setCaretPosition(log.getDocument().getLength());
    }

    // --- buttons --------------------------------------------------------------------------------

    private MegaMekButton button(String text, Runnable action, boolean enabled) {
        MegaMekButton b = new MegaMekButton(text);
        b.addActionListener(e -> action.run());
        b.setEnabled(enabled);
        buttonBar.add(b);
        return b;
    }

    private void updateButtons() {
        buttonBar.removeAll();
        GamePhase phase = game().getPhase();
        ASUnit sel = selected();
        boolean mine = myTurn();
        String waiting = (game().getTurn() != null) ? msg("ASClientGUI.waitingFor",
              playerName(game().getTurn().playerId())) : "";
        if (phase.isMovement()) {
            if (!mine) {
                statusBar.setText(msg("ASClientGUI.movementWaiting", waiting));
            } else if (sel == null) {
                statusBar.setText(msg("ASClientGUI.movementPick"));
            } else if ((plannedDest == null) && sel.aboard()) {
                ASUnit carrier = game().getUnit(sel.carrierId());
                statusBar.setText(msg("ASClientGUI.movementAboard", sel.name, (carrier == null) ? "?" : carrier.name));
            } else if (plannedDest == null) {
                statusBar.setText(msg(jumpMode ? "ASClientGUI.movementWhereJump" : "ASClientGUI.movementWhere",
                      sel.name));
            } else if (!sel.aboard() && (rideHere(sel, plannedDest) != null)) {
                statusBar.setText(msg("ASClientGUI.movementBoard", sel.name, rideHere(sel, plannedDest).name));
            } else {
                String sprintNote = (plannedMode == ASUnit.SPRINT) ? msg("ASClientGUI.noAttacks") : "";
                if (willCrash(sel)) {
                    sprintNote += msg("ASClientGUI.crashWarning");
                }
                statusBar.setText(msg("ASClientGUI.movementPlanned", sel.name, ASUnit.modeName(plannedMode),
                      hexName(plannedDest), facingName(plannedFacing), sprintNote));
            }
            button(msg("ASClientGUI.button.nextUnit"), this::selectNext, mine);
            airButtons(sel, mine);
            boolean canJump = (sel != null) && (sel.jumpNow() > 0) && (airChoice(sel) != 1);
            button(msg(jumpMode ? "ASClientGUI.button.jumpOn" : "ASClientGUI.button.jumpOff"), () -> {
                jumpMode = !jumpMode;
                plannedDest = null;
                refresh();
            }, mine && canJump);
            button(msg("ASClientGUI.button.turnLeft"), () -> turn(-1), mine && (sel != null));
            button(msg("ASClientGUI.button.turnRight"), () -> turn(1), mine && (sel != null));
            button(msg("ASClientGUI.button.standStill"), this::planStand, mine && (sel != null));
            button(msg("ASClientGUI.button.move"), this::sendMove, mine && (sel != null) && (plannedDest != null));
        } else if (phase.isFiring()) {
            AttackInfo info = chosenAttack();
            AttackInfo rearInfo = ((sel != null) && (rearTargetId >= 0)) ? rearFor(sel, rearTargetId) : null;
            if (!mine) {
                statusBar.setText(msg("ASClientGUI.combatWaiting", waiting));
            } else if (sel == null) {
                statusBar.setText(msg("ASClientGUI.combatPick"));
            } else if ((info == null) && (rearInfo != null)) {
                statusBar.setText("<html>" + rearText(rearInfo) + "</html>");
            } else if ((info == null) && (targetNote != null)) {
                statusBar.setText(msg("ASClientGUI.cantAttack", sel.name, targetNote));
            } else if (info == null) {
                statusBar.setText(msg("ASClientGUI.combatClickTarget", sel.name));
            } else {
                statusBar.setText(attackText(sel, info, rearInfo));
            }
            boolean hasPhysical = (sel != null) && (targetId >= 0) && (attackFor(sel, targetId, true) != null);
            button(msg("ASClientGUI.button.nextUnit"), this::selectNext, mine);
            String physicalKey = ((sel != null) && sel.isInfantry()) ? "ASClientGUI.button.antiMek"
                  : "ASClientGUI.button.physical";
            button(msg(physicalKey + (physical ? "On" : "Off")), () -> {
                physical = !physical;
                overheat = 0;
                refresh();
            }, mine && hasPhysical);
            int maxOv = (info != null) ? info.maxOv() : 0;
            button(msg("ASClientGUI.button.ovMinus"), () -> {
                overheat = Math.max(0, overheat - 1);
                refresh();
            }, mine && (overheat > 0));
            button(msg("ASClientGUI.button.ovPlus"), () -> {
                overheat = Math.min(maxOv, overheat + 1);
                refresh();
            }, mine && (overheat < maxOv));
            button(msg("ASClientGUI.button.holdFire"), () -> sendAttack(true), mine && (sel != null));
            button(msg("ASClientGUI.button.fire"), () -> sendAttack(false), mine && ((info != null)
                  || (rearInfo != null)));
        } else if (phase.isDeployment()) {
            boolean planned = mine && (sel != null) && (plannedDest != null);
            if (!mine) {
                statusBar.setText(msg("ASClientGUI.deploymentWaiting", waiting));
            } else if (sel == null) {
                statusBar.setText(msg("ASClientGUI.deploymentPick"));
            } else if (plannedDest == null) {
                statusBar.setText(msg("ASClientGUI.deploymentWhere", sel.name));
            } else {
                statusBar.setText(msg("ASClientGUI.deploymentUnit", sel.name, hexName(plannedDest),
                      facingName(plannedFacing)));
            }
            button(msg("ASClientGUI.button.nextUnit"), this::selectNext, mine);
            airButtons(sel, mine && (sel != null));
            button(msg("ASClientGUI.button.turnLeft"), () -> turn(-1), planned);
            button(msg("ASClientGUI.button.turnRight"), () -> turn(1), planned);
            button(msg("ASClientGUI.button.place"), this::sendPlacement, planned);
        } else if (phase.isReport() || phase.isVictory()) {
            Player me = client.getLocalPlayer();
            statusBar.setText(phase.isVictory() ? msg("ASClientGUI.gameOver")
                  : msg("ASClientGUI.endOfRound", game().getCurrentRound()));
            button(msg("ASClientGUI.button.done"), () -> {
                client.sendDone(true);
                refresh();
            }, (me != null) && !me.isDone());
        } else {
            statusBar.setText(msg("ASClientGUI.waitingForServer", phase));
        }
        buttonBar.revalidate();
        buttonBar.repaint();
    }

    private static String facingName(int f) {
        return msg("ASClientGUI.facing." + Math.floorMod(f, 6));
    }

    /** Hex label like MegaMek's ("0512"). */
    private static String hexName(Coords c) {
        return String.format("%02d%02d", c.getX() + 1, c.getY() + 1);
    }

    /** Text from the Alpha Strike messages.properties. */
    private static String msg(String key, Object... args) {
        return (args.length == 0) ? ASMessages.getString(key) : ASMessages.getString(key, args);
    }

    /** Status bar text for the chosen attack (and the rear attack, if one is chosen too). */
    private String attackText(ASUnit sel, AttackInfo info, AttackInfo rearInfo) {
        ASUnit t = game().getUnit(info.target());
        int cut = ((rearInfo != null) && !info.physical()) ? (int) rearInfo.damage() : 0;
        String dmgText = (info.damage() == 0.5) ? "0*" : String.valueOf((int) info.damage());
        if (cut > 0) {
            int left = Math.max(0, ((info.damage() >= 1) ? (int) info.damage() : 0) - cut);
            dmgText = msg("ASClientGUI.damageAfterRear", left, cut);
        }
        String extras = ((overheat > 0) ? msg("ASClientGUI.extraOv", overheat) : "")
              + (info.rear() ? msg("ASClientGUI.extraRear") : "")
              + (info.physical() ? msg("ASClientGUI.extraPhysical") : "");
        String why = engine().explainAttack(sel, t, info.physical());
        int colon = why.indexOf(':');
        String details = (colon >= 0) ? why.substring(colon + 1).trim() : why;
        String main = msg("ASClientGUI.attack", sel.name, t.name,
              (info.arc() == ASEngine.ARC_TURRET) ? msg("ASClientGUI.turretTag") : "", info.tn(),
              Math.round(100 * ASRules.hitChance(info.tn())), dmgText, extras, details);
        return "<html>" + main + ((rearInfo != null) ? "<br>" + rearText(rearInfo) : "") + "</html>";
    }

    // --- movement --------------------------------------------------------------------------------

    private void turn(int delta) {
        ASUnit sel = selected();
        if (sel == null) {
            return;
        }
        if (plannedDest == null) {
            planStand();
        }
        plannedFacing = Math.floorMod(plannedFacing + delta, 6);
        refresh();
    }

    private void planStand() {
        ASUnit sel = selected();
        if (sel == null) {
            return;
        }
        plannedDest = sel.position;
        plannedMode = sel.immobile() ? ASUnit.IMMOBILE : ASUnit.STAND;
        if ((plannedFacing < 0) || (plannedMode == ASUnit.IMMOBILE)) {
            plannedFacing = sel.facing;
        }
        refresh();
    }

    private void planMoveTo(Coords c) {
        ASUnit sel = selected();
        ASBoard b = game().asBoard();
        int dest = b.index(c);
        int best = -1;
        int[] preference = jumpMode ? new int[] { ASUnit.JUMP }
              : new int[] { ASUnit.STAND, ASUnit.GROUND, ASUnit.MINIMUM, ASUnit.SPRINT };
        List<MoveOption> legal = plannedMoves(sel);
        for (int mode : preference) {
            boolean reachable = legal.stream().anyMatch(m -> (m.dest() == dest) && (m.mode() == mode));
            if ((best < 0) && reachable) {
                best = mode;
            }
        }
        if (best < 0) {
            return;
        }
        plannedDest = c;
        plannedMode = best;
        // face the nearest enemy by default
        int nearest = -1;
        int nd = Integer.MAX_VALUE;
        for (ASUnit e : engine().enemies(sel)) {
            if ((e.position != null) && (b.distance(dest, b.index(e.position)) < nd)) {
                nd = b.distance(dest, b.index(e.position));
                nearest = b.index(e.position);
            }
        }
        plannedFacing = ((nearest >= 0) && (nearest != dest)) ? b.faceToward(dest, nearest) : sel.facing;
        refresh();
    }

    /** The moves for the planned air choice: automatic = as the AI bots, else only those with that choice. */
    private List<MoveOption> plannedMoves(ASUnit sel) {
        int air = airChoice(sel);
        if (air < 0) {
            return engine().aiMoves(sel);
        }
        return engine().legalMoves(sel).stream().filter(m -> (m.air() == air) || (m.mode() == ASUnit.STAND)
              || (m.mode() == ASUnit.IMMOBILE)).toList();
    }

    /** The air choice that applies to the selected unit (a QuadVee keeps its mode unless you switch it). */
    private int airChoice(ASUnit sel) {
        if ((plannedAir < 0) && (sel != null) && sel.isQuadVee()) {
            return sel.vehicleMode ? 1 : 0;
        }
        return plannedAir;
    }

    /** True if the planned move makes an airborne WiGE land where it can't (a crash). */
    private boolean willCrash(ASUnit sel) {
        if ((sel == null) || (sel.motive != ASUnit.MOT_WIGE) || !sel.airborne || (plannedDest == null)) {
            return false;
        }
        int dest = game().asBoard().index(plannedDest);
        for (MoveOption m : plannedMoves(sel)) {
            if ((m.dest() == dest) && (m.mode() == plannedMode)) {
                return (m.air() == 0) && !game().asBoard().canLandWige(dest);
            }
        }
        return false;
    }

    /** The height / air / mode buttons for VTOLs, WiGEs and QuadVees (movement and deployment). */
    private void airButtons(ASUnit sel, boolean enabled) {
        if (sel == null) {
            return;
        }
        if (sel.motive == ASUnit.MOT_VTOL) {
            MegaMekButton down = button(msg("ASClientGUI.button.heightDown"), () -> {
                plannedAir = Math.max(-1, plannedAir - 1);
                plannedDest = null;
                refresh();
            }, enabled && (plannedAir > -1));
            down.setToolTipText(msg("ASClientGUI.heightTip"));
            String label = (plannedAir < 0) ? msg("ASClientGUI.height.auto")
                  : ((plannedAir == 0) ? msg("ASClientGUI.height.land") : msg("ASClientGUI.height.n", plannedAir));
            MegaMekButton show = button(label, () -> { }, false);
            show.setToolTipText(msg("ASClientGUI.heightTip"));
            MegaMekButton up = button(msg("ASClientGUI.button.heightUp"), () -> {
                plannedAir = Math.min(ASEngine.MAX_VTOL_HEIGHT, plannedAir + 1);
                plannedDest = null;
                refresh();
            }, enabled && (plannedAir < ASEngine.MAX_VTOL_HEIGHT));
            up.setToolTipText(msg("ASClientGUI.heightTip"));
        } else if (sel.motive == ASUnit.MOT_WIGE) {
            String label = (plannedAir < 0) ? msg("ASClientGUI.button.wigeAuto")
                  : msg((plannedAir == 1) ? "ASClientGUI.button.wigeUp" : "ASClientGUI.button.wigeDown");
            MegaMekButton b = button(label, () -> {
                plannedAir = (plannedAir == -1) ? 1 : ((plannedAir == 1) ? 0 : -1);
                plannedDest = null;
                refresh();
            }, enabled);
            b.setToolTipText(msg("ASClientGUI.wigeTip"));
        } else if (sel.isQuadVee()) {
            boolean vehicle = airChoice(sel) == 1;
            MegaMekButton b = button(msg(vehicle ? "ASClientGUI.button.qvVehicle" : "ASClientGUI.button.qvMek"), () -> {
                plannedAir = (airChoice(sel) == 1) ? 0 : 1;
                plannedDest = null;
                jumpMode = false;
                refresh();
            }, enabled);
            b.setToolTipText(msg("ASClientGUI.qvTip"));
        }
    }

    private void sendMove() {
        ASUnit sel = selected();
        if ((sel == null) || (plannedDest == null)) {
            return;
        }
        client.moveUnit(sel.getId(), plannedDest.getX(), plannedDest.getY(), plannedMode, plannedFacing,
              (plannedAir < 0) ? -1 : plannedAir);
        selectedUnit = -1;
        resetPlan();
        refresh();
    }

    // --- combat ----------------------------------------------------------------------------------

    private AttackInfo attackFor(ASUnit unit, int target, boolean phys) {
        for (AttackInfo info : engine().attackOptions(unit)) {
            if ((info.target() == target) && (info.physical() == phys)) {
                return info;
            }
        }
        return null;
    }

    private AttackInfo chosenAttack() {
        ASUnit sel = selected();
        if ((sel == null) || (targetId < 0)) {
            return null;
        }
        AttackInfo info = attackFor(sel, targetId, physical);
        if ((info == null) && !physical) {
            info = attackFor(sel, targetId, true);
            physical = info != null;
        }
        return info;
    }

    private void sendAttack(boolean holdFire) {
        ASUnit sel = selected();
        if (sel == null) {
            return;
        }
        AttackInfo info = chosenAttack();
        AttackInfo rearInfo = (rearTargetId >= 0) ? rearFor(sel, rearTargetId) : null;
        if (holdFire || ((info == null) && (rearInfo == null))) {
            client.attack(sel.getId(), -1, false, 0);
        } else {
            client.attack(sel.getId(), (info == null) ? -1 : info.target(), (info != null) && info.physical(),
                  (info == null) ? 0 : Math.min(overheat, info.maxOv()), (rearInfo == null) ? -1 : rearInfo.target());
        }
        selectedUnit = -1;
        resetPlan();
        refresh();
    }

    // --- mouse ---------------------------------------------------------------------------------

    private class Clicks extends BoardViewListenerAdapter {
        @Override
        public void hexMoused(BoardViewEvent b) {
            if ((b.getType() != BoardViewEvent.BOARD_HEX_CLICKED) || (b.getButton() != MouseEvent.BUTTON1)) {
                return;
            }
            Coords c = b.getCoords();
            SwingUtilities.invokeLater(() -> clicked(c));
        }
    }

    private void clicked(Coords c) {
        if (c == null) {
            return;
        }
        ASUnit here = null;
        for (ASUnit u : game().getUnits()) {
            if (u.alive() && !u.aboard() && c.equals(u.position)) {
                here = u;
            }
        }
        GamePhase phase = game().getPhase();
        ASUnit sel = selected();
        if (phase.isMovement() && isEligible(sel) && !sel.aboard() && (here != null) && (rideHere(sel, c) != null)) {
            planMoveTo(c);                            // infantry clicked a transport it can get on
            return;
        }
        if (phase.isDeployment()) {
            int hex = game().asBoard().index(c);
            if (isEligible(sel) && engine().canDeployAt(sel, hex)) {
                plannedDest = c;                      // show it there; turn it, then Place
                plannedFacing = engine().faceCenter(hex);
            } else if (here != null) {
                viewedUnit = here.getId();
            }
            refresh();
            return;
        }
        if ((here != null) && isEligible(here) && ((sel == null) || (here.getId() != sel.getId())
              || !phase.isMovement())) {
            selectedUnit = here.getId();          // one of your units that may act now
            viewedUnit = -1;
            resetPlan();
            refresh();
            return;
        }
        if (phase.isMovement() && isEligible(sel) && ((here == null) || (here.getId() == sel.getId()))) {
            planMoveTo(c);
            return;
        }
        if (phase.isFiring() && isEligible(sel) && (here != null) && pickTarget(sel, here.getId())) {
            viewedUnit = here.getId();            // (and show its card)
            refresh();
            return;
        }
        if (here != null) {
            viewedUnit = here.getId();            // just look at it
            noteWhyNot(sel, here);
            refresh();
        }
    }

    /** The transport in hex c that this infantry unit could get on now, or null. */
    private ASUnit rideHere(ASUnit sel, Coords c) {
        if ((sel == null) || !sel.isInfantry() || (c == null)) {
            return null;
        }
        for (ASUnit t : game().getUnits()) {
            if (t.alive() && !t.aboard() && c.equals(t.position) && (engine().carrierFit(t, sel) > 0)) {
                return t;
            }
        }
        return null;
    }

    /**
     * Clicked an enemy in the Combat Phase: make it the target of the normal (or turret) attack, or of the rear
     * weapons if only they can reach it. Clicking a target both can reach again switches between the two.
     * Returns false if no attack can reach it.
     */
    private boolean pickTarget(ASUnit sel, int id) {
        boolean main = (attackFor(sel, id, false) != null) || (attackFor(sel, id, true) != null);
        boolean rear = rearFor(sel, id) != null;
        if (!main && !rear) {
            return false;
        }
        targetNote = null;
        if (rear && (!main || (targetId == id))) {
            rearTargetId = ((rearTargetId == id) && !main) ? -1 : id;     // rear weapons (click again = off)
            if (targetId == id) {
                targetId = -1;
            }
        } else {
            targetId = id;
            physical = attackFor(sel, id, false) == null;
            overheat = 0;
            if (rearTargetId == id) {
                rearTargetId = -1;
            }
        }
        return true;
    }

    private AttackInfo rearFor(ASUnit sel, int id) {
        for (AttackInfo info : engine().rearOptions(sel)) {
            if (info.target() == id) {
                return info;
            }
        }
        return null;
    }

    private String rearText(AttackInfo r) {
        ASUnit t = game().getUnit(r.target());
        return msg("ASClientGUI.rearAttack", t.name, r.tn(), Math.round(100 * ASRules.hitChance(r.tn())),
              (r.damage() == 0.5) ? "0*" : String.valueOf((int) r.damage()));
    }

    /** Clicked an enemy that isn't a legal target: remember why, for the status bar. */
    private void noteWhyNot(ASUnit sel, ASUnit enemy) {
        targetNote = null;
        if (game().getPhase().isFiring() && isEligible(sel) && (game().sideOf(enemy) != game().sideOf(sel))) {
            targetId = -1;
            targetNote = engine().explainAttack(sel, enemy, false);
        }
    }

    /** A unit was clicked in the unit lists on the left. */
    private void listClicked(int unitId) {
        ASUnit u = game().getUnit(unitId);
        if (u == null) {
            return;
        }
        GamePhase phase = game().getPhase();
        ASUnit sel = selected();
        if (isEligible(u)) {
            selectedUnit = unitId;
            viewedUnit = -1;
            resetPlan();
        } else if (phase.isFiring() && isEligible(sel) && pickTarget(sel, unitId)) {
            viewedUnit = unitId;
        } else {
            viewedUnit = unitId;
            noteWhyNot(sel, u);
        }
        refresh();
        if (u.position != null) {
            bv.centerOnHex(u.position);
        }
    }

    // --- tooltips --------------------------------------------------------------------------------

    private class Tooltips implements BoardViewTooltipProvider {
        @Override
        public String getTooltip(Point point, Coords movementTarget) {
            Coords c = bv.getCoordsAt(point);
            if (c == null) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            for (ASUnit u : game().getUnits()) {
                if (c.equals(u.position)) {
                    boolean movedNow = u.moved && game().getPhase().isMovement();
                    sb.append(msg("ASClientGUI.tip.unit", u.name, playerName(u.getOwnerId()),
                                u.getElement().getASUnitType(), u.size, u.skill, u.pv))
                          .append(msg("ASClientGUI.tip.armor", u.armor, u.fullArmor, u.structure, u.fullStructure,
                                (u.heat > 0) ? msg("ASClientGUI.tip.heat", u.heat) : ""))
                          .append(msg("ASClientGUI.tip.damage", dmgText(u, 0), dmgText(u, 1), dmgText(u, 2),
                                (u.ov > 0) ? msg("ASClientGUI.tip.ov", u.ov) : ""))
                          .append(msg("ASClientGUI.tip.move", u.groundInches(),
                                (u.jumpIn > 0) ? msg("ASClientGUI.tip.jump", u.jumpIn) : "", u.tmm))
                          .append(movedNow ? msg("ASClientGUI.tip.thisTurn", ASUnit.modeName(u.mode)) : "")
                          .append(u.destroyed ? msg("ASClientGUI.tip.destroyed") : "")
                          .append((u.doomed && !u.destroyed) ? msg("ASClientGUI.tip.destroyedThisTurn") : "")
                          .append(specialsLine(u))
                          .append(attackLine(u)).append("<br>");
                }
            }
            return sb.isEmpty() ? null : "<html>" + sb + "</html>";
        }

        /** Card specials and the unit's C3 state. */
        private String specialsLine(ASUnit u) {
            String sp = "";
            try {
                sp = u.getElement().getSpecialsDisplayString(", ", u.getElement());
            } catch (Exception ignored) {
                // (no specials)
            }
            String c3 = engine().c3Status(u);
            return (sp.isBlank() ? "" : msg("ASClientGUI.tip.specials", sp)) + (c3.isEmpty() ? "" : "<br>" + c3);
        }

        /** In the Combat Phase: what the selected unit would need to hit this enemy, or why it can't. */
        private String attackLine(ASUnit u) {
            ASUnit sel = selected();
            if ((sel == null) || !game().getPhase().isFiring() || !isEligible(sel)
                  || (game().sideOf(u) == game().sideOf(sel))) {
                return "";
            }
            return msg("ASClientGUI.tip.attack", sel.name, engine().explainAttack(sel, u, false));
        }

        private String dmgText(ASUnit u, int band) {
            double d = u.damageAt(band);
            return (d == 0.5) ? "0*" : String.valueOf((int) d);
        }
    }
}
