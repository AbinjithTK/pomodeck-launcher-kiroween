# Demo video plan (under 3:00, 1080x1920 phone footage in a 16:9 frame)

Rules: real phone footage only, own music, no third-party app names or logos on screen, show Kiro in use, public on YouTube.

## Who records what

- A = the agent records over adb (no touch needed, uses debug extras). Done after the last build is installed.
- U = you record on the Redmi with the built-in screen recorder (needs touch). Turn on "show touches" if you can.

## Shot list with voice-over

| # | Time | Shot | Who | Voice-over |
|---|---|---|---|---|
| 1 | 0:00-0:10 | Home at night, haunted hour on, ghosts drifting, trails, fog | A | You unlock your phone for one message. Twenty minutes later, you're still there. |
| 2 | 0:10-0:20 | Daytime home: tower, clock glitch, headstones | A | This is PomoDeck. It looks like a normal home screen. But it's haunted, and every ghost is on your side. |
| 3 | 0:20-0:35 | Ghost guide: welcome, tower spotlight, swipe step, hold step | A | On first open, Pomo shows you around on your real home screen. Skip it any time, or replay it later. |
| 4 | 0:35-0:50 | Tap a headstone app, it opens with a rumble | U | Apps you haven't opened in three weeks rest under headstones. One tap brings them back. |
| 5 | 0:50-1:05 | Tap the tower, focus sheet, pick 25 min and an app, start | U | Tap the tower to focus. Pick the apps that should wait. |
| 6 | 1:05-1:15 | Tap the waiting app, stop screen, Keep focusing | U | Open one anyway, and Pomo asks. Calls, messages and maps never wait. Nothing is ever locked. |
| 7 | 1:15-1:25 | Hold Pomo: green glow powers up, menu opens, Break 5 min | U | Hold Pomo for chat, focus and settings. Need a breather? Take a five minute break. |
| 8 | 1:25-1:45 | Settings, Haunted hour, drag the band on the dial, hit the 7 hour stop | U | At night comes haunted hour. You choose when. It can never be shorter than seven hours. |
| 9 | 1:45-2:05 | Haunted hour: ghosts wander, one swells toward you, catch one to open, moon chip, Not tonight | U + A | Your apps turn into restless ghosts. You can still open anything. Catch it, or long-press. It just makes you want to put the phone down. |
| 10 | 2:05-2:25 | Chat: "make a weather widget for Kochi", Build, live card, Put on home; "set a 10 minute timer", bead on the tower | U | Pomo does real work. It finds a real data source, tests it live, and builds the widget. Timers show right on the tower. |
| 11 | 2:25-2:35 | Bubble +, Screenshot, draw, Add to chat | U | Show Pomo what you see. Draw on a screenshot and ask. |
| 12 | 2:35-2:52 | Kiro Crew dashboard: worker agents, a spec, steering, the secret-scan hook | U (PC screen) | Built with Kiro Crew: parallel agents, specs, steering and hooks, tested on a real phone every step. |
| 13 | 2:52-2:58 | End card: logo, "Your phone, on your side." | A | PomoDeck. Your phone, on your side. |

## Agent-recorded clips (A)

Recorded with `adb shell screenrecord --time-limit` on the Redmi, pulled to `F:\Abin\bh-wt-kiroween\promo\raw\`:
- `hh_night.mp4` haunted hour forced (`--ez hauntNow true`), 15 s
- `home_day.mp4` normal home, 10 s
- `tour_0.mp4` to `tour_9.mp4` each tour step (`--ei tourStep N`), 4 s each
- `settings.mp4`, `dial.mp4` (`--es settingsAt top`, `--es settingsAt haunted`), 5 s each
- `allapps.mp4` (`--ez allApps true`), 5 s
