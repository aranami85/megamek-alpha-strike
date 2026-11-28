# MegaMek Alpha Strike mode

A fan-made **Alpha Strike** game mode for [MegaMek](https://megamek.org) 0.51.01. You use MegaMek's normal lobby and hex map, but the game is played with Alpha Strike: Commander's Edition rules, Alpha Strike cards and PV, against human players or AI bots.

**Status:** beta, by aranami. This is not an official MegaMek release.

## Features

- **Host Alpha Strike Game** from MegaMek's main menu.
  - Build lists in MegaMek's own lobby.
  - Units show their AS card values and PV.
  - Random Army works in PV.
  - C3, C3i and Nova networks are set up with MegaMek's C3 Network Manager.
- **AI bots:**
  - AI v3: looks ahead before each move.
  - AI v2.1: a trained network.
  - A simple scripted bot.
- **A game window like MegaMek's own:** floating unit window (General and AS Card tabs), unit strip, round report, minimap, range brackets, and a GIF of the battle at the end.
- **Deployment by turns** (Alpha Strike set-up rules), game length and front/back-loaded turn order in **AS Settings**, movement with the reachable hexes shown, and combat with the full to-hit breakdown. Click an enemy you can't shoot to see why.
- **Save, load and restart** from the File menu (also mid-battle, and from the lobby), with quick save / quick load.
- **The unit card** is marked like a paper card: armor and structure crossed off, critical hits filled in, lowered Move / TMM / damage shown.
- **Unit types:**
  - BattleMechs, IndustrialMechs and QuadVees.
  - Combat and support vehicles: tracked, wheeled, hover, naval, VTOL and WiGE (flying height, crashes, motive damage).
  - Conventional infantry, battle armor (anti-'Mech attacks) and ProtoMechs.
  - Transporting infantry: IT# / CAR# transports, MEC / XMEC battle armor riding Omni units and 'Mechs.
  - Large units: superheavy 'Mechs and large support vehicles (they block line of sight).
- **Rules:**
  - Charge and death from above; hull down.
  - Indirect fire (IF#) through a spotter.
  - Artillery (ARTX-#) with scatter and area damage, alternate munitions, TAG / LTAG painting, Copperhead and homing rounds.
  - Narc and iNarc, flak, torpedoes, tasers and TSEMP, booby traps.
  - Overheat, criticals and heat.
  - Woods and partial cover; buildings and bridges.
  - Rear and turret weapons.
  - C3 networks (with emergency masters), ECM, Angel ECM and light ECM.
  - Stealth and mimetic armor, special armor types, coolant.
  - AMS, shields, TSM and industrial TSM.
  - CR, FR, CASE and CASE II, ENE, OVL, MEL, BAR, ARM, HT, JMPS and JMPW, AMP, ORO, AFC and BFC, searchlights.
- **Battlefield** (AS Settings, Battlefield tab), each set or random:
  - Light, rain and snow, fog, blowing sand, wind and tornadoes, gravity, temperature, atmosphere, EMI, earthquakes.
  - Special terrain: mud, swamp, ice, deep snow, sand, tundra, quicksand, magma, planted fields and more, with bogging down.
  - Fire and smoke: fires start, spread with the wind and burn out; smoke makes units harder to hit.
- **Optional rules** in AS Settings: Variable Damage (multiple damage rolls or multiple attack rolls), units entering buildings, and optional special abilities.
- **Unit window:** faction and era filter; Advanced Search reads a tournament packet PDF and lists only the units it allows; special abilities typed as codes (HT, ECM, -DRO).
- **Map overlays:** ECM halos and C3 network lines, which you can switch on and off.

See [CHANGELOG.md](CHANGELOG.md) for what changed in each version.

## Play it (Windows)

1. Install MegaMek 0.51.01 and Java 21 (e.g. [Temurin 21](https://adoptium.net)).
2. Download the latest `MegaMek_AS_Beta_x.y.z.zip` from **Releases** (on the right of this page) and unzip it anywhere.
3. Double-click `Play_Alpha_Strike.bat`.
   - The first time, it asks for your MegaMek folder.
   - It then builds `MegaMek-AS.jar` next to the .bat. Your MegaMek folder isn't changed.

`README_BETA.txt` in the zip explains how to play.

## Build from source

You need the Java 21 JDK and MegaMek 0.51.01. The code follows the [MegaMek Coding Style Guide](https://github.com/MegaMek/megamek/wiki/MegaMek-Coding-Style-Guide); on-screen text is in `src/megamek/common/alphaStrike/messages.properties`.

```
build.bat "C:\Games\MegaMek-0.51.01"
```

This compiles `src` against MegaMek's jar and libraries and writes `megamek-as-classes.jar`.

`Play_Alpha_Strike.bat` (in the release zip) merges that jar with your `MegaMek.jar` into `MegaMek-AS.jar`, using the merge tool `megamek.common.alphaStrike.tools.MakeMegaMekAS`.

- **New files:** the Alpha Strike classes, under the `alphaStrike` packages and `client/ui/...`.
- **Patched copies:** a few MegaMek files (lobby, Random Army, board view) are patched copies of the MegaMek 0.51.01 source.

The AI bots run in a separate program, `as_ai_engine.exe`, with its trained model `as_ai_model.bin`. Both are in the release zip. Without them, only the scripted bot is available.

## Bugs and ideas

Email **aranami85@gmail.com**, or open an issue here. Say what you did and what happened, and attach `<MegaMek folder>\logs\megamek.log`.

## License

- **This code:** GNU GPL v3 (see [LICENSE](LICENSE)), the same as MegaMek.
- **MegaMek's data and art:** not included. They come from your own MegaMek install and are licensed CC BY-NC-SA 4.0 by the MegaMek team.
- **Trademarks:** BattleTech and Alpha Strike are trademarks of The Topps Company, Inc. This is a non-commercial fan project.
