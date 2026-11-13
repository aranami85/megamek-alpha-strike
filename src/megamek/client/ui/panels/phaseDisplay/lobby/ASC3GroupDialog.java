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
package megamek.client.ui.panels.phaseDisplay.lobby;

import megamek.common.alphaStrike.ASMessages;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import megamek.common.Player;
import megamek.common.equipment.Mounted;
import megamek.common.equipment.WeaponType;
import megamek.common.game.Game;
import megamek.common.units.Entity;
import megamek.common.util.C3Util;

/**
 * "C3 Groups" in the lobby: build a C3 network by clicking units instead of the right-click menus.
 * <p>
 * Click <b>New group</b>, then click the units to add. The window keeps the group legal as you go (Alpha Strike:
 * Commander's Edition pp. 80-82, same as MegaMek's own C3 rules):
 * <ul>
 * <li>standard / boosted C3: at least one master. Each master computer runs up to 3 units, so a unit with two
 * (C3M2, "x2") can run two lances of slaves. With two or more masters, one is the company master: its first computer
 * links up to 3 lance masters, any other computer runs its own slaves (configurations 1-4 on p. 81).</li>
 * <li>Each slave's row has a "under" box to pick which master it links to (otherwise the window picks).</li>
 * <li>C3i: up to 6 C3i units, no master. Nova CEWS: up to 3 Nova units.</li>
 * </ul>
 * Units that can't be added any more are greyed out. The links are MegaMek's normal C3 links, so they show in the
 * unit list, are saved in MUL files, and carry over into the Alpha Strike game.
 */
public class ASC3GroupDialog extends JDialog {

    private enum Kind {
        NONE, MASTER, SLAVE, C3I, NOVA;

        /** "C3 master", "C3i"... for the window. */
        String label() {
            return msg("ASC3GroupDialog.kind." + name());
        }

        boolean nonHierarchic() {
            return (this == C3I) || (this == NOVA);
        }
    }

    private record Group(Entity root, List<Entity> members, Kind kind) { }

    private static final int MAX_NETWORK = 16;
    private static final int MAX_LANCES = 3;

    private final ChatLounge lounge;
    private final JComboBox<String> playerBox = new JComboBox<>();
    private final List<Player> players = new ArrayList<>();
    private final DefaultListModel<Group> groupModel = new DefaultListModel<>();
    private final JList<Group> groupList = new JList<>(groupModel);
    private final JPanel unitRows = new JPanel();
    private final JLabel message = new JLabel(" ");
    private final JLabel preview = new JLabel();
    private final JComboBox<String> topBox = new JComboBox<>();
    private final JButton newButton = new JButton(msg("ASC3GroupDialog.newGroup"));
    private final JButton editButton = new JButton(msg("ASC3GroupDialog.editGroup"));
    private final JButton breakButton = new JButton(msg("ASC3GroupDialog.breakUp"));
    private final JButton saveButton = new JButton(msg("ASC3GroupDialog.saveGroup"));
    private final JButton cancelButton = new JButton(msg("ASC3GroupDialog.cancel"));
    private final List<Entity> picked = new ArrayList<>();
    private final Map<Entity, Entity> chosenMaster = new java.util.HashMap<>();
    private Group editing;
    private final List<Entity> topChoices = new ArrayList<>();
    private boolean building;
    private boolean updatingTop;
    private Entity top;

    /** The C3 Groups window for the lobby's units of the local player and local bots. */
    public ASC3GroupDialog(JFrame owner, ChatLounge lounge) {
        super(owner, msg("ASC3GroupDialog.title"), true);
        this.lounge = lounge;
        for (Player p : game().getPlayersList()) {
            boolean hasC3Units = game().getEntitiesVector().stream()
                  .anyMatch(e -> (e.getOwnerId() == p.getId()) && (kind(e) != Kind.NONE));
            if (lounge.lobbyActions.isSelfOrLocalBot(p) && hasC3Units) {
                players.add(p);
                playerBox.addItem(p.getName());
            }
        }
        JPanel north = new JPanel(new FlowLayout(FlowLayout.LEFT));
        north.add(new JLabel(msg("ASC3GroupDialog.unitsOf")));
        north.add(playerBox);
        playerBox.addActionListener(e -> {
            stopBuilding();
            reload();
        });

        // left: the groups there are
        groupList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        groupList.setCellRenderer((list, g, index, selected, focus) -> {
            JLabel l = new JLabel("<html>" + groupHtml(g, index + 1) + "</html>");
            l.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
            l.setOpaque(true);
            l.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
            l.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
            return l;
        });
        groupList.addListSelectionListener(e -> updateButtons());
        JPanel left = new JPanel(new BorderLayout());
        left.setBorder(BorderFactory.createTitledBorder(msg("ASC3GroupDialog.groups")));
        left.add(new JScrollPane(groupList), BorderLayout.CENTER);
        JPanel leftButtons = new JPanel(new GridLayout(1, 3, 4, 4));
        leftButtons.add(newButton);
        leftButtons.add(editButton);
        leftButtons.add(breakButton);
        left.add(leftButtons, BorderLayout.SOUTH);
        left.setPreferredSize(new Dimension(380, 420));

        // right: click units to build a group
        unitRows.setLayout(new BoxLayout(unitRows, BoxLayout.Y_AXIS));
        JPanel right = new JPanel(new BorderLayout());
        right.setBorder(BorderFactory.createTitledBorder(msg("ASC3GroupDialog.unitsWithC3")));
        right.add(new JScrollPane(unitRows), BorderLayout.CENTER);
        JPanel rightSouth = new JPanel();
        rightSouth.setLayout(new BoxLayout(rightSouth, BoxLayout.Y_AXIS));
        JPanel topRow = new JPanel(new FlowLayout(FlowLayout.LEFT));
        topRow.add(new JLabel(msg("ASC3GroupDialog.companyMaster")));
        topRow.add(topBox);
        topBox.addActionListener(e -> {
            if (!updatingTop && (topBox.getSelectedIndex() >= 0) && (topBox.getSelectedIndex() < topChoices.size())) {
                top = topChoices.get(topBox.getSelectedIndex());
                refreshRows();
            }
        });
        topRow.setAlignmentX(LEFT_ALIGNMENT);
        preview.setAlignmentX(LEFT_ALIGNMENT);
        message.setAlignmentX(LEFT_ALIGNMENT);
        rightSouth.add(topRow);
        preview.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        rightSouth.add(preview);
        message.setForeground(new Color(220, 50, 50));
        message.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        rightSouth.add(message);
        JPanel rightButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        rightButtons.add(cancelButton);
        rightButtons.add(saveButton);
        rightButtons.setAlignmentX(LEFT_ALIGNMENT);
        rightSouth.add(rightButtons);
        right.add(rightSouth, BorderLayout.SOUTH);
        right.setPreferredSize(new Dimension(620, 460));

        newButton.addActionListener(e -> startBuilding(null));
        editButton.addActionListener(e -> {
            if (groupList.getSelectedValue() != null) {
                startBuilding(groupList.getSelectedValue());
            }
        });
        breakButton.addActionListener(e -> breakUp(groupList.getSelectedValue()));
        saveButton.addActionListener(e -> save());
        cancelButton.addActionListener(e -> stopBuilding());

        JButton close = new JButton(msg("ASC3GroupDialog.close"));
        close.addActionListener(e -> setVisible(false));
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        south.add(new JLabel(msg("ASC3GroupDialog.tip")));
        south.add(close);

        getContentPane().setLayout(new BorderLayout());
        getContentPane().add(north, BorderLayout.NORTH);
        getContentPane().add(left, BorderLayout.WEST);
        getContentPane().add(right, BorderLayout.CENTER);
        getContentPane().add(south, BorderLayout.SOUTH);
        reload();
        pack();
        setLocationRelativeTo(owner);
    }

    /** Text from the Alpha Strike messages.properties. */
    private static String msg(String key, Object... args) {
        return (args.length == 0) ? ASMessages.getString(key) : ASMessages.getString(key, args);
    }

    // --- data ------------------------------------------------------------------------------------------------

    private Game game() {
        return lounge.game();
    }

    private Player player() {
        int i = playerBox.getSelectedIndex();
        return ((i >= 0) && (i < players.size())) ? players.get(i) : null;
    }

    private static Kind kind(Entity e) {
        if (e.hasNovaCEWS()) {
            return Kind.NOVA;
        } else if (e.hasC3i()) {
            return Kind.C3I;
        } else if (e.hasC3M()) {
            return Kind.MASTER;
        } else if (e.hasC3S()) {
            return Kind.SLAVE;
        }
        return Kind.NONE;
    }

    private List<Entity> myC3Units() {
        Player p = player();
        List<Entity> out = new ArrayList<>();
        if (p == null) {
            return out;
        }
        for (Entity e : game().getEntitiesVector()) {
            if ((e.getOwnerId() == p.getId()) && (kind(e) != Kind.NONE)) {
                out.add(e);
            }
        }
        out.sort(Comparator.comparing((Entity e) -> kind(e).ordinal()).thenComparing(Entity::getShortName));
        return out;
    }

    /** The top of a standard C3 chain (the company / lance master). */
    private static Entity rootOf(Entity e) {
        Entity r = e;
        for (int k = 0; k < MAX_NETWORK; k++) {
            Entity m = r.getC3Master();
            if ((m == null) || m.equals(r)) {
                break;
            }
            r = m;
        }
        return r;
    }

    /** The C3 groups of the chosen player as they are in the lobby right now. */
    private List<Group> currentGroups() {
        Map<String, List<Entity>> byKey = new LinkedHashMap<>();
        Map<String, Entity> roots = new LinkedHashMap<>();
        for (Entity e : myC3Units()) {
            Kind k = kind(e);
            String key;
            Entity root;
            if (k.nonHierarchic()) {
                key = "nh:" + e.getC3NetId();
                root = null;
            } else {
                root = rootOf(e);
                key = "c3:" + root.getId();
            }
            byKey.computeIfAbsent(key, x -> new ArrayList<>()).add(e);
            if (root != null) {
                roots.put(key, root);
            }
        }
        List<Group> out = new ArrayList<>();
        for (var en : byKey.entrySet()) {
            if (en.getValue().size() >= 2) {
                Entity first = en.getValue().get(0);
                out.add(new Group(roots.get(en.getKey()), en.getValue(), kind(first).nonHierarchic() ? kind(first)
                      : Kind.MASTER));
            }
        }
        return out;
    }

    private int groupNumberOf(Entity e, List<Group> groups) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).members().contains(e)) {
                return i + 1;
            }
        }
        return 0;
    }

    // --- the group being built -------------------------------------------------------------------------------

    private Kind pickedKind() {
        for (Entity e : picked) {
            Kind k = kind(e);
            if (k.nonHierarchic()) {
                return k;
            }
        }
        return picked.isEmpty() ? Kind.NONE : Kind.MASTER;
    }

    private long count(List<Entity> list, Kind k) {
        return list.stream().filter(e -> kind(e) == k).count();
    }

    /**
     * How many C3 master computers a unit carries (C3M2 = 2...). Each one runs up to 3 other units.
     *
     * @param e the unit
     *
     * @return 1 or more for a master, 0 for other units
     */
    static int computers(Entity e) {
        if (kind(e) != Kind.MASTER) {
            return 0;
        }
        int n = 0;
        for (Mounted<?> m : e.getEquipment()) {
            if (m.getType().hasFlag(WeaponType.F_C3M) || m.getType().hasFlag(WeaponType.F_C3MBS)) {
                n++;
            }
        }
        return Math.max(n, e.hasC3MM() ? 2 : 1);
    }

    /** The company master of the picked masters: the chosen one, or the one with the most computers. */
    private Entity company(List<Entity> masters) {
        if ((top != null) && masters.contains(top)) {
            return top;
        }
        return masters.stream().max(Comparator.comparingInt(ASC3GroupDialog::computers)).orElse(null);
    }

    /**
     * How many slaves a master can take in this group: a lone master 3 per computer; the company master 3 per
     * computer after its first (that one links the lance masters); a lance master 3 per computer.
     */
    private static int slaveRoom(Entity master, Entity company, boolean hasLances) {
        int c = computers(master);
        return 3 * (((master == company) && hasLances) ? (c - 1) : c);
    }

    /** Can these masters (the first entry of `company` decides) hold this many slaves? */
    private static boolean fits(List<Entity> masters, Entity company, long slaves) {
        if (masters.isEmpty()) {
            return slaves == 0;
        }
        if (masters.size() - 1 > MAX_LANCES) {
            return false;
        }
        boolean hasLances = masters.size() > 1;
        long room = masters.stream().mapToLong(m -> slaveRoom(m, company, hasLances)).sum();
        return (slaves <= room) && (masters.size() + slaves <= MAX_NETWORK);
    }

    /** Could the masters hold the slaves, if more of the player's free masters were added (best ones first)? */
    private boolean fitsWithSpare(List<Entity> masters, long slaves, List<Entity> spare) {
        List<Entity> trial = new ArrayList<>(masters);
        List<Entity> sorted = new ArrayList<>(spare);
        sorted.sort(Comparator.comparingInt(ASC3GroupDialog::computers).reversed());
        for (int k = 0; k <= sorted.size(); k++) {
            if (k > 0) {
                trial.add(sorted.get(k - 1));
            }
            if (!trial.isEmpty()) {
                Entity company = trial.stream().max(Comparator.comparingInt(ASC3GroupDialog::computers)).get();
                if (fits(trial, ((top != null) && trial.contains(top)) ? top : company, slaves)) {
                    return true;
                }
            }
        }
        return trial.isEmpty() && (slaves == 0);
    }

    /** May this unit still be added to the group being built? */
    private boolean canAdd(Entity e) {
        if (picked.contains(e)) {
            return true;
        }
        Kind k = kind(e);
        Kind current = pickedKind();
        if (current == Kind.NONE) {
            return true;
        }
        if (current.nonHierarchic()) {
            return (k == current) && (picked.size() < ((current == Kind.NOVA) ? 3 : 6));
        }
        if (k.nonHierarchic()) {
            return false;
        }
        List<Entity> masters = new ArrayList<>(picked.stream().filter(u -> kind(u) == Kind.MASTER).toList());
        if (k == Kind.MASTER) {
            masters.add(e);
        }
        long slaves = count(picked, Kind.SLAVE) + ((k == Kind.SLAVE) ? 1 : 0);
        List<Entity> spare = myC3Units().stream().filter(u -> !picked.contains(u) && (u != e)
              && (kind(u) == Kind.MASTER)).toList();
        return fitsWithSpare(masters, slaves, spare);
    }

    /**
     * Lance masters (the masters under the company master) and which slaves go to which master: the master picked in
     * the slave's "under" box if it has room, otherwise the lance master with the fewest slaves, then the company
     * master.
     */
    private Map<Entity, List<Entity>> structure() {
        Map<Entity, List<Entity>> tree = new LinkedHashMap<>();
        List<Entity> masters = picked.stream().filter(e -> kind(e) == Kind.MASTER).toList();
        if (masters.isEmpty()) {
            return tree;
        }
        Entity company = company(masters);
        tree.put(company, new ArrayList<>());
        List<Entity> lances = masters.stream().filter(m -> m != company).toList();
        boolean hasLances = !lances.isEmpty();
        Map<Entity, Integer> slaveCount = new java.util.HashMap<>();
        for (Entity m : lances) {
            tree.get(company).add(m);
            tree.put(m, new ArrayList<>());
        }
        List<Entity> slaves = picked.stream().filter(e -> kind(e) == Kind.SLAVE).toList();
        List<Entity> unplaced = new ArrayList<>();
        for (Entity s : slaves) {
            Entity want = chosenMaster.get(s);
            if ((want != null) && tree.containsKey(want)
                  && (slaveCount.getOrDefault(want, 0) < slaveRoom(want, company, hasLances))) {
                tree.get(want).add(s);
                slaveCount.merge(want, 1, Integer::sum);
            } else {
                unplaced.add(s);
            }
        }
        for (Entity s : unplaced) {
            Entity best = null;
            for (Entity m : lances) {
                int n = slaveCount.getOrDefault(m, 0);
                if ((n < slaveRoom(m, company, true)) && ((best == null) || (n < slaveCount.getOrDefault(best, 0)))) {
                    best = m;
                }
            }
            if ((best == null) && (slaveCount.getOrDefault(company, 0) < slaveRoom(company, company, hasLances))) {
                best = company;
            }
            if (best != null) {
                tree.get(best).add(s);
                slaveCount.merge(best, 1, Integer::sum);
            }
        }
        return tree;
    }

    /** The master a slave ends up under in the group being built (null if none has room). */
    private Entity masterOf(Entity slave, Map<Entity, List<Entity>> tree) {
        for (var en : tree.entrySet()) {
            if (en.getValue().contains(slave)) {
                return en.getKey();
            }
        }
        return null;
    }

    // --- window --------------------------------------------------------------------------------------------

    private void reload() {
        groupModel.clear();
        currentGroups().forEach(groupModel::addElement);
        refreshRows();
    }

    private void refreshRows() {
        unitRows.removeAll();
        List<Group> groups = currentGroups();
        List<Entity> units = myC3Units();
        Map<Entity, List<Entity>> tree = structure();
        if (units.isEmpty()) {
            unitRows.add(new JLabel(msg("ASC3GroupDialog.noC3Units")));
        }
        for (Entity e : units) {
            int g = groupNumberOf(e, groups);
            boolean in = picked.contains(e);
            String role = kind(e).label() + (e.hasBoostedC3() ? msg("ASC3GroupDialog.boosted") : "")
                  + ((computers(e) > 1) ? msg("ASC3GroupDialog.computers", String.valueOf(computers(e))) : "");
            String where = "";
            if (g > 0) {
                where = msg((building && !in) ? "ASC3GroupDialog.inGroupMove" : "ASC3GroupDialog.inGroup", g);
            }
            JCheckBox box = new JCheckBox(msg("ASC3GroupDialog.unitRow", e.getShortName(), role, where), in);
            box.setEnabled(building && canAdd(e));
            box.addActionListener(ev -> {
                if (box.isSelected()) {
                    picked.add(e);
                } else {
                    picked.remove(e);
                    chosenMaster.remove(e);
                    if (e == top) {
                        top = null;
                    }
                }
                refreshRows();
            });
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            row.setAlignmentX(LEFT_ALIGNMENT);
            row.add(box);
            if (building && in && (kind(e) == Kind.SLAVE) && (tree.size() > 1)) {
                row.add(underBox(e, tree));
            }
            unitRows.add(row);
        }
        // company master choice
        updatingTop = true;
        topBox.removeAllItems();
        topChoices.clear();
        List<Entity> masters = picked.stream().filter(e -> kind(e) == Kind.MASTER).toList();
        if ((top != null) && !masters.contains(top)) {
            top = null;
        }
        if ((top == null) && !masters.isEmpty()) {
            top = company(masters);
        }
        for (Entity m : masters) {
            topChoices.add(m);
            topBox.addItem(m.getShortName());
        }
        if (top != null) {
            topBox.setSelectedIndex(topChoices.indexOf(top));
        }
        topBox.setEnabled(building && (masters.size() >= 2));
        updatingTop = false;
        preview.setText(building ? "<html>" + previewHtml() + "</html>" : " ");
        String text = building ? problem() : null;
        if (building && (text == null)) {
            text = moveWarning(groups);
        }
        message.setText((text == null) ? " " : "<html>" + text + "</html>");
        updateButtons();
        unitRows.revalidate();
        unitRows.repaint();
    }

    /** What's wrong with the group being built (null = it can be saved). */
    private String problem() {
        Kind k = pickedKind();
        long m = count(picked, Kind.MASTER);
        long s = count(picked, Kind.SLAVE);
        if (!k.nonHierarchic() && (s > 0) && (m == 0)) {
            return msg("ASC3GroupDialog.needMaster");
        }
        if (picked.size() < 2) {
            return msg("ASC3GroupDialog.needTwo");
        }
        if (k.nonHierarchic()) {
            return null;
        }
        List<Entity> masters = picked.stream().filter(e -> kind(e) == Kind.MASTER).toList();
        if (masters.size() - 1 > MAX_LANCES) {
            return msg("ASC3GroupDialog.tooManyMasters");
        }
        if (!fits(masters, company(masters), s)) {
            return msg((m > 1) ? "ASC3GroupDialog.tooManySlavesN" : "ASC3GroupDialog.tooManySlaves1", m);
        }
        return null;
    }

    /** A note when the group takes a master or slave away from another group (null if it doesn't). */
    private String moveWarning(List<Group> groups) {
        for (Entity e : picked) {
            int g = groupNumberOf(e, groups);
            if ((g > 0) && ((editing == null) || !editing.members().contains(e))) {
                return msg("ASC3GroupDialog.movesFrom", e.getShortName(), String.valueOf(g));
            }
        }
        return null;
    }

    /** The "under" box of a slave row: which master of the group it links to. */
    private JComboBox<String> underBox(Entity slave, Map<Entity, List<Entity>> tree) {
        List<Entity> masters = new ArrayList<>(tree.keySet());
        JComboBox<String> combo = new JComboBox<>();
        for (Entity m : masters) {
            combo.addItem(msg("ASC3GroupDialog.under", m.getShortName()));
        }
        Entity now = masterOf(slave, tree);
        if (now != null) {
            combo.setSelectedIndex(masters.indexOf(now));
        } else {
            combo.setSelectedIndex(-1);
        }
        combo.addActionListener(ev -> {
            int i = combo.getSelectedIndex();
            if ((i >= 0) && (masters.get(i) != now)) {
                chosenMaster.put(slave, masters.get(i));
                SwingUtilities.invokeLater(this::refreshRows);
            }
        });
        return combo;
    }

    private String previewHtml() {
        Kind k = pickedKind();
        if (picked.isEmpty()) {
            return msg("ASC3GroupDialog.clickUnits");
        }
        if (k.nonHierarchic()) {
            int max = (k == Kind.NOVA) ? 3 : 6;
            return msg("ASC3GroupDialog.nhNetwork", k.label(), picked.size(), max);
        }
        long m = count(picked, Kind.MASTER);
        List<Entity> masterList = picked.stream().filter(e -> kind(e) == Kind.MASTER).toList();
        Entity companyMaster = company(masterList);
        long cap = m + masterList.stream().mapToLong(x -> slaveRoom(x, companyMaster, m > 1)).sum();
        StringBuilder sb = new StringBuilder(msg("ASC3GroupDialog.count", picked.size(), cap));
        Map<Entity, List<Entity>> tree = structure();
        if (!tree.isEmpty()) {
            Entity company = tree.keySet().iterator().next();
            sb.append("<br>").append(company.getShortName()).append(msg((m > 1) ? "ASC3GroupDialog.companyMasterTag"
                  : "ASC3GroupDialog.masterTag"));
            for (Entity child : tree.get(company)) {
                sb.append("<br>&nbsp;&nbsp;- ").append(child.getShortName());
                if (tree.containsKey(child)) {
                    sb.append(msg("ASC3GroupDialog.lanceMasterTag"));
                    for (Entity s : tree.get(child)) {
                        sb.append("<br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;- ").append(s.getShortName());
                    }
                }
            }
        }
        return sb.toString();
    }

    private String groupHtml(Group g, int number) {
        StringBuilder sb = new StringBuilder(msg("ASC3GroupDialog.groupTitle", number));
        if (g.kind().nonHierarchic()) {
            sb.append(msg("ASC3GroupDialog.groupKind", g.kind().label(), g.members().size()));
            g.members().forEach(e -> sb.append("<br>&nbsp;&nbsp;").append(e.getShortName()));
            return sb.toString();
        }
        sb.append(msg("ASC3GroupDialog.groupKind", "C3", g.members().size())).append("<br>")
              .append(g.root().getShortName())
              .append(msg(g.root().isC3CompanyCommander() ? "ASC3GroupDialog.companyMasterTag"
              : "ASC3GroupDialog.masterTag"));
        appendChildren(sb, g, g.root(), 1);
        return sb.toString();
    }

    private void appendChildren(StringBuilder sb, Group g, Entity master, int depth) {
        for (Entity e : g.members()) {
            Entity m = e.getC3Master();
            if ((e != master) && master.equals(m) && (depth < 4)) {
                sb.append("<br>").append("&nbsp;&nbsp;&nbsp;&nbsp;".repeat(depth)).append("- ")
                      .append(e.getShortName()).append((kind(e) == Kind.MASTER)
                      ? msg("ASC3GroupDialog.lanceMasterTag") : "");
                appendChildren(sb, g, e, depth + 1);
            }
        }
    }

    private void updateButtons() {
        boolean editable = !lounge.localPlayer().isDone();
        newButton.setEnabled(!building && editable && !myC3Units().isEmpty());
        editButton.setEnabled(!building && editable && (groupList.getSelectedValue() != null));
        breakButton.setEnabled(!building && editable && (groupList.getSelectedValue() != null));
        saveButton.setEnabled(building);
        cancelButton.setEnabled(building);
        groupList.setEnabled(!building);
        playerBox.setEnabled(!building);
    }

    private void startBuilding(Group group) {
        building = true;
        editing = group;
        picked.clear();
        chosenMaster.clear();
        top = null;
        if (group != null) {
            picked.addAll(group.members());
            top = group.root();
            for (Entity e : group.members()) {
                if ((kind(e) == Kind.SLAVE) && (e.getC3Master() != null)) {
                    chosenMaster.put(e, e.getC3Master());      // keep the links it has now
                }
            }
        }
        refreshRows();
    }

    private void stopBuilding() {
        building = false;
        editing = null;
        chosenMaster.clear();
        picked.clear();
        top = null;
        refreshRows();
    }

    // --- changing the lobby ----------------------------------------------------------------------------------

    private void save() {
        String why = problem();
        if (why != null) {
            message.setText(why);
            return;
        }
        Set<Entity> changed = new HashSet<>(C3Util.disconnectFromNetwork(game(), new ArrayList<>(picked)));
        changed.addAll(picked);
        Kind k = pickedKind();
        if (k.nonHierarchic()) {
            try {
                C3Util.joinNh(game(), new ArrayList<>(picked), picked.get(0).getId(), false);
            } catch (Exception ex) {
                message.setText(msg("ASC3GroupDialog.refused", ex.getClass().getSimpleName()));
                return;
            }
        } else {
            Map<Entity, List<Entity>> tree = structure();
            Entity company = tree.keySet().iterator().next();
            boolean isCompany = tree.size() > 1;            // has lance masters under it
            company.setC3Master(isCompany ? company.getId() : Entity.NONE, true);
            for (Entity child : tree.get(company)) {
                if (kind(child) == Kind.MASTER) {
                    child.setC3Master(company, true);     // a lance master under the company master
                }
            }
            for (Entity child : tree.get(company)) {
                if (kind(child) != Kind.MASTER) {
                    child.setC3Master(company, true);     // a slave on one of the company master's other computers
                }
            }
            for (var en : tree.entrySet()) {
                if (en.getKey() != company) {
                    for (Entity s : en.getValue()) {
                        s.setC3Master(en.getKey(), true);
                    }
                }
            }
        }
        // (MegaMek may re-link other units while doing this: send all of this player's C3 units)
        changed.addAll(myC3Units());
        lounge.lobbyActions.sendUpdates(changed);
        stopBuilding();
        reload();
    }

    private void breakUp(Group g) {
        if (g == null) {
            return;
        }
        Set<Entity> changed = new HashSet<>(C3Util.disconnectFromNetwork(game(), new ArrayList<>(g.members())));
        changed.addAll(g.members());
        lounge.lobbyActions.sendUpdates(changed);
        reload();
    }
}
