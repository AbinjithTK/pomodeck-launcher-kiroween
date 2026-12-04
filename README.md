<img src="docs/img/logo.png" alt="PomoDeck" width="240">

# PomoDeck Launcher: Kiroween edition

A haunted Android home screen that still works like a normal one. Every spooky part tells you something: the apps you stopped using rest under headstones, a fallen clock tower keeps your timers and focus, and Pomo, a cracked tomato with a lantern glow inside, helps with whatever you want to get done.

Built for Kiroween 2026, Costume Contest category.

## What is haunted, and why

- **App graveyard.** With Usage access on, an app you have not opened for 21 days turns into a headstone in its own place, on home and in All apps. Tap it and it opens at once with a low rumble, and comes back to life as a normal icon. Nothing is moved, hidden or removed. The rule waits until the phone has 21 days of real usage history, so a new phone never buries everything.
- **Fallen clock tower.** The snapped top of a tower lies tipped at the top left, beside the big time. Its dial shows a running timer as a green bead and a focus round as a ring. A green light flickers at random through soft fog.
- **Spooky Pomo.** Traced to vector from hand-picked art and animated in parts: breathing, blinking, a lantern flicker that sputters now and then, a lit mouth that follows speech, a happy hop, a thinking tilt. No circle behind it. Hold Pomo and a green glow powers up behind it before the menu opens.
- **Focus that holds back apps.** Pick 15, 25, 45 or 60 minutes and the apps that wait. Open one from home and a stop screen asks: Keep focusing, Open for 5 min, or End focus and open. Phone, messages, camera, clock, maps and settings never wait. Nothing is ever locked.
- **Haptics.** A three-pulse chime when focus ends, a swell and thud when Pomo's menu opens, two soft knocks on a waiting app, a rumble when a headstone app wakes.
- **Timers inside the launcher.** "Set a 10 minute timer" in chat runs PomoDeck's own timer with a countdown notification, +1 min and Cancel.
- **Pomo bubble.** Keeps the talk until you tap New. The + button adds a photo, a PDF or a text file, or a screenshot you can draw on before you send it.
- **Hybrid AI.** Firebase AI Logic tries the on-device model first and falls back to the cloud agent, which can use phone tools (open apps, set timers, add notes). The chip shows where each answer really came from.

The original PomoDeck features (ghost apps, haunted apps, app limits, the Deck, Working on, Pomo memory) are all still here.

## Install

1. Download `PomoDeckLauncher-2.0-kiroween.apk` from [Releases](https://github.com/AbinjithTK/pomodeck-launcher-kiroween/releases/latest).
2. If Play Protect blocks it: Play Store, profile picture, Play Protect, gear, turn off scanning, install, turn it back on.
3. Set PomoDeck Launcher as the home app. Android 8 or newer.

## Testing instructions

About 5 minutes.

1. The Graveyard theme is on by default (Settings, Home). For headstones, grant Usage access when Pomo asks, or in Settings.
2. Hold Pomo at the edge. Watch the green glow, then pick Focus. Choose 15 min and an app, Start focus. Tap that app on home to see the stop screen.
3. Tap Ask Pomo and type `set a 2 minute timer`. Watch the bead on the tower dial and the line under the time.
4. In the bubble tap +, then Screenshot. Allow screen sharing, draw a line, tap Add to chat, then send.
5. Headstones show only for apps you have not opened in 21 days, on a phone with that much usage history.

## Build

```
cd android
# android/local.properties: sdk.dir, firebase.projectId, firebase.appId, firebase.apiKey
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Kotlin, Jetpack Compose, minSdk 26, compileSdk 36. Firebase AI Logic (`firebase-ai`, `firebase-ai-ondevice`) with App Check.

## How Kiro was used

The `.kiro/` folder is part of the repo.

- **Steering** (`.kiro/steering/`): `product.md` keeps the product rules (never block, never move apps, palette, Pomo's voice, privacy). `tech.md` keeps the stack, the Windows build limits and the on-device prompt budget. Every spooky idea was checked against "familiar first" before it was built.
- **Specs** (`.kiro/specs/`): `kiroween-graveyard` holds the requirements, design and tasks for this edition. Earlier specs cover ghost apps, haunted apps, local agents, Pomo memory and the chat agent.
- **Hooks** (`.kiro/hooks/`): a secret scan on save and after every agent turn, and a one-tap debug build.
- **Kiro Crew**: the whole edition was built in Kiro Crew chats. A conductor chat sent work to worker sessions (specs, builds, QA on the emulator and the phone, independent reviews), with skills for design review and motion, and MCP servers for the hackathon rules and design references.
- **Crypt Keeper, our Kiro Crew app** ([repo](https://github.com/AbinjithTK/crypt-keeper-kiro-crew)): built during the event to check this repo before submission (secrets, `.kiro`, license, commit window, unpushed work) and to write [`docs/kiro/KIRO_PROOF.md`](docs/kiro/KIRO_PROOF.md). That file lists the specs, steering, hooks, commits by day and the 23 Kiro Crew sessions that built this edition, by title and date.

## License

Apache License 2.0. See `LICENSE`. Assets are listed in `NOTICE`.
