<p align="center"><img src="./images/icon.png" alt="Flashback POV" width="200"></p>
<h1 align="center">Flashback POV</h1>

<p align="center">
  Minecraft 1.21.1, 1.21.11, 26.2, 26.3, 26.4 and 26.4.1 &nbsp;·&nbsp; Fabric / NeoForge &nbsp;·&nbsp; Client-side
</p>

Flashback POV adds a **First Person** track to [Flashback](https://modrinth.com/mod/flashback).
Cut from a free camera to the moment you opened your inventory, then cut back to a wide shot.
The replay keeps your camera movement, view bobbing, HUD, menus, and cursor together.

On Fabric 1.21.1, the optional [Flashback POV Multi](https://github.com/tatuto-riku/flashback_pov_multi) beta lets you switch between players in the same replay. On both 1.21.1 loaders, enable **Match play aspect** in POV settings to preview the framing you saw while playing. Export resolution stays independent.

<p align="center">
  <img src="./images/overview.png" alt="Flashback's editor showing first-person footage with the recorded hotbar and held item, above a First Person track">
</p>

<h1>Downloads</h1>

Choose a build for your Minecraft version and loader. Each Minecraft version links to its setup instructions.

| Minecraft | Fabric | NeoForge | Flashback | Java |
| --- | --- | --- | --- | --- |
| [26.4.1](https://github.com/tatuto-riku/flashback_pov/tree/26.4.1#readme) | [0.7.0](https://github.com/tatuto-riku/flashback_pov/releases/tag/fabric-26.4.1-v0.7.0) | &mdash; | 0.50.1 | 25 |
| [26.4](https://github.com/tatuto-riku/flashback_pov/tree/26.4#readme) | [0.7.0](https://github.com/tatuto-riku/flashback_pov/releases/tag/fabric-26.4-v0.7.0) | &mdash; | 0.50.0 | 25 |
| [26.3](https://github.com/tatuto-riku/flashback_pov/tree/26.3#readme) | [0.7.0](https://github.com/tatuto-riku/flashback_pov/releases/tag/fabric-26.3-v0.7.0) | [0.7.0-beta.1](https://github.com/tatuto-riku/flashback_pov/releases/tag/neoforge-26.3-v0.7.0-beta.1) | 0.50.0 | 25 |
| [26.2](https://github.com/tatuto-riku/flashback_pov/tree/26.2#readme) | [0.7.0](https://github.com/tatuto-riku/flashback_pov/releases/tag/fabric-26.2-v0.7.0) | &mdash; | 0.43.6 | 25 |
| [1.21.11](https://github.com/tatuto-riku/flashback_pov/tree/1.21.11#readme) | [0.7.0](https://github.com/tatuto-riku/flashback_pov/releases/tag/fabric-1.21.11-v0.7.0) | &mdash; | 0.39.10 | 21 |
| [1.21.1](https://github.com/tatuto-riku/flashback_pov/tree/1.21.1#readme) | [0.7.1](https://github.com/tatuto-riku/flashback_pov/releases/tag/v0.7.1) | [0.7.1](https://github.com/tatuto-riku/flashback_pov/releases/tag/neoforge-1.21.1-v0.7.1) | 0.39.10 | 21 |

> [!WARNING]
> **NeoForge 26.3 Beta** was tested with NeoForge **26.3.0.95** and Fabricated **0.6.0-beta.5**. This combination of mods crashed on NeoForge 26.3.0.119. Read the [setup instructions and known issues](https://github.com/tatuto-riku/flashback_pov/tree/26.3#neoforge-beta) before installing.

<h1>Requirements for Minecraft 1.21.1</h1>

- Minecraft 1.21.1 and Java 21
- [Flashback](https://modrinth.com/mod/flashback) **0.39.10** (Fabric JAR on both loaders)

### Fabric

- [Fabric Loader](https://fabricmc.net/) 0.16.0 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api)
- [Mod Menu](https://modrinth.com/mod/modmenu) (optional)

### NeoForge

- [NeoForge](https://neoforged.net/) 21.1.169 or newer for Minecraft 1.21.1
- [Sinytra Connector](https://github.com/Sinytra/Connector/releases) 2.0.0-beta.17
- [Forgified Fabric API](https://github.com/Sinytra/ForgifiedFabricAPI) 0.116.15 or newer
- [Flashback NeoForge Fixed](https://github.com/tatuto-riku/flashback-neoforge-fixed/releases) 1.0.24 or newer

Connector loads Flashback. Use only the NeoForge build of Flashback POV with this setup.

Install Flashback POV and its dependencies in your client's `mods` folder.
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
Finishing the Flashback recording also stops POV capture. Save the replay as usual.

**Before sharing a replay**, check for private chat, coordinates, and text you typed.
The replay ZIP contains the recorded UI even if you hide it during export.

### 2. Mark the first-person shot

Open the replay and choose **Add Element → First Person** to add a track to the timeline.
Place **two keyframes** on that track, one where the shot starts and one where it ends.
The first key switches to your recorded view. The second returns to the editor camera.

<p align="center">
  <img src="./images/timeline.png" alt="The Add Element menu with First Person highlighted" width="320">
  <br><sub>First Person is listed with Flashback's own timeline elements.</sub>
</p>

A single key has no effect. If a camera track overrides your shot, move **First Person** above it.
For two separate shots with a free-camera gap, use two First Person tracks with a pair of keys on each.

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

Open **POV Settings** from the replay list or use Mod Menu on Fabric or the Mods screen on NeoForge.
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
On 1.21.1, clocks, compasses and items with custom data can be saved as small images.
Some custom renderers bypass the vanilla GUI, so check the result before a long recording.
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

Tested with Iris, Sodium, and Complementary Unbound on Fabric 1.21.1.
Windows cursor capture uses the system pointer when available. Other platforms use a fallback arrow.
The HUD under a menu stays sharp in the replay, and crosshair colors can differ from live gameplay.

When moving an edited replay to another computer, copy both the replay ZIP and its matching
`flashback/editor_states/<replay-id>.json`. Install Flashback POV on the editing computer too.

<h1>Building</h1>

Use JDK 21. The `1.21.1` branch shares code in `common/` across both loaders.
For NeoForge, [prepare the mapped Flashback JAR](libs/README.md) first.

Run `./gradlew build` for both loaders, or select `:fabric:build` or `:neoforge:build`.
On Windows, use `gradlew.bat`. Install the JAR for your loader from `build/libs/`.

<h1>License</h1>

This project is available under the [MIT License](LICENSE).
