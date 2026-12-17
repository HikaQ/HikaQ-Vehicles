# HikaQ's Vehicles · 希克的载具

[简体中文](README.md) · **English**　|　[Download preview](https://github.com/HikaQ/HikaQ-Vehicles/releases) · [Player guide](docs/player-guide.en.md) · [Build from source](#build-from-source) · [CC BY-NC 4.0 · NonCommercial](LICENSE)

> **All builds so far are previews.** There is no stable release yet. Features and controls may change. Please report any problems in [Issues](https://github.com/HikaQ/HikaQ-Vehicles/issues).

Fly the J-35A in Minecraft Java Edition. Watch your instruments from the pilot's seat, switch to an exterior camera, or join friends for a formation flight and film an airshow.

![Promotional artwork for HikaQ's Vehicles showing a J-35A above a Minecraft valley at sunset](docs/branding/cover.png)

## In-game screenshots

| On the runway | Pilot's view | In flight |
| :---: | :---: | :---: |
| [![J-35A on the runway](docs/screenshots/runway.png)](docs/screenshots/runway.png) | [![Cockpit instruments and head-up display](docs/screenshots/cockpit.png)](docs/screenshots/cockpit.png) | [![A maneuver seen from behind the aircraft](docs/screenshots/loop.png)](docs/screenshots/loop.png) |

Click any screenshot for the full image. These shots come from development builds, some with shaders enabled. The banner above is promotional artwork.

- **Fly** with live instruments and a head-up display from taxi to touchdown. Exterior views show the pilot wearing your current vanilla Minecraft skin.
- **Listen** as intake whine gives way to exhaust roar behind the jet. With the canopy closed, listen for wind, the gear locks and rain on the glass. Adjust the Friendly Creatures slider in Music & Sounds.
- **Open the bay** with **J** and launch one missile at a time with **M** in flight. Listen for the rack release and watch the exhaust flare at ignition. Terrain damage is off by default.
- **Put on an airshow** with colored smoke, afterburner effects, wingtip condensation and tire smoke on touchdown. Rain leaves droplets on the canopy.
- **Film a flight** with the built-in cockpit, chase and orbit cameras. With the optional Flashback mod, you can mount a replay camera on a wing, the belly or the tail so it rolls with the aircraft.

## Installation

| Component | Version |
| --- | --- |
| Minecraft Java Edition | `1.21.1` |
| Java | 21 |
| [Fabric Loader](https://fabricmc.net/use/installer/) | 0.20.1 or newer |
| [Fabric API](https://modrinth.com/mod/fabric-api) | A build for 1.21.1, tested with `0.116.18+1.21.1` |

1. On the [Releases page](https://github.com/HikaQ/HikaQ-Vehicles/releases), find the newest build marked **Pre-release**. Expand **Assets** and download `HikaQ-Vehicles-*.jar`. Do not unzip the JAR.
2. Place the mod JAR and Fabric API JAR in your instance's `mods` folder and launch with Fabric. Remove older copies first. Releases named `j35a` share the same mod ID.
3. For multiplayer, install the same mod version and a matching Fabric API on the server and every client. Flashback, shaders and custom maps are optional.

## First flight

Search for **J-35A** in the Creative inventory, or find the aircraft next to the elytra under **Tools & Utilities**. Right-click a large, clear stretch of level ground with the item. Switch to an empty hand and right-click near the middle of the fuselage to board.

Release **W**, then hold it to unpark and accelerate. Once you have gained speed, press **↓** to pitch up. Press **G** after liftoff to retract the landing gear and again before landing to extend it.

| Default keys | Action |
| --- | --- |
| **W / S** | Increase / decrease throttle. S also brakes on the ground. |
| **A / D** | Steer on the ground or yaw in flight |
| **↓ / ↑** | Pitch up / down |
| **← / →** | Roll left / right |
| **Space** | Hold for afterburner |
| **G** | Toggle landing gear |
| **P** | Park on the ground or hold position in flight. Press again to resume. |
| **C / B** | Toggle forward-opening canopy / cycle lights |
| **J / M** | Toggle weapons bay / launch a missile in flight |
| **H / R** | Switch camera / recenter |
| **= / -** | Zoom in / out in exterior views |
| **N / I** | Toggle the controls guide / open the cockpit menu |
| **V / U** | Cycle smoke colors / cycle flight effects |
| **Left Shift** | Dismount |

Change bindings under **Options → Controls → Key Binds → HikaQ's Vehicles**. The on-screen guide follows your bindings. If **R** also reloads Iris shaders, rebind either action. See [multiplayer handoff](docs/player-guide.en.md#multiplayer-handoff) for what happens when a pilot disconnects.

Open the bay to launch four PL-15s one at a time. Land with the gear down, close the bay and park for three seconds to reload. Missile explosions protect blocks by default and can still hurt entities. [Launch and terrain settings](docs/player-guide.en.md#weapons-bay-and-terrain-protection)

## Build from source

Run Gradle with **JDK 25** from the repository root. The Fabric Loom plugin requires JDK 25, and the mod targets Java 21. The Gradle Wrapper, game mesh and textures are included. The first build downloads dependencies. Building the mod requires neither Blender nor Python.

**Windows PowerShell**

```powershell
.\gradlew.bat clean build
```

**macOS / Linux**

```sh
chmod +x gradlew
./gradlew clean build
```

The `build` task runs the project checks. Install `build/libs/j35a-<version>.jar`. The file ending in `-sources.jar` contains source code for developers.

- [Common code](src/main/java) handles the entity, flight state and networking. [Client code](src/client/java) handles rendering, input, instruments and replay integration.
- [Game assets](src/main/resources/assets/j35a) include the runtime OBJ and textures. [Art sources](assets-source) include the editable Blender scene and original icons.
- Run the [checks](tests) separately with `.\gradlew.bat check` or `./gradlew check`. The [tools](tools) directory contains asset generators and packaging scripts. See the [development notes](docs/development.md#english) for details.

## Feedback and license

When filing an issue, include your Minecraft, mod, Fabric Loader and Fabric API versions, steps to reproduce, and the expected behavior. For rendering or replay issues, mention any shaders and Flashback version. Remove usernames, server addresses and tokens before sharing logs.

© 2026 HikaQ. This repository uses [CC BY-NC 4.0](LICENSE). You may share and adapt the work for noncommercial purposes. When sharing, credit HikaQ, link to the [license](https://creativecommons.org/licenses/by-nc/4.0/) and indicate any changes. Commercial use requires separate permission. See the [asset notes](ASSET-NOTICE.md#english) for earlier releases and third-party terms.

This is an unofficial Minecraft mod. It is not approved by or associated with Mojang or Microsoft.
