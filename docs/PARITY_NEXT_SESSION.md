# Parity work: handoff to the next session

Read by the `/parity` skill at the start of every session. The newest section is on top; each session adds
one when it stops. The plan, the runbook and the retail facts are in `DIFFERENTIAL_PARITY_TESTING_PLAN.md`.

## 2026-12-01 (second session): where the work stands

**Headline** (`:desktop:parityScorecard`): **64 of 97 campaign maps at 100%** (was 63), Layer 2 15589/15732
(99.1%), Layer 1 2406/2586 (93.0%, 19 of 25 suites at 100%), combined 98.2%. The full batch: 15589/15732 checks
(99.09%, was 99.06%), no map worse. Layer 1's percentage fell only because of the new open suites
(`entangle_far_order`, 636 checks); every older suite is unchanged or better. `:core:test`: 592 tests, 0 failures.

**Done this session:**
- **Neutral Hostile structure alert** (new `CNeutralHostileAlert`, called from `CUnit.update` for buildings):
  every 3 s a Neutral Hostile structure fires a 0-damage `EVENT_UNIT_DAMAGED` from each unit newly within
  800 + its collision size (critters, paused, hidden and passive-allied units excluded). human03 is now at 100%.
  Suites `hostile_zero_damage` 8/8 and new `hostile_alert_rules` 49/49. The per-structure phase within the first
  second is not reproduced (own seeded `Random`, see the plan doc).
- **Entangle on a mine out of range** (`CAbilityEntangleGoldMine`): a rooted tree accepts the order at any range
  and with the mine fogged or masked. A computer player's tree uproots, walks until its centre is within cast range
  of the mine's footprint, roots and entangles (`CBehaviorEntangleFromAfar`). A user's tree drops the order, as in
  retail. A tree in range entangles at once.
- **The campaign AI's town mine:** a player running an AI script sends its rooted tree nearest the base mine
  nearest its start location (within 2000, which is not measured) to entangle it, once, at the 0.5 s check.
  `ai_entangle_campaign` 56 → 86/112; new `ai_entangle_reach` 120/120.
- New suites: `hostile_alert_rules`, `entangle_far_order` (open, 486/636), `ai_entangle_reach`.

**Uncommitted** (nothing committed): `CNeutralHostileAlert.java` (new), `CUnit.java`, `CSimulation.java`,
`CAbilityEntangleGoldMine.java`, `MicroTestSpecsExtended.java`, `DifferentialParityRunner.java`, both parity docs.

**Java language level (settled 2026-12-01):** the sources are Java 17 and stay as they are (no mass rewrite). New
code may use the Java 17 syntax the console build's `switch2/scripts/Javac8Plus.java` accepts (`var`, `instanceof`
patterns, switch rules and expressions, text blocks); not records, sealed classes, pattern switches, or JDK APIs
Clearwing lacks (streams, `Set.of`). The console build stays on Java 8 bytecode.

`entangle_far_order` went from 490 to 486 when the walk switched to the mine's footprint (the range retail shows):
tree D, which retail moved by (64, 176) when it was made, now reaches its mine later in ours. The loss is in the
placement difference (item 2), not the walk.

**Next, best payoff first:**
1. **nightelf02 (−1 unit from 8 s):** the entangle chain is now in place, but in ours player 4's AI has not started
   by 11.5 s. `StartCampaignAI` runs from Opening02/OpeningCancelled at the end of the opening. Find out how
   retail ends that opening so early (or whether something else starts the AI), and fix our side.
2. **Structures moved at creation:** retail moves structures made by `CreateUnit` (a Tree of Ages 400 from a mine
   lands 256 further away, a mine 780 from a start location lands at 832); ours puts them exactly where asked.
   Write a suite for it (a structure next to a mine, a structure on another structure, on unbuildable ground).
   That is most of `entangle_far_order`'s and `ai_entangle_campaign`'s remaining mismatches, and it may touch
   campaign maps.
3. **`IsUnitMasked`** at midnight for a mine 780 from the player's only unit: true in retail, false in ours.
4. **nightelfx08's ghoul, other unit counts, hero paths in intros, maps with no retail baseline, the 4 single
   micro mismatches, Phase C's Layer 3 bot:** as in the lists below.

## 2026-12-01: where the work stands

**Headline** (`:desktop:parityScorecard`): Layer 1 1720/1781 (96.6%, 16 of 22 suites at 100%), Layer 2
15458/15597 (99.1%), **63 of 97 campaign maps at 100%** (was 61), combined 98.8%. The full batch: 15584/15732
checks (99.06%, was 98.98%), no map worse. Layer 1's drop from 99.7% is only the new open suites (56 checks of
`ai_entangle_campaign`); every older suite is unchanged. `:core:test`: 592 tests, 0 failures.

**Done this session:**
- A computer player's tree with Entangle Gold Mine now entangles the nearest mine in range by itself, every
  0.5 s from when it is made (`CAbilityEntangleGoldMine.onTick`; suite `ai_entangle`, 484/484). nightelf06 and
  orc04 are now at 100% (their missing units were entangled mines, not wisps).
- A weapon whose targets name only non-units (a ghoul's tree weapon) no longer hits units (`CUnit.canBeTargetedBy`;
  suite `empty_slot_combat`, 14/14).
- New suites: `ai_entangle_campaign` (open, 56/112), `paused_target` (10/10), `hostile_zero_damage` (open, 7/8).
- The runner no longer prints "RECORDED" for a retail run with `--no-save-baselines` (it never saved; only the
  message was wrong).

**Uncommitted** (nothing committed this session): `CAbilityEntangleGoldMine.java`, `CUnit.java`,
`MicroTestSpecsExtended.java`, `DifferentialParityRunner.java`, both parity docs.

**Next, best payoff first:**
1. **human03 (−4 units, `hostile_zero_damage`):** find the rule behind retail's 0 damage event on a Neutral
   Hostile unit from a unit whose player treats Neutral Hostile as an ally one way. Vary it in the suite: a
   Neutral Hostile *unit* instead of a building, the distance, a footman instead of the abomination, the time it
   comes (it fired at 3.8 s twice, and on each ghoul as it arrived). Then raise the event in our engine.
2. **nightelf02 (−1 unit, `ai_entangle_campaign`):** about 0.5 s after `StartCampaignAI` the AI orders its town
   hall `entangle` on a mine; a rooted Tree of Ages out of range must uproot, walk, root and then entangle
   (the mine appears about 10 s later as a 10% construction). The AI that runs is `JassAIEnvironment` (OpenWCIII's;
   NxAI's `StartCampaignAI` loses to it), and our rooted tree rejects the order today.
3. **nightelfx08's ghoul:** retail's flyers kill player 5's paused ghoul, ours never pick it. Pause and empty slot
   are ruled out. Retail timed out on nightelfx08 tonight even without a driver; try again first.
4. **Other unit counts** (human04, orc01, orc02interlude, nightelfx06, undeadx02): unit dump driver. Retail
   often times out with a driver on; timer-based drivers fail less than sleeping loops.
5. **Hero paths in intros** (about 12 maps), **no retail baseline** (human06, nightelfx07, orcx02, undeadx03),
   **the 4 single micro mismatches**, and Phase C's Layer 3 bot, as in the 2026-11-30 list below.

## 2026-11-30: where the work stands

**Headline** (`:desktop:parityScorecard`): Layer 1 1149/1153 (99.7%, 13 of 17 suites at 100%), Layer 2
15572/15732 (99.0%), **61 of 97 campaign maps at 100%**, combined 99.0%. `:core:test`: 592 tests, 0 failures.

**Done this session:** time of day during map initialization, `CreateCorpse` without death events, acolytes
taking `harvest` and the haunted mine's first payout, `SetUnitPosition` with pathing off, the aura model
(`aura_move_speed` suite, 42/42), ability disabling reaching units made in the same tick, `SetHeroLevel`
ignoring the XP handicap, rescuable players never auto-targeted, the unit AI never casting Detonate.

**Committed** on `nx-port` (not pushed): the whole parity harness, the docs and every fix so far. Nothing is committed unless asked.

**Next, best payoff first:**
1. **Unit counts off by a few** (`other_players_units`): human03 (−4), nightelf06 (−2), undeadx02 (+1),
   human04, nightelf02, orc01, orc02interlude, nightelfx06, nightelfx08. Run each with the unit dump driver
   (`--mode both --no-save-baselines --driver-jass`) and diff with `dbg_diff.py`; the per-player, per-type
   difference names the cause.
2. **orc04's wisps and `autoharvestlumber`:** our wisps ignore the order (only `CAbilityHarvest` workers are
   converted to `harvest`). Trace what retail's wisps do, then convert it for `CAbilityWispHarvest` too.
3. **orc02interlude:** fewer deaths in ours (127/139).
4. **Hero paths in intros** (about 12 maps: undeadx07a, undeadx08, human05, nightelf02, humanx03secret,
   prologue01 t4...): heroes ordered across long distances end up 70–500 apart by 4–12 s; speeds match, so the
   route differs. Start with undeadx07a's hero0 (y off by 105–166 from t4).
5. **No retail baseline:** human06, nightelfx07, orcx02, undeadx03 timed out in retail at 60 s. Record them with
   `--mode retail --timeout 180` one at a time. humanx03interlude writes no trace in OpenWCIII within 120 s.
6. **The 4 single micro mismatches:** spells_and_orders, sleep_timing, ai_and_economy, campaign_natives (1 each).
7. Phase C's Layer 3: a reactive campaign bot through `--driver-jass` (cheat-assisted trigger coverage first).
