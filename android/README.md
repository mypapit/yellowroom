# Android app: structure and important files

This folder holds the Android version of The Yellowroom - Pocong: a native Kotlin app that draws with [Filament](https://github.com/google/filament). It also holds the scripts that make its art and sounds, and the Google Play store material. For the game itself, see the [main README](../README.md).

## Folder structure

```
android/
├── app/
│   ├── build.gradle.kts            app build settings, version and signing
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/net/mypapit/yellowroom/
│       │   │   ├── MainActivity.kt, Tour.kt
│       │   │   ├── core/           maze, rules and level data (no Android code)
│       │   │   ├── render/         3D scene, maze geometry and wall notes
│       │   │   ├── audio/          3D sound mixer and game sounds
│       │   │   └── ui/             touch controls, menus and saved settings
│       │   ├── assets/             models, textures, sounds and licence texts
│       │   └── res/                icon, title lettering, names and theme
│       └── test/                   unit tests that run on the computer
├── dist/store/                     Google Play images and listing texts
├── gradle/wrapper/                 pinned Gradle version
├── tools/                          art, sound and test scripts (not in the app)
└── build.gradle.kts, settings.gradle.kts, gradle.properties, gradlew, gradlew.bat
```

Build output, signing files, APKs, app bundles and `tools/out/` are ignored by Git, so a fresh clone does not have them.

## How the parts fit together

1. `MainActivity` picks a `LevelSpec` from `Levels` and builds a `LevelData` in the background: the `Maze`, its `Dressing` (furniture, lights and drips), the wall geometry and the image files.
2. `Stage` loads that data into Filament while `Menus` shows the loading screen.
3. On each frame, `Hud` has turned touches into `Input`, `Game` applies the rules, `Sound` updates what is heard, and `Stage` draws the result.
4. `Game` reports events such as a mark found or a hop landing through `GameEvents`. `MainActivity` turns them into sounds and messages.

## Source files

All paths below are under `app/src/main/java/net/mypapit/yellowroom/`.

### Entry point

| File | What it does |
|---|---|
| [`MainActivity.kt`](app/src/main/java/net/mypapit/yellowroom/MainActivity.kt) | The app's only activity: runs the frame loop and moves between title, loading, play, pause and win.<br>Connects the game rules to the picture, sound, controls and menus, and handles the back gesture. |
| [`Tour.kt`](app/src/main/java/net/mypapit/yellowroom/Tour.kt) | Test helper for debug builds: jumps to a chosen object or poses the pocong for a screenshot.<br>Also has an autopilot that plays through the mazes by itself. |

### `core/`: maze and rules

| File | What it does |
|---|---|
| [`Levels.kt`](app/src/main/java/net/mypapit/yellowroom/core/Levels.kt) | Lists the ten mazes with their name, seed, size, marks, lighting and pocong speed.<br>Start here to change difficulty or add a maze. |
| [`Maze.kt`](app/src/main/java/net/mypapit/yellowroom/core/Maze.kt) | Builds a maze from its seed: halls, corridors, doors, marks, washrooms and wall pieces.<br>Also holds the shared dimensions, path finding, and `Colliders` for collision and line of sight. |
| [`Dressing.kt`](app/src/main/java/net/mypapit/yellowroom/core/Dressing.kt) | Places furniture, fallen lamps, CRT monitors, ceiling lights, water drips and wall stencils.<br>Uses its own random stream, so changing it never moves a wall; `Prop` maps each object to its model file. |
| [`Game.kt`](app/src/main/java/net/mypapit/yellowroom/core/Game.kt) | The rules of one maze: walking, stamina, doors, marks, the exit, being caught and the camera.<br>Also moves the pocong, and defines `Input` (controls in) and `GameEvents` (events out). |
| [`Rng.kt`](app/src/main/java/net/mypapit/yellowroom/core/Rng.kt) | Small seeded random number generator (mulberry32), the same one the web version uses.<br>The same seed always gives the same maze, so changing it would change every layout. |

### `render/`: picture

| File | What it does |
|---|---|
| [`Stage.kt`](app/src/main/java/net/mypapit/yellowroom/render/Stage.kt) | Owns the Filament scene: loads models, plays animations, flickers the lights and draws each frame.<br>Also defines `Detail` (Low to Ultra) and `LevelData`, the bundle prepared before a maze starts. |
| [`MazeMesh.kt`](app/src/main/java/net/mypapit/yellowroom/render/MazeMesh.kt) | Turns a maze into textured walls, floors, ceilings, skirting boards and wall notes.<br>Splits them into chunks and darkens the corners and edges in advance. |
| [`Glb.kt`](app/src/main/java/net/mypapit/yellowroom/render/Glb.kt) | Packs that geometry into a GLB model in memory, using the `QuadMesh` and `Surface` types.<br>This lets the maze go through the same loader and lighting as the other models. |
| [`Decals.kt`](app/src/main/java/net/mypapit/yellowroom/render/Decals.kt) | Holds the text of the marks and paints them as torn paper notes.<br>Paints the wall stencils too, as worn lettering on a clear background. |

### `audio/`: sound

| File | What it does |
|---|---|
| [`Mixer.kt`](app/src/main/java/net/mypapit/yellowroom/audio/Mixer.kt) | Mixes all voices into stereo, with direction, distance, muffling through walls and echo.<br>Contains no Android code, so the unit tests can run it directly. |
| [`Sound.kt`](app/src/main/java/net/mypapit/yellowroom/audio/Sound.kt) | Decides what is heard: footsteps, hops, humming lights, drips, heartbeat and distant noises.<br>Loads the WAV files, feeds the mixer to the phone's speaker and handles audio focus. |

### `ui/`: controls and menus

| File | What it does |
|---|---|
| [`Hud.kt`](app/src/main/java/net/mypapit/yellowroom/ui/Hud.kt) | Reads touches: left thumb walks, right thumb looks, plus the run, use, sound and pause buttons.<br>Draws the buttons, icons, marks, time, stamina bar, messages and the red danger edge. |
| [`Menus.kt`](app/src/main/java/net/mypapit/yellowroom/ui/Menus.kt) | Builds the full-screen panels: title, maze list, settings, licences, pause, win and loading.<br>All of them are made in code, so there are no XML layout files. |
| [`Prefs.kt`](app/src/main/java/net/mypapit/yellowroom/ui/Prefs.kt) | Saves settings, unlocked mazes, the last maze played and best times on the phone.<br>Unlocks the next maze when one is finished and reports a new record. |

## Tests

These are under `app/src/test/java/net/mypapit/yellowroom/` and need no phone or emulator.

| File | What it does |
|---|---|
| [`core/MazeTest.kt`](app/src/test/java/net/mypapit/yellowroom/core/MazeTest.kt) | Checks that all ten mazes are different, fully reachable and can be finished.<br>Also checks doors, walls and marks, and that the random numbers match the web version. |
| [`core/GameTest.kt`](app/src/test/java/net/mypapit/yellowroom/core/GameTest.kt) | Plays every maze to the end by steering with the same inputs a thumb gives.<br>Also checks the locked exit, the pocong, the camera, and that no furniture blocks a corridor. |
| [`audio/MixerTest.kt`](app/src/test/java/net/mypapit/yellowroom/audio/MixerTest.kt) | Checks that sound direction, distance and muffling through walls behave correctly.<br>Also checks that every WAV loads, the mix never clips and mixing is fast enough. |

## Build and configuration files

| File | What it does |
|---|---|
| [`app/build.gradle.kts`](app/build.gradle.kts) | Sets the app ID, version, Android versions, processor types and the Filament libraries.<br>Reads the signing details from outside the project; see [Building](#building). |
| [`build.gradle.kts`](build.gradle.kts) | Sets the Android Gradle Plugin version for the whole project.<br>Pins the Kotlin compiler to a version that can read Filament's libraries. |
| [`settings.gradle.kts`](settings.gradle.kts) | Names the project and includes its only module, `app`.<br>Limits library downloads to Google's repository and Maven Central. |
| [`gradle.properties`](gradle.properties) | Gives Gradle 3 GB of memory and turns on the build cache.<br>Also turns on AndroidX. |
| [`gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties) | Pins the Gradle version that `gradlew` downloads and runs.<br>Change it together with the Android Gradle Plugin, because each plugin version needs a minimum Gradle version. |
| [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) | Declares the app, its single landscape activity and the OpenGL ES 3.0 requirement.<br>Sets the full name for the app and the shorter name shown under the icon. |

## Assets and resources

| Folder | What it holds |
|---|---|
| [`app/src/main/assets/models/`](app/src/main/assets/models) | GLB models of the office worker, the pocong, furniture, doors, lights and monitors.<br>`worker.glb` and `pocong.glb` also contain the animations. |
| [`app/src/main/assets/textures/`](app/src/main/assets/textures) | JPEG textures for wallpaper, washroom tiles, carpet and ceiling.<br>Names ending in `_c` are colour and `_n` are surface relief (normal maps). |
| [`app/src/main/assets/audio/`](app/src/main/assets/audio) | Every sound, as 16-bit mono WAV files at 32 kHz.<br>Numbered files such as `step0.wav` to `step3.wav` are variations picked at random. |
| [`app/src/main/assets/licences/`](app/src/main/assets/licences) | The texts shown under Settings > Licences.<br>Keep `notices.txt` in step with the credits in the main README. |
| [`app/src/main/res/`](app/src/main/res) | The launcher icon layers, the title lettering, the app names and the full-screen theme.<br>The title and icon images are in `drawable-nodpi/`. |
| [`dist/store/`](dist/store) | The Google Play icon, feature graphic, screenshots and title lettering.<br>`listing/` has the store texts in English (`en-US`) and Malay (`ms-MY`). |

## Tools

These scripts run on the computer and are not part of the app. They write to a folder you give them or to `tools/out/`, except where noted.

### Art and sound

| File | What it does |
|---|---|
| [`tools/audio/sounds.py`](tools/audio/sounds.py) | Generates every sound in the game from code, with no recordings.<br>Needs Python with numpy. |
| [`tools/blender/pocong.py`](tools/blender/pocong.py) | Builds the pocong: shroud, face, ties, skeleton and textures.<br>Also makes its Idle, Hop and Lunge animations. |
| [`tools/blender/worker_body.py`](tools/blender/worker_body.py) | Office worker, part 1: makes the body and drapes the shirt and trousers. Needs the MPFB add-on.<br>Runs `worker_assets.py` for the skin, eyes, hair and shoes when `MH_ASSETS` is set. |
| [`tools/blender/worker_dress.py`](tools/blender/worker_dress.py) | Office worker, part 2: adds the collar, tie, lanyard, belt, watch and cloth textures.<br>Also makes the Idle, Walk and Run animations and exports the finished model. |
| [`tools/blender/props.py`](tools/blender/props.py) | Builds the fallen lamp, the three CRT monitors, the basin, the toilet and the puddle.<br>The monitors use the screen images drawn by `make_screens.ps1`. |
| [`tools/blender/pack.py`](tools/blender/pack.py) | Converts the older web version's props into compact models for the app.<br>Also converts the PNG textures to JPEG. |
| [`tools/blender/walls.py`](tools/blender/walls.py) | Generates the wallpaper, carpet and ceiling textures as PNG files.<br>Makes the washroom tiles only when `tile` is named on the command line. |
| [`tools/blender/texlib.py`](tools/blender/texlib.py) | Shared helpers for noise, blur, colour mixing and normal maps.<br>Used by `pocong.py`, `walls.py` and `title.py`. |
| [`tools/make_screens.ps1`](tools/make_screens.ps1) | Draws the three CRT screen images: blue error screen, spreadsheet desktop and text terminal.<br>Run it before `props.py`. |

### Icon and store images

| File | What it does |
|---|---|
| [`tools/blender/icon.py`](tools/blender/icon.py) | Renders the pocong's face over worn wallpaper for the app icon layers.<br>Also makes the 512-pixel Google Play icon. |
| [`tools/blender/title.py`](tools/blender/title.py) | Paints the game's title lettering as worn brush strokes, without a font.<br>`title_crop.ps1` then crops it and overwrites the app's `title.png`. |
| [`tools/blender/store_art.py`](tools/blender/store_art.py) | Renders the scene for the Google Play feature graphic from the game's own models.<br>`store_grade.py` adds glow and contrast, then `store_title.ps1` adds the lettering. |
| [`tools/store_shots.ps1`](tools/store_shots.ps1) | Turns chosen phone captures into Google Play screenshots without transparency.<br>The list of captures to use is written in the script. |

### Building and checking

| File | What it does |
|---|---|
| [`tools/run.sh`](tools/run.sh) | Builds the debug app, then installs and starts it on the emulator `emulator-5554`.<br>Saves a screenshot and prints the game's log lines. |
| [`tools/shots.sh`](tools/shots.sh) | Sends `Tour.kt` commands to the running debug app and photographs each place.<br>Joins the pictures into one contact sheet with `sheet.sh`. |
| [`tools/bl.sh`](tools/bl.sh) | Runs a Blender script with the Blender profile that has MPFB installed.<br>Set `BLENDER_USER_RESOURCES` to that profile first. |

`run.sh` and `bl.sh` contain Windows install paths, so change those on another computer.

## Building

Run these from this folder with JDK 17 or later and the Android SDK installed. On macOS or Linux, use `./gradlew`.

| Command | Result |
|---|---|
| `.\gradlew.bat :app:testDebugUnitTest` | Runs the unit tests |
| `.\gradlew.bat :app:assembleDebug` | Debug APK in `app/build/outputs/apk/debug/` |
| `.\gradlew.bat :app:bundleRelease` | Signed store bundle in `app/build/outputs/bundle/release/` |

The release bundle needs the owner's signing details in `<home>/yellowroom-signing/signing.properties`, or in a file named with `-Pyellowroom.signing=<file>`. Without them `bundleRelease` stops with an error, and a release APK is signed with the computer's debug key. Never commit that file.
