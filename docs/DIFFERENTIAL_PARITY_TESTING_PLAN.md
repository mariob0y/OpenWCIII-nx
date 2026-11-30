# Differential Campaign Parity Testing Plan & Operator Runbook

**Updated:** 2026-11-29  
**Scope:** Automated behavioral, trigger, AI, persistence, and visual parity verification of OpenWCIII (`OpenWCIII-nx`) against retail **Warcraft III `1.31.1.12164`** across all single-player campaigns (Reign of Chaos, The Frozen Throne, Interludes, and Founding of Durotar) without hand-playing.

---

## Part I — Detailed Testing Plan

### 1. Why `.w3g` Replays Are Not the Right Oracle
1. **Retail Warcraft III does not record `.w3g` replays in Single-Player Campaign mode.**
2. Even if campaign maps are repacked as Custom/LAN maps to force `.w3g` recording, **raw input replays fail as cross-engine parity oracles**:
   - `.w3g` records *player commands*, not *game state*.
   - Tiny differences in A* pathfinding tie-breaking, unit separation/collision, PRNG (`GetRandomInt`/`GetRandomReal`), or float evaluation order cause butterfly-effect desyncs where subsequent orders click dead units or empty terrain.
   - Desyncs give a binary pass/fail with zero diagnostic pinpointing, and non-desyncing runs still miss untaken branches, numeric formulas, cameras, and audio/cinematic timing.

### 2. Core Architecture: Retail WC3 `1.31.1` as an Automated Differential Oracle
We use **JASS itself** as the shared recorder, state observer, and reactive driver across both retail **Warcraft III `1.31.1.12164`** and **OpenWCIII**:

```
  Template / Campaign .w3m|.w3x
               │
        MpqMapPatcher (pure Java MPQ v1)
        replaces or instruments war3map.j
               │
       ┌───────┴───────┐
       ▼               ▼
Retail WC3 1.31.1   OpenWCIII-nx
(-loadfile)         (-loadfile)
       │               │
  PreloadGenEnd    PreloadGenEnd
  (CustomMapData)  (preloadGenDir)
       │               │
       └───────┬───────┘
               ▼
    TraceParser + TraceDiffer
     (EQ / APPROX / EVENT / SNAP)
               │
               ▼
    ParityScorecardGenerator
  (Coverage % / Match % / Lower Bound %)
```

- **Shared Trace Transport (`PreloadGenClear` / `PreloadGenStart` / `Preload` / `PreloadGenEnd`):**
  - Retail WC3 `1.31.1` writes `Preload(...)` lines to `%USERPROFILE%\Documents\Warcraft III\CustomMapData\<file>` with zero DLL injection or memory hacking.
  - OpenWCIII implements the exact same natives in `PreloadGenBuffer.java` + `Jass2.java`, writing to `-Dwarsmash.preloadGenDir` and exiting automatically upon seeing `PARITY_TRACE_DONE`.
- **Two-Tier Trace Diffing (`TraceDiffer`):**
  - **Strict equality (`EQ`, `SNAP` with `tol=0`, `EVENT`):** quests, triggers, hero XP/level/stats/skills/items, gold/lumber/food/tech, `GameCache` key/value outputs, transmissions/cinematics order, victory/defeat, AI wave composition.
  - **Bounded tolerance (`APPROX`, `SNAP` with `tol>0`):** continuous physics—unit `(x, y)` positions ($\pm \varepsilon$), combat durations ($\pm \Delta t$), mid-fight HP/MP.

### 3. Four-Layer Parity Pyramid

#### Layer 1 — Differential Engine & Mechanic Micro-Tests (`:desktop:differentialParityTest`)
Standalone `.w3m` maps cloned from a clean retail template (`(2)bootybay.w3m`) with custom `war3map.j` scripts, executed identically on retail WC3 `1.31.1` and OpenWCIII.

| Domain / suite | Status | Coverage Focus |
|---|---|---|
| `jass_core` | Live, 40/40 | Arithmetic, `S2I`/`R2I`/strings, recursion, `TriggerEvaluate`/`TriggerExecute`, `TriggerSleepAction`, `ForGroup`, timers, `GameCache` & `FlushGameCache` |
| `jass_natives` | Live, 78/78 | `S2I`/`S2R`/`R2S`/`R2SW` edge cases, 32-bit real/integer behaviour, `StringHash`, gamecache store/flush/re-init/`RestoreUnit` |
| `combat_mechanics` | Live, 20/20 | Unit base stats (RoC vs TFT balance), attack/armor multipliers, `UnitDamageTarget`, `EVENT_UNIT_DAMAGED`/`GetEventDamage`, kill credit, hero XP tables, item stat bonuses |
| `spells_and_orders` | Live, 10/11 | Skill learning, Holy Light heal/mana, Storm Bolt damage/stun buff |
| `spell_events` | Live, 112/112 | Order, timing and mana of the five spell events (Holy Light, Storm Bolt, interrupted Blizzard, aborted cast, Thunder Clap) |
| `hero_progression`, `_tft` | Live, 108/108, 104/104 | XP thresholds, kill XP, `SetHeroLevel`/`UnitStripHeroLevel`, revive, ability availability, RoC vs TFT data |
| `hero_roster`, `_tft` | Live, 36/36 each | `ReviveHero` roster limit (18 RoC / 20 TFT), `GetPlayerTechCount` for heroes/units removed alive or dead, `GetPlayerTechMaxAllowed` |
| `ai_and_economy` | Live, 31/32 | Player state, food (cap ceiling 90 RoC / 100 TFT), costs, training/construction/research timing, harvesting, tech limits, preplaced units/destructables |
| `triggers_and_events` | Live, 75/75 | Synchronous dispatch, conditions, handler sleeps, region enter/leave, orders, ownership change, unit state, items, self-destroying triggers, enumeration, timers, null handles |
| `unit_removal` | Live, 47/47 | What scripts see of a unit `RemoveUnit` took out (same tick vs later), hidden units, enumeration by player/rect/range, food, null-handle natives |
| `sleep_timing` | Live, 30/31 | Real duration of `TriggerSleepAction` waits (0.1 s scheduler grid) from map init and from timers; `PolledWait` |
| `aura_move_speed` | Live, 42/42 | Unholy Aura's move speed bonus with `SetUnitMoveSpeed`: a hero made at run time and one made during map initialization, and the aura made unavailable after and before it is learned |
| `campaign_natives` | Live, 71/72 | The scorecard's most-used untested campaign natives (unit color, move speed, fog modifiers, player state events, items in rects and slots, sleep, weather, effects, Preloader, CommandAI), time of day out of range, `autoharvestgold`, `IssueBuildOrder`, `GetPlayerStructureCount` |
| `player_slots`, `_tft` | Live, 155/155, 154/154 | Player slot layout, neutral indices, aliasing, death event registration |
| `ai_entangle` | Live, 484/484 | Gold mines entangled with no order by a computer player's trees (Tree of Life, Ages, corrupted), made during map initialization and at run time; the user's tree; mines 500–1500 away; timing to 0.1 s |
| `ai_entangle_campaign` | Live, 86/112 (open) | A campaign AI (`n02_yellow.ai`) ordering its Tree of Ages to entangle a mine 780 away; the rest is retail placing the mine 52 further at creation |
| `entangle_far_order` | Live, 486/636 (open) | A rooted Tree of Ages ordered to entangle a mine out of range (user and computer), in range, and after uprooting; most of the rest is retail moving structures at creation |
| `ai_entangle_reach` | Live, 120/120 | A campaign AI with four trees whose mines are 2380 or more from its start location entangles none |
| `empty_slot_combat` | Live, 14/14 | Units of a player slot the map does not set up (controller, enemies, who is hurt); a ghoul's tree weapon never hits a unit |
| `paused_target` | Live, 10/10 | Units pick and hurt a paused enemy; a paused unit does not fight back |
| `hostile_zero_damage` | Live, 8/8 | A 0 damage event on a Neutral Hostile building from an idle unit whose player treats Neutral Hostile as an ally while Neutral Hostile treats it as an enemy (human03); the event's `t15` matches our random phase by chance |
| `hostile_alert_rules` | Live, 49/49 | Neutral Hostile structures' alert: range 800 plus collision, re-arming, owners, critters, paused, hidden, invulnerable, a structure made later |

New suites live in `MicroTestSpecsExtended.java` (Java text blocks). A spec body that defines `function PT_MainInit takes nothing returns nothing` gets it called from the map's `main`, i.e. during map initialization like a campaign's init triggers; `PT_StartTest` runs from a 0.05 s timer.

#### Layer 2 — Instrumented Differential Campaign Runs (`:desktop:campaignDifferentialPilot`)
Non-destructive copies of retail campaign maps (`wc3data/war3.w3mod/campaign/*.w3m|*.w3x`) instrumented by `CampaignInstrumenter.java`:
1. **Prelude:** sets difficulty (`--difficulty 0|1|2`) and seeds prior-chapter `GameCache` carryover when chaining chapters.
2. **State & Event Observer:** automatically detects `MAP_CONTROL_USER` (`user_slot`), logs periodic `SNAP` records (resources, food, unit counts, all heroes' type/level/XP/stats/HP/MP/position, time-of-day) and discrete `EVENT` records (deaths, level-ups, quests, spells).
3. **State-Reactive Driver (`--driver-jass`):** issues high-level orders keyed off live state (e.g., *"when hero idle and quest X active, attack-move to region Y"*) rather than brittle tick numbers so both engines follow the same mission trajectory without butterfly desyncs.

#### Layer 3 — Scaling to All 97 Campaign Maps (Reactive Auto-Player Bot)
Split full-campaign automation into two passes using tiny 10–20 line per-map hint files (for special puzzle/waygate/zeppelin mechanics):
1. **Pass A — Cheat-Assisted Trigger Coverage Bot:** generic bot following quest pings, `gg_rct_*` regions, hostile objectives, and items with god-mode/damage boost to traverse the entire trigger graph, optional quests, cinematics, and `GameCache` handoffs across all campaigns in minutes.
2. **Pass B — Normal-Difficulty Economy/Combat/AI Bot:** generic player AI loop (harvest $\to$ expand $\to$ tech $\to$ train $\to$ attack-move) run in both retail WC3 and OpenWCIII (Layer 2), freezing passing OpenWCIII runs as `MissionReplayLog` headless CI regressions.

#### Layer 4 — Visual, Camera, Cinematic & Audio Parity
1. **Synchronized Keyframe Screenshot Diffing:** capture retail WC3 and OpenWCIII at identical windowed resolutions (`1280x720`) at JASS-signaled checkpoints and compare with SSIM / masked HUD-vs-viewport diff.
2. **Audio & Cinematic Timeline Diffing:** log `StartSound`, `TransmissionFromUnitWithNameBJ`, `CinematicFadeBJ`, and `CameraSetupApplyForceDuration` with `(timestamp, duration, target)` on both engines and diff timelines automatically.

### 4. Measuring Coverage % and Parity % (`:desktop:parityScorecard`)
Never collapse everything into one opaque number. `ParityScorecardGenerator` measures **two independent axes** plus a **strict lower bound**:

1. **Axis A — Test Coverage % (*"How much have we tested?"*):**
   - **Campaign Maps Tested %:** `maps_differentially_tested / total_campaign_maps (97)`
   - **Campaign Natives Exercised %:** `campaign_natives_hit_by_diff_tests / total_campaign_used_common_j_natives`
   - **Campaign Natives Registered %:** `campaign_natives_registered_in_engine / total_campaign_used_common_j_natives`
   - **Layer 1 Mechanic Domains %:** `baselined_domains / planned_domains`
2. **Axis B — Observed Parity % (*"How much matches original WC3?"*):**
   - **Assertion Match % (Layer 1, Layer 2, Combined):** `matched_assertions / total_assertions`
   - **Suite 100%-Pass Rate %:** `fully_passing_suites / total_tested_suites`
3. **Proven End-to-End Parity Lower Bound:**
   $$\text{Proven Lower Bound} = \text{Coverage \%} \times \text{Observed Match \%}$$
   Any untested map or native contributes `0%` until differentially verified—so the score can only reach `100%` when both coverage **and** match rate reach `100%`.

---

## Part II — Step-by-Step Instructions (Operator Runbook)

### Prerequisites & One-Time Setup
1. **JDK 17:** Already bundled at `C:\VSCode_projects\warsmash\tools\jdk-17.0.21+9`. In PowerShell, set:
   ```powershell
   $env:JAVA_HOME = 'C:\VSCode_projects\warsmash\tools\jdk-17.0.21+9'
   cd C:\VSCode_projects\warsmash\OpenWCIII-nx
   ```
2. **Retail Warcraft III `1.31.1.12164` (already configured on this machine):**
   - Executable: `C:\VSCode_projects\warsmash\Warcraft III\x86_64\Warcraft III.exe`
   - Activation keys: `C:\ProgramData\Blizzard Entertainment\Warcraft III\roc.w3k` and `tft.w3k` (26-char alphanumeric keys, no dashes/spaces).
   - Preferences: `%USERPROFILE%\Documents\Warcraft III\War3Preferences.txt` (`windowmode=1`, `seenintromovie=1`, `nomusic=1`, `nosound=1`) and Registry `HKCU\Software\Blizzard Entertainment\Warcraft III\Misc\seenintromovie=1`, `Allow Local Files=1`.
   - **Rule: both engines always run completely silent.** Retail reads its sound options from the registry `HKCU\Software\Blizzard Entertainment\Warcraft III\Sound`; the `nosound`/`nomusic` lines in `War3Preferences.txt` have no effect. `EngineRunners.runRetailWc3` sets `music`, `musicvolume`, `sfx`, `sfxvolume`, `ambient`, `movement`, `unit`, `environmental` and `positional` to 0 before every launch, and refuses to launch if it can't. `runOpenWciii` passes `-mute`, which sets the OpenAL listener gain to 0 (`musicEnabled=false` in `options.properties` alone doesn't stop the in-game music). Any other way of starting either engine must do the same.
   - **Rule: retail never holds the mouse.** While its window is active, WC3 confines the cursor to it. `runRetailWc3` runs `retail-cursor-guard.ps1` (next to `EngineRunners.java`) for the length of each launch. The guard gives focus back to the window the user was last in whenever WC3 takes it, and releases a leftover cursor clip. Retail needs no focus: `-nowfpause` keeps it running, and the loading-screen key is posted straight to its window.
   - Extracted game data for OpenWCIII: `C:\VSCode_projects\warsmash\wc3data\war3.w3mod\` (configured in `switch2/config/openwciii-pc131.ini`).
   - *(Optional)* To test against an older 1.26–1.27 install instead, pass `--wc3-exe <path> --wc3-legacy`.

---

### Workflow 1: Run Layer 1 Differential Micro-Tests (Retail WC3 vs. OpenWCIII)

Run all Layer 1 tests live against both engines (also updates saved retail baselines under `desktop/build/parity-baselines/`):
```powershell
.\gradlew.bat :desktop:differentialParityTest
```

Run a single micro-test (e.g., while debugging `combat_mechanics`):
```powershell
.\gradlew.bat :desktop:differentialParityTest -Pargs="--filter combat_mechanics"
```

**Fast fix-and-retest loop** (skips relaunching retail WC3 and diffs OpenWCIII directly against saved retail baselines in ~12 seconds):
```powershell
.\gradlew.bat :desktop:differentialParityTest -Pargs="--mode openwciii --filter combat_mechanics"
```

Record/refresh retail WC3 baselines only (no OpenWCIII run):
```powershell
.\gradlew.bat :desktop:differentialParityTest -Pargs="--mode retail"
```

Dump OpenWCIII's captured trace without comparing against retail:
```powershell
.\gradlew.bat :desktop:differentialParityTest -Pargs="--mode dump --filter jass_core"
```

---

### Workflow 2: Run Layer 2 Instrumented Campaign Diffs

Compare any of the 97 retail campaign maps (`wc3data\war3.w3mod\campaign\`) live against retail WC3 `1.31.1`:
```powershell
.\gradlew.bat :desktop:campaignDifferentialPilot -Pargs="--mode both --map human01.w3m --duration 12 --interval 2"
```

Common options for `:desktop:campaignDifferentialPilot`:
| Flag | Default | Purpose |
|---|---|---|
| `--map <name\|path\|glob\|all>` | `human01.w3m` | Campaign `.w3m`/`.w3x` filename in `wc3data\war3.w3mod\campaign\` or full path. A comma-separated list and globs (`human0*`, `frozenthrone/*`, `*interlude*`) run a batch; `all` runs all 97 maps (about 45 s per map in `both` mode). A map that can't be instrumented is reported as an error and the batch goes on. |
| `--timeout <sec>` | `60` | Per-engine limit per map; the large TFT maps need about 180 in retail |
| `--mode <mode>` | `both` | `both` (live diff), `retail` (record baseline), `openwciii` (diff vs saved baseline), `dump` (OpenWCIII print only) |
| `--duration <sec>` | `12` | In-game seconds to trace before flushing `PreloadGenEnd` |
| `--interval <sec>` | `2` | Snapshot cadence in seconds (`SNAP|t|...`) |
| `--difficulty <0\|1\|2>` | `1` | `0`=Easy, `1`=Normal, `2`=Hard (`-1` leaves default) |
| `--driver-jass <file>` | *(none)* | Path to a JASS file defining `function PT_DriverInit takes nothing returns nothing` to drive orders reactively on both engines |
| `--timeout <sec>` | `60` | Per-engine process timeout (increase for longer `--duration` runs, e.g., `--duration 120 --timeout 180`) |

Example testing Orc01 for 30 seconds on Hard difficulty with a custom reactive JASS driver:
```powershell
.\gradlew.bat :desktop:campaignDifferentialPilot -Pargs="--mode both --map orc01.w3m --duration 30 --interval 3 --difficulty 2 --driver-jass path\to\orc01_driver.j --timeout 90"
```

---

### Workflow 3: Check Coverage % and Parity % Scorecard

Run the scorecard generator anytime after running Layer 1 / Layer 2 tests:
```powershell
.\gradlew.bat :desktop:parityScorecard
```

This scans all 97 campaign maps + `common.j` / `blizzard.j` + all saved retail baselines vs latest OpenWCIII traces and outputs:
- Console summary (Coverage %, Observed Parity %, Proven Lower Bound %, per-suite breakdown, Top 20 Untested Campaign Natives)
- Markdown report: `desktop/build/parity-scorecard.md`
- Machine-readable JSON: `desktop/build/parity-scorecard.json`

---

### Workflow 4: Adding New Tests & Fixing Parity Bugs

#### Adding a new Layer 1 Micro-Test
1. Open `desktop/src/com/etheller/warsmash/desktop/tools/parity/MicroTestGenerator.java`.
2. Add a `build<Domain>Spec()` method using the built-in JASS helpers:
   - `PT_Eq("key", "str")`, `PT_EqI("key", intVal)`, `PT_EqB("key", boolVal)` — strict equality checks
   - `PT_Approx("key", realVal, tolerance)` — bounded numeric checks
   - `PT_Event("tag")` — ordered event trace
   - End with `call PT_Flush()`.
   - Use pure `common.j` natives (avoid `BJ` helpers) and spawn units relative to `(GetStartLocationX(0), GetStartLocationY(0))`.
3. Register it in `MicroTestGenerator.allSpecs()`.
4. Run `.\gradlew.bat :desktop:differentialParityTest -Pargs="--filter <name>"` to record the retail WC3 baseline and diff OpenWCIII immediately.
5. **Retail-only probes:** to explore a behaviour with natives our engine lacks (such as `BlzGetEventAttackType`,
   `BlzGetEventDamageType`, `BlzGetEventWeaponType`), register a temporary spec marked `// TEMP-DBG` and run it with
   `--mode retail --no-save-baselines --filter <name>`. No baseline is saved; read the trace from
   `%USERPROFILE%\Documents\Warcraft III\CustomMapData\parity_<name>.txt`. Remove the spec afterwards and pin the
   findings in a suite both engines can run (as `hostile_alert_rules` does).

#### Writing a Layer 2 Reactive Campaign Driver (`--driver-jass`)
Create a `.j` file defining `function PT_DriverInit takes nothing returns nothing` (plus any helper functions/timers above it—note: do not add a second `globals` block; use `PT_*` helpers or local handles/timers). For example:
```jass
function MyDriver_Tick takes nothing returns nothing
    // Issue state-reactive orders (e.g., move Arthas toward objective region)
    // using PT_userPlayer and standard common.j IssuePointOrder / IssueTargetOrder
endfunction

function PT_DriverInit takes nothing returns nothing
    call TimerStart(CreateTimer(), 1.0, true, function MyDriver_Tick)
endfunction
```
Run it on both engines with `--driver-jass my_driver.j`.

#### Standard Bug-Fix Loop
1. Run `.\gradlew.bat :desktop:parityScorecard` to inspect mismatches and pick the highest-impact bug.
2. Fix the root cause in `core/src/...`.
3. Verify fast against the saved retail baseline (~12s):
   ```powershell
   .\gradlew.bat :desktop:differentialParityTest -Pargs="--mode openwciii --filter <suite>"
   ```
4. Re-run core unit tests (`.\gradlew.bat :core:test`) and confirm live `--mode both` + `:desktop:parityScorecard` show parity rising.

---

### Troubleshooting
- **Retail WC3 pops up `Warcraft III CDKey Required`:** verify `C:\ProgramData\Blizzard Entertainment\Warcraft III\roc.w3k` and `tft.w3k` exist and contain 26-character keys with no spaces/hyphens.
- **Retail WC3 hangs on a campaign map:** `EngineRunners` sends Spacebar at 4s/6s/8s to dismiss the campaign `"Press any key to continue"` screen. If a large map takes longer to load than 8s, increase `--timeout` or verify the map loads cleanly in OpenWCIII (`--mode dump`) first to rule out a JASS syntax error.
- **Path with spaces in `-Pargs`:** Gradle splits `-Pargs` on whitespace; avoid spaces in custom paths passed via `-Pargs` (default workspace paths under `C:\VSCode_projects\warsmash\` are resolved automatically).
- **Inspecting raw traces & logs:**
  - Retail WC3 traces: `%USERPROFILE%\Documents\Warcraft III\CustomMapData\parity_*.txt`
  - Saved retail baselines: `desktop/build/parity-baselines/parity_*.txt`
  - OpenWCIII traces: `desktop/build/parity-work/openwciii-traces/parity_*.txt`
  - Engine logs: `desktop/build/parity-work/logs/*.log`
  - Diff report: `desktop/build/parity-report.txt`

---

## Part III — Implementation Roadmap & Current Baseline

| Phase | Deliverable | Status |
|---|---|---|
| **Phase 1** | `PreloadGenClear` / `PreloadGenStart` / `PreloadGenEnd` / `PreloadStart` natives + auto-exit hook (`PreloadGenBuffer.java`, `Jass2.java`, `PreloadGenBufferTest.java`) | Done |
| **Phase 2** | Pure-Java `MpqMapPatcher.java` (read `.w3m`/`.w3x`, replace/inject `war3map.j`, write valid MPQ v1) | Done |
| **Phase 3** | `TraceParser`, `TraceDiffer`, `EngineRunners`, `DifferentialParityRunner`, `ParityScorecardGenerator` & Gradle tasks | Done |
| **Phase 4** | Layer 1 starter micro-tests (`jass_core`, `combat_mechanics`, `spells_and_orders`) live vs. retail WC3 `1.31.1` | Done (live diff active) |
| **Phase 5** | Layer 2 instrumented campaign pilot (`human01.w3m`, 12s, 134 checks) live vs. retail WC3 `1.31.1` | Done (live diff active) |
| **Phase 6** | Fix confirmed Layer 1/2 bugs #1–#9 + add `ai_and_economy` & `triggers_and_events` micro-tests | Done (2 open, below) |
| **Phase 6b** | Further probes found by the work: `hero_roster`, `unit_removal`, `sleep_timing`, `spell_events`, `player_slots` | Done (1 open, below) |
| **Phase 7** | Top-20 untested natives micro-tests; batch Layer 2 over all 97 campaign maps; Layer 3 reactive bot + per-map hints | Next |
| **Phase 8** | Layer 4 synchronized screenshot & cinematic/audio timeline diffing | Planned |

### Current baseline (2026-11-30)
- Layer 1: 1036/1039 assertions (99.7%), 12/15 suites at 100%. Layer 2: `campaign:human01` 134/134. Combined 1170/1173.
- `:core:test`: 592 tests, 0 failures (228 skipped).
- Coverage: 1/97 campaign maps; 336/561 campaign `common.j` natives exercised (59.9%); 5/5 planned domains baselined.

### Retail behaviour established by the suites (and now matched)
- **Data:** Reign of Chaos (`.w3m`) maps load the `_balance/melee_v0.w3mod` overlay (rifleman 520 HP, small armor; footman medium armor). Its SLKs are Excel-written (`P;`/`F;` records before cells), read through `ExcelSlkNormalizer`.
- **Game speed:** build, train and research times are the data values in game seconds (`GAME_SPEED_TIME_FACTOR = 1`).
- **Food cap ceiling:** 90 under RoC rules, 100 under TFT rules.
- **Damage events:** `EVENT_UNIT_DAMAGED` fires before life is reduced, with `GetEventDamage` set.
- **Spell events:** channel/cast/effect/finish/endcast order, timing and mana; a cast or attack starts in the tick the turn brings the target into the facing window.
- **Triggers:** all conditions are evaluated (ANDed, not short-circuited); region enter/leave fire on the next tick; `SetUnitOwner` fires stop, change-owner, and computer guard orders; death fires undefend now and again next tick.
- **Sight:** a unit created by script is visible at once and auto-acquires within about 0.45 s.
- **Destructables:** `EnumDestructablesInRect` reports each destructable once, by its center.
- **Heroes:** every hero a player gets joins a roster; `ReviveHero` fails for a hero past the 18th (RoC) / 20th (TFT). `GetPlayerTechCount` counts a hero while alive and once removed alive, not while dead. `GetPlayerTechMaxAllowed` of an unrestricted unit is 2147483647.
- **RemoveUnit:** the unit is hidden at once but keeps its food and is still found by `GroupEnumUnitsOfPlayer`/`ForGroup` until the tick ends (human01 counts three units its init removes); after that the handle reads as null (`GetUnitTypeId` 0, life 0, `IsUnitHidden` false) while `u == null` stays false. `IsUnitHidden(null)` is false, `GetPlayerId(null)` is 0.
- **Time of day:** `SetFloatGameState(GAME_STATE_TIME_OF_DAY, …)` applies at once (human01 reads 8.00 at 0 s).
- **TriggerSleepAction:** waits end on a 0.1 s grid. A wait joins at the next grid tick (first tick 0.1 s; a thread woken by the grid joins at once) and ends at the first tick where the ticks counted exceed the requested time: 0–0.09 s → 1 tick, 0.1–0.19 → 2, 0.3 → 4. This moved the human01 intro by the 0.7 s seen at t=8/10. Retail drives this from a real-time scheduler, so its own runs differ by a tick here and there (and the grid phase at game start varies); `sleep_timing` tolerances come from four recordings.

- **Time of day out of range:** once the game runs, `SetFloatGameState(GAME_STATE_TIME_OF_DAY, x)` with x outside [0, 24) sets 0. It does not wrap: 24, 25.5, 48 and −1 all read 0 (orc02interlude calls `SetTimeOfDay(24.00)` after 0.6 s). During map initialization the value is kept: nine campaign maps call `SetTimeOfDay(24.00)` and `UseTimeOfDayBJ(false)` from their initialization triggers and read 24.000 for the whole trace. A running clock wraps it on its next tick (prologue01).
- **Move speed:** `SetUnitMoveSpeed` clamps to [MinUnitSpeed, MaxUnitSpeed]: 10 and 400 on a RoC map.
- **Pathing:** units start moving in the tick they are ordered. On PC the pathfinder's per-tick budget (`CPathfindingProcessor.WORK_BUDGET_PER_TICK`) is now 50000, so a full search finishes in one tick. With 1500, a footman queued behind a long search stood still for 0.75 s. The Switch build keeps 750.
- **Player state events:** checked when the state changes, inside the same call. They fire on every change to a matching value: gold set to 600, 700, 200 then 500 against `>= 500` fires 3 times.
- **`autoharvestgold` / `autoharvestlumber`:** become a `harvest` order (852018) on the nearest mine or tree, including one created in the same tick (human02 creates its mine and orders its peasants during map init). After a drop-off the order reads `resumeharvesting` (852017).
- **Fog modifiers:** `FogModifierStart` makes the area visible in the same call.
- **Items:** `UnitAddItemToSlotById` returns a boolean. It returns false for a taken or out-of-range slot, or a unit without an inventory, and the created item stays on the ground. `EnumItemsInRect` skips carried items and includes hidden ones.
- **`CreateCorpse`** (and `CreatePermanentCorpseLocBJ`) fires no death event and counts as no death (undeadx02 restocks three corpse piles every second; orcx01 and orcx02_* lay corpses out).
- **Harvest order strings:** acolytes (`Aaha`) and wisps (`Awha`) take `harvest` (852018), their data's order string. A haunted gold mine pays its first gold an interval after an acolyte starts, and each acolyte adds the same share (5 acolytes: 10 gold a second; undead05).
- **`SetUnitPosition` with pathing off:** a unit whose pathing a script turned off lands exactly on the point (prologue01's Thrall).
- **`SetHeroLevel`** sets the experience to the level's total whatever the XP handicap (undeadx07interlude sets the handicap to 0 first).
- **Rescuable players:** a `MAP_CONTROL_RESCUABLE` player's units neither pick targets nor are picked automatically (undeadx07b).
- **Auras (`aura_move_speed`):** `GetUnitMoveSpeed` includes the bonus. The hero has it the moment the aura is learned; other units get it at the first sweep a period later. Levels learned in the same tick as the aura show about 2 s later (264, not 312, for a level 3 Unholy Aura on a 240 hero); a level learned later shows at once. An aura made unavailable with `SetPlayerAbilityAvailable` stops refreshing, and its bonus runs out 3.5–4 s later (undeadx07a's intro: Arthas walks at 192.5, then 175). `SetPlayerAbilityAvailable(false)` also covers units created in the same tick, and `SelectHeroSkill` of an unavailable ability fails.
- **Computer players entangle by themselves (`ai_entangle`):** a computer player's tree with Entangle Gold Mine (Tree of Life, Ages, corrupted Tree of Life...) entangles the nearest mine within its cast range with no order and no AI script. Trees made at run time do it 0.50–0.58 s after they are made, ones made during map initialization by 0.55 s. A mine 500 away is taken, one 800 away is not; the user's tree never takes one (nightelf06: players 5 and 11 own entangled mines by 2 s; orc04 too).
- **A tree's entangle order (`entangle_far_order`):** `IssueTargetOrder(tree, "entangle", mine)` returns true for a rooted Tree of Ages whatever the range, even at midnight with the mine masked for its player (night sight 600). In range (400) the mine becomes a 10% construction within 0.25 s and the order is over: the tree's cast point (0.5) is not waited for. Out of range (780), a user's tree drops the order (reads 0 at once, nothing happens), and so does an uprooted tree. A computer player's rooted tree holds the order (852147) and stands 2.5 s while it uproots (`Aro1` duration), walks at its speed 40 until its centre is about 614–656 from the mine's centre, roots for 2.5 s (snapping a little to the build grid) and entangles: the mine is a 10% construction at about 12 s for an order at 0.5 s.
- **A campaign AI entangles its town's mine (`ai_entangle_campaign`, `ai_entangle_reach`):** about 0.5 s after `StartCampaignAI`, before any `HarvestGold` and with no wisps, the AI's rooted tree nearest its town's mine is ordered to entangle it, then behaves as above. The town's mine is reckoned from the start location: a mine 780 from it is taken (`ai_entangle_campaign`), so is one 1690 from it (nightelf02, player 4), and none 2380 or more from it (`ai_entangle_reach`, four trees each 780–2400 from its own mine). Ours uses 2000 as the radius (not measured). With two mines, 780 north and 1300 south of a tree standing in an unwalkable band of terrain, retail took the 1300 one at once, whatever order they were made in, so the mine is not picked by straight-line distance alone.
- **Retail moves structures that `CreateUnit` makes (`entangle_far_order`, `ai_entangle_campaign`):** a Tree of Ages made 400 east of a gold mine lands 256 further east; others shift by (64, 176) or (0, 32); a gold mine made 780 from a start location lands at 832. Ours puts them exactly where asked. The rule (a no-build zone around mines? pathing?) is not known yet.
- **Visibility for the order:** at midnight `IsUnitMasked` is true in retail for a mine 780 from a player's only unit, false in ours.
- **Paused units (`paused_target`):** units pick and hurt a paused enemy next to them; a paused unit does not fight back. `GetUnitCurrentOrder` of a unit attacking a target it picked itself reads 0 in both engines.
- **Neutral Hostile structures alert on enemy units (`hostile_zero_damage`, `hostile_alert_rules`):** every structure scans every 3 s, the first time 3 s plus a fraction of a second after it is made. When it is Neutral Hostile's, each unit that was not in range at its previous scan raises one `EVENT_UNIT_DAMAGED` on it for 0 from that unit: attack type `ATTACK_TYPE_NORMAL`, damage type `DAMAGE_TYPE_UNKNOWN`, weapon type `WEAPON_TYPE_WHOKNOWS`, no life lost (read with the 1.31 `BlzGetEvent*Type` natives in a retail-only probe). In range means centre to centre within 800 plus the unit's collision size (a footman at 820 counts, at 845 not). Counted: living units of a player Neutral Hostile treats as an enemy, whatever that player thinks of Neutral Hostile, and invulnerable units and workers too. Not counted: structures, hidden, paused and critters (a sheep, with or without wander). A unit that leaves and comes back is alerted again at the next scan. Neutral Passive's, an empty slot's and an unused slot's structures raise nothing, though they treat the unit as an enemy, and neither do Neutral Hostile's units. The fraction past 3 s follows a fixed sequence by structure creation order (every owner's structures count), the same in every retail run (.75, .05, .90, ?, .95, .35, .85, .30, .15, .70): retail's random draw, which ours does not reproduce (ours draws from its own seeded stream). In human03 the abomination's alert spawns the four ghouls ("Spawn Ghouls").
- **Player slots the map does not set up (`empty_slot_combat`):** player 9's controller reads 5 and its slot state 0; it is an enemy of both a user and a computer player both ways, and its units fight theirs.
- **A weapon that targets only trees never hits a unit:** a ghoul's second weapon (targs `tree`, for its lumber) never attacks a unit; ours hit an adjacent gargoyle for 1 a swing (`empty_slot_combat`).
- **Small natives:** `Preloader` of a missing file does nothing. `UnitAddSleepPerm` doesn't put a unit to sleep. The ally color filter starts at 1. `IssueBuildOrder` takes the unit type as a 4-character id.

### Layer 2 batch over all campaign maps (2026-11-30)
`--suite campaign --map all` runs every map in `campaign/` and `campaign/frozenthrone/`; `--map` also takes globs and comma lists (`human0*`, `frozenthrone/*`). First full run, before this session's fixes: **54 of 97 maps at 100%**, 31 with mismatches, 11 retail timeouts at 60 s, and 1 OpenWCIII timeout. The mismatches, most frequent first:
- Hero positions and stats during intros: about 140 checks.
- Unit and death counts in scripted fights (orc02interlude, undeadx02, undeadx07*): about 90.
- Gold from harvesting (human02 and others; `autoharvestgold`, now fixed): 16.
- Time of day (now fixed): 12.

Latest run (after the time of day, `CreateCorpse`, acolyte harvest, `SetUnitPosition`, aura, `SetHeroLevel`, rescuable player and wisp Detonate fixes): **61 of 97 maps at 100%**, 31 with mismatches, 15572 of 15732 checks matched (99.0%; 97.7% before). No retail baseline yet for human06, nightelfx07, orcx02 and undeadx03 (retail timed out). humanx03interlude writes no trace within 120 s in OpenWCIII. Remaining mismatches are mostly hero paths in intros and a few unit counts (see below).

Run of 2026-12-01, second session (after the Neutral Hostile structure alert and the entangle walk): **64 of 97 maps at 100%** (human03 joined), 15589 of 15732 checks (99.09%), no map worse. Scorecard: Layer 1 2406/2586 (93.0%; the drop is the new open suites `entangle_far_order` and `ai_entangle_campaign`, which count placement mismatches too), Layer 2 15589/15732 (99.1%), combined 98.2%.

Run of 2026-12-01 (after the computer players' auto-entangle and the tree-weapon target fix): **63 of 97 maps at 100%** (nightelf06 and orc04 joined), 15584 of 15732 checks (99.06%), no map worse. Scorecard: Layer 1 1720/1781 (96.6%; the drop from 99.7% is the new open suites, 56 checks of them `ai_entangle_campaign`), Layer 2 15458/15597 (99.1%), combined 98.8%.

### Open discrepancies against retail WC3 `1.31.1.12164`
- **`campaign_natives` `weather_not_null`:** retail's `AddWeatherEffect(r, 'RAhr')` returned null, though `RAhr` is in `TerrainArt\Weather.slk`. Probably a client option (weather effects off), not engine logic. Not pursued: weather has no gameplay effect.
- **Wisps and `autoharvestlumber`:** our conversion to a `harvest` order only covers `CAbilityHarvest` workers; a wisp ignores the order. orc04's −3 units turned out to be entangled mines (now matched), so no check depends on the wisps; what retail's wisps do with the order is still not traced.
- **nightelf02's −1 unit from 8 s:** the entangle sequence is now modelled (see the retail facts), but in ours player 4's AI has not started by 11.5 s: `StartCampaignAI` runs from Opening02/OpeningCancelled at the end of the opening, while retail's entangled mine was already growing early. How each engine ends that opening in the instrumented run is the open question.
- **Structures moved at creation (`entangle_far_order`, `ai_entangle_campaign`):** see the retail facts; this is most of both suites' remaining mismatches.
- **nightelfx08's ghoul:** the intro pauses every unit with `PauseAllUnitsBJ` and then makes player 9's gargoyles and frost wyrms 200–300 from player 5's paused ghoul. Retail's flyers kill it between 4 and 6 s; ours stand with no order. Not the pause (`paused_target` matches) and not the empty slot (`empty_slot_combat` matches). Since 2026-12-01 retail times out on nightelfx08 even with no driver, so its state can't be traced for now.
- **Unit counts off by a few on other maps** (`other_players_units` on human04, orc01, orc02interlude, nightelfx06, undeadx02): the per-player and per-type difference is still to be found. `--driver-jass` with a driver that dumps every unit (`DBG|sec|player|type|x|y|hidden` lines, which the parser keeps but does not compare) in `--mode both --no-save-baselines` shows it. Retail timed out at 120–180 s with a driver on human03, nightelfx06 and (with a second driver) nightelfx08, though the same maps finish without one; drivers that sleep in a loop worked on nightelf02.
- **Hero paths in intros:** heroes ordered across long distances end up 70–500 apart by 4–12 s on about 12 maps (human05, nightelf02, humanx03secret, undeadx08...). Speeds match where checked, so the paths differ.
- **`spells_and_orders` `target_hp_after_bolt` 541.027 vs 536.387:** retail's damage roll is deterministic per script and differs from ours; retail also clamps the last movement step to the attack-range boundary while ours overshoots by up to one tick. Needs the retail damage RNG sequence.
- **`ai_and_economy` `destructables_on_map` 1408 vs 1411:** three preplaced trees with doodad flags 3 (LTlt at y=3904) are not enumerated by retail; flags=2 trees outside the camera bounds are. The meaning of flags 3 is not known yet.
- **`sleep_timing` `timer_polled_100` 1.2 vs 1.0:** Blizzard.j `PolledWait(1.0)` takes 1.2 s in all four retail runs, though a timer due when a wait ends reads 0 remaining (probed) and `PolledWait(2.5)` matches. A step-by-step probe of the loop (2026-11-30, saved outside the repo) settles what it is *not*: R2S rounding hides no tiny positive remainder (the last read is exactly 0, `> 0` false). Retail simply takes 6 passes where we take 5. Its `TriggerSleepAction(0.1)` calls lasted 0.2, 0.2, **0.3**, 0.2, 0.2 s, one wait running a grid tick long in the middle of a run. Its timers also drift against each other by tens of microseconds per wait (remaining 0.800033 at 0.1999 s on a second timer), so game time advances in real frame steps that don't sit on the 0.1 s grid. Matching this needs a model of when a wait runs one tick long, not a tolerance.

See also: [WC3_CAMPAIGN_PARITY_AUDIT.md](WC3_CAMPAIGN_PARITY_AUDIT.md) and [CAMPAIGN_FLOW_AUDIT.md](CAMPAIGN_FLOW_AUDIT.md).
