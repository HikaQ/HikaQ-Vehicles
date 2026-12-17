# HikaQ's Vehicles · 希克的载具

Minecraft Java 1.21.1 · Fabric · filming.152

## Install

1. Use Java 21 and Fabric Loader 0.20.1 or newer. Install Fabric API for Minecraft 1.21.1. This build was tested with `0.116.18+1.21.1`.
2. Download `HikaQ-Vehicles-1.0.0-filming.152+mc1.21.1.jar` from [Releases](https://github.com/HikaQ/HikaQ-Vehicles/releases). Put it and the Fabric API JAR into the `mods` folder of your Minecraft instance. Remove older copies, including releases named `j35a`.
3. On multiplayer servers, install the same mod version and a compatible Fabric API on both the server and every client. Flashback, shaders and custom maps are optional.

## Aircraft audio

Adjust Options → Music & Sounds → Friendly Creatures. This slider also affects friendly mobs. Unparking starts the engine and parking fades it out. Switch views with H or operate the canopy with C to hear the difference in isolation. Passing jets change pitch. Listen for gear locks and rain on the canopy. You can hear the hydraulic doors lock and the rack release before ignition. The closed canopy muffles the ignition sound. Enable subtitles for door lock, rack release and ignition cues. The sound bank is synthesized for the mod.

## Board the aircraft

In Creative mode, search for **J-35A** or look next to the elytra under **Tools & Utilities**. Right-click open, flat ground with the aircraft item. Select an empty slot, stand near the center of the aircraft and right-click the fuselage to board. No administrator commands are needed.

Release **W**, then hold it to unpark and accelerate. Once you have gained speed, press **↓** to pitch up. Press **G** after liftoff to retract the landing gear and again before landing to extend it.

The controls guide appears on the left. Press **N** to hide it or bring it back. The setting persists between sessions. Press **I** to adjust the displays, and **H** to switch cameras.

| Default keys | Action |
| --- | --- |
| W / S · A / D | Increase or decrease throttle, brake on the ground · steer or yaw |
| ↓ / ↑ · ← / → | Pitch up or down · roll left or right |
| Space · G | Hold for afterburner · toggle landing gear |
| P · C · B | Park, hold or resume · forward-opening canopy · lights |
| J · M | Toggle weapons bay · launch one missile |
| H · R · = / - | Switch camera · recenter · zoom in or out in exterior views |
| N · I | Show or hide controls · adjust display brightness and heading strip |
| V · U | Cycle smoke colors · cycle flight effects |
| Left Shift | Dismount |

Rebind keys under **Options → Controls → Key Binds → HikaQ's Vehicles**. The guide updates with your bindings. **R** can conflict with the default Iris shader reload shortcut.

## Weapons bay and terrain protection

Press **J** to show the loadout on the ground or in flight. To launch, fly with hold off, open the bay with **J**, wait about a second and press **M** once. A missile drops clear and travels straight along the nose direction without target tracking. Each aircraft carries four. Check the remaining count on the left. Land with the gear down, close the bay and park with **P** for three seconds to rearm. Airborne hold does not refill the bay.

Press **U** to cycle flight effects. In Natural mode, the nozzle lights up as the missile clears the bay. The flame grows, narrows and blends into a light smoke trail. Airshow makes the glow and trail more visible. Off hides the flash, flame and smoke while keeping the missile visible. Flashback rebuilds these effects from recorded positions and timestamps.

Operators can set these world rules for all J-35As. The world saves both settings. Omit the final value to query a rule.

| Command | Effect |
| --- | --- |
| `/gamerule j35aMissiles false` | Disable launches and remove missiles in flight. Set to `true` to restore the default |
| `/gamerule j35aMissileTerrainDamage true` | Allow missile explosions to break blocks |
| `/gamerule j35aMissileTerrainDamage false` | Protect blocks by default. Explosions can still hurt entities |

Disable launches to film the bay without accidental firing. The shape draws on a [PL-15E display at Zhuhai](https://commons.wikimedia.org/wiki/File:PL15E_air-to-air_missile.jpg). The four slots, launch sequence and rearming are game design choices.

## Multiplayer handoff

When a pilot disconnects, the aircraft parks in place for another player. If it was airborne, it holds its position. On reconnect, the game looks for a safe place nearby for the pilot to stand. If none is found in Survival mode, the saved vanilla mount state is retained. The host of a single-player world keeps their normal mounted state.

The mod ID stays `j35a` to preserve existing saves.

## License

HikaQ's Vehicles uses [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/). You may share and adapt the work for noncommercial purposes. When sharing, credit HikaQ, link to the license and indicate any changes. Commercial use requires separate permission. The full text is in `LICENSE` and in `LICENSE_j35a` inside the JAR. See `ASSET-NOTICE.md` for asset credits and third-party terms.
