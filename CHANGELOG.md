MegaMek Alpha Strike mode - change log
=======================================
Newest first. Rule page numbers are from Alpha Strike: Commander's Edition.
Version numbers: 0.R.S.F - R = roadmap step and GitHub release (7 = the ground unit types), S = part of
that step (step 7.9 = 0.7.9.x), F = fixes. The build first called 0.8.1.0 is 0.7.11.0.


0.9.3.0  (Nov 27, 2026) - step 9.3: fire and smoke, planted fields (pp. 60, 166-167)
--------------------------------------------------------------------------------
- New optional rule "Smoke and fire" (AS Settings, Battlefield tab; off by default).
- Fires start from inferno ammo (automatically), artillery landing on an area, missed indirect attacks (+1)
  and attacks on units inside buildings: 2d6 against the Fire Tables (woods 6/9, jungle 7/10, buildings 9/10,
  heavy industrial and magma 4/6, rough 12, clear 11; water and pavement don't burn), modified for terrain,
  atmosphere, temperature, wind, rain and snow (HT -2). Burning hexes show MegaMek's fire on the map.
- In each End Phase: smoke rises over every fire and drifts downwind 2" per wind force (at most 6"); smoke not
  over a fire dissipates (2d6 + wind, 10+) and is gone 2 turns after its fire; fires spread into the 3 hexes
  downwind (+1 to the roll); fires burn out after 1D6 turns in snow, ice, mud, swamp or tundra, when what
  burns is gone (Terrain Factor: woods 20, jungle 25, tundra 21, planted fields 9 - 2 a turn, then the hex is
  rough; buildings lose 2 CF a turn), or after 1 turn when there is nothing to burn.
- Area attacks of 4 or more damage put fires out.
- Smoke on the line of fire: light +1, heavy +2 to hit (heavy from inferno, ultra woods, heavy / hardened
  buildings). Shown in the to-hit breakdown.
- Going through fire: 'Mechs +1 heat in the End Phase, other units 1 damage; fire resistant (FR) units ignore
  it.
- The wind direction is rolled with 1D6 at the start (p. 63) and shown in the battle box with the number of
  fires.
- Planted fields (with special terrain on): +1 for every 4" (2 hexes) in between, 12" (6 hexes) block line of
  sight, +1 more against infantry standing in them.
- Not in yet: setting fires on purpose, infantry fire fighting, fires jumping over terrain that can't burn,
  smoke moving wholesale when the wind changes.


0.9.2.0  (Nov 27, 2026) - AS Settings in tabs; battlefield conditions picked there
------------------------------------------------------------------------------
- AS Settings now has three tabs: Game (game length, uneven forces, variable damage), Weapons and abilities
  (alternate munitions, the optional special abilities) and Battlefield.
- Battlefield tab:
  - Units can enter buildings (moved here).
  - Special terrain: on / off. Off (the default, as in tournaments) means only the basic terrain: mud, swamp,
    snow, ice, sand, tundra, magma... hexes count as rough, as before 0.9.1, and jungle as woods.
  - Smoke and fire: the switch is there but greyed out until it is in (step 9.3).
  - A drop-down for each condition: light, precipitation, fog, blowing sand, wind (force 0-4 and tornadoes),
    gravity, temperature, atmosphere, EMI. The first choice has no effect on the game; any of them can be
    Random, rolled when the battle starts and listed in the lobby chat. The wind uses the Prevailing Winds
    Table with the atmosphere modifier (tornadoes on the Tornado Force Rating Table, p. 63); the rulebook has
    no tables for the others, so they use a 2d6 table that mostly gives "no effect" (never a vacuum).
  - Earthquakes: off, random (2d6 = 12 in an End Phase starts one next turn) or in a chosen round.
  - Variable winds.
- The conditions are no longer taken from MegaMek's Planetary Conditions window.
- Lobby saves keep the Battlefield settings.


0.9.1.0  (Nov 27, 2026) - step 9.1: special terrain and bogging down (pp. 56-60)
------------------------------------------------------------------------------
- The MegaMek map's special terrain now follows the Alpha Strike rules (Additional Terrain Movement Cost Table,
  p. 59): mud, deep snow, ice and liquid magma +1" per inch, jungle +2", ultra rough / rubble +2" (Large
  'Mechs +1"), swamp +1" for 'Mechs / ProtoMechs and +2" for others, sand +1" for infantry and wheeled units
  without DUN, heavy industrial +1" for 'Mechs, tundra and magma crust +0". Thin snow no longer costs extra
  (Alpha Strike only has deep snow).
- Units that can't go there are kept out: deep snow - wheeled; jungle - all vehicles; magma crust - infantry and
  wheeled; liquid magma - everything but 'Mechs; ultra rough - wheeled.
- Bogging down: when a unit starts its move in, enters or goes on through mud, swamp, tundra, deep snow or magma
  (wheeled without DUN: sand too) it rolls 2d6 against its Skill (+1 tundra, crust, deep snow, mud; -1 quad
  'Mechs). On a miss it stops there, stuck: attacks against it ignore its TMM, and it rolls to get out at the
  start of each turn (one stuck after a jump can jump out). Hover, WiGE and flying VTOLs never get stuck.
- Swamp: a unit that gets stuck turns it into quicksand on a 12. Quicksand: always stuck; failing to get out
  sinks it 2" each End Phase until it is deeper than it is tall - then it is gone.
- Ice over water is crossed as ground (+1"); under 'Mechs, ProtoMechs and tracked / wheeled units it breaks on a
  6 (1D6 for each ice hex; only where it ends when jumping or standing): the unit falls in (1 damage; vehicles
  and infantry are lost) and the hex stays water.
- Magma crust breaks on 6+ (a jump landing +2) and becomes liquid magma; 'Mechs on crust or in magma get +1 heat
  in the End Phase; a 'Mech in liquid magma with no armor left takes damage; other units there are destroyed.
- Deep snow: an overheating 'Mech sheds 1 extra heat. Hazardous liquid: 1 damage for each hex entered and when a
  turn starts in it, doubled for units that aren't BattleMechs and have no SEAL.
- Heavy industrial terrain blocks line of sight and gives +1 to hit like woods.
- The unit window shows "bogged down"; the status line says when the selected unit is stuck.
- Moves through special terrain follow the cheapest route to the hex you click.
- Not in yet: planted fields, smoke and fire, heavy industrial explosions; jungle counts as woods for to-hit.


0.9.0.0  (Nov 27, 2026) - step 9.0: environmental conditions (pp. 58-63)
-------------------------------------------------------------------------
- Set the battlefield conditions in MegaMek's own Planetary Conditions window in the lobby; when the battle
  starts they become the Alpha Strike conditions. They are listed in the lobby chat, in the battle box on the
  map (top right) and in the to-hit breakdown ("conditions +N").
- Darkness: dusk / dawn +1, night (full moon) +2, moonless +3, pitch black +4 to hit. BattleMechs and units with
  a searchlight (SRCH) ignore it. At night SRCH units get a "Searchlight: off / on" button in the Combat Phase
  (it switches in the End Phase); a lit searchlight lights up everything within 2" (1 hex), itself included,
  and attacks against lit units ignore darkness.
- Weather: rain +1 (downpour +2), snow / hail / sleet +1 (ice storm or heavy snow in a strong gale = blizzard
  +2), heavy fog +1, blowing sand +2.
- Wind: force 3 +1 and force 4 +2 to hit (tornado +2 / +3 instead); infantry lose Move (foot infantry 2" in a
  light gale ... conventional infantry 4" in a strong gale); infantry left with no Move may move 2" or attack,
  not both; storm winds hurt conventional infantry outside buildings every turn.
- Gravity: Move and jump divided by the G rating (rounded, at least 1"); using the extra Move of low gravity a
  third turn in a row costs an MP hit.
- Extreme cold: 'Mechs shed 1 extra heat. Extreme heat: overheating costs 1 extra heat, vehicles -2" Move.
  Conventional infantry take 1 damage every 5th turn in either.
- Atmosphere: in a vacuum or trace atmosphere, units that can't operate there are left out (non-'Mechs without
  SOA / SEAL, units with EE, VTOL / WiGE / hover) and damaged units check for a hull breach (8+ / 10+ =
  critical hit roll). Thin atmosphere: VTOL / WiGE / hover -4"; thick +2".
- EMI: +2 to weapon attacks (not conventional infantry), ECM range doubled.
- AS Settings, new "Environment" options: Earthquakes (2d6 = 12 in an End Phase: an earthquake next turn,
  +strength/2 to hit, 1 damage to every ground unit on 8+, fissures on 12), Random wind (rolled on the
  Prevailing Winds Table when the battle starts) and Variable winds (rolled again every End Phase).
- Fixed: the clients' copy of the rules now also gets the optional special abilities and alternate ammo
  settings.
- Not in yet: special terrain (mud, swamp, snow, ice, magma... - step 9.1), smoke and fire, local EMI or
  tornadoes. The AI bots (AI v2.1 / v3) don't plan around the conditions yet; the scripted bot and the game
  itself use them.


0.8.7.6  (Nov 27, 2026) - unit display and unit picture tweaks
----------------------------------------------------------------
- The Unit Display now opens when the battle starts and stays open, including in the end-of-round report; a
  single click on a unit (map or unit pictures) shows it there. (Double-click still opens an extra window.)
- Unit pictures on the map start a little lower (below the board's top edge) and have MegaMek's dark grey frame.


0.8.7.5  (Nov 27, 2026) - fixes: TAG, unit pictures
---------------------------------------------------
- TAG: units whose own weapons do no damage at that range (e.g. Strider SR1-OM, Gulltoppr OmniMonitor B) could
  never paint a target - clicking the enemy just switched TAG off again. TAG is its own attack and now works
  for them. When TAG can't paint the unit you clicked, the status line says why (beyond Medium range - Short
  for light TAG -, outside the front arc, no line of sight, sprinted, or one of yours).
- Unit pictures on the map: smaller, no background (the map shows through), a thin frame like MegaMek's unit
  overview, armor (green / yellow / red) and structure bars on top, a heat bar on the right, and the model
  name. Destroyed units stay in the list, crossed out in amber; units that already acted are dimmed.


0.8.7.4  (Nov 27, 2026) - fixes for the new game window
---------------------------------------------------------
- Fixed an "uncaught exception" error whenever the Unit Display showed a unit with a turret (TUR), e.g. Goliath,
  Sarath or many vehicles. It also stopped the rest of the window updating, which is why the unit pictures
  only appeared after the first unit was placed. Each window now updates on its own, so one problem can't
  stop the others.
- The unit pictures now float over the left edge of the map, like MegaMek's unit overview, with no panel,
  border or scroll bar around them (the mouse wheel scrolls them when there are more than fit). The key and
  chat boxes move right to make room.
- Clicking your selected unit again in the Movement Phase brings it back into the Unit Display after you looked
  at another unit.
- The Round Report opens when the battle starts and stays open until you close it (it is no longer hidden
  at each phase change).
- Saves made in an Alpha Strike lobby (File - Save Game in the unit list screen) now load back into an Alpha
  Strike lobby, with the AS Settings (game length, turn order, optional rules) and alternate ammo. Before,
  they opened as a Total Warfare game. (Lobby saves made with older versions don't have this - save them again.)


0.8.7.3  (Nov 27, 2026) - new look, part 3: the game window laid out like MegaMek's own (roadmap step 8.7)
------------------------------------------------------------------------------------------------------
- The Alpha Strike game window now has the layout of MegaMek 0.51.01's Total Warfare game window: the map fills
  the window, with MegaMek's phase bar at the bottom (two rows of skinned buttons, the phase's main action -
  Move, Fire, Place, Done - in the big button on the right, the status line under them). Ctrl+Enter presses it.
- The fixed side panel (card, unit status, log, chat), the unit list on the left and the "Show on map" row at
  the top are gone. Instead, floating windows switched in MegaMek's View menu (and shown automatically per
  phase as set in Client Settings, like in a normal game; positions and sizes are remembered):
  - Unit Display: the unit window (General tab + AS Card tab) for the unit you selected or clicked. The "Ammo"
    note with the alternate-ammo tooltip is in its header now.
  - Round Report: the battle log, with the whole chat on its second tab.
  - Minimap: as before (it now follows View - Minimap instead of its own switch).
  - Force Display: the unit list (every unit in the battle) in its own window.
  - Unit Overview: shows / hides the unit picture strip at the right edge of the map.
- Boxes on the map, drawn like MegaMek's: top right the battle box (round, phase, whose turn, map size,
  optional rules in use - View - Planetary Conditions switches it); top left keys and clicks for the phase
  (Ctrl+K or View - Keyboard Shortcuts); bottom left the last chat messages and game notes.
- Chat: press Enter on the map to write a line (Enter sends, Esc closes).
- Keys like MegaMek's: Tab next unit, Space centre on the selected unit, Esc clear the plan, Ctrl+Enter main
  action. View menu zoom, hex numbers and isometric work too.
- ECM areas, C3 links, range brackets and the chat box are View menu items now (under Unit Overview).
- Range brackets are off by default (switch them on in View - Range brackets).


0.8.7.2  (Nov 27, 2026) - fix: artillery and other Advanced units missing from the unit list
---------------------------------------------------------------------------------------
- In an Alpha Strike lobby, "Add a combat unit" now lists units of every rules level. Before, MegaMek's
  Total Warfare "tech level" game option (Standard by default) hid all Advanced units - e.g. every artillery
  vehicle (Mobile Long Tom, Thumper / Sniper artillery) - so searching for them or filtering for ARTLT found
  nothing. Alpha Strike doesn't use those rules levels; narrow the list with Era and Faction (and the Canon
  filter) instead. The rules-level list is greyed out in Alpha Strike lobbies.
- MegaMek 0.51.01's Battlefield Support Asset rows are left out of that list in Alpha Strike lobbies (they aren't
  units on the map; battlefield support comes with roadmap step 10).


0.8.7.1  (Nov 26, 2026) - new look, part 2: minimap and battle GIF (roadmap step 8.7)
---------------------------------------------------------------------------------
- Minimap: tick "Minimap" in Show on map for a small floating window with the whole battlefield (MegaMek's
  minimap terrain) and every unit as a marker in its owner's colour - L / M / H / A for 'Mechs by size, V vehicle,
  I infantry, B battle armor, P ProtoMek, F VTOL / WiGE - with a tick for its facing; destroyed units are faded.
  Click it to move the big map there. Remembered like the other switches.
- Battle GIF: a minimap picture is taken after deployment and after every Movement and Combat Phase, with lines
  showing where units moved. When the battle ends you are asked whether to save it as an animated GIF and where
  (default name combat_summary_<date and time>.gif). MegaMek's own setting "never record game summary GIFs"
  switches it off.


0.8.7.0  (Nov 26, 2026) - new look, part 1: unit windows, unit strip, range brackets (roadmap step 8.7)
------------------------------------------------------------------------------------------------------
- Floating unit windows (like MegaMek 0.51.01's unit display): double-click a unit on the map, in the unit list
  or in the new unit strip - or click "Window" next to the unit's status under its card. Several can be open at
  once and they follow the game. "General" tab: picture, skill / PV / size / type, armor, structure and heat as
  pips, Move / TMM, damage, crits, and colored tags for what affects it right now (shut down, heat, in enemy ECM,
  C3 network, Narc beacon, painted by TAG, taser / TSEMP / magnetic pulse, haywire, hull down, stealth, aboard,
  spotting, alternate ammo), then its specials. "AS Card" tab: its card with damage and crits marked.
- Unit strip down the right edge of the map: your units' pictures with armor (blue) and structure (orange) bars.
  Click = select, double-click = unit window. The selected unit is framed; units that already acted are dimmed.
- "Range brackets" in Show on map (next to ECM and C3): the selected unit's Short (green), Medium (yellow) and
  Long (red) range from where it stands - or, while planning a move, from where it would end it. While aiming
  artillery it shows where the artillery can reach (orange). Remembered like the other switches.


0.8.6.0  (Nov 26, 2026) - for MegaMek 0.51.01 (roadmap step 8.6)
---------------------------------------------------------------
- The Alpha Strike mode now runs on MegaMek 0.51.01 (the November 2026 Core release) and no longer on 0.51.0.
  The MegaMek files it changes (lobby, main menu, unit selector, Random Army...) were merged with 0.51.01's
  versions, so 0.51.01's own lobby improvements are kept.
- C3: the old "C3 Groups..." window is gone; use MegaMek 0.51.01's C3 Network Manager button in the lobby (it
  appears when C3 units are in the lobby). Its networks carry over into the Alpha Strike battle as before.
- Building MegaMek-AS.jar from an older MegaMek now stops with a clear message instead of starting a broken game.
- No rules change, no AI engine change.


0.8.5.4  (Nov 25, 2026) - TAG painting, Copperhead / homing rounds, semi-guided LRMs (roadmap step 8.5)
-----------------------------------------------------------------------------------------------------
- TAG painting (p. 47): in the Combat Phase a unit with TAG (Short / Medium) or LTAG (Short) gets a "TAG: off"
  button. Click it, then an enemy: the TAG makes an extra attack roll (like a weapon attack) along with the unit's
  attack. "G8+" on the map = the roll needed. A hit paints the target for the rest of the turn ("TAG" in the unit
  list). Fire (or Hold fire) sends it.
- New alternate ammo: Copperhead (Long Tom, Sniper, Thumper) and homing Arrow IV. Fire the artillery as usual
  with the ammo picked; the round comes down at the end of the Combat Phase on an enemy painted by your TAG
  within 42" of where it was aimed (the aimed unit if it is painted, otherwise the nearest painted one): 4+ to
  hit, no modifiers, no area, no scatter. Damage: Copperhead 3 / 2 / 1 (Long Tom / Sniper / Thumper), homing
  Arrow IV its normal damage. Nothing painted = it misses.
- New LRM ammo: semi-guided - +1 damage against a painted target (LRM only: -2 to hit), also with indirect fire
  (LRM only: the LRM's Long damage instead of the IF damage, -2 to hit). The TAG has to paint before the LRMs fire.
- Cluster artillery fixed: the extra ring takes half the normal damage, rounded down (Long Tom: 2 / 1).
- "Ammo" (blue, left of the unit's name under its card): mouse over it to see the alternate ammo the unit carries
  and what each does. The "Ammo: ..." button's tooltip explains the ammo picked for this attack.
- The bots still use standard ammo and don't paint with TAG. No AI engine change (no build_as_core.bat needed).


0.8.5.3  (Nov 25, 2026) - alternate munitions (roadmap step 8.5)
---------------------------------------------------------------
- New optional rule in AS Settings: "Alternate munitions" (pp. 143-151, off by default). With it on, the lobby's
  "Alternate Ammo" button (greyed out while the rule is off) opens a window listing your units that can use
  alternate ammo, with a box for each of their AC, LRM, SRM, Narc and artillery specials: pick the ammo each one
  carries. Infantry and battle armor can't use alternate ammo.
- In the Combat Phase an "Ammo: ..." button cycles through standard ammo and each loaded ammo, for AC / LRM / SRM
  ammo also "... (AC only)" etc. = an attack with only that special (its damage, no overheating, no HT, nothing
  else fires). The to-hit numbers and damage on the map change with the choice.
- AC: armor-piercing (+1 to hit, AC -1, 2d6 10+ = a critical hit roll), precision (+1 damage vs Move 10"+;
  AC only: -2 to hit), flechette (+AC vs conventional infantry, -half the AC vs others), flak (a near miss on an
  airborne VTOL / WiGE still deals the AC damage).
- LRM / SRM: heat-seeking (+1 vs an overheating unit; alone -2 to hit), magnetic pulse (no damage, +1 to the
  target's attacks next turn), dead-fire (+1 damage, one range band shorter), Listen-Kill (-1 to hit),
  anti-TSM (-1 damage; TSMX / TSI units +2 and a critical hit roll); LRM swarm / swarm-I (a miss goes on to a
  random unit within 2"); SRM inferno (the SRM damage becomes heat, at most 2 a turn), tandem-charge (2d6 10+ =
  a critical hit roll on 'Mechs, ProtoMechs and vehicles; -1 vs infantry). Narc beacon bonus doesn't add to
  alternate missiles. Ablative armor (ABA) stops the armor-piercing / tandem-charge critical hit chance.
- Narc pods instead of beacons: explosive (1 damage for every 2 pods that hit), iNarc haywire (+1 to the target's
  attacks and no spotting for indirect fire next turn).
- Artillery: cluster (6" area, or 2" more; damage -1, half that in the extra ring) and flechette (double damage
  to conventional infantry, none to other units).
- Not in yet: tracer (needs darkness), semi-guided and Copperhead (need TAG designation), smoke, Thunder, mine
  clearance, illumination, Inferno IV (need smoke / fire / minefields), iNarc ECM pods, IATM ammo.
- The bots always use standard ammo, so the AI engine is unchanged (no build_as_core.bat needed).


0.8.5.2  (Nov 23, 2026) - fire or hold tasers / TSEMP (roadmap step 8.5)
---------------------------------------------------------------------
- In the Combat Phase a unit with tasers or TSEMPs gets a "Tasers / TSEMP: fire" button on the bottom bar, like the
  artillery one. Click it to switch to "hold": the unit makes its weapon attack but keeps its tasers / TSEMPs for
  later. Units with only limited shots (BTAS#, TSEMP-O#) start on "hold" and the button shows how many are left;
  'Mech tasers and TSEMP# start on "fire". The "E" in the attack tag only shows when they will fire.
- The bots still always fire them. No AI engine change (no need to run build_as_core.bat).


0.8.5.1  (Nov 23, 2026) - tasers, TSEMP, booby traps (roadmap step 8.5)
---------------------------------------------------------------------
- Tasers and TSEMPs (MTAS#, BTAS#, TSEMP#, TSEMP-O#; pp. 90-91) fire on their own along with the unit's weapon attack
  (front arc, not indirect fire), at the same target and the same roll needed: tasers at Short range, TSEMPs up to
  Medium. 'Mech tasers and TSEMP# fire every turn; battle armor tasers (BTAS#) and one-shot TSEMPs (TSEMP-O#) only
  as many times as the number says for the whole game.
- A hit makes a second 2d6 roll: 8+ shuts the target down, otherwise it suffers interference (+1 to all its
  attacks). Taser: -2 for a battle armor taser, -2 on a 'Mech, +2 on battle armor. TSEMP: -1 on a 'Mech, -2 on a
  Large unit, +2 on a support vehicle. The effect starts in the End Phase and lasts through the next turn.
  Conventional infantry ignore both; Large units and ablative armor (ABA) ignore tasers.
- "E" in the attack tag on the map = your tasers / TSEMPs will fire at that target. "EMP" (blue) next to a unit in
  the list = it is hit by one; its tooltip says shut down or interference.
- Booby traps (BT, p. 84): in the Combat Phase a unit with BT gets "Booby trap: no" on the bottom bar. Click it
  ("Booby trap: BLOW UP"), then Fire: the unit destroys itself and every unit on the ground in its hex and the
  hexes next to it (yours too) takes Size x half its Move in damage. The bots never do this.
- AS Settings: "Tasers, TSEMP and booby traps" can be switched off (on by default).
- The AI engine (as_ai_engine 0.16.0, as_core 0.19.0) plays tasers and TSEMPs the same way (checked: 126,964 attacks
  against the game, and identical Python / Rust games). Run build_as_core.bat.


0.8.5.0  (Nov 22, 2026) - optional special abilities in AS Settings, special armor, coolant (roadmap step 8.5)
--------------------------------------------------------------------------------------------------------
- AS Settings has a new list "Optional special abilities (pp. 82-91)". The book calls these optional ("use them
  if all players agree"), so each group can be switched off; all are on by default:
    * Artillery and TAG (ARTX, TAG, LTAG)        * Narc beacons (SNARC, CNARC, INARC)
    * C3 emergency master (C3EM)                 * Special armor and re-engineered lasers (new, below)
    * Coolant (RHS, ECS) and HarJel II / III (new, below)
  Switched off, units simply don't use that ability (their card still lists it).
- Special armor (p. 84-88):
    * Reflective (RFA): energy-weapon units (ENE) do half damage, other weapon attacks -1 (at least 1), but
      physical attacks, artillery and flak do double; HT heat on it is halved; critical hit rolls +2 (13+ =
      engine hit). Re-engineered lasers (REL) ignore its damage reduction.
    * Reactive (RCA): artillery and flak do half; units with IF / LRM / SRM do less (minus half their LRM / SRM
      value at that range, at least 1).
    * Ballistic-reinforced (BRA): units with AC / IATM / IF / LRM / SRM do half damage.
    * Impact-resistant (IRA): physical attacks (and its own charge / DFA damage) -1 (at least 1); critical hit
      rolls +1 (13 = engine hit).
    * Re-engineered lasers (REL) also make critical-resistant (CR) only -1 instead of -2.
  The battle log shows the change ("reflective armor: 5 damage becomes 4"), the attack tooltip says what the
  target's armor will do.
- Coolant (p. 88), automatic in the End Phase: radical heat sinks (RHS) take 1 heat off when hot (1d6: a 1 uses
  them up instead); RISC emergency coolant (ECS) takes 2 off when the unit would shut down (1d6: a 1 uses it up
  and causes an engine hit).
- HarJel II / III (BHJ2 / BHJ3, p. 84): a unit with armor left gets 1 / 2 armor back in the End Phase.
- The AI engine (as_ai_engine 0.15.0, as_core 0.18.0) plays all of these the same way (checked: the Python and
  Rust games are identical, 201 armor changes and 89 coolant rolls in the test games). Run build_as_core.bat.
- Not in yet: tasers / TSEMP / booby traps (8.5.1), alternate munitions (8.5.2); probes, recon, searchlights,
  drones and mines need hidden units, darkness and minefields (steps 9 and 10).


0.8.4.3  (Nov 21, 2026) - hull down (roadmap step 8.4)
-----------------------------------------------------
- Hull down (p. 38): 'Mechs, ProtoMechs, infantry and tracked / wheeled vehicles can duck into a hull down
  position. In the Movement Phase pick a ground move (or Stand still), click "Hull down: off" so it says
  "Hull down: try (2x, 7+)", then Move. After the move the unit spends 4" (infantry and quad 'Mechs 2") per try
  and rolls 2d6: 7+ works, 5+ in woods / rough / water / buildings or next to a change in height. It keeps
  trying while it has Move left. It counts as a ground move.
- While hull down: attacks on it are +1 (not from behind it), it is half as tall for line of sight ('Mechs 1
  level), its own attacks are weaker ('Mechs -1 damage, at least 0*; infantry and ProtoMechs half; vehicles
  can only fire their turret), and to move it first spends 4" (2") to get up, with no jumping. Stand still keeps
  it down. "HD" on the map and in the unit list; the tooltips show the modifiers.
- The AI engine (as_ai_engine 0.14.0, as_core 0.17.0) knows hull-down units: checked against the game on 134,809
  attacks and 151,235 moves with 1,901 hull-down units - 0 differences. Run build_as_core.bat.
- The bots don't go hull down yet (they play against hull-down units correctly).


0.8.4.2  (Nov 21, 2026) - fixes: riders follow their transport on screen, HT heat shown
-----------------------------------------------------------------------------------
- Battle armor (or infantry) set up aboard a transport now moves with it on your screen too. Before, the server
  moved the riders but your copy kept them where the transport started, so their move choices (getting off)
  showed around the old hex until you sent them an order.
- HT heat is now in the battle log: a hit with HT (also anti-'Mech attacks, e.g. Salamander HT2) says "X gets 2
  heat (HT) - it goes on its heat scale in the End Phase", and the End Phase says "X takes 2 heat from HT
  attacks". The attack tooltip shows "HT: +2 heat on a hit" (or "+2 damage" on units without a heat scale,
  "no heat" on fire-resistant ones). The heat itself worked before; it just wasn't shown until the End Phase.


0.8.4.1  (Nov 21, 2026) - Narc marks and special-ability tags
------------------------------------------------------------
- A unit with a Narc beacon on it shows a pink "N" next to its name in the unit lists and at the lower left of
  its picture on the map.
- Combat Phase tags on the map get letters for the special abilities that apply to that attack:
    W  = torpedoes add their damage (both units in water)
    F  = flak: a miss by 2 or less still hurts this VTOL / WiGE
    N  = your Narc beacon fires at this target too
    +1 = the Narc beacon on it gives this attack +1 damage
  (Example: "7+ +1", "8+W", "9+N".) Turret "T", indirect "i", rear "R9+" and artillery "A9+" stay as before.
- The attack tooltip says why a narced target gives no +1: a friendly ECM covers it, or your unit has no IF / LRM
  / SRM special on its card (the Narc bonus goes by the card, not the TW weapons: most Cataphracts carry no LRM
  special in Alpha Strike).


0.8.4.0  (Nov 21, 2026) - Narc, flak, torpedoes, stealth on / off, C3 emergency master (roadmap step 8.4)
---------------------------------------------------------------------------------------------------------
- Narc / iNarc beacons (SNARC, CNARC, INARC, p. 78): after a unit's normal weapon attack (front arc, not
  indirect), it fires its beacon(s) at the same target with the same to-hit number, if the target is in range
  (CNARC Short, SNARC / iNarc up to Medium). The beacon does no damage, but from then on the target takes
  +1 damage from indirect fire and from attacks by units with IF, LRM or SRM - unless a friendly ECM covers it.
  Shown as "Narc beacon on it" in the unit's tooltip and status.
- Flak (FLK, p. 78): a weapon attack that misses an airborne VTOL or WiGE by 2 or less still deals the FLK
  damage at that range. The attack tooltip says when flak can do this.
- Torpedoes (TOR, p. 79): when the attacker and the target are both in water (or on its surface - hover and
  naval units, a WiGE flying low over it), the TOR damage is added to the normal attack. The tooltip shows
  "torpedoes +N damage".
- Stealth on / off (STL, p. 79): a unit with stealth jams its own ECM and C3. In the Combat Phase the bottom
  bar has "Stealth: on" for 'Mechs and vehicles with STL; click it ("Stealth: on -> off in the End Phase") and
  the switch happens in the End Phase. With stealth off the unit loses the to-hit bonus but its ECM and C3
  work. Click it again in a later turn to switch it back on. (Battle armor stealth is always on.)
- C3 emergency master (C3EM, p. 81): it works as a slave until its network's master can't be reached
  (destroyed, shut down or cut off by ECM). Then, in the End Phase, it takes over as the master for the next
  2 turns and burns out after that (it leaves the network for good). The unit's C3 line says "emergency
  master running" / "burnt out".
- The AI engine (as_ai_engine 0.13.0, as_core 0.16.0) knows all of these: checked against the game on 148,492
  attacks (66 with torpedoes, 2,521 at units with stealth off) - 0 differences. Run build_as_core.bat.
- The bots fire their Narcs and use flak and torpedoes; they keep stealth on.
- Not yet: hull down (next, 8.4.1). Alternate ammo (LRM / SRM / AC / IATM, Narc pods) and probes are
  optional rules in the book - they come with the optional special abilities (8.5+).


0.8.3.0  (Nov 15, 2026) - artillery and TAG (roadmap step 8.3)
--------------------------------------------------------------
- Artillery (ARTX-#, p. 47): units with artillery make an extra artillery attack each turn, besides their
  normal (or physical) attack. In the Combat Phase click "Artillery: off" on the bottom bar, then click an
  enemy or any hex on the map; Fire (or Hold fire) sends it with the unit's other attack.
  On the map "A9+" shows the roll needed for artillery at that enemy ("A9+i": at its hex, fired indirectly).
- To hit: skill, your movement, heat, fire control, +4 (artillery cannons: the normal range modifier, and they
  only reach Medium / Long), +1 for the area of effect; at a unit also its movement and cover. A hex you can't
  see can be shelled through a spotter (+1); a spotter with TAG within 24" (LTAG 6") gives -1.
- Every unit in the area takes the damage - friend or foe: 2" = the hex and the hexes next to it, 6" (Long Tom,
  big cruise missiles) = 2 hexes around with less damage in the outer ring. A miss scatters 1d6 hexes
  (cannons 1d6") in a random direction.
- Each artillery piece fires separately (ART-S2 = two shots), all at the same target.
- The bots fire artillery where they expect the most damage on enemies, staying clear of their own units.
- The AI engine (as_ai_engine 0.12.0, as_core 0.15.0) knows artillery: checked against the game on 23,697
  artillery attacks (16,223 indirect) and 122,652 attacks in all - 0 differences. Run build_as_core.bat.
- Not in: off-map artillery (step 10), homing / other artillery ammo, counter-battery fire, flak.


0.8.2.1  (Nov 15, 2026) - unit selector: tournament packets, faction and era, ability codes
---------------------------------------------------------------------------------------------
- Unit window (Add a Combat Unit...): new Era and Faction lists, like the RAT Generator. With a faction picked
  the list only shows units that faction has in that era (MegaMek's availability data - the Faction
  Availability tab; close to the Master Unit List, but check MUL for a tournament). With only an era picked,
  units built after the era are hidden.
- Advanced Search, Alpha Strike tab:
    * "Upload Tournament Packet...": pick the packet PDF. Its list-building rules are read (era, force PV,
      most units, skill range, smallest unit PV, unit types allowed, no experimental units, banned special
      abilities, plus the force rules as notes) and shown in a window to check and correct. After OK the unit
      list only shows units the packet allows, and the era is used in the unit window. "Packet rules..."
      opens the window again; "Clear Packet" switches it off.
    * "Special Abilities": one field instead of two lists. Type letter codes separated by commas: HT, ECM,
      DRO (a unit must have all of them). A "-" in front leaves units out: -ECM. Numbers and # don't matter
      (IF2 = IF), ART or ARTX = any artillery, C3 = any C3. Unknown codes are named next to the field.
- The packet is read without AI (a keyword reader); force-wide limits (total PV, copies, heat...) are shown,
  not checked.


0.8.2.0  (Nov 15, 2026) - indirect fire (roadmap step 8.2, part 1)
-------------------------------------------------------------------
- Indirect fire (pp. 41, 78): a unit with IF# can attack a target it can't see (in range and in its front arc)
  when a friendly unit sees it within 42". That unit is the spotter; the best one is picked for you. The attack
  does the IF damage instead of the unit's normal damage.
- On the map the target shows "8+i". The to-hit window says "indirect fire (IF 1) needs 8+" and lists the
  modifiers: the attacker's movement and range, the target's movement, woods / partial cover between the
  spotter and the target, +1 for indirect fire, +1 if the spotter already attacked this turn.
- A spotter spots one target per turn (for any number of indirect attacks on it), and its own weapon attacks
  that turn are +1 ("you are spotting for indirect fire").
- No spotter: the window says so ("no friendly unit can spot it for indirect fire").
- The bots use indirect fire too. The AI engine (as_ai_engine 0.11.0, as_core 0.14.0) knows it: checked
  against the game on 92,644 attacks (27,288 of them indirect) and 168,725 moves - 0 differences. Run
  build_as_core.bat. The trained AI networks don't need retraining.


0.8.1.0  (Nov 15, 2026) - charge and death from above (roadmap step 8.1)
------------------------------------------------------------------------
- Charge and death from above (p. 46). In the Movement Phase, move a 'Mech or ground vehicle next to an enemy
  that has already moved: a button on the bottom bar ("charge: no") cycles through the enemies you can charge
  (a ground move) or DFA (a jump, 'Mechs only). The bar shows the roll needed, the damage, and what your unit
  takes. Once you click Move it can't be called off; in the Combat Phase the unit makes that attack instead of
  any other ("click Fire").
- Damage: inches moved x Size / 8, rounded normally (DFA +1). Inches moved = 2" per hex in a straight line from
  where the unit started.
- To hit: skill +1 + the target's movement modifier. Charge: woods / partial cover count, at most 1 level up or
  down. DFA: +2 for jumping, no terrain modifiers; not against units in the air.
- The attacker takes: a charge that hits, 1 if the target is Size 3 or more; a DFA its own Size if it hits,
  Size + 1 if it misses. A DFA that hits always rolls once for a critical hit.
- One charge or DFA per target per turn. Infantry, ProtoMechs and flying units can't make them.
- The bots charge / DFA when it pays better than shooting.
- The AI engine (as_ai_engine 0.10.0, as_core 0.13.0) knows the new attacks. Checked against the game on
  167,759 moves and 53,653 attacks (1,160 charges / DFAs) - 0 differences. Run build_as_core.bat.


0.7.12.2  (Nov 15, 2026) - fix: loading a saved battle could show no map
---------------------------------------------------------------------------
- When you and a bot reconnected to a loaded battle at the same moment, the server could lose the packets for
  one of you: no map (just the background), and a crash ("ArrayIndexOutOfBoundsException") when the next
  round started. Sending is now done one connection at a time, and once everyone is back every player gets the
  map, rules, units and log again.
- The game window no longer crashes if it has no map yet.
- A map that changes during the battle (a building damaged or collapsing) is now always read again on the
  players' screens.


0.7.12.1  (Nov 15, 2026) - fix: the optional rules didn't reach the players' screens
------------------------------------------------------------------------------------
- The server now sends the battle's rules to every player. Before, only the server knew which optional rules
  were on, so with "Units can enter buildings" on your screen still showed buildings as solid: they weren't lit
  and couldn't be clicked. (The rules themselves were applied; only the screen was wrong.)
- Getting on a transport: click a friendly unit your infantry can't get on and the bottom bar now says why -
  for example "Daishi (Dire Wolf) D has already moved this turn - infantry must get on before the transport
  moves", "can only ride outside an OmniMech or Omni vehicle (MEC)", "is in the air", "has no room left", or
  "can't reach ... this turn".


0.7.12.0  (Nov 15, 2026) - buildings and bridges (roadmap step 7.12)
--------------------------------------------------------------------
With the optional rule "Units can enter buildings" (AS Settings, off by default):
- All ground units on legs, tracks, wheels or hover can move into buildings (pp. 72-73) - not Large units.
  Extra cost: light 1", medium 2", heavy 3", hardened 4" (per hex); ProtoMechs +1", infantry nothing extra.
  Jumping into a building works too.
- A unit other than infantry moving in does 2 damage to the building's construction factor (CF). If its Size is
  bigger than the building type (light 1, medium 2, heavy 3, hardened 4) the building collapses under it.
- A unit inside takes less damage: the building absorbs 0 / 1 / 2 / 3 of each hit (light / medium / heavy /
  hardened; infantry 1 / 2 / 3 / 4, and still -4 to hit as before). What it absorbs comes off its CF. The to-hit
  window says "inside a building (it takes N of the damage)".
- Building CF on the Alpha Strike scale: MegaMek's CF / 10 (rounded up), or 2 / 3 / 4 / 16 when the map has none.
- Collapse (p. 74): at CF 0, or under a unit too heavy for it. Infantry inside are lost; other units take
  damage (light: 1 on a 4+, medium 1, heavy 2, hardened 3, per 4" of height). The hex becomes rubble (rough
  terrain) and the changed map is sent to every player.
- Bridges: crossed like clear ground.
- Not in: roofs and levels inside buildings, attacks inside the same building, attacks on buildings, damage to
  buildings a unit only passes through (only the hex it ends in counts), damage to bridges.
- The AI engine (as_ai_engine 0.9.0, as_core 0.12.0) plays it. Checked against the game on 171,182 moves and
  54,276 attacks - 0 differences.


0.7.11.0  (Nov 15, 2026) - Large units (roadmap step 7.11): superheavy 'Mechs, large support vehicles
-----------------------------------------------------------------------------------------------------
(First called 0.8.1.0; renumbered so that step numbers match version numbers.)
- Units with LG (also VLG / SLG) follow the Large unit rules (p. 64):
    * height for line of sight (p. 71): superheavy 'Mechs 3 levels, large support vehicles 2 levels;
    * they block line of sight like a hill of their height - the to-hit window says "a Large unit is in the way";
    * attacks on them -1, their physical attacks +1;
    * no extra Move cost in woods and rough-type terrain (1" less per inch).
- Not in: Large units covering several hexes (here they stay in one hex), shots that miss a target with partial
  cover behind a Large unit hitting it instead. MegaMek has no ground units with VLG or SLG and no mobile
  structures, so their own rules aren't needed. Support vehicles' own rules (fire control, ORO) came in 0.7.7/0.7.8.
- The AI engine (as_ai_engine 0.8.0, as_core 0.11.0) plays it. Checked against the game on 151,748 moves and
  53,851 attacks - 0 differences.


0.7.10.0  (Nov 12, 2026) - transporting infantry (roadmap step 7.10): IT# / CAR#, MEC / XMEC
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


0.7.9.0  (Nov 12, 2026) - infantry, battle armor, ProtoMechs (roadmap step 7.9), "units can enter buildings"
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


0.7.8.0  (Nov 11, 2026) - VTOLs, WiGEs, QuadVees (roadmap step 7.8), marked unit cards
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


0.7.7.0  (Nov 11, 2026) - ground vehicles (roadmap step 7.7), Multiple Damage Rolls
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
