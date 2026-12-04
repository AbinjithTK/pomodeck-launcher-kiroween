# Kiroween graveyard: design

## Look
- Background: one dim layer under the grid, a few grave shapes and fog, no props over icons.
- Headstone tile: the same tile size as a normal icon, shaped as a stone with the app glyph engraved. No badges.
- Clock tower (`ui/ClockTower.kt`): only the snapped top, fallen right. The dial carries the marks from `domain/Tower.kt` (`TowerMarks`).
- Spooky Pomo: traced to vector from the reference art, ghost removed, split into parts (body, cracks, leaves, eyes, mouth, inner glow, fog). `design/pomo-spooky/svg_parts.py` turns the SVG into `ui/SpookyPomoArt.kt`. `ui/SpookyPomo.kt` draws it and `domain/SpookyMotion.kt` holds the timing, so motion is unit tested without a screen.
- Hold menu: `HoldGlow` and `HoldCharge` grow a green glow behind Pomo while the finger is down.

## Behaviour
- Headstone rule: with Usage access, an app is a headstone only when the oldest real open of any app is more than 21 days back and this app had no open in that time. This stops every app turning into a stone on a fresh install.
- Focus (`domain/Focus.kt`, `focus/FocusService.kt`): the round lives in `FocusStore`, so it survives the service being killed. `FocusService` shows the countdown and, with Usage access, checks every 15 s for a waiting app opened outside home, nudging at most once per 4 min per app. Coming back to home restarts the service if the phone stopped it.
- Timers (`domain/PomoTimer.kt`, `focus/PomoTimers.kt`): one `TimerService` for all timers, same restart rule.
- Haptics (`ui/Haptics.kt`): one helper with named patterns and a plain click fallback.
- Bubble: up to 40 turns. Attachments (`chat/Attach.kt`) are copied into the app folder, pictures shrink to 1600 px, and a message with a file goes to the cloud agent because the on-device model reads text only.
- Screenshot (`CaptureService`): Android asks for screen sharing each time. `ui/Markup.kt` is the drawing screen.
