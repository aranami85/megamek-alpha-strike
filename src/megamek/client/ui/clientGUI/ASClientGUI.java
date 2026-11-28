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
import java.awt.Insets;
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
import megamek.client.ui.widget.SkinSpecification;
import megamek.client.ui.widget.SkinnedJPanel;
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
    private static final GUIPreferences GUIP = GUIPreferences.getInstance();
    private final JEditorPane log = new JEditorPane("text/html", "");
    /** The phase bar at the bottom, as in MegaMek's game window: buttons, the main action, the status line. */
    private final SkinnedJPanel phaseBar = new SkinnedJPanel(SkinSpecification.UIComponents.PhaseDisplay, 0);
    private final JPanel panButtons = new JPanel();
    private final JLabel statusBar = new JLabel(" ", javax.swing.SwingConstants.CENTER);
    private final List<MegaMekButton> phaseButtons = new ArrayList<>();
    private MegaMekButton doneSlot;
    /** The floating windows that the View menu switches (MegaMek's settings remember them). */
    private ASUnitWindow unitDisplay;
    private javax.swing.JDialog reportWindow;
    private javax.swing.JDialog forceWindow;
    private megamek.common.preference.IPreferenceChangeListener guipListener;
    /** The boxes on the map. */
    private ASBoardOverlays.Info infoOverlay;
    private ASBoardOverlays.Help helpOverlay;
    private ASBoardOverlays.Chat chatOverlay;
    private final List<String> chatOverlayLines = new ArrayList<>();
    private JPanel chatBar;
    protected final CommonMenuBar menuBar = CommonMenuBar.getMenuBarForGame();

    // what the player is doing right now
    private int selectedUnit = -1;
    /** A unit picked just to look at (its card and a cyan outline on the map); -1 = show the selected unit. */
    private int viewedUnit = -1;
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
    /** A charge / death from above to declare with the planned move: the enemy's id, or -1. */
    private int plannedSpecial = -1;
    private int targetId = -1;
    private int rearTargetId = -1;      // target for the REAR weapons (-1 = none)
    private boolean physical;
    private int overheat;
    private String targetNote;
    /** Why the clicked transport can't be boarded (movement), or null. */
    private String moveNote;
    /** Artillery [p. 47]: its target key (a unit id or ART_HEX + hex), and true while picking one on the map. */
    private int artTarget = ASEngine.ART_NONE;
    /** Switch the selected unit's stealth off / on in the End Phase (sent with its attack) [p. 79]. */
    private boolean stealthSwitch;
    /** Switch the selected unit's searchlight on / off in the End Phase (sent with its attack) [p. 62]. */
    private boolean lightSwitch;
    /** Try to go hull down after the planned move [p. 38]. */
    private boolean plannedHullDown;
    /** Set off the selected unit's booby trap instead of attacking [p. 84]. */
    private boolean plannedBoobyTrap;
    /** Tasers / TSEMPs this attack: null = the default (fire, unless all of them are limited-shot ones). */
    private Boolean empFire;
    /** The alternate ammo choice for this attack (ASAmmo.use; 0 = standard ammo) [p. 143]. */
    private int ammoChoice;
    /** TAG painting attack: the enemy to paint (-1 = none), and true while waiting for the click [p. 47]. */
    private int tagTarget = -1;
    private boolean tagAim;
    private boolean artAim;
    // map overlays (remembered between games)
    private static final java.util.prefs.Preferences PREFS =
          java.util.prefs.Preferences.userNodeForPackage(ASClientGUI.class);
    private final javax.swing.JCheckBoxMenuItem showEcm = new javax.swing.JCheckBoxMenuItem(
          msg("ASClientGUI.showEcm"), PREFS.getBoolean("as.showEcm", true));
    private final javax.swing.JCheckBoxMenuItem showC3 = new javax.swing.JCheckBoxMenuItem(
          msg("ASClientGUI.showC3"), PREFS.getBoolean("as.showC3", true));
    /** Range brackets around the selected unit: off unless switched on (a new setting, so old "on" is not kept). */
    private final javax.swing.JCheckBoxMenuItem showRanges = new javax.swing.JCheckBoxMenuItem(
          msg("ASClientGUI.showRanges"), PREFS.getBoolean("as.showRanges2", false));
    private final javax.swing.JCheckBoxMenuItem showChat = new javax.swing.JCheckBoxMenuItem(
          msg("ASClientGUI.showChat"), ASBoardOverlays.Chat.shown());
    /** Floating unit windows that are open (unit id -> window). */
    private final Map<Integer, ASUnitWindow> unitWindows = new java.util.LinkedHashMap<>();
    /** Your units' pictures down the right edge of the map. */
    private ASUnitStrip unitStrip;
    /** The minimap (a floating window) and the battle GIF made from its pictures. */
    private final ASMinimap minimap = new ASMinimap();
    private javax.swing.JDialog minimapWindow;
    private final ASMinimap.Recording recording = new ASMinimap.Recording();
    private final ASMinimap gifRenderer = new ASMinimap();
    private boolean gifOffered;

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
        // The layout of MegaMek's game window: the map fills it, the phase bar is at the bottom, and the unit
        // display, round report, minimap and unit list are floating windows switched in the View menu.
        log.setEditable(false);
        Component boardPanel = boardViewsContainer.getPanel();
        boardPanel.setMinimumSize(new Dimension(200, 200));
        boardPanel.setPreferredSize(new Dimension(900, 700));
        JPanel mapAndStrip = new JPanel(new BorderLayout());
        unitStrip = new ASUnitStrip(this::listClicked, this::openUnitWindow);
        unitStrip.setVisible(GUIP.getShowUnitOverview());
        // the unit pictures float over the map's left edge, like MegaMek's unit overview
        javax.swing.JLayeredPane mapLayer = new javax.swing.JLayeredPane() {
            @Override
            public void doLayout() {
                boardPanel.setBounds(0, 0, getWidth(), getHeight());
                Dimension p = unitStrip.getPreferredSize();
                // (starts below the map's top border, where the board's sky edge meets its background)
                unitStrip.setBounds(10, 40, p.width, Math.max(0, Math.min(p.height, getHeight() - 50)));
            }

            @Override
            public Dimension getPreferredSize() {
                return boardPanel.getPreferredSize();
            }
        };
        mapLayer.add(boardPanel, javax.swing.JLayeredPane.DEFAULT_LAYER);
        mapLayer.add(unitStrip, javax.swing.JLayeredPane.PALETTE_LAYER);
        mapAndStrip.add(mapLayer, BorderLayout.CENTER);
        // chat: Enter opens a line under the map, Enter sends, Esc closes (the messages show on the map)
        chatBar = new JPanel(new BorderLayout(6, 0));
        chatBar.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        chatBar.add(new JLabel(msg("ASClientGUI.chat")), BorderLayout.WEST);
        chatBar.add(chatInput, BorderLayout.CENTER);
        chatBar.setVisible(false);
        chatInput.setToolTipText(msg("ASClientGUI.chatTip"));
        chatInput.addActionListener(e -> {
            String text = chatInput.getText().trim();
            if (!text.isEmpty()) {
                client.sendChat(text);
            }
            closeChat();
        });
        chatInput.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
              "asCloseChat");
        chatInput.getActionMap().put("asCloseChat", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                closeChat();
            }
        });
        mapAndStrip.add(chatBar, BorderLayout.SOUTH);
        clientGuiPanel.add(mapAndStrip, BorderLayout.CENTER);
        // bottom: the phase bar
        phaseBar.setBorder(new megamek.client.ui.widget.MegaMekBorder(
              SkinSpecification.UIComponents.PhaseDisplay.getComp()));
        phaseBar.setLayout(new BoxLayout(phaseBar, BoxLayout.PAGE_AXIS));
        panButtons.setLayout(new BoxLayout(panButtons, BoxLayout.LINE_AXIS));
        panButtons.setOpaque(false);
        JPanel panStatus = new JPanel();
        panStatus.setOpaque(false);
        try {
            statusBar.setForeground(megamek.client.ui.widget.SkinXMLHandler.getSkin(
                  SkinSpecification.UIComponents.PhaseDisplay.getComp()).fontColors.get(0));
        } catch (Exception ex) {
            LOGGER.debug("No skin colour for the status line");
        }
        panStatus.add(statusBar);
        phaseBar.add(panButtons);
        phaseBar.add(panStatus);
        clientGuiPanel.add(phaseBar, BorderLayout.SOUTH);
        // the map overlays
        infoOverlay = new ASBoardOverlays.Info(bv);
        infoOverlay.setSource(this::infoLines);
        helpOverlay = new ASBoardOverlays.Help(bv);
        helpOverlay.setSource(this::helpLines);
        chatOverlay = new ASBoardOverlays.Chat(bv);
        chatOverlay.setSource(() -> new ArrayList<>(chatOverlayLines));
        bv.addOverlay(infoOverlay);
        bv.addOverlay(helpOverlay);
        bv.addOverlay(chatOverlay);
        addViewMenuItems();
        registerKeys();
        guipListener = e -> SwingUtilities.invokeLater(() -> guipChanged(e.getName()));
        GUIP.addPreferenceChangeListener(guipListener);
        minimap.setOnClick(c -> {
            if (bv != null) {
                bv.centerOnHex(c);
            }
        });
        autoShowWindows(game().getPhase());
        if (!game().getPhase().isLounge()) {
            GUIP.setMiniReportEnabled(true);            // the battle log is open from the start (close it if not wanted)
            GUIP.setUnitDisplayEnabled(true);           // and the unit display
        }

        game().addGameListener(new GameListenerAdapter() {
            @Override
            public void gamePhaseChange(GamePhaseChangeEvent e) {
                SwingUtilities.invokeLater(() -> {
                    battleGifFrame(e.getOldPhase(), e.getNewPhase());
                    setMenuPhase(e.getNewPhase());
                    autoShowWindows(e.getNewPhase());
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
            default -> {
                if (bv != null) {
                    viewAction(e.getActionCommand());
                }
            }
        }
    }

    // --- MegaMek's game window parts: View menu, keys, floating windows, map boxes ---------------------

    /** View menu: what MegaMek's game window handles itself (the floating windows, zoom, hex numbers). */
    private boolean viewAction(String command) {
        switch (command) {
            case ClientGUI.VIEW_UNIT_DISPLAY -> GUIP.toggleUnitDisplay();
            case ClientGUI.VIEW_MINI_MAP -> GUIP.toggleMinimapEnabled();
            case ClientGUI.VIEW_ROUND_REPORT -> GUIP.toggleRoundReportEnabled();
            case ClientGUI.VIEW_FORCE_DISPLAY -> GUIP.toggleForceDisplay();
            case ClientGUI.VIEW_TOGGLE_HEX_COORDS -> GUIP.toggleCoords();
            case ClientGUI.VIEW_TOGGLE_ISOMETRIC -> GUIP.setIsometricEnabled(!GUIP.getIsometricEnabled());
            case ClientGUI.VIEW_ZOOM_IN -> bv.zoomIn();
            case ClientGUI.VIEW_ZOOM_OUT -> bv.zoomOut();
            case ClientGUI.VIEW_ZOOM_RESET -> bv.zoomReset();
            case ClientGUI.VIEW_ZOOM_OVERVIEW_TOGGLE -> bv.zoomOverviewToggle();
            default -> {
                return false;
            }
        }
        return true;
    }

    /** The Alpha Strike switches in the View menu (under MegaMek's Unit Overview): ECM, C3, range, chat. */
    private void addViewMenuItems() {
        javax.swing.JMenu view = null;
        int after = -1;
        for (int m = 0; (m < menuBar.getMenuCount()) && (view == null); m++) {
            javax.swing.JMenu menu = menuBar.getMenu(m);
            for (int i = 0; (menu != null) && (i < menu.getItemCount()); i++) {
                javax.swing.JMenuItem item = menu.getItem(i);
                if ((item != null) && ClientGUI.VIEW_UNIT_OVERVIEW.equals(item.getActionCommand())) {
                    view = menu;
                    after = i;
                }
            }
        }
        if (view == null) {
            view = new javax.swing.JMenu(msg("ASClientGUI.showOnMap"));
            menuBar.add(view);
            after = view.getItemCount() - 1;
        }
        showEcm.setToolTipText(msg("ASClientGUI.showEcmTip"));
        showC3.setToolTipText(msg("ASClientGUI.showC3Tip"));
        showRanges.setToolTipText(msg("ASClientGUI.showRangesTip"));
        showChat.setToolTipText(msg("ASClientGUI.showChatTip"));
        javax.swing.JCheckBoxMenuItem[] items = { showEcm, showC3, showRanges, showChat };
        for (int i = 0; i < items.length; i++) {
            view.insert(items[i], after + 1 + i);
            items[i].addActionListener(e -> {
                PREFS.putBoolean("as.showEcm", showEcm.isSelected());
                PREFS.putBoolean("as.showC3", showC3.isSelected());
                PREFS.putBoolean("as.showRanges2", showRanges.isSelected());
                if (chatOverlay != null) {
                    chatOverlay.show(showChat.isSelected());
                }
                refresh();
            });
        }
    }

    /** MegaMek's keys: Enter chat, Ctrl+Enter the main action, Tab next unit, Space centre, Esc clear, Ctrl+K help. */
    private void registerKeys() {
        MegaMekController keys = MegaMekGUI.getKeyDispatcher();
        if (keys == null) {
            return;
        }
        keys.registerCommandAction(megamek.client.ui.util.KeyCommandBind.TOGGLE_CHAT, this::mapKeysOn,
              this::openChat, () -> { });
        keys.registerCommandAction(megamek.client.ui.util.KeyCommandBind.DONE, this::mapKeysOn, () -> {
            if ((doneSlot != null) && doneSlot.isEnabled()) {
                doneSlot.doClick();
            }
        }, () -> { });
        keys.registerCommandAction(megamek.client.ui.util.KeyCommandBind.NEXT_UNIT,
              () -> mapKeysOn() && myTurn(), this::selectNext, () -> { });
        keys.registerCommandAction(megamek.client.ui.util.KeyCommandBind.CENTER_ON_SELECTED, this::mapKeysOn, () -> {
            ASUnit sel = selected();
            if ((sel != null) && (sel.position != null)) {
                bv.centerOnHex(sel.position);
            }
        }, () -> { });
        keys.registerCommandAction(megamek.client.ui.util.KeyCommandBind.CANCEL, this::mapKeysOn, () -> {
            viewedUnit = -1;
            resetPlan();
            refresh();
        }, () -> { });
        keys.registerCommandAction(megamek.client.ui.util.KeyCommandBind.KEY_BINDS, this::mapKeysOn,
              GUIP::toggleKeybindsOverlay, () -> { });
    }

    /** Keys work while this window is in front and you are not typing somewhere. */
    private boolean mapKeysOn() {
        if (!frame.isDisplayable() || !frame.isActive()) {
            return false;
        }
        Component owner = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return !(owner instanceof javax.swing.text.JTextComponent);
    }

    private void openChat() {
        chatBar.setVisible(true);
        chatBar.getParent().revalidate();
        chatInput.requestFocusInWindow();
    }

    private void closeChat() {
        chatInput.setText("");
        chatBar.setVisible(false);
        chatBar.getParent().revalidate();
        if (bv != null) {
            bv.getPanel().requestFocusInWindow();
        }
    }

    /** MegaMek's settings changed (View menu or its settings window): show / hide our windows to match. */
    private void guipChanged(String name) {
        if (!frame.isDisplayable()) {
            return;
        }
        switch (name) {
            case GUIPreferences.UNIT_DISPLAY_ENABLED -> updateUnitDisplay();
            case GUIPreferences.MINI_MAP_ENABLED -> updateMinimap();
            case GUIPreferences.MINI_REPORT_ENABLED -> updateReportWindow();
            case GUIPreferences.FORCE_DISPLAY_ENABLED -> updateForceWindow();
            case GUIPreferences.SHOW_UNIT_OVERVIEW -> {
                unitStrip.setVisible(GUIP.getShowUnitOverview());
                unitStrip.getParent().revalidate();
                unitStrip.getParent().repaint();
                helpOverlay.update();
                chatOverlay.update();
            }
            case GUIPreferences.BUTTONS_PER_ROW -> layoutPhaseBar();
            default -> { }
        }
    }

    /**
     * MegaMek's "show automatically" settings for the unit display, minimap and round report (Client Settings -
     * Auto Display): the same choices in the Report Phase and the other phases as in a normal game.
     */
    private void autoShowWindows(GamePhase phase) {
        if ((phase == null) || phase.isLounge()) {
            return;
        }
        boolean report = phase.isReport() || phase.isVictory();
        int unit = report ? GUIP.getUnitDisplayAutoDisplayReportPhase() : GUIP.getUnitDisplayAutoDisplayNonReportPhase();
        int map = report ? GUIP.getMinimapAutoDisplayReportPhase() : GUIP.getMinimapAutoDisplayNonReportPhase();
        int log = report ? GUIP.getMiniReportAutoDisplayReportPhase()
              : GUIP.getMiniReportAutoDisplayNonReportPhase();
        if (unit == GUIPreferences.SHOW) {
            GUIP.setUnitDisplayEnabled(true);         // (never hidden by itself, also not at the end of the round)
        }
        if (map != GUIPreferences.MANUAL) {
            GUIP.setMinimapEnabled(map == GUIPreferences.SHOW);
        }
        if (log == GUIPreferences.SHOW) {
            GUIP.setMiniReportEnabled(true);          // (never hidden by itself: it stays open until you close it)
        }
    }

    /** The round report window (View - Round Report): the battle log, and the whole chat on its second tab. */
    private void updateReportWindow() {
        if (!GUIP.getMiniReportEnabled() || game().getPhase().isLounge()) {
            if (reportWindow != null) {
                reportWindow.setVisible(false);
            }
            return;
        }
        if (reportWindow == null) {
            reportWindow = new javax.swing.JDialog(frame, msg("ASClientGUI.roundReport"), false);
            reportWindow.setFocusableWindowState(false);
            reportWindow.setDefaultCloseOperation(javax.swing.WindowConstants.HIDE_ON_CLOSE);
            chatView.setEditable(false);
            javax.swing.JTabbedPane tabs = new javax.swing.JTabbedPane();
            tabs.addTab(msg("ASClientGUI.roundReportTab"), new JScrollPane(log));
            tabs.addTab(msg("ASClientGUI.chat"), new JScrollPane(chatView));
            reportWindow.getContentPane().add(tabs);
            reportWindow.setSize(560, 420);
            floating(reportWindow, "as.report", -40, 140, () -> GUIP.setMiniReportEnabled(false));
        }
        if (!reportWindow.isVisible()) {
            reportWindow.setVisible(true);
            log.setCaretPosition(log.getDocument().getLength());
        }
    }

    /** The unit list window (View - Force Display): every unit in the battle; click one to look at it. */
    private void updateForceWindow() {
        if (!GUIP.getForceDisplayEnabled() || game().getPhase().isLounge()) {
            if (forceWindow != null) {
                forceWindow.setVisible(false);
            }
            return;
        }
        if (forceWindow == null) {
            unitList = new ASUnitListPanel(this::listClicked);
            unitList.setOnDoubleClick(this::openUnitWindow);
            forceWindow = new javax.swing.JDialog(frame, msg("ASClientGUI.forceDisplay"), false);
            forceWindow.setFocusableWindowState(false);
            forceWindow.setDefaultCloseOperation(javax.swing.WindowConstants.HIDE_ON_CLOSE);
            forceWindow.getContentPane().add(unitList);
            forceWindow.setSize(300, 560);
            floating(forceWindow, "as.forces", 20, 330, () -> GUIP.setForceDisplayEnabled(false));
        }
        unitList.update(game(), client.getLocalPlayerNumber(), (viewedUnit >= 0) ? viewedUnit : selectedUnit);
        if (!forceWindow.isVisible()) {
            forceWindow.setVisible(true);
        }
    }

    /** The battle box on the map (where MegaMek shows the planetary conditions). */
    private List<String> infoLines() {
        List<String> out = new ArrayList<>();
        GamePhase phase = game().getPhase();
        if (phase.isLounge()) {
            return out;
        }
        ASRules r = game().getRules();
        out.add(msg("ASClientGUI.overlay.round", game().getCurrentRound(), r.maxTurns, phase.localizedName()));
        if (phase.usesTurns() && (game().getTurn() != null)) {
            out.add((myTurn() ? "#80FF80" : "") + msg("ASClientGUI.overlay.turn", playerName(game().getTurn().playerId())));
        }
        if (game().getBoard(0) != null) {
            out.add(msg("ASClientGUI.overlay.map", game().getBoard(0).getWidth(), game().getBoard(0).getHeight()));
        }
        List<String> rules = new ArrayList<>();
        String[] keys = { ASRules.OPT_MULTIPLE_DAMAGE, ASRules.OPT_MULTIPLE_ROLLS, ASRules.OPT_INFANTRY_BUILDINGS,
              ASRules.OPT_ALT_AMMO, ASRules.OPT_ARTILLERY, ASRules.OPT_NARC, ASRules.OPT_C3EM, ASRules.OPT_ARMOR,
              ASRules.OPT_COOLANT, ASRules.OPT_TASERS };
        boolean[] on = { r.multipleDamageRolls, r.multipleAttackRolls, r.infantryBuildings, r.altAmmo,
              !r.noArtillery, !r.noNarc, !r.noC3Emergency, !r.noSpecialArmor, !r.noCoolant, !r.noTasers };
        for (int i = 0; i < keys.length; i++) {
            if (on[i]) {
                String name = ASMessages.getString("ASRules.option." + keys[i]);
                int cut = name.indexOf(" (");
                rules.add((cut > 0) ? name.substring(0, cut) : name);
            }
        }
        java.util.List<String> conditions = (r.env != null) ? r.env.describe() : java.util.List.of();
        if (!conditions.isEmpty()) {
            out.add(msg("ASClientGUI.overlay.conditions"));
            for (String line : conditions) {
                out.add("#FFD080  " + line);
            }
        }
        if (!rules.isEmpty()) {
            out.add(msg("ASClientGUI.overlay.rules"));
            for (String rule : rules) {
                out.add("  " + rule);
            }
        }
        return out;
    }

    /** The keyboard / mouse help on the map (Ctrl+K), for this phase. */
    private List<String> helpLines() {
        List<String> out = new ArrayList<>();
        GamePhase phase = game().getPhase();
        String done = megamek.client.ui.util.KeyCommandBind.getDesc(megamek.client.ui.util.KeyCommandBind.DONE);
        if (myTurn()) {
            if (phase.isMovement()) {
                out.add(msg("ASClientGUI.keys.move", done));
            } else if (phase.isFiring()) {
                out.add(msg("ASClientGUI.keys.fire", done));
            } else if (phase.isDeployment()) {
                out.add(msg("ASClientGUI.keys.deploy", done));
            }
            out.add(msg("ASClientGUI.keys.myTurn"));
        } else if (phase.isReport()) {
            out.add(msg("ASClientGUI.keys.report", done));
        }
        out.add(msg("ASClientGUI.keys.always"));
        List<String> lines = new ArrayList<>();
        for (String block : out) {
            lines.addAll(List.of(block.split("\\|")));
        }
        return lines;
    }

    @Override
    public void die() {
        if (guipListener != null) {
            GUIP.removePreferenceChangeListener(guipListener);
            guipListener = null;
        }
        for (java.awt.Window w : new java.awt.Window[] { unitDisplay, reportWindow, forceWindow, minimapWindow }) {
            if (w != null) {
                w.dispose();
            }
        }
        for (ASUnitWindow w : new ArrayList<>(unitWindows.values())) {
            w.dispose();
        }
        menuBar.die();
        super.die();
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
        moveNote = null;
        plannedSpecial = -1;
        artTarget = ASEngine.ART_NONE;
        artAim = false;
        stealthSwitch = false;
        lightSwitch = false;
        plannedHullDown = false;
        plannedBoobyTrap = false;
        tagTarget = -1;
        tagAim = false;
        empFire = null;
        ammoChoice = 0;
    }

    /**
     * The unit's attacks with the chosen alternate ammo [p. 143]: AC / LRM / SRM ammo changes the to-hit number and
     * damage of the normal weapon attack; an attack with only the special can't be made where the special can't.
     */
    private List<AttackInfo> attackOptions(ASUnit unit) {
        List<AttackInfo> out = new ArrayList<>();
        int use = (unit.getId() == selectedUnit) ? ammoChoice : 0;
        int kind = megamek.common.alphaStrike.play.ASAmmo.useKind(use);
        for (AttackInfo info : engine().attackOptions(unit)) {
            if (info.physical() || (kind < 0) || (kind > megamek.common.alphaStrike.play.ASAmmo.SRM)) {
                out.add(info);
                continue;
            }
            ASUnit t = game().getUnit(info.target());
            ASEngine.AmmoShot shot = (t == null) ? null : engine().ammoShot(unit, t, info, use);
            if (shot != null) {
                out.add(shot.info());
            }
        }
        return out;
    }

    /** Will the selected unit's tasers / TSEMPs fire with this attack (default: yes, unless they are all one-shots)? */
    private boolean empFires(ASUnit sel) {
        if (empFire != null) {
            return empFire;
        }
        return (sel != null) && ((sel.mtas() > 0) || (sel.tsemp() > 0));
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
        updateButtons();
        // the windows each on their own: a problem in one must not stop the others (or the strip) updating
        for (Runnable part : new Runnable[] { this::updateUnitStrip, this::updateUnitDisplay, this::updateForceWindow,
              this::updateReportWindow, this::updateMinimap }) {
            try {
                part.run();
            } catch (RuntimeException ex) {
                LOGGER.error(ex, "Game window update");
            }
        }
        if (infoOverlay != null) {
            infoOverlay.update();
            helpOverlay.update();
        }
        for (ASUnitWindow w : new ArrayList<>(unitWindows.values())) {
            updateUnitWindow(w);
        }
    }

    /** The floating minimap window: shown while "Minimap" is ticked, with the battle as it is now. */
    private void updateMinimap() {
        if (!GUIP.getMinimapEnabled() || (game().getPhase().isLounge())) {
            if (minimapWindow != null) {
                minimapWindow.setVisible(false);
            }
            return;
        }
        if (minimapWindow == null) {
            minimapWindow = new javax.swing.JDialog(frame, msg("ASClientGUI.minimapTitle"), false);
            minimapWindow.setFocusableWindowState(false);
            minimapWindow.setDefaultCloseOperation(javax.swing.WindowConstants.HIDE_ON_CLOSE);
            minimapWindow.getContentPane().add(minimap);
            minimap.show(minimap.render(game(), null, null));
            minimapWindow.pack();
            floating(minimapWindow, "as.minimap", 20, 330, () -> GUIP.setMinimapEnabled(false));
        }
        minimap.show(minimap.render(game(), null, null));
        minimapWindow.pack();
        if (!minimapWindow.isVisible()) {
            minimapWindow.setVisible(true);
        }
    }

    /**
     * The battle GIF [MegaMek's "combat summary"]: a minimap picture after deployment and after every Movement and
     * Combat Phase; at the end of the battle it offers to save it. MegaMek's setting "never record" switches it off.
     */
    private void battleGifFrame(GamePhase oldPhase, GamePhase newPhase) {
        try {
            if (GUIPreferences.getInstance().getGifGameSummaryRecording()
                  == megamek.client.ui.clientGUI.GifRecordingMode.NEVER) {
                return;
            }
            if ((oldPhase != null) && (oldPhase.isDeployment() || oldPhase.isMovement() || oldPhase.isFiring())) {
                String what = msg(oldPhase.isDeployment() ? "ASClientGUI.gif.deployment"
                      : (oldPhase.isMovement() ? "ASClientGUI.gif.movement" : "ASClientGUI.gif.combat"));
                recording.add(gifRenderer, game(), msg("ASClientGUI.gif.caption", game().getCurrentRound(), what));
            }
            if ((newPhase != null) && newPhase.isVictory() && !gifOffered && recording.hasFrames()) {
                gifOffered = true;
                offerBattleGif();
            }
        } catch (Exception ex) {
            LOGGER.error(ex, "Battle GIF");
        }
    }

    /** End of the battle: save the GIF? (asks where, default combat_summary_<date>.gif in your home folder). */
    private void offerBattleGif() {
        int answer = javax.swing.JOptionPane.showConfirmDialog(frame, msg("ASClientGUI.gif.offer"),
              msg("ASClientGUI.gif.title"), javax.swing.JOptionPane.YES_NO_OPTION);
        if (answer != javax.swing.JOptionPane.YES_OPTION) {
            return;
        }
        String name = "combat_summary_" + new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss")
              .format(new java.util.Date()) + ".gif";
        javax.swing.JFileChooser fc = new javax.swing.JFileChooser(PREFS.get("as.gifFolder",
              System.getProperty("user.home")));
        fc.setSelectedFile(new java.io.File(fc.getCurrentDirectory(), name));
        if ((fc.showSaveDialog(frame) != javax.swing.JFileChooser.APPROVE_OPTION) || (fc.getSelectedFile() == null)) {
            return;
        }
        java.io.File file = fc.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".gif")) {
            file = new java.io.File(file.getParentFile(), file.getName() + ".gif");
        }
        try {
            recording.save(file);
            PREFS.put("as.gifFolder", file.getParentFile().getAbsolutePath());
            addChat(msg("ASClientGUI.gif.saved", file.getAbsolutePath()));
        } catch (java.io.IOException ex) {
            javax.swing.JOptionPane.showMessageDialog(frame, msg("ASClientGUI.gif.failed", ex.getMessage()));
        }
    }

    /** The right-edge strip: your side's units still in the game. */
    private void updateUnitStrip() {
        if (unitStrip == null) {
            return;
        }
        int mySide = game().sideOfPlayer(client.getLocalPlayerNumber());
        List<ASUnit> mine = new ArrayList<>();
        for (ASUnit u : game().getUnits()) {
            if (game().sideOf(u) == mySide) {
                mine.add(u);                          // (destroyed units stay, crossed out)
            }
        }
        GamePhase phase = game().getPhase();
        unitStrip.show(mine, u -> megamek.client.ui.clientGUI.boardview.sprite.alphaStrike.ASUnitImages.imageFor(u,
              game().getPlayer(u.getOwnerId())), selectedUnit,
              u -> (phase.isMovement() && u.moved) || (phase.isFiring() && u.acted)
                    || (phase.isDeployment() && (u.position != null)));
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
        String plain = message.replace('\n', ' ');
        if (plain.length() > 110) {
            plain = plain.substring(0, 107) + "...";
        }
        chatOverlayLines.add(plain.startsWith("***") ? "#A0A0A0" + plain : plain);
        while (chatOverlayLines.size() > 6) {
            chatOverlayLines.remove(0);
        }
        if (chatOverlay != null) {
            chatOverlay.update();
        }
    }

    private void updateSprites() {
        bv.removeSprites(currentSprites);
        currentSprites.clear();
        ASUnit sel = selected();
        Map<Integer, String> targetTexts = new HashMap<>();
        GamePhase phase = game().getPhase();
        if ((sel != null) && phase.isFiring() && isEligible(sel)) {
            for (AttackInfo info : attackOptions(sel)) {
                String text = info.tn() + "+" + (info.physical() ? "P" : "") + ((info.arc() == ASEngine.ARC_TURRET)
                      ? "T" : "") + ((info.arc() == ASEngine.ARC_INDIRECT) ? "i" : "") + specialMarks(sel, info);
                targetTexts.merge(info.target(), text, (a, b) -> a + " " + b);
            }
            for (AttackInfo info : engine().rearOptions(sel)) {
                targetTexts.merge(info.target(), "R" + info.tn() + "+", (a, b) -> a + " " + b);
            }
            if (sel.has(ASUnit.F_TAG) || sel.has(ASUnit.F_LTAG)) {     // TAG: "G8+" on the enemies it can paint
                for (ASUnit e : engine().enemies(sel)) {
                    AttackInfo ti = engine().checkTag(sel, e);
                    if (ti != null) {
                        targetTexts.merge(e.getId(), "G" + ti.tn() + "+", (a, b) -> a + " " + b);
                    }
                }
            }
            int[] artTypes = sel.artTypes();
            if (artTypes.length > 0) {               // artillery: "A9+" at the unit, "A9+i" at its hex, indirect
                ASBoard ab = game().asBoard();
                int sp = ab.index(sel.position);
                for (ASUnit e : engine().enemies(sel)) {
                    if ((e.position == null) || e.doomed) {
                        continue;
                    }
                    ASEngine.ArtInfo ai = engine().checkArtillery(sel, sp, sel.mode, sel.facing, artTypes[0],
                          e.getId());
                    if (ai == null) {
                        ai = engine().checkArtillery(sel, sp, sel.mode, sel.facing, artTypes[0],
                              ASEngine.ART_HEX + ab.index(e.position));
                    }
                    if (ai != null) {
                        targetTexts.merge(e.getId(), "A" + ai.tn() + "+" + (ai.indirect() ? "i" : ""),
                              (a, b) -> a + " " + b);
                    }
                }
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
        // range brackets from the selected unit (or where it would end its move); artillery reach while aiming
        if (showRanges.isSelected() && (sel != null) && (phase.isMovement() || phase.isFiring()) && isEligible(sel)) {
            Coords from = ((plannedDest != null) && phase.isMovement()) ? plannedDest : sel.position;
            if (from != null) {
                ASBoard rb = game().asBoard();
                int fromIdx = rb.index(from);
                if (artAim && phase.isFiring() && (sel.artTypes().length > 0)) {
                    java.util.Set<Coords> reach = new java.util.HashSet<>();
                    int[] types = sel.artTypes();
                    for (int i = 0; i < rb.n; i++) {
                        if (engine().checkArtillery(sel, fromIdx, sel.mode, sel.facing, types[0],
                              ASEngine.ART_HEX + i) != null) {
                            reach.add(rb.coords(i));
                        }
                    }
                    currentSprites.add(new ASEcmSprite(bv, reach, new Color(255, 140, 0), false));
                } else {
                    int[] bands = game().getRules().rangeBands;
                    Color[] colors = { new Color(60, 200, 80), new Color(235, 210, 40), new Color(230, 70, 50) };
                    for (int band = 0; band < 3; band++) {
                        java.util.Set<Coords> ring = new java.util.HashSet<>();
                        int lo = (band == 0) ? 0 : bands[band - 1] + 1;
                        for (int i = 0; i < rb.n; i++) {
                            int d = rb.distance(fromIdx, i);
                            if ((d >= lo) && (d <= bands[band]) && (i != fromIdx)) {
                                ring.add(rb.coords(i));
                            }
                        }
                        currentSprites.add(new ASEcmSprite(bv, ring, colors[band], false));
                    }
                }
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

    /**
     * Letters after a weapon attack's roll on the map [pp. 78-79]: W = torpedoes add damage, F = flak hurts on a near
     * miss, N = your Narc fires at it too, E = your tasers / TSEMPs too, "+1" = a Narc beacon on it gives +1 damage.
     */
    private String specialMarks(ASUnit sel, AttackInfo info) {
        ASUnit t = game().getUnit(info.target());
        if (info.physical() || (t == null) || (sel.position == null) || (t.position == null)) {
            return "";
        }
        ASBoard b = game().asBoard();
        StringBuilder sb = new StringBuilder();
        boolean front = info.arc() == ASEngine.ARC_FRONT;
        if (front && engine().torpedoes(sel, b.index(sel.position), t, b.index(t.position))
              && (sel.torpedoAt(info.band()) > 0)) {
            sb.append('W');
        }
        if (front && t.airborne && t.isFlyer() && (sel.flakAt(info.band()) > 0)) {
            sb.append('F');
        }
        if (front && (sel.narcCount() > 0) && (info.band() <= sel.narcBand()) && !t.narced) {
            sb.append('N');
        }
        if (front && empFires(sel) && engine().empShots(sel, t, info)) {
            sb.append('E');
        }
        if (engine().narcBonus(sel, t, info)) {
            sb.append(" +1");
        }
        return sb.toString();
    }

    /**
     * The Unit Display (MegaMek's floating unit window): shows the unit you look at or have selected, while View -
     * Unit Display is ticked.
     */
    private void updateUnitDisplay() {
        boolean wanted = GUIP.getUnitDisplayEnabled() && !game().getPhase().isLounge();
        if (!wanted) {
            if (unitDisplay != null) {
                unitDisplay.setVisible(false);
            }
            return;
        }
        ASUnit sel = (viewedUnit >= 0) ? game().getUnit(viewedUnit) : selected();
        if ((sel == null) && (unitDisplay != null) && (game().getUnit(unitDisplay.unitId()) != null)) {
            sel = game().getUnit(unitDisplay.unitId());          // nothing picked: keep the last unit
        }
        if (sel == null) {
            for (ASUnit u : game().getUnits()) {                  // or one of yours, so it isn't empty
                if (u.getOwnerId() == client.getLocalPlayerNumber()) {
                    sel = u;
                    break;
                }
            }
        }
        if (sel == null) {
            return;
        }
        if (unitDisplay == null) {
            unitDisplay = new ASUnitWindow(frame, sel.getId());
            unitDisplay.setDefaultCloseOperation(javax.swing.WindowConstants.HIDE_ON_CLOSE);
            floating(unitDisplay, "as.unitDisplay", -115, 60, () -> GUIP.setUnitDisplayEnabled(false));
        }
        unitDisplay.setUnitId(sel.getId());
        updateUnitWindow(unitDisplay);
        if (!unitDisplay.isVisible()) {
            unitDisplay.setVisible(true);
        }
    }

    /**
     * Sets up a floating window: where it was last time (or the default place: x from the left, or from the right
     * if negative), remembered when moved or resized; closing it runs onClose (switches its View menu item off).
     */
    private void floating(java.awt.Window w, String key, int defX, int defY, Runnable onClose) {
        java.awt.Rectangle screen = frame.getGraphicsConfiguration().getBounds();
        int width = PREFS.getInt(key + ".w", w.getWidth());
        int height = PREFS.getInt(key + ".h", w.getHeight());
        w.setSize(Math.max(200, width), Math.max(150, height));
        int x;
        int y;
        if (PREFS.getInt(key + ".x", Integer.MIN_VALUE) != Integer.MIN_VALUE) {
            x = PREFS.getInt(key + ".x", 0);
            y = PREFS.getInt(key + ".y", 0);
        } else {
            java.awt.Point at = frame.isShowing() ? frame.getLocationOnScreen() : new java.awt.Point(0, 0);
            x = (defX >= 0) ? at.x + defX : at.x + frame.getWidth() - w.getWidth() + defX;
            y = at.y + defY;
        }
        // keep it on a screen (a window left on a monitor that is gone would be lost)
        boolean onScreen = false;
        for (java.awt.GraphicsDevice d : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
              .getScreenDevices()) {
            if (d.getDefaultConfiguration().getBounds().intersects(new java.awt.Rectangle(x, y, 80, 40))) {
                onScreen = true;
            }
        }
        if (!onScreen) {
            x = screen.x + 40;
            y = screen.y + 40;
        }
        w.setLocation(x, y);
        w.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentMoved(java.awt.event.ComponentEvent e) {
                save();
            }

            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                save();
            }

            private void save() {
                if (w.isShowing()) {
                    PREFS.putInt(key + ".x", w.getX());
                    PREFS.putInt(key + ".y", w.getY());
                    PREFS.putInt(key + ".w", w.getWidth());
                    PREFS.putInt(key + ".h", w.getHeight());
                }
            }
        });
        w.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                onClose.run();
            }
        });
    }

    /** The "Ammo" note for a unit window: its alternate ammo and what each does [p. 143] (null = none). */
    private String ammoTipFor(ASUnit u) {
        int loadout = u.ammoNow();
        if (loadout == 0) {
            return null;
        }
        StringBuilder tip = new StringBuilder("<html><b>").append(msg("ASClientGUI.ammoInfoTip")).append("</b>");
        for (int kind = 0; kind < megamek.common.alphaStrike.play.ASAmmo.KINDS; kind++) {
            int type = megamek.common.alphaStrike.play.ASAmmo.get(loadout, kind);
            if (type != 0) {
                tip.append("<br><b>").append(megamek.common.alphaStrike.play.ASAmmo.kindName(kind)).append(' ')
                      .append(megamek.common.alphaStrike.play.ASAmmo.typeName(kind, type)).append("</b>: ")
                      .append(ammoTip(kind, type));
            }
        }
        return tip.append("</html>").toString();
    }

    /** What this alternate ammo does (the lobby window's text). */
    private static String ammoTip(int kind, int type) {
        String[] keys = { "ac", "lrm", "srm", "narc", "art" };
        return ASMessages.getString("ASAmmo.tip." + keys[kind] + "." + type);
    }

    /** "Narc beacon on it", "stealth off" (and a switch coming in the End Phase) [pp. 78-79]. */
    private static String marks(ASUnit u) {
        List<String> out = new ArrayList<>();
        if (u.narced) {
            out.add(msg("ASClientGUI.mark.narced"));
        }
        if (u.hullDown) {
            out.add(msg("ASClientGUI.mark.hullDown"));
        }
        if (u.painted) {
            out.add(msg("ASClientGUI.mark.painted"));
        }
        if (u.empPending > 0) {
            out.add(msg("ASClientGUI.mark.empPending"));
        } else if ((u.empTurns > 0) && u.empShut) {
            out.add(msg("ASClientGUI.mark.empShut"));
        } else if (u.empTurns > 0) {
            out.add(msg("ASClientGUI.mark.empInterference"));
        }
        if (u.canSwitchStealth()) {
            out.add(msg(u.stealthOff ? "ASClientGUI.mark.stealthOff" : "ASClientGUI.mark.stealthOn")
                  + (u.stealthSwitch ? msg("ASClientGUI.mark.switching") : ""));
        }
        return String.join(", ", out);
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

    /** A button in the phase bar's grid (MegaMek's phase display look). */
    private MegaMekButton button(String text, Runnable action, boolean enabled) {
        MegaMekButton b = new MegaMekButton(text, SkinSpecification.UIComponents.PhaseDisplayButton.getComp());
        b.addActionListener(e -> action.run());
        b.setEnabled(enabled);
        phaseButtons.add(b);
        return b;
    }

    /** The phase's main action (Move, Fire, Place, Done): the big button on the right, like MegaMek's DONE. */
    private MegaMekButton doneButton(String text, Runnable action, boolean enabled) {
        MegaMekButton b = new MegaMekButton(text, SkinSpecification.UIComponents.PhaseDisplayDoneButton.getComp());
        b.addActionListener(e -> action.run());
        b.setEnabled(enabled);
        doneSlot = b;
        return b;
    }

    /** Lays out the phase bar: two rows of buttons, the main action on the right, the status line below. */
    private void layoutPhaseBar() {
        panButtons.removeAll();
        int n = phaseButtons.size();
        int perRow = Math.max(GUIP.getButtonsPerRow(), (n + 1) / 2);
        JPanel grid = new JPanel(new java.awt.GridLayout(2, perRow));
        grid.setOpaque(false);
        for (int i = 0; i < 2 * perRow; i++) {
            if (i < n) {
                MegaMekButton b = phaseButtons.get(i);
                b.setPreferredSize(new Dimension(32, 32));
                grid.add(b);
            } else {
                grid.add(javax.swing.Box.createHorizontalGlue());
            }
        }
        if (doneSlot == null) {
            doneSlot = new MegaMekButton(msg("ASClientGUI.button.done"),
                  SkinSpecification.UIComponents.PhaseDisplayDoneButton.getComp());
            doneSlot.setEnabled(false);
        }
        String key = megamek.client.ui.util.KeyCommandBind.getDesc(megamek.client.ui.util.KeyCommandBind.DONE);
        doneSlot.setToolTipText("<html>" + key + "</html>");
        JPanel donePanel = new JPanel(new java.awt.GridBagLayout());
        donePanel.setOpaque(false);
        donePanel.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 0));
        int w = megamek.client.ui.util.UIUtil.scaleForGUI(160);
        donePanel.setPreferredSize(new Dimension(w + 15, 2 * 32 + 5));
        donePanel.setMinimumSize(donePanel.getPreferredSize());
        donePanel.setMaximumSize(new Dimension(w + 15, Integer.MAX_VALUE));
        doneSlot.setPreferredSize(new Dimension(w, 32));
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.fill = java.awt.GridBagConstraints.BOTH;
        c.weightx = 1;
        c.weighty = 1;
        donePanel.add(doneSlot, c);
        panButtons.add(grid);
        panButtons.add(donePanel);
        phaseBar.revalidate();
        phaseBar.repaint();
    }

    private void updateButtons() {
        phaseButtons.clear();
        doneSlot = null;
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
            } else if ((plannedDest == null) && sel.bogged) {
                statusBar.setText(msg(sel.boggedJump ? "ASClientGUI.boggedJump" : "ASClientGUI.bogged", sel.name));
            } else if ((plannedDest == null) && sel.hullDown) {
                statusBar.setText(msg("ASClientGUI.hullDownNow", sel.name, 2 * sel.hullDownHexes()));
            } else if ((plannedDest == null) && (moveNote != null)) {
                statusBar.setText(moveNote);
            } else if (plannedDest == null) {
                statusBar.setText(msg(jumpMode ? "ASClientGUI.movementWhereJump" : "ASClientGUI.movementWhere",
                      sel.name));
            } else if (!sel.aboard() && (rideHere(sel, plannedDest) != null)) {
                statusBar.setText(msg("ASClientGUI.movementBoard", sel.name, rideHere(sel, plannedDest).name));
            } else if (plannedSpecial >= 0) {
                statusBar.setText(specialText(sel, plannedSpecial));
            } else {
                String sprintNote = (plannedMode == ASUnit.SPRINT) ? msg("ASClientGUI.noAttacks") : "";
                if (willCrash(sel)) {
                    sprintNote += msg("ASClientGUI.crashWarning");
                }
                if (plannedHullDown && (hullDownTries(sel) > 0)) {
                    sprintNote += " - " + msg("ASClientGUI.hullDownPlan", hullDownTries(sel),
                          engine().hullDownTarget(game().asBoard().index(plannedDest)));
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
            if ((sel != null) && sel.canHullDown() && !sel.hullDown) {
                int tries = hullDownTries(sel);
                String label = (plannedHullDown && (tries > 0)) ? msg("ASClientGUI.button.hullDownOn", tries,
                      engine().hullDownTarget(game().asBoard().index(plannedDest)))
                      : msg("ASClientGUI.button.hullDownOff");
                button(label, () -> {
                    plannedHullDown = !plannedHullDown;
                    refresh();
                }, mine && ((tries > 0) || plannedHullDown));
            }
            List<Integer> specials = specialChoices(sel);
            if (!specials.isEmpty() || (plannedSpecial >= 0)) {
                ASUnit st = game().getUnit(plannedSpecial);
                String kind = ASEngine.specialName(engine().specialKind(sel, plannedMode));
                button((st == null) ? msg("ASClientGUI.button.specialOff", kind)
                      : msg("ASClientGUI.button.specialOn", kind, st.name), () -> {
                    int k = specials.indexOf(plannedSpecial);   // off -> first target -> next ... -> off
                    plannedSpecial = (k + 1 < specials.size()) ? specials.get(k + 1) : -1;
                    refresh();
                }, mine);
            }
            doneButton(msg("ASClientGUI.button.move"), this::sendMove, mine && (sel != null) && (plannedDest != null));
        } else if (phase.isFiring()) {
            AttackInfo info = chosenAttack();
            AttackInfo rearInfo = ((sel != null) && (rearTargetId >= 0)) ? rearFor(sel, rearTargetId) : null;
            if (!mine) {
                statusBar.setText(msg("ASClientGUI.combatWaiting", waiting));
            } else if (sel == null) {
                statusBar.setText(msg("ASClientGUI.combatPick"));
            } else if (sel.hasSpecial()) {
                ASUnit specialTarget = game().getUnit(sel.specialTargetId());
                statusBar.setText(msg("ASClientGUI.combatSpecial", sel.name,
                      ASEngine.specialName(engine().specialKind(sel, sel.mode)),
                      (specialTarget == null) ? "?" : specialTarget.name));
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
            if ((sel != null) && (sel.artPackedNow() != 0)) {
                String artLabel = artAim ? msg("ASClientGUI.button.artAim") : ((artTarget == ASEngine.ART_NONE)
                      ? msg("ASClientGUI.button.artOff") : msg("ASClientGUI.button.artOn", artWhere()));
                button(artLabel, () -> {
                    if (artAim || (artTarget != ASEngine.ART_NONE)) {
                        artAim = false;
                        artTarget = ASEngine.ART_NONE;
                    } else {
                        artAim = true;
                        tagAim = false;
                    }
                    refresh();
                }, mine);
                if (mine && artAim) {
                    statusBar.setText(msg("ASClientGUI.artAimHelp", sel.name, artNames(sel), artArea(sel)));
                } else if (mine && (artTarget != ASEngine.ART_NONE)) {
                    String base = statusBar.getText().replace("<html>", "").replace("</html>", "");
                    statusBar.setText("<html>" + base + "<br>" + artText(sel) + "</html>");
                }
            }
            if ((sel != null) && (sel.has(ASUnit.F_TAG) || sel.has(ASUnit.F_LTAG)) && !sel.hasSpecial()) {
                ASUnit painted = (tagTarget >= 0) ? game().getUnit(tagTarget) : null;
                AttackInfo ti = (painted == null) ? null : engine().checkTag(sel, painted);
                if ((painted != null) && (ti == null)) {
                    tagTarget = -1;
                }
                String tagLabel = tagAim ? msg("ASClientGUI.button.tagAim") : ((ti == null)
                      ? msg("ASClientGUI.button.tagOff") : msg("ASClientGUI.button.tagOn", painted.name, ti.tn()));
                button(tagLabel, () -> {
                    if (tagAim || (tagTarget >= 0)) {
                        tagAim = false;
                        tagTarget = -1;
                    } else {
                        tagAim = true;
                        artAim = false;
                    }
                    refresh();
                }, mine);
                if (mine && tagAim) {
                    statusBar.setText(msg("ASClientGUI.tagAimHelp", sel.name));
                }
            }
            if ((sel != null) && sel.hasKind(ASUnit.K_BT) && !sel.hasSpecial()) {
                int dmg = sel.size * (sel.baseMove / 2);
                button(plannedBoobyTrap ? msg("ASClientGUI.button.boobyTrapOn", dmg)
                      : msg("ASClientGUI.button.boobyTrapOff"), () -> {
                    plannedBoobyTrap = !plannedBoobyTrap;
                    refresh();
                }, mine);
                if (mine && plannedBoobyTrap) {
                    statusBar.setText(msg("ASClientGUI.boobyTrapPlan", sel.name, dmg));
                }
            }
            if ((sel != null) && (sel.tasPackedNow() != 0) && !sel.hasSpecial()) {
                int limited = sel.btasLeft() + sel.tsempOneShotsLeft();
                String left = (((sel.tasPackedNow() >> 4) & 0xF) + ((sel.tasPackedNow() >> 12) & 0xF) > 0)
                      ? msg("ASClientGUI.empLeft", limited) : "";
                boolean fires = empFires(sel);
                button(msg(fires ? "ASClientGUI.button.empFire" : "ASClientGUI.button.empHold", left), () -> {
                    empFire = !empFires(sel);
                    refresh();
                }, mine);
            }
            java.util.List<Integer> uses = (sel == null) ? java.util.List.of()
                  : megamek.common.alphaStrike.play.ASAmmo.uses(sel);
            if ((sel != null) && (uses.size() > 1) && !sel.hasSpecial()) {
                if (!uses.contains(ammoChoice)) {
                    ammoChoice = 0;
                }
                MegaMekButton ammoButton = button(msg("ASClientGUI.button.ammo",
                      megamek.common.alphaStrike.play.ASAmmo.useName(sel, ammoChoice)), () -> {
                          ammoChoice = uses.get((uses.indexOf(ammoChoice) + 1) % uses.size());
                          refresh();
                      }, mine);
                int kind = megamek.common.alphaStrike.play.ASAmmo.useKind(ammoChoice);
                ammoButton.setToolTipText((kind < 0) ? msg("ASClientGUI.ammoStandardTip")
                      : "<html>" + ammoTip(kind, megamek.common.alphaStrike.play.ASAmmo.get(sel.ammoNow(), kind))
                      + "</html>");
            }
            if ((sel != null) && sel.canSwitchStealth()) {
                String now = msg(sel.stealthOff ? "ASClientGUI.word.off" : "ASClientGUI.word.on");
                String then = msg(sel.stealthOff ? "ASClientGUI.word.on" : "ASClientGUI.word.off");
                button(stealthSwitch ? msg("ASClientGUI.button.stealthSwitch", now, then)
                      : msg("ASClientGUI.button.stealthKeep", now), () -> {
                    stealthSwitch = !stealthSwitch;
                    refresh();
                }, mine);
            }
            if ((sel != null) && sel.searchlight && (game().getRules().env != null)
                  && (game().getRules().env.light > 0)) {
                String now = msg(sel.lightsOn ? "ASClientGUI.word.on" : "ASClientGUI.word.off");
                String then = msg(sel.lightsOn ? "ASClientGUI.word.off" : "ASClientGUI.word.on");
                MegaMekButton lights = button(lightSwitch ? msg("ASClientGUI.button.lightSwitch", now, then)
                      : msg("ASClientGUI.button.lightKeep", now), () -> {
                    lightSwitch = !lightSwitch;
                    refresh();
                }, mine);
                lights.setToolTipText(msg("ASClientGUI.lightTip"));
            }
            button(msg("ASClientGUI.button.holdFire"), () -> sendAttack(true), mine && (sel != null));
            doneButton(msg("ASClientGUI.button.fire"), () -> sendAttack(false), mine && ((info != null)
                  || (rearInfo != null) || ((sel != null) && sel.hasSpecial()) || plannedBoobyTrap
                  || (tagTarget >= 0)));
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
            doneButton(msg("ASClientGUI.button.place"), this::sendPlacement, planned);
        } else if (phase.isReport() || phase.isVictory()) {
            Player me = client.getLocalPlayer();
            statusBar.setText(phase.isVictory() ? msg("ASClientGUI.gameOver")
                  : msg("ASClientGUI.endOfRound", game().getCurrentRound()));
            doneButton(msg("ASClientGUI.button.done"), () -> {
                client.sendDone(true);
                refresh();
            }, (me != null) && !me.isDone());
        } else {
            statusBar.setText(msg("ASClientGUI.waitingForServer", phase));
        }
        layoutPhaseBar();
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
              + (info.physical() ? msg("ASClientGUI.extraPhysical") : "")
              + ((ammoChoice != 0) && !info.physical() ? msg("ASClientGUI.extraAmmo",
              megamek.common.alphaStrike.play.ASAmmo.useName(sel, ammoChoice)) : "");
        String why = engine().explainAttack(sel, t, info.physical());
        int colon = why.indexOf(':');
        String details = (colon >= 0) ? why.substring(colon + 1).trim() : why;
        String main = msg("ASClientGUI.attack", sel.name, t.name,
              (info.arc() == ASEngine.ARC_TURRET) ? msg("ASClientGUI.turretTag")
              : ((info.arc() == ASEngine.ARC_INDIRECT) ? msg("ASClientGUI.indirectTag") : ""), info.tn(),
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
        plannedSpecial = -1;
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
        if ((sel == null) || (sel.position == null) || (game().getBoard().getWidth() == 0)) {
            return List.of();                         // (no map yet)
        }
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

    /** How many tries at hull down the planned move leaves (0 = none) [p. 38]. */
    private int hullDownTries(ASUnit sel) {
        if ((sel == null) || (plannedDest == null) || (sel.position == null) || (plannedSpecial >= 0)) {
            return 0;
        }
        return engine().hullDownTries(sel, game().asBoard().index(plannedDest), plannedMode);
    }

    private void sendMove() {
        ASUnit sel = selected();
        if ((sel == null) || (plannedDest == null)) {
            return;
        }
        if (plannedHullDown && (hullDownTries(sel) > 0)) {
            client.moveUnitHullDown(sel.getId(), plannedDest.getX(), plannedDest.getY(), plannedMode, plannedFacing,
                  (plannedAir < 0) ? -1 : plannedAir);
        } else {
            client.moveUnit(sel.getId(), plannedDest.getX(), plannedDest.getY(), plannedMode, plannedFacing,
                  (plannedAir < 0) ? -1 : plannedAir, plannedSpecial);
        }
        selectedUnit = -1;
        resetPlan();
        refresh();
    }

    /** Enemies the selected unit could charge / DFA after the planned move [p. 46]. */
    private List<Integer> specialChoices(ASUnit sel) {
        List<Integer> out = new ArrayList<>();
        if ((sel == null) || (plannedDest == null) || (sel.position == null) || sel.aboard()
              || (engine().specialKind(sel, plannedMode) == 0)) {
            return out;
        }
        ASBoard b = game().asBoard();
        int dest = b.index(plannedDest);
        int inches = 2 * b.distance(b.index(sel.position), dest);
        for (ASUnit t : game().getUnits()) {
            if (t.alive() && !t.doomed && t.moved && (t.position != null) && !t.aboard()
                  && (game().sideOf(t) != game().sideOf(sel)) && !engine().specialClaimed(t, sel)
                  && (engine().checkSpecial(sel, dest, plannedMode, inches, t, b.index(t.position), t.mode, t.facing)
                  != null)) {
                out.add(t.getId());
            }
        }
        return out;
    }

    /** "Hunchback will charge Atlas: needs 6+, deals 2; it takes 1 if it hits - click Move". */
    private String specialText(ASUnit sel, int targetId) {
        ASUnit t = game().getUnit(targetId);
        ASBoard b = game().asBoard();
        int dest = b.index(plannedDest);
        int inches = 2 * b.distance(b.index(sel.position), dest);
        AttackInfo info = (t == null) ? null : engine().checkSpecial(sel, dest, plannedMode, inches, t,
              b.index(t.position), t.mode, t.facing);
        if (info == null) {
            return msg("ASClientGUI.movementWhere", sel.name);
        }
        int kind = engine().specialKind(sel, plannedMode);
        return msg("ASClientGUI.movementSpecial", sel.name, ASEngine.specialName(kind), t.name, info.tn(),
              (int) info.damage(), inches, ASEngine.specialSelfDamage(kind, true, sel, t),
              ASEngine.specialSelfDamage(kind, false, sel, t));
    }

    // --- combat ----------------------------------------------------------------------------------

    private AttackInfo attackFor(ASUnit unit, int target, boolean phys) {
        for (AttackInfo info : attackOptions(unit)) {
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

    /** The ammo choice for the order, with the searchlight switch flag. */
    private int ammoUse() {
        return ammoChoice | (lightSwitch ? megamek.common.alphaStrike.play.ASOrder.LIGHT_SWITCH : 0);
    }

    private void sendAttack(boolean holdFire) {
        ASUnit sel = selected();
        if (sel == null) {
            return;
        }
        if (sel.hasSpecial()) {
            client.attack(sel.getId(), sel.specialTargetId(), true, 0, -1, artTarget, // (the declared charge / DFA)
                  stealthSwitch);
            selectedUnit = -1;
            resetPlan();
            refresh();
            return;
        }
        if (plannedBoobyTrap && !holdFire && sel.hasKind(ASUnit.K_BT)) {
            client.boobyTrap(sel.getId());
            selectedUnit = -1;
            resetPlan();
            refresh();
            return;
        }
        AttackInfo info = chosenAttack();
        AttackInfo rearInfo = (rearTargetId >= 0) ? rearFor(sel, rearTargetId) : null;
        if (holdFire || ((info == null) && (rearInfo == null))) {
            client.attack(sel.getId(), -1, false, 0, -1, artTarget, stealthSwitch, !empFires(sel), ammoUse(),
                  tagTarget);
        } else {
            client.attack(sel.getId(), (info == null) ? -1 : info.target(), (info != null) && info.physical(),
                  (info == null) ? 0 : Math.min(overheat, info.maxOv()), (rearInfo == null) ? -1 : rearInfo.target(),
                  artTarget, stealthSwitch, !empFires(sel), ammoUse(), tagTarget);
        }
        selectedUnit = -1;
        resetPlan();
        refresh();
    }

    // --- mouse ---------------------------------------------------------------------------------

    private class Clicks extends BoardViewListenerAdapter {
        @Override
        public void hexMoused(BoardViewEvent b) {
            if ((b.getType() == BoardViewEvent.BOARD_HEX_DOUBLE_CLICKED) && (b.getButton() == MouseEvent.BUTTON1)) {
                Coords dc = b.getCoords();
                SwingUtilities.invokeLater(() -> doubleClicked(dc));
                return;
            }
            if ((b.getType() != BoardViewEvent.BOARD_HEX_CLICKED) || (b.getButton() != MouseEvent.BUTTON1)) {
                return;
            }
            Coords c = b.getCoords();
            SwingUtilities.invokeLater(() -> clicked(c));
        }
    }

    /** Double-click on a unit: its floating unit window. */
    private void doubleClicked(Coords c) {
        if (c == null) {
            return;
        }
        for (ASUnit u : game().getUnits()) {
            if (u.alive() && !u.aboard() && c.equals(u.position)) {
                openUnitWindow(u.getId());
                return;
            }
        }
    }

    /** Opens (or brings to the front) the floating window of this unit. */
    private void openUnitWindow(int unitId) {
        ASUnit u = game().getUnit(unitId);
        if (u == null) {
            return;
        }
        ASUnitWindow w = unitWindows.get(unitId);
        if ((w == null) || !w.isDisplayable()) {
            w = new ASUnitWindow(frame, unitId);
            final ASUnitWindow opened = w;
            w.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosed(java.awt.event.WindowEvent e) {
                    unitWindows.remove(opened.unitId(), opened);
                }
            });
            java.awt.Point at = frame.getLocationOnScreen();
            int k = unitWindows.size();
            w.setLocation(at.x + 260 + 30 * k, at.y + 120 + 30 * k);
            unitWindows.put(unitId, w);
        }
        updateUnitWindow(w);
        w.setVisible(true);
        w.toFront();
    }

    /** Fills a unit window with the unit as it is now. */
    private void updateUnitWindow(ASUnitWindow w) {
        ASUnit u = game().getUnit(w.unitId());
        if (u == null) {
            w.dispose();
            return;
        }
        Player owner = game().getPlayer(u.getOwnerId());
        String title = "<html><b style='font-size:13px'>" + u.name + "</b><br>" + playerName(u.getOwnerId())
              + "<br>" + msg("ASUnitWindow.titleLine", u.skill, u.pv, u.size,
              u.getElement().getASUnitType().toString()) + "</html>";
        w.update(u, megamek.client.ui.clientGUI.boardview.sprite.alphaStrike.ASUnitImages.imageFor(u, owner), title,
              unitWindowHtml(u));
        String ammoTip = ammoTipFor(u);
        w.setAmmo((ammoTip == null) ? "" : msg("ASClientGUI.ammoInfo"), ammoTip);
    }

    /**
     * The unit's specials as on its card. (MegaMek's plain toString() of the specials fails for units with a
     * turret, TUR, because it has no unit to format them for.)
     */
    private static String specialsText(ASUnit u) {
        try {
            return u.getElement().getSpecialAbilities().getSpecialsDisplayString(", ", u.getElement());
        } catch (RuntimeException ex) {
            LOGGER.error(ex, "Specials of " + u.name);
            return "?";
        }
    }

    /** The General tab: numbers, specials and what affects the unit now. */
    private String unitWindowHtml(ASUnit u) {
        StringBuilder sb = new StringBuilder("<html><body style='width:360px'>");
        if (!u.alive() || u.doomed) {
            sb.append("<p style='color:#ff6060'><b>").append(msg("ASUnitWindow.destroyed")).append("</b></p>");
        }
        sb.append(msg("ASUnitWindow.numbers", u.armor, u.fullArmor, u.structure, u.fullStructure,
              u.usesHeat() ? String.valueOf(u.heat) : "-"));
        sb.append("<br>").append(msg("ASClientGUI.status.move", u.groundInches(),
              (u.jumpIn > 0) ? msg("ASClientGUI.status.jump", u.jumpIn) : "", u.tmm));
        sb.append("<br>").append(msg("ASUnitWindow.damage", dmg(u.damageAt(0)), dmg(u.damageAt(1)),
              dmg(u.damageAt(2)), u.ov));
        if ((u.engineHits + u.fcHits + u.mpHits + u.weaponHits) > 0) {
            sb.append("<br>").append(msg("ASClientGUI.status.crits", u.engineHits, u.fcHits, u.mpHits,
                  u.weaponHits));
        }
        if ((u.motiveHits > 0) || (u.stunned > 0)) {
            sb.append("<br>").append(msg("ASClientGUI.status.vehicle", u.motiveHits,
                  (u.stunned > 0) ? msg("ASClientGUI.status.stunned") : ""));
        }
        if (u.isFlyer()) {
            sb.append("<br>").append(u.airborne ? msg("ASClientGUI.status.flying", u.heightAbove)
                  : msg("ASClientGUI.status.landed"));
        }
        // what affects it right now, as tags
        List<String[]> tags = new ArrayList<>();
        if (u.shutdown) {
            tags.add(new String[] { msg("ASUnitWindow.tag.shutdown"), "#c03030" });
        }
        if (u.usesHeat() && (u.heat > 0)) {
            tags.add(new String[] { msg("ASUnitWindow.tag.heat", u.heat), "#c05020" });
        }
        if (u.position != null) {
            ASBoard b = game().asBoard();
            int pos = b.index(u.position);
            for (ASEngine.EcmBubble e : engine().ecmBubbles()) {
                if ((game().sideOf(e.unit()) != game().sideOf(u)) && (b.distance(pos, e.center()) <= e.radius())) {
                    tags.add(new String[] { msg("ASUnitWindow.tag.enemyEcm", e.unit().name), "#7040a0" });
                }
            }
        }
        String c3 = engine().c3Status(u);
        if (!c3.isEmpty()) {
            tags.add(new String[] { c3.replaceAll("<[^>]*>", ""), "#2f6fa8" });
        }
        if (u.narced) {
            tags.add(new String[] { msg("ASUnitWindow.tag.narc"), "#b03080" });
        }
        if (u.painted) {
            tags.add(new String[] { msg("ASUnitWindow.tag.painted"), "#d07000" });
        }
        if (u.empPending > 0) {
            tags.add(new String[] { msg("ASClientGUI.mark.empPending"), "#2080c0" });
        } else if ((u.empTurns > 0) && u.empShut) {
            tags.add(new String[] { msg("ASClientGUI.mark.empShut"), "#2080c0" });
        } else if (u.empTurns > 0) {
            tags.add(new String[] { msg("ASClientGUI.mark.empInterference"), "#2080c0" });
        }
        if (u.haywireTurns > 0) {
            tags.add(new String[] { msg("ASUnitWindow.tag.haywire"), "#2080c0" });
        }
        if (u.hullDown) {
            tags.add(new String[] { msg("ASClientGUI.mark.hullDown"), "#607030" });
        }
        if (u.canSwitchStealth()) {
            tags.add(new String[] { msg(u.stealthOff ? "ASClientGUI.mark.stealthOff" : "ASClientGUI.mark.stealthOn"),
                  "#404040" });
        }
        if (u.bogged) {
            tags.add(new String[] { msg("ASUnitWindow.tag.bogged"), "#6a4a20" });
        }
        if (u.aboard()) {
            tags.add(new String[] { msg("ASUnitWindow.tag.aboard"), "#505050" });
        }
        if (u.spotting()) {
            tags.add(new String[] { msg("ASUnitWindow.tag.spotting"), "#307050" });
        }
        if (u.ammoNow() != 0) {
            tags.add(new String[] { megamek.common.alphaStrike.play.ASAmmo.describe(u.ammoNow()), "#305080" });
        }
        if (u.searchlight && u.lightsOn) {
            tags.add(new String[] { msg("ASUnitWindow.lightsOn"), "#b08a20" });
        }
        sb.append("<p><b>").append(msg("ASUnitWindow.now")).append("</b><br>");
        if (tags.isEmpty()) {
            sb.append(msg("ASUnitWindow.nothing"));
        }
        for (String[] t : tags) {
            sb.append("<span style='background:").append(t[1]).append(";color:white'>&nbsp;").append(t[0])
                  .append("&nbsp;</span> ");
        }
        sb.append("</p><p><b>").append(msg("ASUnitWindow.specials")).append("</b><br>")
              .append(specialsText(u).replace("<", "&lt;")).append("</p>");
        return sb.append("</body></html>").toString();
    }

    /** "3", "0*" or "-" for a damage value. */
    private static String dmg(double d) {
        return (d >= 1) ? String.valueOf((int) d) : ((d > 0) ? "0*" : "-");
    }

    private void clicked(Coords c) {
        if (c == null) {
            return;
        }
        moveNote = null;
        ASUnit here = null;
        for (ASUnit u : game().getUnits()) {
            if (u.alive() && !u.aboard() && c.equals(u.position)) {
                here = u;
            }
        }
        GamePhase phase = game().getPhase();
        ASUnit sel = selected();
        if (phase.isFiring() && artAim && isEligible(sel)) {
            aimArtillery(sel, here, c);
            return;
        }
        if (phase.isFiring() && tagAim && isEligible(sel)) {
            if ((here != null) && (engine().checkTag(sel, here) != null)) {
                tagTarget = here.getId();
                targetNote = null;
            } else if (here != null) {
                targetNote = engine().whyNoTag(sel, here);      // say why (the status line shows it)
            }
            tagAim = false;
            refresh();
            return;
        }
        if (phase.isMovement() && isEligible(sel) && !sel.aboard() && (here != null) && (rideHere(sel, c) != null)) {
            planMoveTo(c);                            // infantry clicked a transport it can get on
            if (plannedDest == null) {
                moveNote = msg("ASEngine.board.tooFar", sel.name, here.name);
                refresh();
            }
            return;
        }
        if (phase.isMovement() && isEligible(sel) && !sel.aboard() && (here != null) && !isEligible(here)
              && (engine().whyCantBoard(here, sel) != null)) {
            moveNote = engine().whyCantBoard(here, sel);   // infantry clicked a transport it can't get on: say why
            refresh();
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
            if (here != null) {
                viewedUnit = -1;                      // clicked the selected unit: show it again
            }
            planMoveTo(c);
            if (here != null) {
                refresh();
            }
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

    /** Artillery: the clicked enemy (if it can be hit directly), else the clicked hex, becomes the target. */
    private void aimArtillery(ASUnit sel, ASUnit here, Coords c) {
        ASBoard b = game().asBoard();
        int[] types = sel.artTypes();
        int key = ASEngine.ART_HEX + b.index(c);
        if ((here != null) && (game().sideOf(here) != game().sideOf(sel)) && (engine().checkArtillery(sel,
              b.index(sel.position), sel.mode, sel.facing, types[0], here.getId()) != null)) {
            key = here.getId();
        }
        artTarget = key;
        artAim = false;
        refresh();
    }

    /** "hex 0812" or the target unit's name. */
    private String artWhere() {
        if (artTarget < ASEngine.ART_HEX) {
            ASUnit t = game().getUnit(artTarget);
            return (t == null) ? "?" : t.name;
        }
        return msg("ASClientGUI.artHex", hexName(game().asBoard().coords(artTarget - ASEngine.ART_HEX)));
    }

    /** The artillery it carries ("2 x Sniper, Thumper"). */
    private static String artNames(ASUnit u) {
        List<String> names = new ArrayList<>();
        int[] types = u.artTypes();
        for (int k = 0; k < types.length; k++) {
            String n = ASMessages.getString("ASEngine.art." + types[k]);
            names.add((u.artCount(k) > 1) ? u.artCount(k) + " x " + n : n);
        }
        return String.join(", ", names);
    }

    /** The area of the first artillery type: 2" (the hex and the hexes next to it) or 6" (2 hexes around). */
    private static String artArea(ASUnit u) {
        int[] types = u.artTypes();
        return msg((ASEngine.ART_TABLE[types[0]][2] >= 2) ? "ASClientGUI.artArea6" : "ASClientGUI.artArea2");
    }

    /** The planned artillery attack for the bottom bar. */
    private String artText(ASUnit sel) {
        int[] types = sel.artTypes();
        ASEngine.ArtInfo info = engine().checkArtillery(sel, game().asBoard().index(sel.position), sel.mode,
              sel.facing, types[0], artTarget);
        if (info == null) {
            return msg("ASClientGUI.artCant", artNames(sel), artWhere());
        }
        int[] row = ASEngine.ART_TABLE[types[0]];
        String dmg = ((row[0] == 1) ? "0*" : String.valueOf(row[0] / 2)) + ((row[1] > 0) ? "/" + (row[1] / 2) : "");
        String spotted = info.indirect() ? msg("ASClientGUI.artSpotted", info.spotter().name) : "";
        return msg("ASClientGUI.artPlanned", artNames(sel), artWhere(), info.tn(),
              Math.round(100 * ASRules.hitChance(info.tn())), dmg, artArea(sel), spotted);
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
            String marks = marks(u);
            return (sp.isBlank() ? "" : msg("ASClientGUI.tip.specials", sp)) + (c3.isEmpty() ? "" : "<br>" + c3)
                  + (marks.isEmpty() ? "" : "<br>" + marks);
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
