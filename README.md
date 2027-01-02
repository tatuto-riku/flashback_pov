<p align="center"><img src="./images/icon.png" alt="Flashback POV" width="200"></p>
<h1 align="center">Flashback POV</h1>

<p align="center">
  Minecraft 26.3 &nbsp;·&nbsp; Fabric / NeoForge (Beta) &nbsp;·&nbsp; Client-side
</p>

Flashback POV adds a **First Person** track to [Flashback](https://modrinth.com/mod/flashback).
Cut from a free camera to the moment you opened your inventory, then cut back to a wide shot.
The replay keeps your camera movement, view bobbing, HUD, menus, and cursor together.

<p align="center">
  <img src="./images/overview.png" alt="Flashback's editor showing first-person footage with the recorded hotbar and held item, above a First Person track">
</p>

<h1>Installation</h1>

Choose one build for Minecraft 26.3. Both require Java 25.

| Loader | Download | Setup |
| --- | --- | --- |
| Fabric | [0.7.0](https://github.com/tatuto-riku/flashback_pov/releases/tag/fabric-26.3-v0.7.0) | [Fabric instructions](#fabric) |
| NeoForge | [0.7.0-beta.1](https://github.com/tatuto-riku/flashback_pov/releases/tag/neoforge-26.3-v0.7.0-beta.1) | [Tested setup and known issues](#neoforge-beta) |

### Fabric

Install [Fabric Loader 0.18.0 or newer](https://fabricmc.net/). Add the Fabric builds of [Flashback 0.50.0](https://modrinth.com/mod/flashback/version/U1mfuj15), [Fabric API](https://modrinth.com/mod/fabric-api), and Flashback POV to your client's `mods` folder. [Mod Menu](https://modrinth.com/mod/modmenu) is optional.

### NeoForge Beta

**Beta for Minecraft 26.3 and Java 25.** Use a separate instance for testing. The NeoForge build of Flashback POV still needs a compatibility layer to run Flashback.

#### Tested setup

1. Create a Minecraft 26.3 instance with **NeoForge 26.3.0.95**.
2. Install [Fabricated 0.6.0-beta.5 for NeoForge 26.3](https://www.curseforge.com/minecraft/mc-mods/fabricated-neoforge/files/10529927), [Fabric API 0.170.0+26.3](https://modrinth.com/mod/fabric-api/version/uim1dISX), and [Flashback 0.50.0 for 26.3](https://modrinth.com/mod/flashback/version/U1mfuj15). Use the Fabric JARs for Fabric API and Flashback.
3. Add **Flashback POV for NeoForge 26.3** to the same `mods` folder. Install only one copy of Flashback POV.

Flashback NeoForge Fixed and Sinytra Connector are not needed for this setup. If your launcher skips dependencies made for Fabric, download the linked files manually.

#### Known issues

- **NeoForge 26.3.0.119** crashed at startup with this version of Fabricated even without Flashback POV. Use **26.3.0.95** for this beta.
- When we opened a replay immediately after recording, Flashback failed to decode some block updates. Restarting Minecraft before opening the same replay avoided the error in our test. Check the replay before exporting.

You can record your own perspective on a multiplayer server without installing anything on the server.

<h1>How to use</h1>

### 1. Record your perspective

Start a normal Flashback recording from the pause menu. Then press **Start POV Recording**.
If Flashback's controls are on the left or right, look for the green dot inside a viewfinder
at the bottom of the recording controls. It turns into a red square while POV recording is active.

<p align="center">
  <img src="./images/record.png" alt="The Start POV Recording button next to Flashback's recording controls in the pause menu" width="720">
  <br><sub>Start Flashback first. The POV button appears below its recording controls.</sub>
</p>

Press the red square to stop only the POV recording. You can restart it later in the same replay.
Finishing the Flashback recording also stops POV capture. With Quick Save enabled, Flashback POV finishes the replay ZIP in the background. Wait for the ZIP to appear in the replay folder before opening or copying it.

**Before sharing a replay**, check for private chat, coordinates, and text you typed.
The replay ZIP contains the recorded UI even if you hide it during export.

### 2. Mark the first-person shot

Open the replay and choose **Add Element → First Person** to add a track to the timeline.
Press **+** where you want the shot to start, then press **+** again where you want it to stop.
A green start key holds the recorded view until a red stop key returns control to the editor camera.

<p align="center">
  <img src="./images/timeline.png" alt="The Add Element menu with First Person highlighted" width="320">
  <br><sub>First Person is listed with Flashback's own timeline elements.</sub>
</p>

Right-click any keyframe and toggle **Stop First Person** to switch it between start and stop manually.
You can place multiple start/stop pairs on a single track, or use one start key to hold until the end.
If a camera track overrides your shot, move **First Person** above it.

### 3. Export the video

Open **Export to Video** and leave **No GUI** off to include the recorded HUD.
**Match recorded screen** is checked by default when a first-person shot is active in the export range.
The resolution fields show the original gameplay size and stay locked until you uncheck it.

<p align="center">
  <img src="./images/export.png" alt="Match recorded screen checked above the locked 1920 by 1080 resolution fields" width="720">
  <br><sub>Uncheck Match recorded screen to enter a custom video size.</sub>
</p>

If you resized the game, the first active POV shot in the export range determines the video size.
Odd dimensions round up to the next even pixel. Older recordings without screen-size data
use manual resolution. Flashback's editor preview and the UI capture quality do not set the video resolution.

<h1>Recording settings</h1>

Open **POV Settings** from the replay list or use Mod Menu.
Set **POV** to **With Flashback** to capture your perspective whenever Flashback starts.

<p align="center">
  <img src="./images/settings.png" alt="The Flashback POV Settings screen with Recording and Playback &amp; Export sections" width="720">
</p>

| Setting | Default | What it controls |
| --- | --- | --- |
| POV | Manual | **Manual** adds the POV button to the pause menu. **With Flashback** also starts POV capture with every recording. **Disabled** hides the button. |
| UI | 60 fps | HUD and menu updates, from 20 to 120 fps. Higher rates increase GPU load and file size. |
| HUD commands | On | Redraw supported HUD and menu elements at playback resolution. |
| UI quality | 1080p | Maximum height of full UI images. Choose 540p, 720p, 1080p, or 1440p. |
| POV capture | 60 fps | Camera movement, bobbing, hand animations, and the pointer, from 20 to 240 fps. |
| Camera & Bob | On | First-person camera motion, FOV, walking bob, and damage tilt. |
| Menus | On | Inventory, tooltips, and other screens in addition to the HUD. |
| Cursor | On | The mouse pointer in menus. On Windows, the pointer image is saved too. |
| Paused menus | On | With Menus enabled, time spent in a paused game stays on the replay timeline. Pause the Flashback recording to exclude it. |
| Keep menu open | On | Keeps the pause menu open after you press a recording button. |
| POV Playback | On | Uses the recorded camera and UI between First Person keys, including during export. |
| Smooth Look | Off | Blends view angles between samples. Leave it off to keep sharp turns. |

For example, recording a 2560 × 1440 game at 1080p UI quality still gives you a 2560 × 1440 video
with **Match recorded screen** enabled. Lowering UI quality reduces the amount of data captured.

The replay stores draw commands for supported UI elements, including visible text.
The recorder packs dynamic textures, item icons and 3D previews into small images when
it can isolate their draw calls. Text and other supported elements stay sharp when scaled.
When a draw cannot be isolated, the recorder can use an image of the entire UI for that frame.
If a mod changes the appearance of the replay, turn off **HUD commands** before recording.

Menus, including the pause menu, are recorded as UI only. In the replay they appear over the
replay's own world, which is blurred by the same amount as the menu blur you had while recording.
The background therefore follows your edited camera, lighting and shaders.
Opening a menu on a running multiplayer server does not freeze the world.
Replays recorded with 0.6.5 to 0.6.7 still show the original game image behind paused menus.

Place First Person keys around the menu sequence to show the recorded UI. Recordings made with
0.6.6 or later also store the intervals when world ticks stopped. In free-camera shots and
exports, world animations pause during those intervals while the camera and timeline keep
moving. Mods that animate using real time may still move. Older replays lack these intervals.

The game frame rate limits how often samples are available. Set the final video frame rate in Flashback.

<h1>Compatibility</h1>

Recordings made with 0.6.7 or later preserve the swing and equip progress of each hand.
This keeps poses such as holding an Iron Handle in Create Aeronautics. Mods that draw
their own hands without using Minecraft’s first-person arm renderer may behave differently.

Windows cursor capture uses the system pointer when available. Other platforms use a fallback arrow.
The HUD under a menu stays sharp in the replay, and crosshair colors can differ from live gameplay.

When moving an edited replay to another computer, copy both the replay ZIP and its matching
`flashback/editor_states/<replay-id>.json`. Install Flashback POV on the editing computer too.

<h1>Building</h1>

Use JDK 25 and run `./gradlew build` (Windows: `gradlew.bat build`).
The Fabric and NeoForge JARs for Minecraft 26.3 are in `build/libs/`. To build just one loader, run `./gradlew :fabric:build` or `./gradlew :neoforge:build`.
For Fabric 26.4, use the `26.4` branch. For Fabric 1.21.11, use the `1.21.11` branch. For Minecraft 1.21.1 on Fabric or NeoForge, use the `1.21.1` branch.

<h1>Credits</h1>

Thanks to [TDHunterrr](https://github.com/TDHunterrr/flashback_pov/tree/26.3) for the Minecraft 26.3 port and NeoForge groundwork, background Quick Save, and editor mouse fixes.

<h1>License</h1>

This project is available under the [MIT License](LICENSE).
