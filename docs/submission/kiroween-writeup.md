# PomoDeck Launcher: Kiroween edition. Submission write-up

Category: Costume Contest

## Tagline

Your phone's home screen is haunted, and every ghost is on your side: forgotten apps rest under headstones, a fallen clock tower keeps your time, and at night your apps turn into restless ghosts that tell you it's time to sleep.

## Inspiration

Most of us unlock the phone for one message and look up twenty minutes later. Nobody chose that. It happens a little at a time, every day, and it is worst at night, when one more scroll costs us sleep.

Apps that fight this usually lock things, nag, or shame. People turn them off within a week.

We wanted the opposite: a home screen that still feels like a normal phone, where the spooky parts are not decoration but signals. A costume that does a job. If a ghost moves, it is telling you something. If a stone appears, it means something. Everything stays one tap away, so you never feel trapped.

## What it does

PomoDeck Launcher replaces your Android home screen. The Kiroween edition turns every useful signal into something haunted.

**App graveyard**
An app you have not opened in 21 days turns into a headstone in its own place, on home and in All apps. Tap it and it opens with a low rumble and comes back to life. You see at a glance what you have stopped using, without a settings page or a report.

**The fallen clock tower**
The snapped top of a clock tower lies at the top of home, beside the time. Its dial carries your timer as a green bead and your focus round as a ring that drains. The time flickers with the tower lamp and glitches now and then, like a failing sign.

**Haunted hour**
At night, from 22:00 by default, your apps turn into ghosts that wander the screen, swell toward you, drift off the edge and come back somewhere else, leaving soft green trails through the fog. You can still open any app: catch its ghost, or long-press for Open now, or search. A small moon chip at the top shows how much of the night has passed. You pick the window on a 24 hour dial, and it can never be shorter than 7 hours, because that is roughly how much sleep an adult needs. Need a moment? Cool down 5 min from Pomo's menu, or Not tonight.

**Focus that holds back apps**
Pick 15 to 60 minutes and the apps that wait. Open one from home and a stop screen asks: keep focusing, open for 5 minutes, or end focus. Calls, messages, camera, maps and settings never wait. Break 5 min pauses everything and moves the end. A three-pulse chime and a notification tell you when the round ends.

**Spooky Pomo, your side agent**
A cracked tomato with a lantern glow inside. It breathes, blinks, flickers, hops when happy, and its mouth glows as it speaks. Hold it and a green glow powers up its menu: chat, talk, focus, settings. Pomo can do things for you: open apps, set timers, build live widgets from real data, organise your home into sections, all shown as cards you confirm first.

**Ghost guide**
On first open, Pomo floats over your real home screen and points at each part with a soft spotlight: the tower, a headstone, the swipe up for search, the hold menu, editing home. You can skip at any step, close it, or replay it from Settings.

**Felt, not just seen**
Haptics are designed per moment: a swell and thud when Pomo's menu opens, two soft knocks on a waiting app, a rumble when a resting app wakes, a chime when focus ends.

## How we built it: the Frankenstein inside the costume

We stitched together very old ideas and very new technology, each chosen because it does one job well.

**The latest**
- **Firebase AI Logic with hybrid inference.** Everyday commands are parsed on the phone first, with no model. Questions try the on-device model (PREFER_ON_DEVICE) and fall back to cloud Gemini. A chip under each answer shows the real inference source.
- **A real agent loop with function calling.** The cloud agent can take up to 6 steps and has more than 40 tools covering the launcher: open and hide apps, limits, focus, timers, widgets, sections, settings. Every change waits for a Confirm card.
- **Live voice.** Talk to Pomo through a live audio session that has the same tools as chat, kept alive by a foreground service.
- **Widgets from a sentence.** Pomo reads a store of public APIs, picks the right ones, makes a real call, builds the widget on the real fields and tests it on live data before showing it. No mock widgets. The phone then runs it with no model.
- **App Check and Remote Config** protect and tune every request.
- **Screenshot markup.** Media projection captures the screen, you draw on it, and it goes into the chat as a picture.

**The old, brought back**
- **Neon sign glitches.** The clock text splits into green and blue, tears a thin slice sideways and blinks out for a frame, the way a failing sign does.
- **Film grain and fog.** One noise tile made once and shifted every frame gives a cheap, living grain. Layered fog bands drift at different speeds.
- **Tamagotchi-style character.** Pomo has moods (calm, happy, sleepy, concerned, thinking) driven by what you are doing, not by a script.
- **The haunted house trick.** Things that move on their own, eyes in the dark, a lamp that flickers. Old horror language used as a signal system.

**The craft**
- Pomo's art was traced to vector in Illustrator by script, split into parts by a small Python tool that writes Kotlin drawing code, and animated in Jetpack Compose with all timing kept in plain, unit-tested code.
- Every moving thing runs in the draw phase from one shared clock, so the home screen does not recompose every frame. Everything stops when home is not visible and goes still when the phone's animations are off.
- Android usage stats, foreground services, notifications and haptics are all used directly, with fallbacks for phones that kill background work.
- About 1,000 unit tests cover the rules: the 7 hour minimum, midnight crossing, ghost paths staying on screen, focus breaks, the tour, privacy routing.

## The problem it solves, and who for

Late-night phone use is one of the most common habits people want to change, and the tools on offer either lock you out or get ignored. PomoDeck works for anyone with an Android phone: students before exams, working people who want their evenings back, parents who want calmer nights. It never blocks and never moves your apps on its own, so people keep it installed.

## Startup angle

A launcher is the most-seen screen on a phone, so it is the right place to help. The free version covers the core. Paid upgrades can add more haunted themes and characters, custom widget packs and shared family settings. Because private data is handled on the phone, the running cost per user stays low, and the cloud is used only when it adds real value.

## Challenges

- Making it spooky without clutter. Early versions had scenery, grave cards and a full tower. We cut each back until only the parts that carry meaning stayed.
- Making annoying feel fair. Haunted hour has to make you want to put the phone down, and still let you open anything at once.
- Smooth motion on a mid-range phone. One clock, the draw phase, and no per-frame layout work.

## What we learned

Theme works best when it explains state. A headstone says "you stopped using this" faster than any label, and wandering ghosts say "it's late" better than a reminder.

## What's next

More characters and themes, a weekly sleep and focus summary built on the phone, and letting the graveyard suggest which resting apps to let go.

## How Kiro was used (field: main technology requirement)

- **Kiro Crew** was the main tool. One long chat acted as the lead, and it sent focused work to worker agents running in parallel: one rebuilt the onboarding while another audited the whole UI for confusing spots, one built haunted hour while the lead fixed the clock glitch. Each worker got a written brief with a deadline, file ownership and a test plan, and reported what it saw on the real phone.
- **Specs** in `.kiro/specs/` (13 of them, including `kiroween-graveyard`) hold requirements in EARS form, a design and a task list. Workers built against them and marked tasks done only after tests passed.
- **Steering** in `.kiro/steering/` keeps the product rules (never block, never move apps, palette, Pomo's voice, privacy) and the tech rules (stack, build limits on Windows, prompt budget). It stopped many bad ideas early, for example a haunted hour that locked apps.
- **Hooks** in `.kiro/hooks/`: a secret scan on every save and after every agent turn, which keeps Firebase keys out of the repo, and a one-tap debug build.
- **Skills**: impeccable (UI critique and polish), design-everyday-things (usability audit), onboarding-architect (the ghost guide), plus motion and video skills.
- **MCP**: the Devpost server to read the rules and fill this submission, a design reference server for real screen patterns, Firebase skills for AI Logic setup, and desktop automation to drive Illustrator for the vector art.
- **Testing**: randomised tests run each rule hundreds of times with seeded random input (ghost paths, dial drags, focus breaks), in the spirit of property-based testing, next to normal unit tests.
- **Real-device checks**: agents installed every build on a real phone over adb, took screenshots and short recordings, read them, and fixed what looked wrong before reporting.

## Pre-existing work (field: disclosure)

The base launcher was started on Nov 29, 2026, inside the Kiroween submission period, and was also entered in another hackathon (#BuildHybridAI, repo AbinjithTK/pomodeck-launcher). This repo carries that full history. All Kiroween work came after: the graveyard theme, headstones, clock tower, spooky Pomo, ghost guide onboarding, haunted hour, focus with breaks, haptics, built-in timers, sections, screenshot markup and the UI audit fixes. The PomoDeck tomato icon and brand come from my earlier PomoDeck app.

## Testing instructions (field: for judges)

1. Install the APK from the repo's latest release and set PomoDeck Launcher as the home app. Android 8 or newer.
2. Follow the ghost guide, or skip it. Replay it any time in Settings, About and help.
3. Hold Pomo at the right edge to open the menu: chat, focus, settings.
4. Settings, Haunted hour: turn it on and drag the band on the dial so the window includes the current time. Go home to see the ghosts. Tap the moon chip at the top for Not tonight.
5. Start focus from the tower or Pomo's menu, pick an app, then tap that app on home.
6. Swipe up on home for all apps and search.
7. Headstones show for apps not opened in 21 days, on a phone with that much usage history and Usage access on.
