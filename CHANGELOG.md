MegaMek Alpha Strike mode - change log
=======================================
Newest first. Rule page numbers are from Alpha Strike: Commander's Edition.
Version numbers: 0.release.big.small - the 2nd number goes up with each GitHub release.


0.7.10.0  (Nov 12, 2026) - transporting infantry (roadmap step 3d): IT# / CAR#, MEC / XMEC
---------------------------------------------------------------------------------------------
- Getting on (p. 38): in its own move, infantry on foot / jump / motorized or battle armor moves next to a
  friendly unit (within 1 level) and spends 2" (1 hex) more to get on. Click the transport's hex: it is lit
  when the infantry can reach it. The transport must be on the ground and not have moved yet this turn.
- Inside: a unit with IT# carries infantry as long as their CAR# add up to no more than its IT# (p. 77).
  Outside (mechanized battle armor, p. 78): MEC battle armor rides an Omni 'Mech or vehicle, XMEC battle armor
  any 'Mech or ground vehicle - one battle armor per unit. XMEC riders cost the carrier 2" of Move.
- Riders go along with the transport, are not on the map (the transport shows "+1", "+2"...), and can't attack
  or be attacked. The unit list says "aboard ...".
- Getting off: in the rider's own move, click a lit hex next to the transport (within 1 level; from a
  VTOL / WiGE in the air only jump-capable infantry), or Stand still to stay aboard. It can't move further
  that turn and has TMM 0, but it can attack. Move the transport first, then the riders, to drop them where
  it went. (The book has them get off at the end of the transport's move; here they do it in their own move.)
- A hit on a unit carrying battle armor outside: 1d6 - on 5-6 the battle armor takes the damage, and what it
  can't take goes on to the carrier (p. 48). An anti-'Mech attack on a unit carrying battle armor +3 (p. 44).
- A transport destroyed: riders inside are lost with it; battle armor riding outside gets clear into the
  nearest free hex (p. 38).
- Deployment: click a placed transport's hex with an infantry unit selected to start the battle aboard.
- The AI engine (as_ai_engine 0.7.0, as_core 0.10.0) plays all of it - its bots get on and off too.
  Checked against the game on 157,560 moves and 51,874 attacks - 0 differences.


0.7.9.1  (Nov 12, 2026) - crit rolls always show in the battle log
-------------------------------------------------------------------
- Every critical hit roll is now written in the log, also when it does nothing ("crit roll on Rifleman
  (rolled 9): no effect"). Before, a roll of 5 or 9 on a 'Mech (no critical hit) left no line, so it looked
  as if no roll was made. The rules didn't change.


0.7.9.0  (Nov 12, 2026) - infantry, battle armor, ProtoMechs (roadmap step 3c), "units can enter buildings"
-------------------------------------------------------------------------------------------------------------
- Conventional infantry, battle armor and ProtoMechs are 1 level tall for line of sight, like vehicles (p. 70),
  and climb at most 1" per 1" moved (2 levels a hex) (p. 34).
- Infantry movement (Movement Cost Table, p. 34): +4" per 1" of level change (2 hexes a level), no extra cost in
  woods (1" less), rough +1, no water. Mechanized infantry (tracked / wheeled / hover) follow those movement
  types' limits; VTOL infantry fly like VTOLs. Infantry with the s code (UMU) walk on land for now.
- ProtoMechs move like small 'Mechs: +2" per 1" of level change (1 hex a level), woods and depth-1 water +1.
- Infantry fire all round (no facing, p. 41), are always hit in the front (p. 48), take no critical hits (p. 49)
  and don't use the attacker "jumped" or "stood still" modifiers (p. 44).
- Battle armor and ProtoMech targets +1 (p. 44). Stealth on battle armor: +1 at Short and Medium, +2 at Long.
- Anti-'Mech attacks (AM, pp. 45-46): infantry with AM next to a unit on the ground (VTOLs and WiGEs only when
  landed) attack it with their Short damage (and HT). +1 to hit, +3 more for conventional infantry. A hit that
  deals damage or heat gets a critical hit roll even with armor left. Combat bottom bar: "Anti-'Mech: ON/off".
- ProtoMechs use their own critical hit column (p. 49): weapon 2, 3, 11, 12; fire control 4; MP 5, 7, 9;
  destroyed 10. Standard and melee physical attacks as 'Mechs. The marked card fills their crit boxes too.
- New optional rule in AS Settings: "Units can enter buildings" (off by default). On: infantry on foot, jump or
  motorized can move into building hexes (no extra cost, p. 72) and be placed there. Infantry inside a building
  can't be attacked directly: attacks aim at the building (immobile target, -4, no other target modifiers) and
  the building takes some of the damage first - light 1, medium 2, heavy 3, hardened 4 (p. 73). No physical
  attacks on them. Off: buildings stay solid terrain for every unit, as before.
  Not yet (step 3f): other units entering buildings, building damage (CF) and collapse.
- The AI engine (as_ai_engine 0.6.0, as_core 0.9.0) plays all of it, also with buildings switched on.
  Checked against the game on 142,474 moves and 56,427 attacks (to-hit and damage) - 0 differences.


0.7.8.0  (Nov 11, 2026) - VTOLs, WiGEs, QuadVees (roadmap step 3b), marked unit cards
--------------------------------------------------------------------------------------
- The card in the corner shows what happened to the unit, like a marked paper card: lost armor and structure
  bubbles crossed out, critical hit boxes filled (vehicle motive boxes too), the heat scale lit, Move / TMM /
  damage struck out with the value now next to them in red, a CREW STUNNED stamp, a big X when destroyed.
- VTOLs (p. 36): they fly. Bottom bar: "Height -" / "Height +" sets the height above the ground at the end of
  the move ("lowest" = just above the woods or roofs there, "land" = 0). 2" per hex flown and 2" per level up or
  down; they can climb over woods and buildings on the way and come back down. Landing only where it's allowed
  (no woods or buildings; water only if amphibious). The map label shows the height (triangle + number).
- WiGEs (p. 36): on the ground they move 2"; taking off costs 4"; in the air they fly 1 level up, around woods
  and buildings, not slowed by water or rough. They stay up only if they move 4" or more, otherwise they land at
  the end - and crash if the ground isn't clear (the status bar warns you). Bottom bar: "In the air: auto /
  stay up / land".
- Crashes (pp. 36, 50): 1 damage (critical hits as normal), immobilized. An airborne VTOL / WiGE whose Move drops
  to 0 crashes in the End Phase.
- Attacks on an airborne VTOL or WiGE: +1 (p. 44). LOS: an airborne unit is its height + 1 level up (p. 71).
- QuadVees (p. 178): "Mode: 'Mech / vehicle" on the bottom bar, free at the start of the move. Vehicle mode moves
  by the tracked / wheeled rules, can't jump, and is vehicle height for line of sight; it is still a 'Mech for
  damage, crits and heat, and never rolls for motive damage.
- Placing units: VTOL height, WiGE in the air or landed and QuadVee mode are chosen for free.
- Support vehicles' fire control (p. 44): +1 with BFC, +2 with neither AFC nor BFC; IndustrialMechs without
  AFC +1.
- The AI engine (as_ai_engine 0.5.0, as_core 0.8.0) plays all of it: VTOLs fly as low as they can over the end
  hex, WiGEs stay up when they can, QuadVees keep their mode. Checked against the game on 193,018 moves and
  18,067 attacks: no differences.


0.7.7.0  (Nov 11, 2026) - ground vehicles (roadmap step 3a), Multiple Damage Rolls
---------------------------------------------------------------------------------
- Combat and support vehicles play by their own rules now:
    * Movement by type (Movement Cost Table, pp. 34-36): tracked units go through woods and rough but not
      water; wheeled units can't enter woods, rough or water; hover units can't enter woods but cross water of
      any depth like clear ground; naval units stay on water. Amphibious (AMP) tracked / wheeled units can
      cross water at +1. Vehicles climb at most 2 levels per hex at +2 per level. The movement envelope on the
      map shows it, and units are only placed where they can be.
    * Vehicles are 1 level tall (they hide behind lower hills); hover / naval units on water are on the surface.
    * Motive Systems Damage (p. 50): every time a vehicle is damaged, 2d6 (+1 wheeled / hover): 9-10 -2" Move
      and -1 TMM, 11 Move and TMM halved, 12+ immobilized.
    * The vehicle column of the critical hit table: crew stunned (no moving or attacking next turn, an immobile
      target), crew killed, engine hit (Move, TMM and damage halved; a 2nd destroys it).
    * No heat scale: HT against a vehicle adds its heat to the damage. Vehicles make no physical attacks.
    * The unit status shows motive hits and a stunned crew.
- AS Settings - Variable Damage (p. 175) is now a choice: off, Multiple Damage Rolls (after a hit 1d6 per point
  of damage, 3+ = 1 point, at least 1; 0* on a 5+) or Multiple Attack Rolls (0* as the normal rule: 4+).
- The AI engine (as_ai_engine 0.4.0, as_core 0.7.0) plays all of this too, including the Variable Damage
  choice; MegaMek and the engine were checked against each other on 156,937 moves and 8,223 attacks with
  vehicles (no differences). A unit destroyed this turn is no target for the AI any more (as in the game).
- Saves from 0.7.5 / 0.7.6 still load.
- Not yet: VTOL / WiGE flying (they move like hover units until step 3b), submarines under water, roads,
  switching targets with Multiple Attack Rolls.


0.7.6.0  (Nov 11, 2026) - optional rules, Load Game during a battle
--------------------------------------------------------------------
- AS Settings has a new "Optional rules" section; each optional rule is switched on or off there
  (and is kept in saves).
- First optional rule: Multiple attack rolls. Instead of one to-hit roll for the whole damage, the
  attacker rolls 2d6 once for every point of damage the attack can deal (overheat, rear and TSM bonus
  points included); every roll that makes the to-hit number deals 1 point. A 0* attack rolls once to
  hit and then deals 1 point on a 5+ (1d6). The battle log shows every roll.
  (The AI bots still plan as if the standard rule were on - the average damage is the same.)
- File - Load Game and Quick Load now work inside the battle window: the battle closes (its server
  too, if you host it) and the other save is loaded.


0.7.5.1  (Nov 11, 2026) - saving and loading through MegaMek's File menu
------------------------------------------------------------------------
- File - Save Game saves the Alpha Strike battle (pick the name and folder; savegames by default, as
  an .asgame file). Quick Save and Save on Server work too.
- Main menu "Load Game" (and File - Load Game, Quick Load) opens .asgame saves as well as MegaMek's
  own saves. The separate "Load Alpha Strike Game" button is gone.
- "Restart battle from deployment" moved to the File menu, and now also works after the battle is
  over (it only worked during the battle before).
- The "Alpha Strike" menu is now called "AI" and holds the "How predictable was I?" reports.
- Saves from 0.7.5.0 (savegames\alphastrike\*.asgame) still load: pick them in Load Game.


0.7.5.0  (Nov 10, 2026) - save, load, restart, "how predictable was I?"
-----------------------------------------------------------------------
- New "Alpha Strike" menu in the game window:
    * Save game... - saves the battle to savegames\alphastrike\<name>.asgame (any time after
      the battle starts, also in the middle of a turn).
    * Restart battle from deployment - same forces and map, everything starts over.
    * How predictable was I? - for each of your moves and attacks this battle: where it ranked
      among everything you could have done by the AI's network (the one AI v3 uses to guess
      your replies), how often you did what it expected, and its biggest surprises. Saved as a
      .txt next to the game record. Needs the AI engine (as_ai_engine.exe 0.3.0).
- New main-menu button "Load Alpha Strike Game": carry on a saved battle where you left it.
  The bots that played in it are started again, playing the same bot types.
- Every battle is recorded (savegames\alphastrike\records\*.asrec): when it ends, when you
  save, and before a restart. The prediction report can open any of them.
- Chat commands for the same things: /assave [name], /asrestart, /asrecord.


0.7.4.0  (Nov 10, 2026) - the AI bots know the new rules
--------------------------------------------------------
- The AI bots (AI v3, AI v2.1, scripted in the AI engine) now plan with the same rules the game
  plays: C3 / C3i / Nova networks and the ECM that cuts them, stealth, mimetic armor, AMS,
  shields, TSM, industrial TSM, critical-resistant, fire resistant, rear-firing weapons and
  turrets. Before, they planned with the 0.4 rules. Needs the new as_ai_engine.exe.
- Checked: for 40 random battlefields full of these units, the game and the AI engine give the
  same to-hit number for all 2,743 possible attacks.


0.7.3.1  (Nov 8, 2026)
----------------------
- The to-hit breakdown shows the target movement modifier in parts: "target TMM +2, target
  jumped +1, target JMPS +1" (and "target running hot -1") instead of one total.


0.7.3  (Nov 8, 2026) - C3 groups, jump TMM, deployment list
------------------------------------------------------------
- C3 Groups window:
    * Each slave in the group has an "under" box: pick which master it links to (for
      example configuration 2 on p. 81: the company master's own slaves next to a lance
      master with its slaves). Without a choice the window still picks for you.
    * Units with two C3 master computers (C3M2, shown "x2") get both: as a lone master they
      run 6 slaves (two networks of 3); as a company master one computer links up to 3
      lance masters and the other runs 3 slaves of its own.
    * Picking a unit that is already in another group now warns you that saving moves it,
      and tells you to use Edit group to add units under it instead.
- Fix: a jumping unit's target modifier was too high for units whose jump differs from their
  ground move (e.g. Wolverine WVR-9W2: +5 instead of +4). Now it is the card's TMM +1 for
  jumping, plus JMPS / minus JMPW (pp. 45, 78). The AI bots use the same rule.
- Deployment: units already on the map are greyed out in the unit lists.


0.7.2  (Nov 8, 2026) - map fix
-------------------------------
- Fix: the battle window could sometimes open with the unit lists but only the grey background
  where the map should be. The window now notices a missing map and shows it, and the server
  sends the map again when deployment starts.


0.7.1  (Nov 8, 2026) - wrecks
-----------------------------
- Destroyed units now show as MegaMek's own wreck pictures (with a scorch mark) from the turn
  after they die, instead of the darkened unit with a red X.
- Wrecks are always drawn under live units, so a unit standing in a wreck's hex is easy to see.
- Units hit this turn still get the red X until the End Phase (they still fire back).


0.7.0  (Nov 8, 2026) - deployment by turns, game settings
--------------------------------------------------------
- Deployment now follows the Alpha Strike set-up rules (p. 30): the map starts empty, a setup
  Initiative roll decides who places first (the loser), then the sides take turns placing one
  unit at a time. Pick a unit from the list on the left, click a lit hex in your zone (the unit
  shows there), turn it if you like, then click Place unit. Round 1 starts when all units are
  placed.
- Deployment zones are now 10" (5 hexes) deep from your home edge, as in the rules.
- New lobby button "AS Settings..." (under C3 Groups):
    * Game length in rounds; 0 = play until one side is destroyed.
    * Turn order for uneven forces: back loaded (standard rules: the bigger side moves 2 at
      a time once it has twice as many units left) or front loaded (the bigger side moves its
      extra units early in the order). Also used for placing units.
  The settings are announced in the lobby chat for everyone.
- The bots place their own units (slowest first, toward the front of their zone, spread out).


0.6.1  (Nov 8, 2026) - code tidy-up (MegaMek coding style)
----------------------------------------------------------
- The code now follows MegaMek's coding style guide: MegaMek's full license header in every
  file, explicit parentheses in conditions, JavaDoc on public methods, LOGGER naming and
  templated log messages, lines no longer than 120 characters.
- All text you see (window, dialogs, battle report) moved to messages.properties, so the mode
  can be translated like the rest of MegaMek.
- No changes to the rules or how the game plays.


0.6.0  (Nov 8, 2026) - cleaner AI bot setup
-------------------------------------------
- The AI bots' code was reorganised: the AI program is found with -Das.engine and its trained
  model file is now called as_ai_model.bin. Other bot kinds can be added from a separate jar
  (add-on bots), without changing the mode itself.
- The source zip now holds only the source, readme, license, change log and build script.
- Chat box tooltip simplified.


0.5.1  (Nov 2, 2026) - rear and turret weapons
----------------------------------------------
- REAR weapons (p. 79): a unit with REAR#/#/# can shoot a target outside its front arc with its
  rear damage, at +1 to hit. It can do that in the same turn as its normal attack, but the normal
  attack loses as much damage as the rear weapons can deal. No overheat or heat on rear attacks.
  In the window, rear targets are tagged "R9+": click one to add the rear attack, then Fire.
- Turrets (p. 80): a unit with TUR(#/#/#) can attack targets outside its front arc using its
  turret damage instead of its normal damage. Turret targets are tagged "8+T".
- AMS on a turret unit also works against attacks from behind.
- The bots use rear weapons too (when there's nothing in front, or the rear shot is the easier
  one and the front attack still keeps some damage).


0.5.0  (Nov 2, 2026) - special abilities, ECM and C3
----------------------------------------------------
New rules
- C3 networks (pp. 80-82): every linked unit attacks with the range modifier of the closest
  linked teammate that can see the target. Damage still uses the attacker's own range, and it
  still needs its own line of sight.
    * Standard C3: a master runs up to 3 units. A company master can run up to 3 lance masters,
      each with its own slaves (12 units max).
    * Boosted C3 (C3BSM/C3BSS): only Angel ECM jams it.
    * C3i: up to 6 units, no master. Nova CEWS: up to 3 units, only enemy Nova jams it.
- ECM, Angel ECM, Watchdog and Nova: 12" (6 hex) jamming bubble. Light ECM: 2" (1 hex).
    * A master inside an enemy bubble takes its whole network down.
    * A unit whose link to its master runs through a bubble is cut off on its own.
- Stealth (STL): +1 to hit it at Medium range, +2 at Long. Its own C3 and ECM don't work.
- Mimetic armor (MAS / LMAS): +3 / +2 to hit it with weapons if it stood still this turn.
- AMS / RAMS: -1 damage (to a minimum of 1) from attackers with IF, SRM or LRM, from the front.
- Shield (SHLD): -1 damage from weapon and physical attacks; +1 to hit on its own weapon attacks.
- TSM: when running hot (heat 1+), +2" Move (heat 1 costs no Move) and +1 physical damage.
- Industrial TSM: +1 physical damage, +2 to hit on physical attacks.
- Critical-resistant (CR): -2 on critical hit rolls.
- Fire resistant (FR): no heat from HT attacks.

New in the lobby
- "C3 Groups..." button (under Load/Save list). Click New group, click the units you want, then
  Save group.
    * If you pick slaves without a master, it says "Must select at least 1 master."
    * Units that no longer fit grey out once the group is full.
    * With 2 or more masters you pick the company master.
    * You can also edit or break up groups.
- These are MegaMek's normal C3 links: they show in the unit list, save with your MUL lists and
  carry into the game.

New on the map
- "Show on map" switches at the top of the game window: ECM areas and C3 links (remembered
  between games).
    * ECM: a tinted halo in the owner's colour (dashed edge = Angel ECM).
    * C3: a solid line = linked, a red dashed line = cut off.
- Tooltips list each unit's special abilities and C3 state.
- Units are always drawn on top of halos, lines and movement hexes.

Not yet
- Indirect fire, TAG/Narc, the C3 emergency master taking over, and switching stealth off.
- The AI bots follow the new rules but don't use C3 or ECM on purpose yet.


0.4.7  (Nov 2, 2026) - deployment and "why can't I shoot?"
----------------------------------------------------------
- New Deployment phase before round 1: click your unit, click a lit hex in your 3-hex strip,
  turn it, then click Done.
- Click an enemy you can't attack and the status bar says why:
    * out of range
    * outside your front arc
    * no line of sight (names the hex in the way)
    * needs more than 12
- A chosen target shows the full to-hit breakdown (skill, TMM, range, woods...). The map
  tooltip shows it too in the Combat Phase.
- Fix: a unit destroyed during the Combat Phase now gets the red X at once and shows
  "destroyed (fires back)" in the list. It can't be picked as a target any more. As the rules
  say, it still shoots back this turn and leaves the map in the End Phase.


0.4.5  (Oct 29, 2026)
---------------------
- Unit pictures turn to face the hex edge they face, instead of an arrow.


0.4.4  (Oct 29, 2026)
---------------------
- Fix: the AS card could show up as a "ghost" picture on the map, and come back at the end of a
  round.


0.4.3  (Oct 29, 2026)
---------------------
- Fix: the map could get stuck at window size, with old pictures left on it until you zoomed.
- Clicking a unit in the side lists scrolls the map to it.
- The AS card only redraws when its unit or its damage changes.


0.4.0 - 0.4.2  (Oct 29, 2026)
-----------------------------
- Unit pictures on the map (MegaMek's 'Mech art in the owner's camo), with name, armor and
  structure pips, and heat.
    * Outline: yellow = selected, cyan = looked at, red = target.
    * Units that already acted are darker.
- Unit lists on the left, one per side: picture, armor/structure, heat, PV, and whether each
  unit has moved / attacked yet. Click one to highlight it on the map and see its AS card.
- Chat box in the game window.
- Light-theme fix for the unit lists.
- Faster AI v3 engine (as_ai_engine.exe) for the bots.


0.3.0  (Oct 29, 2026) - bot choice and Random Army in PV
--------------------------------------------------------
- Add Bot in an Alpha Strike lobby asks which bot plays: AI v3 (strongest), AI v2.1, or the
  scripted bot, and which team.
- Random Army works in PV:
    * PV ranges instead of BV.
    * The unit list shows PV and Alpha Strike movement.
    * "PV Total" instead of "BV Total".


0.2.0  (Oct 28, 2026) - MegaMek's own lobby
-------------------------------------------
- New main-menu entry "Host Alpha Strike Game": the normal MegaMek lobby for teams and lists.
  When everyone clicks Done, the units turn into their Alpha Strike cards and the battle starts.
- The lobby shows the AS card line, skill and PV for every unit.


0.1.0  (Oct 28, 2026) - first playable version
----------------------------------------------
- Alpha Strike on MegaMek's hex maps (1 hex = 2"), two sides, alternating movement and combat,
  standard damage, overheat, criticals, heat, 15 turns (most strength left wins on time).
- Woods +1 to hit (3 woods hexes block line of sight), partial cover +1.
- Special abilities: CASE, CASE II, ENE, OVL, MEL, BAR, ARM, HT, JMPS/JMPW.
