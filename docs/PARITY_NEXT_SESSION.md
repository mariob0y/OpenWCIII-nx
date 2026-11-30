# Parity work: handoff to the next session

Read by the `/parity` skill at the start of every session. The newest section is on top; each session adds
one when it stops. The plan, the runbook and the retail facts are in `DIFFERENTIAL_PARITY_TESTING_PLAN.md`.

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
