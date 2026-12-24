# Introduction

The Yellowroom - Pocong is a third-person horror maze game for Android in which you search a decaying office for a way out while a pocong hops after you.

# About the game

You are an office worker, and the office does not end. Somewhere in its stained corridors is a green door, and it stays locked until you have read every mark left on the walls.

You are not alone while you look. The pocong is a ghost from Malay and Indonesian folklore, still tied from head to foot in its burial shroud. It cannot walk, so it hops, and you will often hear it land before you see it. The office halls are safe, but the corridors between them are not. If it catches you, you wake up back at the entrance and keep the marks you have already read.

## Features

- **Ten mazes.** The first two are small introductions, and mazes seven to ten get progressively bigger. Each escape unlocks the next maze, and the game keeps your best time for each one.
- **3D sound.** Footsteps, landings, dripping water and humming lights come from where they happen, so you can tell which way to run. Headphones are advised.
- **A worn-out office.** Expect gritty wallpaper, flickering fluorescent tubes, fallen lamps with bloom and lens flare, leaking washrooms, and early-2000s CRT monitors that sometimes show a blue error screen.
- **Touch controls.** The left thumb walks and the right thumb looks. Sprint with the runner button or two flicks forward. The use button changes its icon to match what is in front of you.
- **Adjustable graphics.** There are four detail levels, from Low to Ultra, and a choice of 60 or 120 frames per second on phones that support it.
- **Private and offline.** The game has no adverts, asks for no permissions and needs no internet connection.

The game contains a frightening figure, sudden scares and flickering lights.

## Requirements

- Android 10 or later
- OpenGL ES 3.0
- Landscape orientation

# Web demo

The web demo runs in a browser. It has the first three mazes, with the same layouts, rules, models, sounds and lighting as the Android app, and a Google Play badge that leads to the full game.

**Requirements:** a browser with WebGL 2. Tested in Chrome on Windows; current Edge, Firefox and Safari should work but have not been tested. It downloads about 10 MB.

**Controls:** WASD or the up and down arrows walk, the mouse or the left and right arrows look, Shift sprints, E reads and opens, M mutes, Esc pauses. On a phone it uses the same thumb controls as the app.

**To run it on your computer**, serve this folder and open the address in a browser. Opening `index.html` as a file does not work.

```
npx http-server . -p 8080
```

**To put it on a website**, upload only these, keeping the folders as they are:

- `index.html`, `main.js`, `styles.css`
- `vendor/`, `utils/` and `web/` (`web/tools/` can stay behind)

Use HTTPS. Do not upload `android/`, `assets/` or `textures/`.

**To check or rebuild it** (needs Node.js, and ffmpeg for the second command):

```
node web/tools/test.mjs
node web/tools/pack.mjs path/to/ffmpeg
```

The second command remakes `web/textures`, `web/models` and `web/audio` from the Android app's files. Run it after changing the app's art or sounds.

# Screenshots

| | |
|---|---|
| ![Title screen with the game's name and the office worker in a yellow corridor](screenshots/title-screen.jpg) | ![The pocong standing in front of the office worker in a corridor](screenshots/pocong-in-corridor.jpg) |
| Title screen | Face to face in the corridor |
| ![Close view of the pocong's dark face inside its tied shroud](screenshots/pocong-close.jpg) | ![An old CRT monitor on a desk showing a blue error screen](screenshots/blue-screen.jpg) |
| The pocong | A CRT monitor with a blue error screen |
| ![A tiled washroom with two basins and broken mirrors](screenshots/washroom.jpg) | ![The green exit door after every mark has been found](screenshots/green-door.jpg) |
| A washroom | The green door unlocks |

# Credits

The Yellowroom - Pocong was created by **Mohammad Hafiz bin Ismail** ([mypapit.net](https://mypapit.net)).

It uses these third-party works:

| Work | Used for | Licence |
|---|---|---|
| [Filament and gltfio](https://github.com/google/filament) 1.82.0 | 3D rendering and model loading in the Android app | Apache License 2.0 |
| [Kotlin standard library](https://github.com/JetBrains/kotlin) 2.4.21 | Android app code | Apache License 2.0 |
| [AndroidX Annotation](https://developer.android.com/jetpack/androidx/releases/annotation) 1.10.0 | Needed by Filament | Apache License 2.0 |
| [MakeHuman](http://www.makehumancommunity.org/) system assets | The office worker's skin, eyes, brows, lashes, hair and shoes | CC0 1.0 |
| [three.js](https://threejs.org/) r187 | 3D rendering in the web demo | MIT License |
| [Gradle Wrapper](https://docs.gradle.org/current/userguide/gradle_wrapper.html) | Building the Android app | Apache License 2.0 |

The office worker was made in [Blender](https://www.blender.org/) with the [MPFB](https://static.makehumancommunity.org/mpfb.html) add-on. Neither tool is included in the app.

# License

Copyright © 2026 Mohammad Hafiz bin Ismail.

- **Code** is under the [MIT License](LICENSE). This covers the Android app, the web demo, and the build and art scripts.
- **Art** is under the [Creative Commons Attribution-ShareAlike 4.0 International License](https://creativecommons.org/licenses/by-sa/4.0/) (CC BY-SA 4.0). This covers the 3D models, textures, sounds, title lettering, app icon, screenshots and store images. See [LICENSE-ART.md](LICENSE-ART.md) for the details and how to credit it.

The third-party works listed under Credits remain under their own licences.
