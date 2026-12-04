---
inclusion: always
---
# PomoDeck Launcher: product rules

- A normal Android home screen that helps with whatever the user wants to get done. Familiar first.
- Never block, never hide without a visible way back, never move the user's apps on its own.
- Opt-in for anything that reads usage (Usage Access) or slows an app down.
- Palette (PomoDeck dark): bg #040507, cards #0C1017, tiles #141922, text #E8EAED, muted #8B95A5,
  green #05EC8C (actions, on-phone chip, dock), red #D03535 (Pomo only), blue #3C82E6 (cloud chip).
- App icons are one-colour glyphs. Research: grayscale cuts screen time ~28-38 min/day.
- Pomo: warm, brief, asks never orders, one or two sentences, never claims to be human or a doctor.
- AI via Firebase AI Logic, PREFER_ON_DEVICE; the chip shows the real inferenceSource, never faked.
- Usage data, notes and facts never leave the phone. Typed asks try the on-device model first; without one (or when it fails) the chat falls back to the cloud agent, which can use phone tools. The chat's cloud switch is on by default and can be turned off per chat. Only the message, any file the user attached and goal text are sent. Cloud steps in Working on send goal and step wording.
- No third-party logos or brand names in UI copy, video or submission text.
- Copy: plain words, no em dashes, no arrows.
