# HikaQ's Vehicles · 希克的载具

Minecraft Java 1.21.1 · Fabric · filming.143

## Install

1. Use Java 21 and Fabric Loader 0.20.1 or newer. Install Fabric API for Minecraft 1.21.1. This build was tested with `0.116.18+1.21.1`.
2. Download `HikaQ-Vehicles-1.0.0-filming.143+mc1.21.1.jar` from [Releases](https://github.com/HikaQ/HikaQ-Vehicles/releases/latest). Put it and the Fabric API JAR into the `mods` folder of your Minecraft instance. Remove older copies, including releases named `j35a`.
3. On multiplayer servers, install the same mod version and a compatible Fabric API on both the server and every client. Flashback, shaders and custom maps are optional.

## Board the aircraft

In Creative mode, search for **J-35A** or look next to the elytra under **Tools & Utilities**. Right-click open, flat ground with the aircraft item. Select an empty slot, stand near the center of the aircraft and right-click the fuselage to board. No administrator commands are needed.

Release **W**, then hold it to unpark and accelerate. Once you have gained speed, press **↓** to pitch up. Press **G** after liftoff to retract the landing gear and again before landing to extend it.

The controls guide appears on the left. Press **N** to hide it or bring it back. The setting persists between sessions. Press **I** to adjust the displays, and **H** to switch cameras.

| Default keys | Action |
| --- | --- |
| W / S · A / D | Increase or decrease throttle, brake on the ground · steer or yaw |
| ↓ / ↑ · ← / → | Pitch up or down · roll left or right |
| Space · G | Hold for afterburner · toggle landing gear |
| P · C · B | Park, hold or resume · canopy · lights |
| H · R · = / - | Switch camera · recenter · zoom in or out in exterior views |
| N · I | Show or hide controls · adjust display brightness and heading strip |
| V · U | Cycle smoke colors · cycle flight effects |
| Left Shift | Dismount |

Rebind keys under **Options → Controls → Key Binds → HikaQ's Vehicles**. The guide updates with your bindings. **R** can conflict with the default Iris shader reload shortcut.

## Multiplayer handoff

When a pilot disconnects, the aircraft parks in place for another player. If it was airborne, it holds its position. On reconnect, the game looks for a safe place nearby for the pilot to stand. If none is found in Survival mode, the saved vanilla mount state is retained. The host of a single-player world keeps their normal mounted state.

The mod ID stays `j35a` to preserve existing saves.

## License

HikaQ's Vehicles uses [CC BY-NC 4.0](https://creativecommons.org/licenses/by-nc/4.0/). You may share and adapt the work for noncommercial purposes. When sharing, credit HikaQ, link to the license and indicate any changes. Commercial use requires separate permission. The full text is in `LICENSE` and in `LICENSE_j35a` inside the JAR. See `ASSET-NOTICE.md` for asset credits and third-party terms.
