<p align="center"><img src="./images/icon.png" alt="Flashback POV" width="200"></p>
<h1 align="center">Flashback POV</h1>

<p align="center">
  Minecraft 26.4.1 &nbsp;·&nbsp; Fabric &nbsp;·&nbsp; Client-side
</p>

Flashback POV adds a **First Person** track to [Flashback](https://modrinth.com/mod/flashback).
Cut from a free camera to the moment you opened your inventory, then cut back to a wide shot.
The replay keeps your camera movement, view bobbing, HUD, menus, and cursor together.

<p align="center">
  <img src="./images/overview.png" alt="Flashback's editor showing first-person footage with the recorded hotbar and held item, above a First Person track">
</p>

<h1>Requirements</h1>

- Minecraft 26.4.1 and Java 25
- [Flashback](https://modrinth.com/mod/flashback) **0.50.1**
- [Fabric Loader](https://fabricmc.net/) 0.20.1 or newer
- [Fabric API](https://modrinth.com/mod/fabric-api)
- [Mod Menu](https://modrinth.com/mod/modmenu) (optional)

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
Finishing the Flashback recording also stops POV capture. With Quick Save enabled, Flashback POV finishes the replay ZIP in the background. Wait for the ZIP to appear in the replay folder before opening or copying it.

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

Open **POV Settings** from the replay list or use Mod Menu.
Set **POV** to **With Flashback** to capture your perspective whenever Flashback starts.

<p align="center">
  <img src="./images/settings.png" alt="The Flashback POV Settings screen with Recording and Playback &amp; Export sections" width="720">
</p>

| Setting | Default | What it controls |
| --- | --- | --- |
| POV | Manual | **Manual** adds the POV button to the pause menu. **With Flashback** also starts POV capture with every recording. **Disabled** hides the button. |
| HUD commands | On | Experimental. Redraws supported HUD sprites, static PNG textures, formatted chat, gradients, simple items and supported container screens at playback resolution. |
| UI | 60 fps | HUD and menu updates, from 20 to 120 fps. Higher rates increase GPU load and file size. |
| UI quality | 1080p | Maximum height of the saved HUD and menus. Choose 540p, 720p, 1080p, or 1440p. |
| POV capture | 60 fps | Camera movement, bobbing, hand animations, and the pointer, from 20 to 240 fps. |
| Camera & Bob | On | First-person camera motion, FOV, walking bob, and damage tilt. |
| Menus | On | Inventory, tooltips, and other screens in addition to the HUD. |
| Cursor | On | The mouse pointer in menus. On Windows, the pointer image is saved too. |
| Paused menus | On | With Menus enabled, time spent in a paused game stays on the replay timeline. Pause the Flashback recording to exclude it. |
| Keep menu open | On | Keeps the pause menu open after you press a recording button. |
| POV Playback | On | Uses the recorded camera and UI between First Person keys, including during export. |
| Smooth Look | Off | Uses the nearest recorded angle. Enable to interpolate angles between samples. |

For example, recording a 2560 × 1440 game at 1080p UI quality still gives you a 2560 × 1440 video
with **Match recorded screen** enabled. Lowering UI quality reduces the amount of data captured.
The camera samples the closest rendered frame to each scheduled capture time. Smooth Look
is optional. The HUD uses a separate clock. The recorder also tries commands for menus, including the vanilla recipe book.
Mods that use Minecraft's standard GUI drawing methods can use the same path.
This covers item previews, tooltips, scalable sprites, clipped lists, rotated 2D elements,
named fonts and inline atlas icons.
For example, JEI's item list and crafting recipe view work through these GUI methods.
JEI is optional. Fluid tiles, enchanted books, potion and arrow colors, and firework star
tints are stored as drawing instructions. The attack indicator retains its contrast effect.
Banner patterns are reconstructed from layer names and dye colors. For other item data,
the recorder compares Minecraft's GUI model keys and glint before using a plain item icon.
A configured mod item can keep the same icon without storing its private settings.
Full-screen overlays scale to fill the playback viewport. The rest of the UI keeps its original
aspect ratio. For older image recordings, the player can only extend the background at the edges.
The inventory preview follows the recorded mouse position using the replay player's model.
Equipment can retain damage and enchantment glint without saving the full item data.
For dynamic textures, item icons and 3D previews that cannot be rebuilt from commands,
the recorder can pack the individual images into a small transparent texture. The rest of
the HUD stays in the command stream, with each image drawn in its original position and order.
If a draw cannot be isolated safely, the recorder saves the entire UI for that frame.
Disable **HUD commands**
before recording if a resource pack or mod changes how the HUD looks during playback.
The command track saves visible text and formatting. It omits click actions and hover data.
Install the same UI mods and resource packs on the editing computer. Each two-second segment starts
with a full command list and reuses unchanged entries until the next segment or image frame.
Use this build on the editing computer too. Older builds cannot display command-only frames.

New recordings also save one-shot effects played directly to the listener, including the
two Nether portal cues. Playback uses the sound resources installed on the editing computer.
Positional sounds still use Flashback. The extra track excludes looping sounds, music,
records and voice. Older recordings have no extra sound events.

With **HUD commands** enabled, the vanilla End poem uses the recorded scroll position and GUI size. Playback
renders the credits with the active resource pack. Older recordings keep their original image frames.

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
The Fabric JAR for Minecraft 26.4.1 is in `build/libs/`.
For Fabric 1.21.11, use the `1.21.11` branch. For Minecraft 1.21.1 on Fabric or NeoForge, use the `1.21.1` branch.

<h1>License</h1>

This project is available under the [MIT License](LICENSE).

Thanks to [TDHunterrr](https://github.com/TDHunterrr/flashback_pov/tree/26.3) for the Minecraft 26.3 port and background Quick Save.
