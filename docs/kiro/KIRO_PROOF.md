# How pomodeck-launcher-kiroween was built with Kiro

Written by the Crypt Keeper, a Kiro Crew app, from the repository itself. Every line below is read from git and the `.kiro` folder.

Last check: 2026-12-04T20:01:06+00:00. 7 passed, 1 to look at, 0 failed.

## Specs (13)

- `agent-chat`: design.md, requirements.md, tasks.md, 5 of 7 tasks done
- `app-limits`: design.md, requirements.md, tasks.md, 4 of 5 tasks done
- `deck`: design.md, requirements.md, tasks.md, 6 of 7 tasks done
- `edit-home`: design.md, requirements.md, tasks.md, 7 of 8 tasks done
- `ghost-apps`: design.md, requirements.md, tasks.md, 7 of 9 tasks done
- `haunted-apps`: design.md, requirements.md, tasks.md, 8 of 10 tasks done
- `kiroween-graveyard`: design.md, requirements.md, tasks.md, 10 of 11 tasks done
- `local-agents`: design.md, requirements.md, tasks.md, 7 of 8 tasks done
- `peek-panel`: design.md, requirements.md, tasks.md, 0 of 6 tasks done
- `pomo-living`: design.md, requirements.md, tasks.md, 7 of 9 tasks done
- `pomo-memory`: design.md, requirements.md, tasks.md, 6 of 7 tasks done
- `web-nano`: design.md, requirements.md, tasks.md, 5 of 7 tasks done
- `working-on`: design.md, requirements.md, tasks.md, 9 of 11 tasks done

## Steering (2)

- `product`: PomoDeck Launcher: product rules
- `tech`: Tech rules

## Hooks (4)

- `build-debug-apk`
- `secret-scan-on-agent-stop`
- `secret-scan-on-save`
- `secret-scan`

## Skills (3)

- `design-everyday-things`
- `impeccable`
- `onboarding-architect`

## Kiro Crew sessions (23)

Sessions the owner chose to list. Titles and dates only, no chat text.

- 2026-11-29 Design brief for the new PomoDeck home screen: home layout brief, worker session
- 2026-11-29 v1.4 Mobbin design references: real reference screens through the Mobbin MCP
- 2026-11-30 Launcher basics from the open-source research: core launcher features
- 2026-11-30 Widget Studio W3: HTTP connections: live API widgets
- 2026-11-30 Widget Studio W4: MCP connections: MCP backed widgets
- 2026-11-30 Onboarding spec for PomoDeck: onboarding spec
- 2026-11-30 Ghost flight and collisions with icons: haunted app ghost motion
- 2026-11-30 QA r11: test v1.5 on emulator: independent QA worker
- 2026-11-30 Spec: build widgets in chat: spec for chat widgets
- 2026-11-30 v1.6 Pomo quick menu core and Quiet helper: hold Pomo quick menu
- 2026-11-30 v1.6 simpler Settings in six plain sections: settings rework
- 2026-11-30 Fix: cloud asks hang forever: cloud agent fix
- 2026-12-02 Spec: Pomo learns you loop: learning spec
- 2026-12-02 Review the Pomo learns you spec: independent spec review
- 2026-12-03 Build Pomo learns you, slices 1 and 2: spec slices built
- 2026-12-03 Audit: make every Pomo line real AI: audit worker
- 2026-12-03 Build v1.9 S0a: honest AI chip, no fixed Pomo lines: on-device and cloud chip
- 2026-12-03 QA v1.9 real AI everywhere, then Redmi install: QA on emulator and phone
- 2026-11-25 Home Screen UI Overhaul and Widgets: conductor chat running the workers
- 2026-11-30 Push Pomodeck Launcher to GitHub: main build chat: graveyard, tower, spooky Pomo, focus, haunted hour, Crypt Keeper
- 2026-12-04 Ghost guide onboarding worker: spotlight tour on the real home
- 2026-12-04 UI and UX audit worker: read only audit of every screen
- 2026-12-05 Haunted Hour Android App Polish: haunted hour, dial, ghost trails

## Commits by day (176 in total)

- 2026-11-29: 49
- 2026-11-30: 74
- 2026-12-01: 11
- 2026-12-03: 14
- 2026-12-04: 20
- 2026-12-05: 8

## Changes to .kiro

- `b739b62` 2026-12-04T21:42 Kiroween edition 2.0: README, kiroween-graveyard spec, cloud fallback steering, design sources
- `40b69c9` 2026-11-30T20:09 Add impeccable and design-everyday-things design skills with usage note
- `e02473c` 2026-11-30T15:01 Add onboarding-architect skill with benchmarks and PomoDeck tokens
- `68a3819` 2026-11-30T02:25 Add judge rounds, research, reviews, v1.4 design spec, peek-panel spec and work notes (docs only)
- `950014d` 2026-11-30T01:02 Docs for v1.3: chat agent, lanes, limits, new home, ghost that stays; specs
- `79c79ef` 2026-11-29T19:07 v1.1: check-ins off by default, Undo names the change, one source of copy, docs and specs for the li
- `6126420` 2026-11-29T15:43 Docs: privacy wording matches per-ask consent, release link, copy cleanup
- `a63ef3e` 2026-11-29T14:12 Specs for built features, current DESIGN.md, filled README
- `29c0027` 2026-11-29T13:34 Add Kiro hooks, Apache 2.0 license, NOTICE, README skeleton, gitignore
- `d5ff31d` 2026-11-29T10:37 Ghost apps: usage-based ghosts, long-press card, opt-in offer, Kiro spec
- `fce4ca9` 2026-11-29T10:28 Research-backed design plan, Kiroween checklist, Kiro steering
