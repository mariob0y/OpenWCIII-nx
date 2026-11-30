package com.etheller.warsmash.desktop.tools.parity;

import java.nio.file.Path;
import java.util.Map;

import com.etheller.warsmash.desktop.tools.parity.MicroTestGenerator.MicroTestSpec;

/**
 * Layer 1 micro-tests beyond the three starter suites: JASS native edge cases, hero progression (RoC and
 * TFT balance), the five spell events, trigger/event dispatch semantics, and economy basics. Each body only
 * uses natives declared in the 1.31 {@code common.j} and relies on the shared {@code PT_*} helpers and
 * globals emitted by {@link MicroTestGenerator}.
 */
final class MicroTestSpecsExtended {
	private MicroTestSpecsExtended() {
	}

	static void addAll(final Map<String, MicroTestSpec> specs) {
		put(specs, jassNatives());
		put(specs, heroProgression("hero_progression", null,
				"Hero XP thresholds, kill XP table, SetHeroLevel/UnitStripHeroLevel, revive, ability availability (RoC melee data)"));
		put(specs, heroProgression("hero_progression_tft", MicroTestGenerator.defaultTftTemplateMap(),
				"Hero XP thresholds, kill XP table and creep XP factor on a Frozen Throne map (TFT melee data)"));
		put(specs, heroRoster("hero_roster", null,
				"Hero roster and tech counts: ReviveHero after many heroes, GetPlayerTechCount for heroes and units removed alive or dead, GetPlayerTechMaxAllowed (RoC rules)"));
		put(specs, heroRoster("hero_roster_tft", MicroTestGenerator.defaultTftTemplateMap(),
				"Hero roster and tech counts on a Frozen Throne map (TFT rules)"));
		put(specs, sleepTiming());
		put(specs, unitRemoval());
		put(specs, spellEvents());
		put(specs, triggersAndEvents());
		put(specs, aiAndEconomy());
		put(specs, campaignNatives());
		put(specs, auraMoveSpeed());
		put(specs, aiEntangle());
		put(specs, aiEntangleCampaign());
		put(specs, emptySlotCombat());
		put(specs, pausedTarget());
		put(specs, hostileZeroDamage());
		put(specs, hostileAlertRules());
		put(specs, entangleFarOrder());
		put(specs, aiEntangleReach());
		put(specs, playerSlots("player_slots", null, "Player slot layout of a Reign of Chaos (.w3m) map: neutral player indices, aliasing, death event registration"));
		put(specs, playerSlots("player_slots_tft", MicroTestGenerator.defaultTftTemplateMap(),
				"Player slot layout of a Frozen Throne (.w3x) map: neutral player indices, aliasing, death event registration"));
	}

	// ------------------------------------------------------------------------------------------------
	// player_slots: how 1.31 lays out the 28 player slots in an old (12-player) map
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec playerSlots(final String name, final Path template, final String description) {
		final String body = """
				function PT_OnDeath takes nothing returns nothing
				    set PT_n = PT_n + 1
				    call PT_Event("death:" + I2S(GetUnitTypeId(GetTriggerUnit())) + ":p" + I2S(GetPlayerId(GetOwningPlayer(GetTriggerUnit()))))
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local integer i = 0
				    local trigger t = CreateTrigger()
				    local unit u = null
				    call PT_Meta("suite", "%s")
				    call PT_EqI("neutral_aggressive_const", PLAYER_NEUTRAL_AGGRESSIVE)
				    call PT_EqI("neutral_passive_const", PLAYER_NEUTRAL_PASSIVE)
				    call PT_EqI("bj_max_players", bj_MAX_PLAYERS)
				    call PT_EqI("bj_max_player_slots", bj_MAX_PLAYER_SLOTS)
				    call PT_EqI("bj_max_players_native", GetBJMaxPlayers())
				    call PT_EqI("bj_neutral_victim", bj_PLAYER_NEUTRAL_VICTIM)
				    call PT_EqI("bj_neutral_extra", bj_PLAYER_NEUTRAL_EXTRA)
				    call PT_EqI("food_max_initial", GetPlayerState(Player(0), PLAYER_STATE_FOOD_CAP_CEILING))
				    loop
				        exitwhen i >= 28
				        call PT_EqI("id_of_player_" + I2S(i), GetPlayerId(Player(i)))
				        call PT_EqB("player_" + I2S(i) + "_is_p24", Player(i) == Player(24))
				        call PT_EqB("player_" + I2S(i) + "_is_p27", Player(i) == Player(27))
				        call PT_EqI("slot_state_" + I2S(i), GetHandleId(GetPlayerSlotState(Player(i))))
				        call PT_EqI("controller_" + I2S(i), GetHandleId(GetPlayerController(Player(i))))
				        set i = i + 1
				    endloop
				    call TriggerRegisterPlayerUnitEvent(t, Player(12), EVENT_PLAYER_UNIT_DEATH, null)
				    call TriggerAddAction(t, function PT_OnDeath)
				    set u = CreateUnit(Player(PLAYER_NEUTRAL_AGGRESSIVE), 'nfrl', sx + 200.0, sy, 0.0)
				    call PT_EqI("creep_owner_id", GetPlayerId(GetOwningPlayer(u)))
				    call KillUnit(u)
				    call PT_EqI("p12_death_events_for_creep", PT_n)
				    set u = CreateUnit(Player(12), 'hfoo', sx + 200.0, sy, 0.0)
				    call PT_EqB("p12_unit_created", u != null)
				    call PT_EqI("p12_unit_owner_id", GetPlayerId(GetOwningPlayer(u)))
				    call KillUnit(u)
				    call PT_EqI("p12_death_events_after_p12_unit", PT_n)
				    call PT_Flush()
				endfunction
				""".formatted(name);
		return spec(name, description, body, template, 0);
	}

	private static void put(final Map<String, MicroTestSpec> specs, final MicroTestSpec spec) {
		specs.put(spec.name, spec);
	}

	private static MicroTestSpec spec(final String name, final String description, final String body,
			final Path template, final int timeoutSeconds) {
		return new MicroTestSpec(name, description, "parity_" + name + ".txt", body, template, timeoutSeconds);
	}

	// ------------------------------------------------------------------------------------------------
	// sleep_timing: how long TriggerSleepAction really waits, in a thread started during map initialization
	// (the intro of campaign human01) and in one started from a timer
	// ------------------------------------------------------------------------------------------------
	// Retail runs these waits on a real-time scheduler polled every 0.1 s, so a wait can end one tick early or late
	// from one run to the next (two recordings: timer_d030 0.399 then 0.300, init_after_025 1.400 then 1.500). The
	// waits that are not a multiple of 0.1 s came out the same in both and are checked to 0.03 s; whole multiples to
	// one tick; the times since the start, where those ticks add up, to 0.15 s.
	private static MicroTestSpec sleepTiming() {
		final String body = """
				function PT_Clock takes nothing returns real
				    return TimerGetElapsed(bj_lastStartedTimer)
				endfunction

				function PT_InitThread takes nothing returns nothing
				    call PT_Approx("init_start", PT_Clock(), 0.03)
				    call TriggerSleepAction(0.01)
				    call PT_Approx("init_after_001", PT_Clock(), 0.15)
				    call TriggerSleepAction(0.50)
				    call PT_Approx("init_after_050", PT_Clock(), 0.15)
				    call TriggerSleepAction(0.20)
				    call PT_Approx("init_after_020", PT_Clock(), 0.15)
				    call TriggerSleepAction(0.25)
				    call PT_Approx("init_after_025", PT_Clock(), 0.15)
				    call TriggerSleepAction(0.20)
				    call PT_Approx("init_after_020b", PT_Clock(), 0.15)
				    call TriggerSleepAction(4.50)
				    call PT_Approx("init_after_450", PT_Clock(), 0.15)
				    call TriggerSleepAction(0.10)
				    call PT_Approx("init_after_010", PT_Clock(), 0.15)
				    call TriggerSleepAction(0.0)
				    call PT_Approx("init_after_000", PT_Clock(), 0.15)
				    call TriggerSleepAction(2.00)
				    call PT_Approx("init_after_200", PT_Clock(), 0.15)
				endfunction

				function PT_MainInit takes nothing returns nothing
				    local trigger t = CreateTrigger()
				    set bj_lastStartedTimer = CreateTimer()
				    call TimerStart(bj_lastStartedTimer, 10000.0, false, null)
				    call TriggerAddAction(t, function PT_InitThread)
				    call TriggerExecute(t)
				endfunction

				function PT_TimerThread takes nothing returns nothing
				    local real t0 = PT_Clock()
				    local timer tm = null
				    call PT_Approx("timer_start", t0, 0.03)
				    call TriggerSleepAction(0.0)
				    call PT_Approx("timer_d000", PT_Clock() - t0, 0.03)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(0.01)
				    call PT_Approx("timer_d001", PT_Clock() - t0, 0.03)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(0.05)
				    call PT_Approx("timer_d005", PT_Clock() - t0, 0.03)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(0.10)
				    call PT_Approx("timer_d010", PT_Clock() - t0, 0.11)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(0.15)
				    call PT_Approx("timer_d015", PT_Clock() - t0, 0.03)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(0.30)
				    call PT_Approx("timer_d030", PT_Clock() - t0, 0.11)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(1.00)
				    call PT_Approx("timer_d100", PT_Clock() - t0, 0.11)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(2.00)
				    call PT_Approx("timer_d200", PT_Clock() - t0, 0.11)
				    call PT_Approx("timer_at_d200", PT_Clock(), 0.15)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(3.00)
				    call PT_Approx("timer_d300", PT_Clock() - t0, 0.11)
				    call PT_Approx("timer_at_d300", PT_Clock(), 0.15)
				    set t0 = PT_Clock()
				    call TriggerSleepAction(0.20)
				    call PT_Approx("timer_d020", PT_Clock() - t0, 0.11)
				    call PT_Approx("timer_at_d020", PT_Clock(), 0.15)
				    // PolledWait (Blizzard.j): a timer polled with TriggerSleepAction
				    set t0 = PT_Clock()
				    call PolledWait(1.0)
				    call PT_Approx("timer_polled_100", PT_Clock() - t0, 0.15)
				    set t0 = PT_Clock()
				    call PolledWait(2.5)
				    call PT_Approx("timer_polled_250", PT_Clock() - t0, 0.15)
				    // a timer due exactly when a wait ends: what the woken thread reads from it
				    set tm = CreateTimer()
				    set t0 = PT_Clock()
				    call TimerStart(tm, 0.2, false, null)
				    call PT_Approx("due_remaining_at_start", TimerGetRemaining(tm), 0.001)
				    call TriggerSleepAction(0.1)
				    call PT_Approx("due_slept", PT_Clock() - t0, 0.11)
				    call PT_Approx("due_remaining_after", TimerGetRemaining(tm), 0.001)
				    call PT_Approx("due_elapsed_after", TimerGetElapsed(tm), 0.001)
				    call TriggerSleepAction(0.0)
				    call PT_Approx("due_remaining_next", TimerGetRemaining(tm), 0.001)
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local trigger t = CreateTrigger()
				    call PT_Meta("suite", "sleep_timing")
				    call TriggerAddAction(t, function PT_TimerThread)
				    call TimerStart(CreateTimer(), 12.5, false, function PT_Finish)
				    call TriggerExecute(t)
				endfunction
				""";
		return spec("sleep_timing", "TriggerSleepAction durations against a running timer: a thread started during map initialization (the human01 intro waits) and one started later", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// ai_entangle: who entangles a gold mine next to a Tree of Life without being ordered to (campaign
	// nightelf06: the AI players 5 and 11 own an entangled mine by 2 s, next to their corrupted trees)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec aiEntangle() {
		final String body = """
				// Pairs of a tree and a neutral gold mine (x, y: player 1's start location; no AI script runs):
				// A: p1 Tree of Life, mine 500 above (map initialization), tree at (x - 1600, y)
				// B: p1 corrupted Tree of Life, mine 500 above (map initialization), (x - 3200, y)
				// G: p1 Tree of Ages, mine 500 above (map initialization), (x - 4800, y)
				// D: p0 (the user) Tree of Life, mine 500 above (map initialization), (x - 1600, y - 1600)
				// E: p1 Tree of Life, mine 500 above, made at 0.05 s, (x - 3200, y - 1600)
				// F: p1 Tree of Life, mine 500 above, made at 4.05 s, (x - 4800, y - 1600)
				// C1/C2/C3: p1 Trees of Life, mines 800/1100/1500 above (map initialization), (x - 1600/3200/4800, y - 4000)
				// H/I: p1 Trees of Life, mines 500 above, made at 1.32 s and 2.79 s, sampled every 0.1 s (when the
				//      entangling happens: a scan on a fixed period or a delay after each tree is made)
				function PT_EntPair takes player p, integer tree, real x, real y, real d returns nothing
				    local unit m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', x, y + d, 270.0)
				    call SetResourceAmount(m, 10000)
				    call CreateUnit(p, tree, x, y, 270.0)
				    set m = null
				endfunction

				function PT_MainInit takes nothing returns nothing
				    local real bx = GetStartLocationX(1)
				    local real by = GetStartLocationY(1)
				    call PT_EntPair(Player(1), 'etol', bx - 1600.0, by, 500.0)
				    call PT_EntPair(Player(1), 'nctl', bx - 3200.0, by, 500.0)
				    call PT_EntPair(Player(1), 'etoa', bx - 4800.0, by, 500.0)
				    call PT_EntPair(Player(0), 'etol', bx - 1600.0, by - 1600.0, 500.0)
				    call PT_EntPair(Player(1), 'etol', bx - 1600.0, by - 4000.0, 800.0)
				    call PT_EntPair(Player(1), 'etol', bx - 3200.0, by - 4000.0, 1100.0)
				    call PT_EntPair(Player(1), 'etol', bx - 4800.0, by - 4000.0, 1500.0)
				endfunction

				// owner of an entangled mine within 300 of (x, y), -1 if none; plus visible neutral mines there
				function PT_EntState takes string tag, real x, real y returns nothing
				    local group g = CreateGroup()
				    local unit u
				    local integer owner = -1
				    local integer mines = 0
				    call GroupEnumUnitsInRange(g, x, y, 300.0, null)
				    loop
				        set u = FirstOfGroup(g)
				        exitwhen u == null
				        call GroupRemoveUnit(g, u)
				        if GetUnitTypeId(u) == 'egol' and GetWidgetLife(u) > 0.405 then
				            set owner = GetPlayerId(GetOwningPlayer(u))
				        elseif GetUnitTypeId(u) == 'ngol' and not IsUnitHidden(u) then
				            set mines = mines + 1
				        endif
				    endloop
				    call DestroyGroup(g)
				    call PT_EqI(tag + "_egol_owner", owner)
				    call PT_EqI(tag + "_ngol_visible", mines)
				endfunction

				function PT_EntTick takes nothing returns nothing
				    local real bx = GetStartLocationX(1)
				    local real by = GetStartLocationY(1)
				    local string t = "t" + I2S(PT_n * 5) + "_"
				    local group g = CreateGroup()
				    local unit u
				    local integer c = 0
				    local integer p = 0
				    set PT_n = PT_n + 1
				    call PT_EntState(t + "A", bx - 1600.0, by + 500.0)
				    call PT_EntState(t + "B", bx - 3200.0, by + 500.0)
				    call PT_EntState(t + "G", bx - 4800.0, by + 500.0)
				    call PT_EntState(t + "D", bx - 1600.0, by - 1100.0)
				    call PT_EntState(t + "E", bx - 3200.0, by - 1100.0)
				    if PT_n > 8 then
				        call PT_EntState(t + "F", bx - 4800.0, by - 1100.0)
				    endif
				    call PT_EntState(t + "C1", bx - 1600.0, by - 3200.0)
				    call PT_EntState(t + "C2", bx - 3200.0, by - 2900.0)
				    call PT_EntState(t + "C3", bx - 4800.0, by - 2500.0)
				    loop
				        exitwhen p > 1
				        call GroupEnumUnitsOfPlayer(g, Player(p), null)
				        set c = 0
				        loop
				            set u = FirstOfGroup(g)
				            exitwhen u == null
				            call GroupRemoveUnit(g, u)
				            if GetUnitTypeId(u) == 'egol' and GetWidgetLife(u) > 0.405 then
				                set c = c + 1
				            endif
				        endloop
				        call PT_EqI(t + "p" + I2S(p) + "_egol_total", c)
				        set p = p + 1
				    endloop
				    call DestroyGroup(g)
				endfunction

				function PT_EntFast takes nothing returns nothing
				    // sample k is taken 0.1 * k s after H is made
				    set PT_phase = PT_phase + 1
				    if PT_phase > 30 then
				        return
				    endif
				    call PT_EntState("f" + I2S(PT_phase) + "_H", GetStartLocationX(1) - 1600.0, GetStartLocationY(1) - 5900.0)
				    call PT_EntState("f" + I2S(PT_phase) + "_I", GetStartLocationX(1) - 3200.0, GetStartLocationY(1) - 5900.0)
				endfunction

				function PT_EntMakeH takes nothing returns nothing
				    call PT_EntPair(Player(1), 'etol', GetStartLocationX(1) - 1600.0, GetStartLocationY(1) - 6400.0, 500.0)
				    call TimerStart(CreateTimer(), 0.1, true, function PT_EntFast)
				endfunction

				function PT_EntMakeI takes nothing returns nothing
				    call PT_EntPair(Player(1), 'etol', GetStartLocationX(1) - 3200.0, GetStartLocationY(1) - 6400.0, 500.0)
				endfunction

				function PT_EntLate takes nothing returns nothing
				    call PT_EntPair(Player(1), 'etol', GetStartLocationX(1) - 4800.0, GetStartLocationY(1) - 1600.0, 500.0)
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    call PT_Meta("suite", "ai_entangle")
				    set PT_n = 0
				    call PT_EntPair(Player(1), 'etol', GetStartLocationX(1) - 3200.0, GetStartLocationY(1) - 1600.0, 500.0)
				    call TimerStart(CreateTimer(), 4.0, false, function PT_EntLate)
				    set PT_phase = 0
				    call TimerStart(CreateTimer(), 1.27, false, function PT_EntMakeH)
				    call TimerStart(CreateTimer(), 2.74, false, function PT_EntMakeI)
				    call TimerStart(CreateTimer(), 0.5, true, function PT_EntTick)
				    call TimerStart(CreateTimer(), 9.7, false, function PT_Finish)
				endfunction
				""";
		return spec("ai_entangle", "Gold mines entangled without an order: Trees of Life of a computer player (no AI script) made during map initialization and later, a corrupted tree, a Tree of Ages, the user's tree, mines 500-1500 away (campaign nightelf06)", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// ai_entangle_campaign: a campaign AI entangles its town's mine, out of the reach of a computer player's own
	// 0.5 s rule and with no wisps (campaign nightelf02: player 4's Tree of Ages, its only mine 779 away, owns an
	// entangled mine about 0.5 s after the opening ends and the script starts n02_yellow.ai)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec aiEntangleCampaign() {
		final String body = """
				// p1's Tree of Ages on its start location, a mine 780 west of it, both made during map
				// initialization, where StartCampaignAI(Player(1), "n02_yellow.ai") also runs, as in nightelf02.
				function PT_MainInit takes nothing returns nothing
				    local unit m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', GetStartLocationX(1) - 780.0, GetStartLocationY(1), 270.0)
				    call SetResourceAmount(m, 10000)
				    set PT_u1 = CreateUnit(Player(1), 'etoa', GetStartLocationX(1), GetStartLocationY(1), 270.0)
				    call StartCampaignAI(Player(1), "n02_yellow.ai")
				    set m = null
				endfunction

				// the mine: -1 none visible, 0 a visible neutral mine, else the entangled mine's life in percent of its
				// maximum, plus 1000 when player 1 owns it
				function PT_EacState takes real x, real y returns integer
				    local group g = CreateGroup()
				    local unit u
				    local integer r = -1
				    call GroupEnumUnitsInRange(g, x, y, 300.0, null)
				    loop
				        set u = FirstOfGroup(g)
				        exitwhen u == null
				        call GroupRemoveUnit(g, u)
				        if GetUnitTypeId(u) == 'egol' and GetWidgetLife(u) > 0.405 then
				            set r = R2I(100.0 * GetWidgetLife(u) / GetUnitState(u, UNIT_STATE_MAX_LIFE))
				            if GetOwningPlayer(u) == Player(1) then
				                set r = r + 1000
				            endif
				        elseif GetUnitTypeId(u) == 'ngol' and not IsUnitHidden(u) and r < 0 then
				            set r = 0
				        endif
				    endloop
				    call DestroyGroup(g)
				    return r
				endfunction

				function PT_EacTick takes nothing returns nothing
				    local string t = "t" + I2S(PT_n * 25)
				    set PT_n = PT_n + 1
				    call PT_EqI(t + "_mine", PT_EacState(GetStartLocationX(1) - 780.0, GetStartLocationY(1)))
				    call PT_EqI(t + "_tree_order", GetUnitCurrentOrder(PT_u1))
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    call PT_Meta("suite", "ai_entangle_campaign")
				    set PT_n = 0
				    call TimerStart(CreateTimer(), 0.25, true, function PT_EacTick)
				    call TimerStart(CreateTimer(), 14.0, false, function PT_Finish)
				endfunction
				""";
		return spec("ai_entangle_campaign", "A campaign AI (n02_yellow.ai) entangles the mine 780 from its Tree of Ages, with no wisps: when, and as a construction (campaign nightelf02)", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// empty_slot_combat: units of a player slot the map does not set up (campaign nightelfx08: player 9's intro
	// gargoyles and frost wyrms, made 200-300 from player 5's ghoul, kill it within 11 s in retail; ours idle)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec emptySlotCombat() {
		final String body = """
				// four pairs around player 1's start location, made at 0.05 s, each 150 apart:
				// A: p9 gargoyle and p1 (computer) ghoul; B: p9 frost wyrm and p0 (user) footman;
				// C: p9 ghoul and p0 footman; D: p9 ghoul and p1 grunt
				// hurt: below full life (exact life values depend on damage rolls and attack timing)
				function PT_EsHurt takes string tag, unit u returns nothing
				    call PT_EqB(tag + "_hurt", GetWidgetLife(u) < GetUnitState(u, UNIT_STATE_MAX_LIFE) - 0.5)
				endfunction

				function PT_EsTick takes nothing returns nothing
				    call PT_EsHurt("A_p9_gargoyle", PT_u1)
				    call PT_EsHurt("A_p1_ghoul", PT_target)
				    call PT_EsHurt("B_p9_wyrm", PT_u2)
				    call PT_EsHurt("B_p0_footman", PT_ally)
				    call PT_EsHurt("C_p9_ghoul", PT_u3)
				    call PT_EsHurt("C_p0_footman", PT_hero)
				    call PT_EsHurt("D_p9_ghoul", PT_u4)
				    call PT_EsHurt("D_p1_grunt", PT_caster)
				endfunction

				function PT_EsDamaged takes nothing returns nothing
				    call PT_Event("dmgA:" + I2S(GetUnitTypeId(GetEventDamageSource())) + ":" + I2S(R2I(GetEventDamage())))
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real x = GetStartLocationX(1)
				    local real y = GetStartLocationY(1)
				    local trigger t
				    call PT_Meta("suite", "empty_slot_combat")
				    call PT_EqI("p9_controller", GetHandleId(GetPlayerController(Player(9))))
				    call PT_EqI("p9_slot_state", GetHandleId(GetPlayerSlotState(Player(9))))
				    call PT_EqB("p9_enemy_of_p1", IsPlayerEnemy(Player(9), Player(1)))
				    call PT_EqB("p1_enemy_of_p9", IsPlayerEnemy(Player(1), Player(9)))
				    call PT_EqB("p9_enemy_of_p0", IsPlayerEnemy(Player(9), Player(0)))
				    call PT_EqB("p0_enemy_of_p9", IsPlayerEnemy(Player(0), Player(9)))
				    set PT_u1 = CreateUnit(Player(9), 'ugar', x - 1200.0, y, 0.0)
				    set PT_target = CreateUnit(Player(1), 'ugho', x - 1050.0, y, 180.0)
				    set PT_u2 = CreateUnit(Player(9), 'ufro', x - 1200.0, y - 900.0, 0.0)
				    set PT_ally = CreateUnit(Player(0), 'hfoo', x - 1050.0, y - 900.0, 180.0)
				    set PT_u3 = CreateUnit(Player(9), 'ugho', x - 2400.0, y, 0.0)
				    set PT_hero = CreateUnit(Player(0), 'hfoo', x - 2250.0, y, 180.0)
				    set PT_u4 = CreateUnit(Player(9), 'ugho', x - 2400.0, y - 900.0, 0.0)
				    set PT_caster = CreateUnit(Player(1), 'ogru', x - 2250.0, y - 900.0, 180.0)
				    set PT_n = 0
				    set t = CreateTrigger()
				    call TriggerRegisterUnitEvent(t, PT_u1, EVENT_UNIT_DAMAGED)
				    call TriggerAddAction(t, function PT_EsDamaged)
				    call TimerStart(CreateTimer(), 5.0, false, function PT_EsTick)
				    call TimerStart(CreateTimer(), 6.5, false, function PT_Finish)
				endfunction
				""";
		return spec("empty_slot_combat", "Units of a player slot the map does not set up (player 9) next to a computer player's and the user's units: controller, enemies, who is hurt by 5 s; a ghoul never hits a gargoyle (campaign nightelfx08)", body, MicroTestGenerator.defaultTftTemplateMap(), 0);
	}

	// ------------------------------------------------------------------------------------------------
	// paused_target: do units pick and attack a paused enemy (campaign nightelfx08: the intro pauses every unit
	// with PauseAllUnitsBJ, then makes player 9's gargoyles and frost wyrms 200-300 from player 5's paused ghoul;
	// retail's kill it between 4 and 6 s, ours stand with no order)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec pausedTarget() {
		final String body = """
				// pairs 150 apart around player 1's start location, made at 0.05 s:
				// A: p9 gargoyle (made after the ghoul is paused) and a paused p1 ghoul
				// B: p0 footman and a paused p1 grunt
				// C: a paused p0 footman and a p1 grunt
				// D: p9 frost wyrm and a p1 ghoul paused and unpaused at once
				function PT_PtHurt takes string tag, unit u returns nothing
				    call PT_EqB(tag + "_hurt", GetWidgetLife(u) < GetUnitState(u, UNIT_STATE_MAX_LIFE) - 0.5)
				endfunction

				function PT_PtOrders takes nothing returns nothing
				    call PT_EqI("A_p9_gargoyle_order_2s", GetUnitCurrentOrder(PT_u1))
				    call PT_EqI("B_p0_footman_order_2s", GetUnitCurrentOrder(PT_u2))
				    call PT_EqI("C_p1_grunt_order_2s", GetUnitCurrentOrder(PT_caster))
				    call PT_EqI("D_p9_wyrm_order_2s", GetUnitCurrentOrder(PT_u4))
				endfunction

				function PT_PtCheck takes nothing returns nothing
				    call PT_PtHurt("A_p1_paused_ghoul", PT_target)
				    call PT_PtHurt("B_p1_paused_grunt", PT_ally)
				    call PT_PtHurt("C_p0_paused_footman", PT_u3)
				    call PT_PtHurt("C_p1_grunt", PT_caster)
				    call PT_PtHurt("D_p1_ghoul", PT_hero)
				    call PT_EqB("A_ghoul_still_paused", IsUnitPaused(PT_target))
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real x = GetStartLocationX(1)
				    local real y = GetStartLocationY(1)
				    call PT_Meta("suite", "paused_target")
				    set PT_target = CreateUnit(Player(1), 'ugho', x - 1050.0, y, 180.0)
				    call PauseUnit(PT_target, true)
				    set PT_u1 = CreateUnit(Player(9), 'ugar', x - 1200.0, y, 0.0)
				    set PT_u2 = CreateUnit(Player(0), 'hfoo', x - 1200.0, y - 900.0, 0.0)
				    set PT_ally = CreateUnit(Player(1), 'ogru', x - 1050.0, y - 900.0, 180.0)
				    call PauseUnit(PT_ally, true)
				    set PT_u3 = CreateUnit(Player(0), 'hfoo', x - 2400.0, y, 0.0)
				    call PauseUnit(PT_u3, true)
				    set PT_caster = CreateUnit(Player(1), 'ogru', x - 2250.0, y, 180.0)
				    set PT_hero = CreateUnit(Player(1), 'ugho', x - 2250.0, y - 900.0, 180.0)
				    call PauseUnit(PT_hero, true)
				    call PauseUnit(PT_hero, false)
				    set PT_u4 = CreateUnit(Player(9), 'ufro', x - 2400.0, y - 900.0, 0.0)
				    call TimerStart(CreateTimer(), 2.0, false, function PT_PtOrders)
				    call TimerStart(CreateTimer(), 5.0, false, function PT_PtCheck)
				    call TimerStart(CreateTimer(), 6.5, false, function PT_Finish)
				endfunction
				""";
		return spec("paused_target", "Units next to a paused enemy (PauseUnit): do they pick it and hurt it, and does a paused unit fight back (campaign nightelfx08)", body, MicroTestGenerator.defaultTftTemplateMap(), 0);
	}

	// ------------------------------------------------------------------------------------------------
	// entangle_far_order: what a rooted Tree of Ages does when ordered to entangle a gold mine out of its range
	// (campaign nightelf02: the campaign AI orders its rooted Tree of Ages to entangle the mine 780 away; retail's
	// tree holds the entangle order from 0.55 s and the mine appears at about 10.5 s as a 10% construction)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec entangleFarOrder() {
		final String body = """
				// three of player 0's (user) Trees of Ages near player 1's start location, each with a gold mine west:
				// A: rooted, mine 780 away, ordered to entangle it at 0.5 s
				// B: rooted, mine 400 away (in range), ordered to entangle it at 0.5 s
				// C: rooted, mine 780 away, ordered to uproot at 0.5 s and to entangle the mine at 4 s
				// D: player 1's (computer) rooted tree, mine 780 away, ordered to entangle it at 0.5 s
				// every 0.5 s from 0.75 s: the tree's order, whether it left its spot, whether it is within 550 of its mine, and the
				// mine (-1 none visible, 0 a visible neutral mine, else the entangled mine's life in percent plus 1000
				// when a player owns it)
				function PT_EfoMine takes real x, real y returns integer
				    local group g = CreateGroup()
				    local unit u
				    local integer r = -1
				    call GroupEnumUnitsInRange(g, x, y, 300.0, null)
				    loop
				        set u = FirstOfGroup(g)
				        exitwhen u == null
				        call GroupRemoveUnit(g, u)
				        if GetUnitTypeId(u) == 'egol' and GetWidgetLife(u) > 0.405 then
				            set r = R2I(100.0 * GetWidgetLife(u) / GetUnitState(u, UNIT_STATE_MAX_LIFE))
				            if GetOwningPlayer(u) != Player(PLAYER_NEUTRAL_PASSIVE) then
				                set r = r + 1000
				            endif
				        elseif GetUnitTypeId(u) == 'ngol' and not IsUnitHidden(u) and r < 0 then
				            set r = 0
				        endif
				    endloop
				    call DestroyGroup(g)
				    set g = null
				    return r
				endfunction

				function PT_EfoCase takes string t, unit tree, real x, real y, real mx returns nothing
				    local real dx = GetUnitX(tree) - x
				    local real dy = GetUnitY(tree) - y
				    local real ex = GetUnitX(tree) - mx
				    call PT_EqI(t + "_order", GetUnitCurrentOrder(tree))
				    call PT_EqB(t + "_moved", dx * dx + dy * dy > 100.0)
				    call PT_EqB(t + "_near", ex * ex + dy * dy < 550.0 * 550.0)
				    call PT_EqI(t + "_mine", PT_EfoMine(mx, y))
				endfunction

				function PT_EfoTick takes nothing returns nothing
				    local real bx = GetStartLocationX(1)
				    local real by = GetStartLocationY(1)
				    local string t = "t" + I2S(PT_n * 50)
				    set PT_n = PT_n + 1
				    call PT_EfoCase(t + "_A", PT_u1, bx - 1600.0, by, bx - 2380.0)
				    call PT_EfoCase(t + "_B", PT_u2, bx - 1600.0, by - 2000.0, bx - 2000.0)
				    call PT_EfoCase(t + "_C", PT_u3, bx - 1600.0, by - 4000.0, bx - 2380.0)
				    call PT_EfoCase(t + "_D", PT_hero, bx - 1600.0, by - 6000.0, bx - 2380.0)
				endfunction

				function PT_EfoOrder takes nothing returns nothing
				    local real bx = GetStartLocationX(1)
				    local real by = GetStartLocationY(1)
				    call PT_EqI("time_of_day", R2I(GetTimeOfDay()))
				    call PT_EqB("A_mine_visible", IsUnitVisible(PT_target, Player(0)))
				    call PT_EqB("A_mine_fogged", IsUnitFogged(PT_target, Player(0)))
				    call PT_EqB("A_mine_masked", IsUnitMasked(PT_target, Player(0)))
				    call PT_EqB("D_mine_visible", IsUnitVisible(PT_caster, Player(1)))
				    call PT_EqB("D_mine_fogged", IsUnitFogged(PT_caster, Player(1)))
				    call PT_EqB("D_mine_masked", IsUnitMasked(PT_caster, Player(1)))
				    call PT_EqB("A_order_ok", IssueTargetOrder(PT_u1, "entangle", PT_target))
				    call PT_EqB("B_order_ok", IssueTargetOrder(PT_u2, "entangle", PT_ally))
				    call PT_EqB("C_unroot_ok", IssueImmediateOrder(PT_u3, "unroot"))
				    call PT_EqB("D_order_ok", IssueTargetOrder(PT_hero, "entangle", PT_caster))
				endfunction

				function PT_EfoOrderC takes nothing returns nothing
				    call PT_EqB("C_order_ok", IssueTargetOrder(PT_u3, "entangle", PT_u4))
				endfunction

				function PT_EfoStartSampler takes nothing returns nothing
				    call TimerStart(CreateTimer(), 0.5, true, function PT_EfoTick)
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_EfoMakeMine takes real x, real y returns unit
				    local unit m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', x, y, 270.0)
				    call SetResourceAmount(m, 10000)
				    return m
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real bx = GetStartLocationX(1)
				    local real by = GetStartLocationY(1)
				    call PT_Meta("suite", "entangle_far_order")
				    set PT_n = 0
				    set PT_target = PT_EfoMakeMine(bx - 2380.0, by)
				    set PT_ally = PT_EfoMakeMine(bx - 2000.0, by - 2000.0)
				    set PT_u4 = PT_EfoMakeMine(bx - 2380.0, by - 4000.0)
				    set PT_u1 = CreateUnit(Player(0), 'etoa', bx - 1600.0, by, 270.0)
				    set PT_u2 = CreateUnit(Player(0), 'etoa', bx - 1600.0, by - 2000.0, 270.0)
				    set PT_u3 = CreateUnit(Player(0), 'etoa', bx - 1600.0, by - 4000.0, 270.0)
				    set PT_caster = PT_EfoMakeMine(bx - 2380.0, by - 6000.0)
				    set PT_hero = CreateUnit(Player(1), 'etoa', bx - 1600.0, by - 6000.0, 270.0)
				    call TimerStart(CreateTimer(), 0.5, false, function PT_EfoOrder)
				    call TimerStart(CreateTimer(), 4.0, false, function PT_EfoOrderC)
				    call TimerStart(CreateTimer(), 0.25, false, function PT_EfoStartSampler)
				    call TimerStart(CreateTimer(), 20.2, false, function PT_Finish)
				endfunction
				""";
		return spec("entangle_far_order", "A user's rooted Tree of Ages ordered to entangle a gold mine out of range, in range, and after uprooting (campaign nightelf02)", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// ai_entangle_reach: how far a campaign AI's tree goes to entangle a gold mine (campaign nightelf02: n02_yellow.ai's
	// Tree of Ages entangles the mine 780 away, which the 0.5 s computer check alone does not take)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec aiEntangleReach() {
		final String body = """
				// player 1 (computer) runs n02_yellow.ai from map initialization and owns four Trees of Ages at
				// (x - 1600, y - 2200i), each with a gold mine west of it at 780, 1100, 1600 and 2400 (i = 0..3), so that
				// each tree's nearest mine is its own. Every second: each tree's order; at 29.5 s each mine's state
				// (within 600 of where it was made: -1 none visible, 0 a visible neutral mine, else the entangled mine's life in percent plus 1000)
				function PT_MainInit takes nothing returns nothing
				    local real x = GetStartLocationX(1) - 1600.0
				    local real y = GetStartLocationY(1)
				    local unit m
				    set m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', x - 780.0, y, 270.0)
				    call SetResourceAmount(m, 10000)
				    set m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', x - 1100.0, y - 2200.0, 270.0)
				    call SetResourceAmount(m, 10000)
				    set m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', x - 1600.0, y - 4400.0, 270.0)
				    call SetResourceAmount(m, 10000)
				    set m = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', x - 2400.0, y - 6600.0, 270.0)
				    call SetResourceAmount(m, 10000)
				    set PT_u1 = CreateUnit(Player(1), 'etoa', x, y, 270.0)
				    set PT_u2 = CreateUnit(Player(1), 'etoa', x, y - 2200.0, 270.0)
				    set PT_u3 = CreateUnit(Player(1), 'etoa', x, y - 4400.0, 270.0)
				    set PT_u4 = CreateUnit(Player(1), 'etoa', x, y - 6600.0, 270.0)
				    call StartCampaignAI(Player(1), "n02_yellow.ai")
				    set m = null
				endfunction

				function PT_AerMine takes real x, real y returns integer
				    local group g = CreateGroup()
				    local unit u
				    local integer r = -1
				    call GroupEnumUnitsInRange(g, x, y, 600.0, null)
				    loop
				        set u = FirstOfGroup(g)
				        exitwhen u == null
				        call GroupRemoveUnit(g, u)
				        if GetUnitTypeId(u) == 'egol' and GetWidgetLife(u) > 0.405 then
				            set r = R2I(100.0 * GetWidgetLife(u) / GetUnitState(u, UNIT_STATE_MAX_LIFE)) + 1000
				        elseif GetUnitTypeId(u) == 'ngol' and not IsUnitHidden(u) and r < 0 then
				            set r = 0
				        endif
				    endloop
				    call DestroyGroup(g)
				    set g = null
				    return r
				endfunction

				function PT_AerTick takes nothing returns nothing
				    local string t = "t" + I2S(PT_n)
				    set PT_n = PT_n + 1
				    call PT_EqI(t + "_d780_order", GetUnitCurrentOrder(PT_u1))
				    call PT_EqI(t + "_d1100_order", GetUnitCurrentOrder(PT_u2))
				    call PT_EqI(t + "_d1600_order", GetUnitCurrentOrder(PT_u3))
				    call PT_EqI(t + "_d2400_order", GetUnitCurrentOrder(PT_u4))
				endfunction

				function PT_AerEnd takes nothing returns nothing
				    local real x = GetStartLocationX(1) - 1600.0
				    local real y = GetStartLocationY(1)
				    call PT_EqI("end_d780_mine", PT_AerMine(x - 780.0, y))
				    call PT_EqI("end_d1100_mine", PT_AerMine(x - 1100.0, y - 2200.0))
				    call PT_EqI("end_d1600_mine", PT_AerMine(x - 1600.0, y - 4400.0))
				    call PT_EqI("end_d2400_mine", PT_AerMine(x - 2400.0, y - 6600.0))
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    call PT_Meta("suite", "ai_entangle_reach")
				    set PT_n = 0
				    call TimerStart(CreateTimer(), 1.0, true, function PT_AerTick)
				    call TimerStart(CreateTimer(), 29.5, false, function PT_AerEnd)
				endfunction
				""";
		return spec("ai_entangle_reach", "A campaign AI's Trees of Ages with gold mines 780, 1100, 1600 and 2400 away: which mines they go to entangle (campaign nightelf02)", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// hostile_alert_rules: which units raise Neutral Hostile's 0 damage alert on its structures, and when
	// (campaign human03; probed in retail with BlzGetEventDamageType: 0 damage, ATTACK_TYPE_NORMAL,
	// DAMAGE_TYPE_UNKNOWN, WEAPON_TYPE_WHOKNOWS; each structure scans every 3 s, the first time 3 s plus a fraction
	// of a second after it is made, and alerts once for each unit new in range since its last scan). The counts
	// are read away from the 1 s window that fraction falls in.
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec hostileAlertRules() {
		final String body = """
				// every case is a warehouse (ngwr) at (x - 1600k, y - 1600r) with p1's units placed exactly around it;
				// p1 treats every other player as an ally, so nothing attacks; a case's count is the building's user data
				function PT_HaDamaged takes nothing returns nothing
				    call SetUnitUserData(GetTriggerUnit(), GetUnitUserData(GetTriggerUnit()) + 1)
				    if GetEventDamage() != 0.0 then
				        set PT_deathCount = PT_deathCount + 1
				    endif
				endfunction

				function PT_HaCell takes integer k, integer r returns unit
				    local group g = CreateGroup()
				    local unit u
				    local unit b = null
				    call GroupEnumUnitsInRange(g, GetStartLocationX(1) - 1600.0 * k, GetStartLocationY(1) - 1600.0 * r, 100.0, null)
				    loop
				        set u = FirstOfGroup(g)
				        exitwhen u == null
				        call GroupRemoveUnit(g, u)
				        if GetUnitTypeId(u) == 'ngwr' then
				            set b = u
				        endif
				    endloop
				    call DestroyGroup(g)
				    set g = null
				    return b
				endfunction

				function PT_HaCounts takes string when returns nothing
				    local integer r = 0
				    local integer k
				    local unit b
				    loop
				        exitwhen r > 3
				        set k = 1
				        loop
				            exitwhen k > 3
				            set b = PT_HaCell(k, r)
				            if b != null then
				                call PT_EqI(when + "_r" + I2S(r) + "k" + I2S(k), GetUnitUserData(b))
				            endif
				            set k = k + 1
				        endloop
				        set r = r + 1
				    endloop
				    set b = null
				endfunction

				function PT_HaBuilding takes player p, integer k, integer r, trigger t returns unit
				    local unit b = CreateUnit(p, 'ngwr', GetStartLocationX(1) - 1600.0 * k, GetStartLocationY(1) - 1600.0 * r, 270.0)
				    call TriggerRegisterUnitEvent(t, b, EVENT_UNIT_DAMAGED)
				    return b
				endfunction

				function PT_HaPut takes unit b, integer id, real dx, real dy returns unit
				    local unit u = CreateUnit(Player(1), id, GetUnitX(b) + dx, GetUnitY(b) + dy, 270.0)
				    call SetUnitX(u, GetUnitX(b) + dx)
				    call SetUnitY(u, GetUnitY(b) + dy)
				    return u
				endfunction

				function PT_HaAway takes nothing returns nothing
				    call SetUnitPosition(PT_u1, GetStartLocationX(1), GetStartLocationY(1) - 3200.0)
				endfunction

				function PT_HaBack takes nothing returns nothing
				    call SetUnitX(PT_u1, GetUnitX(PT_u2) + 300.0)
				    call SetUnitY(PT_u1, GetUnitY(PT_u2))
				endfunction

				function PT_HaLate takes nothing returns nothing
				    local trigger t = CreateTrigger()
				    call TriggerAddAction(t, function PT_HaDamaged)
				    call PT_HaPut(PT_HaBuilding(Player(PLAYER_NEUTRAL_AGGRESSIVE), 3, 2, t), 'hfoo', 300.0, 0.0)
				endfunction

				function PT_HaAt4 takes nothing returns nothing
				    call PT_HaCounts("at4")
				endfunction

				function PT_HaAt79 takes nothing returns nothing
				    call PT_HaCounts("at7_9")
				endfunction

				function PT_HaAt10 takes nothing returns nothing
				    call PT_HaCounts("at10")
				    call PT_EqI("nonzero_events", PT_deathCount)
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local player nh = Player(PLAYER_NEUTRAL_AGGRESSIVE)
				    local player np = Player(PLAYER_NEUTRAL_PASSIVE)
				    local trigger t = CreateTrigger()
				    local unit b
				    local unit u
				    call PT_Meta("suite", "hostile_alert_rules")
				    call TriggerAddAction(t, function PT_HaDamaged)
				    set PT_deathCount = 0
				    call SetPlayerAllianceStateBJ(Player(1), nh, bj_ALLIANCE_ALLIED)
				    call SetPlayerAllianceStateBJ(Player(1), np, bj_ALLIANCE_ALLIED)
				    call SetPlayerAllianceStateBJ(Player(1), Player(2), bj_ALLIANCE_ALLIED)
				    call SetPlayerAlliance(np, Player(1), ALLIANCE_PASSIVE, false)
				    call PT_EqB("np_enemy_of_p1", IsPlayerEnemy(np, Player(1)))
				    call PT_EqB("p2_enemy_of_p1", IsPlayerEnemy(Player(2), Player(1)))
				    // r0k1: footman 820 east (in range); r1k1: footman 845 east (out of range)
				    call PT_HaPut(PT_HaBuilding(nh, 1, 0, t), 'hfoo', 820.0, 0.0)
				    call PT_HaPut(PT_HaBuilding(nh, 1, 1, t), 'hfoo', 845.0, 0.0)
				    // r2k1: footman 300 east, away from 5 s to 8 s (two alerts by 10.2 s)
				    set PT_u2 = PT_HaBuilding(nh, 1, 2, t)
				    set PT_u1 = PT_HaPut(PT_u2, 'hfoo', 300.0, 0.0)
				    // r3k1: paused footman
				    call PauseUnit(PT_HaPut(PT_HaBuilding(nh, 1, 3, t), 'hfoo', 300.0, 0.0), true)
				    // r0k2: Neutral Passive's warehouse, which treats p1 as an enemy; r1k2: player 2's (empty slot)
				    call PT_HaPut(PT_HaBuilding(np, 2, 0, t), 'hfoo', 300.0, 0.0)
				    call PT_HaPut(PT_HaBuilding(Player(2), 2, 1, t), 'hfoo', 300.0, 0.0)
				    // r2k2: a sheep with no wander; r3k2: p1's farm
				    set u = PT_HaPut(PT_HaBuilding(nh, 2, 2, t), 'nshe', 300.0, 0.0)
				    call UnitRemoveAbility(u, 'Awan')
				    call PT_HaPut(PT_HaBuilding(nh, 2, 3, t), 'hhou', 400.0, 0.0)
				    // r0k3: hidden footman; r1k3: invulnerable footman
				    call ShowUnit(PT_HaPut(PT_HaBuilding(nh, 3, 0, t), 'hfoo', 300.0, 0.0), false)
				    call SetUnitInvulnerable(PT_HaPut(PT_HaBuilding(nh, 3, 1, t), 'hfoo', 300.0, 0.0), true)
				    // r3k3: a ghoul and an abomination (two alerts)
				    set b = PT_HaBuilding(nh, 3, 3, t)
				    call PT_HaPut(b, 'ugho', 300.0, 0.0)
				    call PT_HaPut(b, 'uabo', 0.0, 300.0)
				    call PT_HaCounts("at0")
				    // r2k3: made at 5 s with a footman 300 east (no alert by 7.9 s, one by 10.2 s)
				    call TimerStart(CreateTimer(), 5.0, false, function PT_HaLate)
				    call TimerStart(CreateTimer(), 5.0, false, function PT_HaAway)
				    call TimerStart(CreateTimer(), 8.0, false, function PT_HaBack)
				    call TimerStart(CreateTimer(), 4.0, false, function PT_HaAt4)
				    call TimerStart(CreateTimer(), 7.9, false, function PT_HaAt79)
				    call TimerStart(CreateTimer(), 10.2, false, function PT_HaAt10)
				    call TimerStart(CreateTimer(), 10.5, false, function PT_Finish)
				    set b = null
				    set u = null
				endfunction
				""";
		return spec("hostile_alert_rules", "Neutral Hostile structures' 0 damage alert: range 800 plus collision, re-arming, owners, critters, paused, hidden, invulnerable, a structure made later (campaign human03)", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// hostile_zero_damage: a 0 damage event on a Neutral Hostile unit from a unit that does not attack it
	// (campaign human03: player 6 treats Neutral Hostile as an ally, Neutral Hostile treats player 6 as an enemy;
	// the Neutral Hostile warehouse 341 from player 6's idle abomination gets EVENT_UNIT_DAMAGED for 0 from it
	// at about 3.5 s, which spawns four ghouls, and one more from each ghoul as it comes. Disease Cloud is not it:
	// with the alliance both ways there is no event. It is the structure alert hostile_alert_rules pins down; the
	// event's time within its 1 s window is retail's random draw, so the t15 check here matches by chance)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec hostileZeroDamage() {
		final String body = """
				// p1 treats Neutral Hostile and p0 as allies, they treat p1 as an enemy (one way); abominations of p1:
				// A: 341 from a Neutral Hostile warehouse (human03's layout)
				// B: 300 from a p0 farm
				// C: 300 from p1's own farm
				// every damage event on the three targets in 8 s, with the 0.25 s tick, source and damage x10
				function PT_DcDamaged takes nothing returns nothing
				    local unit v = GetTriggerUnit()
				    local string tag = "C"
				    if v == PT_target then
				        set tag = "A"
				    elseif v == PT_ally then
				        set tag = "B"
				    endif
				    set PT_deathCount = PT_deathCount + 1
				    if PT_deathCount <= 40 then
				        call PT_Event(tag + ":t" + I2S(PT_n) + ":" + I2S(GetUnitTypeId(GetEventDamageSource())) + ":" + I2S(R2I(GetEventDamage() * 10.0)))
				    endif
				    set v = null
				endfunction

				function PT_DcTick takes nothing returns nothing
				    set PT_n = PT_n + 1
				endfunction

				function PT_DcCheck takes nothing returns nothing
				    call PT_EqI("A_warehouse_life", R2I(GetWidgetLife(PT_target)))
				    call PT_EqI("B_farm_life", R2I(GetWidgetLife(PT_ally)))
				    call PT_EqI("C_farm_life", R2I(GetWidgetLife(PT_u3)))
				    call PT_EqI("A_abomination_order", GetUnitCurrentOrder(PT_u1))
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real x = GetStartLocationX(1)
				    local real y = GetStartLocationY(1)
				    local trigger t = CreateTrigger()
				    call PT_Meta("suite", "hostile_zero_damage")
				    call SetPlayerAllianceStateBJ(Player(1), Player(PLAYER_NEUTRAL_AGGRESSIVE), bj_ALLIANCE_ALLIED)
				    call SetPlayerAllianceStateBJ(Player(1), Player(0), bj_ALLIANCE_ALLIED)
				    call PT_EqB("p1_enemy_of_hostile", IsPlayerEnemy(Player(1), Player(PLAYER_NEUTRAL_AGGRESSIVE)))
				    call PT_EqB("hostile_enemy_of_p1", IsPlayerEnemy(Player(PLAYER_NEUTRAL_AGGRESSIVE), Player(1)))
				    call PT_EqB("p0_enemy_of_p1", IsPlayerEnemy(Player(0), Player(1)))
				    set PT_deathCount = 0
				    set PT_n = 0
				    set PT_target = CreateUnit(Player(PLAYER_NEUTRAL_AGGRESSIVE), 'ngwr', x - 1600.0, y, 270.0)
				    set PT_u1 = CreateUnit(Player(1), 'uabo', x - 1600.0 + 329.0, y - 92.0, 270.0)
				    set PT_ally = CreateUnit(Player(0), 'hhou', x - 1600.0, y - 1200.0, 270.0)
				    set PT_u2 = CreateUnit(Player(1), 'uabo', x - 1300.0, y - 1200.0, 180.0)
				    set PT_u3 = CreateUnit(Player(1), 'hhou', x - 3200.0, y, 270.0)
				    set PT_u4 = CreateUnit(Player(1), 'uabo', x - 3200.0 + 300.0, y, 180.0)
				    call TriggerRegisterUnitEvent(t, PT_target, EVENT_UNIT_DAMAGED)
				    call TriggerRegisterUnitEvent(t, PT_ally, EVENT_UNIT_DAMAGED)
				    call TriggerRegisterUnitEvent(t, PT_u3, EVENT_UNIT_DAMAGED)
				    call TriggerAddAction(t, function PT_DcDamaged)
				    call TimerStart(CreateTimer(), 0.25, true, function PT_DcTick)
				    call TimerStart(CreateTimer(), 8.0, false, function PT_DcCheck)
				    call TimerStart(CreateTimer(), 8.5, false, function PT_Finish)
				endfunction
				""";
		return spec("hostile_zero_damage", "Damage events near an abomination whose player treats a Neutral Hostile building 341 away and a farm 300 away as allies while their owners treat it as an enemy, and near its own farm (campaign human03)", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// aura_move_speed: how an aura's move speed bonus combines with SetUnitMoveSpeed (campaign undeadx02: the
	// intro sets Arthas, who has Unholy Aura at level 3, to 240 and retail walks him at about 240, not 312)
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec auraMoveSpeed() {
		final String body = """
				function PT_MainInit takes nothing returns nothing
				    set PT_u1 = CreateUnit(Player(0), 'Uear', GetStartLocationX(0) + 900.0, GetStartLocationY(0) + 900.0, 0.0)
				    call SetHeroLevel(PT_u1, 10, false)
				    call SelectHeroSkill(PT_u1, 'AUau')
				    call SelectHeroSkill(PT_u1, 'AUau')
				    call SelectHeroSkill(PT_u1, 'AUau')
				endfunction

				// One hero at a time (no aura reaches another), each followed for 2 s:
				// p0: made now, SetHeroLevel 10, three SelectHeroSkill of Unholy Aura, SetUnitMoveSpeed 240;
				// p1: the hero made during map initialization the same way, paused, unpaused and set to 240 (the
				//     undeadx02 intro);
				// p2: as p0, then the aura made unavailable to the player (SetPlayerAbilityAvailable);
				// p3: as p0, with the aura unavailable before the hero is made (the undeadx07a order is unknown).
				function PT_SpeedHero takes integer phase, real x, real y returns unit
				    local unit h = PT_u1
				    if phase == 3 then
				        call SetPlayerAbilityAvailable(Player(0), 'AUau', false)
				    endif
				    if phase != 1 then
				        set h = CreateUnit(Player(0), 'Uear', x, y, 0.0)
				        call SetHeroLevel(h, 10, false)
				        call PT_EqI("p" + I2S(phase) + "_points_lvl10", GetHeroSkillPoints(h))
				        call SelectHeroSkill(h, 'AUau')
				        call PT_EqI("p" + I2S(phase) + "_aura_lvl_1st", GetUnitAbilityLevel(h, 'AUau'))
				        call SelectHeroSkill(h, 'AUau')
				        call SelectHeroSkill(h, 'AUau')
				    else
				        call PauseUnit(h, true)
				        call PauseUnit(h, false)
				    endif
				    call PT_EqI("p" + I2S(phase) + "_aura_lvl", GetUnitAbilityLevel(h, 'AUau'))
				    call PT_EqI("p" + I2S(phase) + "_points_left", GetHeroSkillPoints(h))
				    if phase == 2 then
				        call SetPlayerAbilityAvailable(Player(0), 'AUau', false)
				    endif
				    call SetUnitMoveSpeed(h, 240.0)
				    call IssuePointOrder(h, "move", x + 1500.0, y)
				    return h
				endfunction

				function PT_SpeedTick takes nothing returns nothing
				    local integer step = ModuloInteger(PT_n, 6)
				    local real x = GetStartLocationX(0) - 900.0
				    local real y = GetStartLocationY(0) - 900.0
				    local string tag = "p" + I2S(PT_phase) + "_speed_"
				    if PT_phase > 3 then
				        return
				    endif
				    if PT_phase == 1 then
				        set x = GetStartLocationX(0) + 900.0
				        set y = GetStartLocationY(0) + 900.0
				    endif
				    if step == 0 then
				        set PT_hero = PT_SpeedHero(PT_phase, x, y)
				    endif
				    call PT_Approx(tag + I2S(step * 4), GetUnitMoveSpeed(PT_hero), 0.5)
				    if step == 5 then
				        call PT_EqI("p" + I2S(PT_phase) + "_aura_lvl_end", GetUnitAbilityLevel(PT_hero, 'AUau'))
				        call RemoveUnit(PT_hero)
				        set PT_phase = PT_phase + 1
				    endif
				    set PT_n = PT_n + 1
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    call PT_Meta("suite", "aura_move_speed")
				    set PT_phase = 0
				    set PT_n = 0
				    call TimerStart(CreateTimer(), 0.4, true, function PT_SpeedTick)
				    call TimerStart(CreateTimer(), 11.0, false, function PT_Finish)
				endfunction
				""";
		return spec("aura_move_speed", "Unholy Aura's move speed bonus over 2 s with SetUnitMoveSpeed: a hero made at run time and one during map initialization (campaign undeadx02), and the aura made unavailable after and before it is learned (undeadx07a)", body, MicroTestGenerator.defaultTftTemplateMap(), 0);
	}


	// ------------------------------------------------------------------------------------------------
	// unit_removal: what scripts still see of a unit RemoveUnit took out, and of a hidden unit
	// ------------------------------------------------------------------------------------------------
	// campaign_natives: the natives the campaign maps call most that no suite covered (scorecard top 20), plus the
	// behaviours the first batch of campaign runs disagreed on (time of day wrapping, autoharvestgold)
	private static MicroTestSpec campaignNatives() {
		final String body = """
				function PT_StateHandler takes nothing returns nothing
				    set PT_stateCount = PT_stateCount + 1
				    call PT_Event("state:" + I2S(GetPlayerId(GetTriggerPlayer())) + ":" + I2S(GetPlayerState(GetTriggerPlayer(), PLAYER_STATE_RESOURCE_GOLD)))
				endfunction

				function PT_DestCb takes nothing returns nothing
				    set PT_n = PT_n + 1
				    if GetDestructableTypeId(GetEnumDestructable()) == 'LTlt' then
				        set PT_groupCount = PT_groupCount + 1
				    endif
				endfunction

				function PT_ItemCb takes nothing returns nothing
				    set PT_itemCount = PT_itemCount + 1
				endfunction

				function PT_CountItems takes string tag, rect r returns nothing
				    set PT_itemCount = 0
				    call EnumItemsInRect(r, null, function PT_ItemCb)
				    call PT_EqI(tag + "_count", PT_itemCount)
				endfunction

				function PT_Fog takes string tag returns nothing
				    local real fx = GetStartLocationX(1)
				    local real fy = GetStartLocationY(1)
				    call PT_EqB(tag + "_visible", IsVisibleToPlayer(fx, fy, Player(0)))
				    call PT_EqB(tag + "_fogged", IsFoggedToPlayer(fx, fy, Player(0)))
				    call PT_EqB(tag + "_masked", IsMaskedToPlayer(fx, fy, Player(0)))
				endfunction

				function PT_Gold takes string tag returns nothing
				    call PT_Approx(tag, I2R(GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD) - PT_phase), 10.0)
				endfunction

				function PT_At1 takes nothing returns nothing
				    call PT_EqI("peasant_order_1s", GetUnitCurrentOrder(PT_u1))
				    call PT_Fog("fog_on_1s")
				    call PT_EqB("creep_sleeping_1s", UnitIsSleeping(PT_u4))
				    call UnitWakeUp(PT_u4)
				    call PT_EqB("creep_sleeping_after_wake", UnitIsSleeping(PT_u4))
				endfunction

				function PT_At2 takes nothing returns nothing
				    call PT_EqB("creep_sleeping_1s_after_wake", UnitIsSleeping(PT_u4))
				    call PT_Approx("slow_footman_moved_2s", SquareRoot((GetUnitX(PT_u3) - PT_lifeInHandler) * (GetUnitX(PT_u3) - PT_lifeInHandler)), 25.0)
				    call PT_Approx("slow_footman_dy_2s", GetUnitY(PT_u3) - (GetStartLocationY(0) - 900.0), 25.0)
				endfunction

				function PT_FootDist takes string tag returns nothing
				    local real dx = GetUnitX(PT_u3) - PT_lifeInHandler
				    local real dy = GetUnitY(PT_u3) - (GetStartLocationY(0) - 900.0)
				    call PT_Approx(tag, SquareRoot(dx * dx + dy * dy), 25.0)
				endfunction

				function PT_At05 takes nothing returns nothing
				    call PT_FootDist("slow_footman_dist_05s")
				endfunction

				function PT_At10 takes nothing returns nothing
				    call PT_FootDist("slow_footman_dist_1s")
				endfunction

				function PT_At4 takes nothing returns nothing
				    call PT_EqI("structures_incomplete_4s", GetPlayerStructureCount(Player(0), true))
				    call PT_EqI("structures_complete_4s", GetPlayerStructureCount(Player(0), false))
				endfunction

				function PT_At6 takes nothing returns nothing
				    call PT_Gold("autoharvest_gold_6s")
				endfunction

				function PT_At9 takes nothing returns nothing
				    call PT_Gold("autoharvest_gold_9s")
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_Gold("autoharvest_gold_12s")
				    call PT_EqI("peasant_order_12s", GetUnitCurrentOrder(PT_u1))
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local unit hall = null
				    local unit hero = null
				    local unit foot = null
				    local unit p2 = null
				    local unit p3 = null
				    local unit builder = null
				    local trigger t = null
				    local rect r = null
				    local item it = null
				    local effect e = null
				    local weathereffect w = null
				    local fogmodifier fm = null
				    call PT_Meta("suite", "campaign_natives")

				    // time of day: what SetFloatGameState stores
				    call SetTimeOfDayScale(0.0)
				    call SetFloatGameState(GAME_STATE_TIME_OF_DAY, 24.0)
				    call PT_Approx("tod_set_24", GetFloatGameState(GAME_STATE_TIME_OF_DAY), 0.001)
				    call SetFloatGameState(GAME_STATE_TIME_OF_DAY, 25.5)
				    call PT_Approx("tod_set_25_5", GetFloatGameState(GAME_STATE_TIME_OF_DAY), 0.001)
				    call SetFloatGameState(GAME_STATE_TIME_OF_DAY, 48.0)
				    call PT_Approx("tod_set_48", GetFloatGameState(GAME_STATE_TIME_OF_DAY), 0.001)
				    call SetFloatGameState(GAME_STATE_TIME_OF_DAY, -1.0)
				    call PT_Approx("tod_set_minus_1", GetFloatGameState(GAME_STATE_TIME_OF_DAY), 0.001)
				    call SetFloatGameState(GAME_STATE_TIME_OF_DAY, 23.99)
				    call PT_Approx("tod_set_23_99", GetFloatGameState(GAME_STATE_TIME_OF_DAY), 0.001)
				    call SetFloatGameState(GAME_STATE_TIME_OF_DAY, 12.0)
				    call PT_Approx("tod_scale_0", GetTimeOfDayScale(), 0.001)

				    // ally color filter
				    call PT_EqI("ally_filter_default", GetAllyColorFilterState())
				    call SetAllyColorFilterState(2)
				    call PT_EqI("ally_filter_set_2", GetAllyColorFilterState())
				    call SetAllyColorFilterState(5)
				    call PT_EqI("ally_filter_set_5", GetAllyColorFilterState())
				    call SetAllyColorFilterState(0)

				    // natives with no script-visible result: they must not disturb anything
				    call Preloader("parity_no_such_file.pld")
				    set r = Rect(sx - 2000.0, sy - 2000.0, sx + 2000.0, sy + 2000.0)
				    set w = AddWeatherEffect(r, 'RAhr')
				    call PT_EqB("weather_not_null", w != null)
				    call EnableWeatherEffect(w, true)
				    call EnableWeatherEffect(w, false)
				    call RemoveWeatherEffect(w)
				    call SetDoodadAnimationRect(r, 'YOtf', "death", false)
				    set e = AddSpecialEffectLoc("Abilities" + "/Spells/Human/ThunderClap/ThunderClapCaster.mdl", Location(sx, sy))
				    call PT_EqB("effect_loc_not_null", e != null)
				    call DestroyEffect(e)
				    call CommandAI(Player(1), 1, 2)

				    // destructables, by callback
				    set PT_n = 0
				    set PT_groupCount = 0
				    call EnumDestructablesInRect(GetWorldBounds(), null, function PT_DestCb)
				    call PT_EqB("enum_destructables_some", PT_n > 100)
				    call PT_EqB("enum_destructables_ltlt_some", PT_groupCount > 0)

				    // unit color, move speed, look-at
				    set foot = CreateUnit(Player(0), 'hfoo', sx - 900.0, sy - 900.0, 180.0)
				    set PT_u3 = foot
				    call SetUnitColor(foot, ConvertPlayerColor(5))
				    call PT_EqI("owner_after_unit_color", GetPlayerId(GetOwningPlayer(foot)))
				    call PT_EqI("player_color_after_unit_color", GetHandleId(GetPlayerColor(Player(0))))
				    call PT_Approx("speed_default", GetUnitDefaultMoveSpeed(foot), 0.01)
				    call SetUnitMoveSpeed(foot, 1000.0)
				    call PT_Approx("speed_set_1000", GetUnitMoveSpeed(foot), 0.01)
				    call SetUnitMoveSpeed(foot, 0.0)
				    call PT_Approx("speed_set_0", GetUnitMoveSpeed(foot), 0.01)
				    call SetUnitMoveSpeed(foot, 150.0)
				    call PT_Approx("speed_set_150", GetUnitMoveSpeed(foot), 0.01)
				    call PT_Approx("speed_default_after_set", GetUnitDefaultMoveSpeed(foot), 0.01)
				    call SetUnitLookAt(foot, "bone_head", hall, 0.0, 0.0, 90.0)
				    call ResetUnitLookAt(foot)
				    set PT_lifeInHandler = GetUnitX(foot)
				    call IssuePointOrder(foot, "move", sx - 2400.0, sy - 900.0)

				    // player state event
				    set t = CreateTrigger()
				    call TriggerRegisterPlayerStateEvent(t, Player(0), PLAYER_STATE_RESOURCE_GOLD, GREATER_THAN_OR_EQUAL, 500.0)
				    call TriggerAddAction(t, function PT_StateHandler)
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 100)
				    call PT_EqI("state_events_at_100", PT_stateCount)
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 600)
				    call PT_EqI("state_events_at_600", PT_stateCount)
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 700)
				    call PT_EqI("state_events_at_700", PT_stateCount)
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 200)
				    call PT_EqI("state_events_at_200", PT_stateCount)
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 500)
				    call PT_EqI("state_events_at_500", PT_stateCount)
				    call DisableTrigger(t)

				    // items: on the ground, hidden, carried
				    set hero = CreateUnit(Player(0), 'Hpal', sx - 600.0, sy + 600.0, 0.0)
				    set r = Rect(sx - 900.0, sy + 300.0, sx - 300.0, sy + 900.0)
				    call PT_CountItems("items_before", r)
				    set it = CreateItem('ratc', sx - 700.0, sy + 700.0)
				    set it = CreateItem('rlif', sx - 650.0, sy + 700.0)
				    set it = CreateItem('rde1', sx - 600.0, sy + 700.0)
				    call SetItemVisible(it, false)
				    call PT_EqB("item_hidden_visible", IsItemVisible(it))
				    call PT_CountItems("items_one_hidden", r)
				    call SetItemVisible(it, true)
				    call PT_EqB("item_shown_visible", IsItemVisible(it))
				    call PT_CountItems("items_all_shown", r)
				    call UnitAddItem(hero, it)
				    call PT_CountItems("items_one_carried", r)
				    call PT_EqB("slot_add_free", UnitAddItemToSlotById(hero, 'ratc', 2))
				    call PT_EqI("slot2_type", GetItemTypeId(UnitItemInSlot(hero, 2)))
				    call PT_EqB("slot_add_taken", UnitAddItemToSlotById(hero, 'rlif', 2))
				    call PT_EqI("slot2_type_after_taken", GetItemTypeId(UnitItemInSlot(hero, 2)))
				    call PT_EqB("slot_add_out_of_range", UnitAddItemToSlotById(hero, 'rlif', 6))
				    call PT_EqB("slot_add_no_inventory", UnitAddItemToSlotById(foot, 'rlif', 0))
				    call PT_EqI("hero_items", UnitInventoryCount(hero))
				    call PT_CountItems("items_after_slots", r)

				    // sleeping creep
				    set PT_u4 = CreateUnit(Player(PLAYER_NEUTRAL_AGGRESSIVE), 'ngno', sx + 1500.0, sy + 1500.0, 0.0)
				    call PT_EqB("creep_sleeping_created", UnitIsSleeping(PT_u4))
				    call UnitAddSleepPerm(PT_u4, true)
				    call PT_EqB("creep_sleeping_perm", UnitIsSleeping(PT_u4))

				    // fog modifier at the other start location
				    call PT_Fog("fog_before")
				    set fm = CreateFogModifierRect(Player(0), FOG_OF_WAR_VISIBLE, Rect(GetStartLocationX(1) - 512.0, GetStartLocationY(1) - 512.0, GetStartLocationX(1) + 512.0, GetStartLocationY(1) + 512.0), true, false)
				    call FogModifierStart(fm)
				    call PT_Fog("fog_on_now")

				    // structures and autoharvest
				    set hall = CreateUnit(Player(0), 'htow', sx, sy, 270.0)
				    call CreateUnit(Player(0), 'hhou', sx - 400.0, sy - 400.0, 270.0)
				    set PT_target = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', sx + 700.0, sy, 270.0)
				    call PT_EqI("structures_incomplete_now", GetPlayerStructureCount(Player(0), true))
				    call PT_EqI("structures_complete_now", GetPlayerStructureCount(Player(0), false))
				    set builder = CreateUnit(Player(0), 'hpea', sx - 300.0, sy + 300.0, 0.0)
				    call PT_EqB("build_order_ok", IssueBuildOrder(builder, "hhou", sx - 700.0, sy + 100.0))
				    set PT_phase = GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD)
				    set PT_u1 = CreateUnit(Player(0), 'hpea', sx + 350.0, sy + 150.0, 0.0)
				    set p2 = CreateUnit(Player(0), 'hpea', sx + 350.0, sy - 150.0, 0.0)
				    set p3 = CreateUnit(Player(0), 'hpea', sx + 200.0, sy + 300.0, 0.0)
				    call PT_EqB("autoharvest_ok", IssueImmediateOrder(PT_u1, "autoharvestgold"))
				    call IssueImmediateOrder(p2, "autoharvestgold")
				    call IssueImmediateOrder(p3, "autoharvestgold")
				    call PT_EqI("peasant_order_now", GetUnitCurrentOrder(PT_u1))

				    call TimerStart(CreateTimer(), 0.5, false, function PT_At05)
				    call TimerStart(CreateTimer(), 1.0, false, function PT_At10)
				    call TimerStart(CreateTimer(), 1.0, false, function PT_At1)
				    call TimerStart(CreateTimer(), 2.0, false, function PT_At2)
				    call TimerStart(CreateTimer(), 4.0, false, function PT_At4)
				    call TimerStart(CreateTimer(), 6.0, false, function PT_At6)
				    call TimerStart(CreateTimer(), 9.0, false, function PT_At9)
				    call TimerStart(CreateTimer(), 12.0, false, function PT_Finish)
				endfunction
				""";
		return spec("campaign_natives",
				"The scorecard's top campaign natives no suite covered (unit color, move speed, fog modifiers, player state events, items in rects and slots, sleep, weather, effects) plus time-of-day wrapping and autoharvestgold",
				body, null, 0);
	}

	private static MicroTestSpec unitRemoval() {
		final String body = """
				function PT_CountCb takes nothing returns nothing
				    if GetEnumUnit() == PT_u1 then
				        set PT_n = PT_n + 1
				    endif
				    if GetEnumUnit() == PT_u2 then
				        set PT_groupCount = PT_groupCount + 1
				    endif
				endfunction

				function PT_Look takes string tag returns nothing
				    local group g = CreateGroup()
				    call PT_EqI(tag + "_removed_typeid", GetUnitTypeId(PT_u1))
				    call PT_EqI(tag + "_removed_life", R2I(GetWidgetLife(PT_u1) + 0.5))
				    call PT_EqB(tag + "_removed_hidden", IsUnitHidden(PT_u1))
				    call PT_EqB(tag + "_removed_dead", IsUnitType(PT_u1, UNIT_TYPE_DEAD))
				    call PT_EqI(tag + "_removed_owner", GetPlayerId(GetOwningPlayer(PT_u1)))
				    call PT_EqI(tag + "_hidden_life", R2I(GetWidgetLife(PT_u2) + 0.5))
				    set PT_n = 0
				    set PT_groupCount = 0
				    call GroupEnumUnitsOfPlayer(g, Player(0), null)
				    call ForGroup(g, function PT_CountCb)
				    call PT_EqI(tag + "_removed_in_ofplayer", PT_n)
				    call PT_EqI(tag + "_hidden_in_ofplayer", PT_groupCount)
				    call GroupClear(g)
				    set PT_n = 0
				    set PT_groupCount = 0
				    call GroupEnumUnitsInRect(g, GetWorldBounds(), null)
				    call ForGroup(g, function PT_CountCb)
				    call PT_EqI(tag + "_removed_in_rect", PT_n)
				    call PT_EqI(tag + "_hidden_in_rect", PT_groupCount)
				    call GroupClear(g)
				    set PT_n = 0
				    set PT_groupCount = 0
				    call GroupEnumUnitsInRange(g, GetUnitX(PT_u2), GetUnitY(PT_u2), 600.0, null)
				    call ForGroup(g, function PT_CountCb)
				    call PT_EqI(tag + "_removed_in_range", PT_n)
				    call PT_EqI(tag + "_hidden_in_range", PT_groupCount)
				    call DestroyGroup(g)
				    call PT_EqI(tag + "_food_used", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_USED))
				endfunction

				function PT_Later takes nothing returns nothing
				    call PT_Look("later")
				    call PT_Flush()
				endfunction

				function PT_Tick takes nothing returns nothing
				    call PT_Look("tick")
				    call PT_EqB("tick_removed_is_null", PT_u1 == null)
				    call PT_EqB("tick_owner_is_null", GetOwningPlayer(PT_u1) == null)
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    call PT_Meta("suite", "unit_removal")
				    call PT_EqB("hidden_of_null", IsUnitHidden(null))
				    call PT_EqB("owner_of_null_is_null", GetOwningPlayer(null) == null)
				    call PT_EqI("playerid_of_null", GetPlayerId(null))
				    call PT_EqI("typeid_of_null", GetUnitTypeId(null))
				    set PT_u1 = CreateUnit(Player(0), 'hfoo', sx + 200.0, sy, 0.0)
				    set PT_u2 = CreateUnit(Player(0), 'hrif', sx + 300.0, sy, 0.0)
				    call PT_EqI("food_used_start", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_USED))
				    call ShowUnit(PT_u2, false)
				    call RemoveUnit(PT_u1)
				    call PT_Look("now")
				    call PT_EqB("now_removed_is_null", PT_u1 == null)
				    call TimerStart(CreateTimer(), 0.0, false, function PT_Tick)
				    call TimerStart(CreateTimer(), 1.0, false, function PT_Later)
				endfunction
				""";
		return spec("unit_removal", "RemoveUnit and ShowUnit: type id, life, hidden/dead state, enumeration by player, rect and range, food, right away and later", body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// hero_roster: which heroes ReviveHero accepts, and how heroes and units count in GetPlayerTechCount
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec heroRoster(final String name, final Path template, final String description) {
		final String body = """
				function PT_Finish takes nothing returns nothing
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local unit u = null
				    local unit early = null
				    call PT_Meta("suite", "%s")
				    call PT_EqI("techmax_hpal_default", GetPlayerTechMaxAllowed(Player(0), 'Hpal'))
				    call PT_EqI("techmax_hfoo_default", GetPlayerTechMaxAllowed(Player(0), 'hfoo'))
				    set u = CreateUnit(Player(0), 'hfoo', sx + 300.0, sy, 0.0)
				    call PT_EqI("tech_hfoo_created", GetPlayerTechCount(Player(0), 'hfoo', true))
				    call RemoveUnit(u)
				    call PT_EqI("tech_hfoo_removed_alive", GetPlayerTechCount(Player(0), 'hfoo', true))
				    set u = CreateUnit(Player(0), 'hfoo', sx + 300.0, sy, 0.0)
				    call KillUnit(u)
				    call PT_EqI("tech_hfoo_killed", GetPlayerTechCount(Player(0), 'hfoo', true))
				    set u = CreateUnit(Player(0), 'Hmkg', sx + 300.0, sy + 200.0, 0.0)
				    call PT_EqI("tech_hmkg_created", GetPlayerTechCount(Player(0), 'Hmkg', true))
				    call RemoveUnit(u)
				    call PT_EqI("tech_hmkg_removed_alive", GetPlayerTechCount(Player(0), 'Hmkg', true))
				    set u = CreateUnit(Player(0), 'Hamg', sx + 300.0, sy - 200.0, 0.0)
				    call KillUnit(u)
				    call PT_EqI("tech_hamg_killed", GetPlayerTechCount(Player(0), 'Hamg', true))
				    call PT_EqB("rev_hamg", ReviveHero(u, sx + 300.0, sy - 200.0, false))
				    call PT_EqI("tech_hamg_revived", GetPlayerTechCount(Player(0), 'Hamg', true))
				    call KillUnit(u)
				    call RemoveUnit(u)
				    call PT_EqI("tech_hamg_removed_dead", GetPlayerTechCount(Player(0), 'Hamg', true))
				    // the 4th hero, kept alive for the end
				    set early = CreateUnit(Player(0), 'Hpal', sx - 600.0, sy + 300.0, 0.0)
				    call PauseUnit(early, true)
				    // heroes 5, 6, 7...: each one killed and revived at once, then removed alive
				    set PT_n = 5
				    loop
				        exitwhen PT_n > 26
				        set u = CreateUnit(Player(0), 'Hmkg', sx + 300.0, sy, 0.0)
				        call KillUnit(u)
				        call PT_EqB("rev_hero" + I2S(PT_n), ReviveHero(u, sx + 300.0, sy, false))
				        call RemoveUnit(u)
				        set PT_n = PT_n + 1
				    endloop
				    call KillUnit(early)
				    call PT_EqB("rev_early_hero", ReviveHero(early, sx - 600.0, sy + 300.0, false))
				    call PT_EqI("tech_hmkg_end", GetPlayerTechCount(Player(0), 'Hmkg', true))
				    call PT_EqI("tech_hpal_end", GetPlayerTechCount(Player(0), 'Hpal', true))
				    call TimerStart(CreateTimer(), 0.5, false, function PT_Finish)
				endfunction
				""".formatted(name);
		return spec(name, description, body, template, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// jass_natives: string <-> number conversions, real formatting/precision, integer overflow, gamecache
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec jassNatives() {
		final String body = """
				function PT_StartTest takes nothing returns nothing
				    local gamecache gc = null
				    local gamecache gc2 = null
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local unit h = null
				    local unit r = null
				    local integer big = 2147483647
				    local integer k = 65536
				    call PT_Meta("suite", "jass_natives")
				    call PT_EqI("s2i_lead_space", S2I("  42"))
				    call PT_EqI("s2i_plus", S2I("+7"))
				    call PT_EqI("s2i_neg_suffix", S2I("-15x"))
				    call PT_EqI("s2i_alpha", S2I("abc"))
				    call PT_EqI("s2i_overflow_pos", S2I("99999999999"))
				    call PT_EqI("s2i_overflow_neg", S2I("-99999999999"))
				    call PT_EqI("s2i_2pow31", S2I("2147483648"))
				    call PT_EqI("s2i_hex", S2I("0x1F"))
				    call PT_EqI("s2i_decimal", S2I("1.9"))
				    call PT_EqI("s2i_space_sign", S2I(" - 3"))
				    call PT_Eq("s2r_suffix", R2S(S2R("1.5abc")))
				    call PT_Eq("s2r_exp", R2S(S2R("1e3")))
				    call PT_Eq("s2r_neg", R2S(S2R("-2.25")))
				    call PT_Eq("s2r_dot", R2S(S2R(".5")))
				    call PT_Eq("s2r_alpha", R2S(S2R("abc")))
				    call PT_Eq("s2r_space", R2S(S2R("  3.75")))
				    call PT_Eq("s2r_fsuffix", R2S(S2R("1.5f")))
				    call PT_Eq("r2s_sqrt2", R2S(1.41421356))
				    call PT_Eq("r2s_small_neg", R2S(-0.0005))
				    call PT_Eq("r2s_large", R2S(123456.789))
				    call PT_Eq("r2s_zero", R2S(0.0))
				    call PT_Eq("r2s_neg", R2S(-3.5))
				    call PT_Eq("r2s_million", R2S(1000000.0))
				    call PT_Eq("r2s_round_half", R2S(2.0005))
				    call PT_Eq("r2sw_8_2", R2SW(1.5, 8, 2))
				    call PT_Eq("r2sw_1_4", R2SW(-3.14159, 1, 4))
				    call PT_Eq("r2sw_0_0", R2SW(2.5, 0, 0))
				    call PT_Eq("float_point1_plus_point2", R2S(0.1 + 0.2))
				    call PT_EqI("float_2pow24_plus1", R2I(16777216.0 + 1.0))
				    call PT_EqB("float_eq_point3", (0.1 + 0.2) == 0.3)
				    call PT_Eq("i2r_big", R2S(I2R(123456789)))
				    call PT_EqI("int_overflow_wrap", big + 1)
				    call PT_EqI("int_mul_overflow", k * k)
				    call PT_EqI("r2i_big", R2I(3000000000.0))
				    call PT_EqI("strlen_utf8", StringLength("\u00c5ngstr\u00f6m"))
				    call PT_EqI("string_hash_hello", StringHash("hello"))
				    call PT_EqI("string_hash_case", StringHash("HELLO"))
				    call PT_Eq("substr_neg", SubString("Warcraft", -2, 3))
				    call PT_Eq("substr_over", SubString("Warcraft", 5, 99))
				    call PT_Eq("substr_inverted", SubString("Warcraft", 5, 2))
				    call PT_Eq("i2s_neg", I2S(-42))
				    call PT_EqB("str_eq_case", "abc" == "ABC")
				    set gc = InitGameCache("parity_natives_a.w3v")
				    call PT_EqB("gc_init_nonnull", gc != null)
				    call StoreInteger(gc, "Mission", "Key", 5)
				    call PT_EqI("gc_case_insensitive", GetStoredInteger(gc, "mission", "KEY"))
				    call StoreInteger(gc, "m", "i", 11)
				    call StoreReal(gc, "m", "r", 2.5)
				    call StoreBoolean(gc, "m", "b", true)
				    call StoreString(gc, "m", "s", "Stratholme")
				    call PT_EqI("gc_int", GetStoredInteger(gc, "m", "i"))
				    call PT_Eq("gc_real", R2S(GetStoredReal(gc, "m", "r")))
				    call PT_EqB("gc_bool", GetStoredBoolean(gc, "m", "b"))
				    call PT_Eq("gc_str", GetStoredString(gc, "m", "s"))
				    call PT_EqB("gc_type_separate", HaveStoredReal(gc, "m", "i"))
				    call PT_EqI("gc_int_from_real_key", GetStoredInteger(gc, "m", "r"))
				    call FlushStoredInteger(gc, "m", "i")
				    call PT_EqB("gc_flushed_int", HaveStoredInteger(gc, "m", "i"))
				    call PT_EqB("gc_kept_real", HaveStoredReal(gc, "m", "r"))
				    call FlushStoredMission(gc, "m")
				    call PT_EqB("gc_mission_flushed", HaveStoredString(gc, "m", "s"))
				    call PT_EqB("gc_other_mission_kept", HaveStoredInteger(gc, "Mission", "Key"))
				    set gc2 = InitGameCache("parity_natives_a.w3v")
				    call PT_EqB("gc_same_name_same_handle", gc2 == gc)
				    call PT_EqI("gc_same_name_shares_data", GetStoredInteger(gc2, "Mission", "Key"))
				    set h = CreateUnit(Player(0), 'Hpal', sx, sy, 0.0)
				    call SetHeroLevel(h, 3, false)
				    call SelectHeroSkill(h, 'AHhb')
				    call SelectHeroSkill(h, 'AHds')
				    call UnitAddItemById(h, 'rst1')
				    call UnitAddItemById(h, 'pghe')
				    call SetWidgetLife(h, 100.0)
				    call PT_EqB("gc_store_unit_ok", StoreUnit(gc, "heroes", "uther", h))
				    call PT_EqB("gc_have_unit", HaveStoredUnit(gc, "heroes", "uther"))
				    set r = RestoreUnit(gc, "heroes", "uther", Player(0), sx + 200.0, sy, 0.0)
				    call PT_EqB("gc_restored_nonnull", r != null)
				    call PT_EqB("gc_restored_is_new_unit", r != h)
				    call PT_EqI("gc_restored_type", GetUnitTypeId(r))
				    call PT_EqI("gc_restored_level", GetHeroLevel(r))
				    call PT_EqI("gc_restored_xp", GetHeroXP(r))
				    call PT_EqI("gc_restored_holylight", GetUnitAbilityLevel(r, 'AHhb'))
				    call PT_EqI("gc_restored_divshield", GetUnitAbilityLevel(r, 'AHds'))
				    call PT_EqI("gc_restored_skillpts", GetHeroSkillPoints(r))
				    call PT_EqI("gc_restored_slot0", GetItemTypeId(UnitItemInSlot(r, 0)))
				    call PT_EqI("gc_restored_slot1", GetItemTypeId(UnitItemInSlot(r, 1)))
				    call PT_EqI("gc_restored_str", GetHeroStr(r, true))
				    call PT_EqI("gc_restored_life", R2I(GetWidgetLife(r) + 0.5))
				    call FlushGameCache(gc)
				    call PT_EqB("gc_after_flush_have_unit", HaveStoredUnit(gc, "heroes", "uther"))
				    call PT_EqB("gc_after_flush_nonnull", gc != null)
				    call StoreInteger(gc, "m", "x", 9)
				    call PT_EqI("gc_after_flush_store_read", GetStoredInteger(gc, "m", "x"))
				    set gc2 = InitGameCache("parity_natives_a.w3v")
				    call PT_EqB("gc_reinit_nonnull", gc2 != null)
				    call PT_EqB("gc_reinit_same_handle", gc2 == gc)
				    call PT_EqI("gc_reinit_old_data", GetStoredInteger(gc2, "Mission", "Key"))
				    call StoreInteger(gc2, "m", "y", 13)
				    call PT_EqI("gc_reinit_store_read", GetStoredInteger(gc2, "m", "y"))
				    call PT_EqI("gc_old_handle_sees_new", GetStoredInteger(gc, "m", "y"))
				    call PT_Flush()
				endfunction
				""";
		return spec("jass_natives",
				"S2I/S2R/R2S/R2SW edge cases, 32-bit real/integer behaviour, StringHash, gamecache store/flush/re-init",
				body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// hero_progression: XP thresholds, kill XP, level manipulation, revive, ability availability
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec heroProgression(final String name, final Path template, final String description) {
		final String body = """
				function PT_OnLevel takes nothing returns nothing
				    set PT_levelCount = PT_levelCount + 1
				    call PT_Event("lvl:" + I2S(GetUnitTypeId(GetLevelingUnit())) + ":" + I2S(GetHeroLevel(GetLevelingUnit())))
				endfunction

				function PT_OnDeath takes nothing returns nothing
				    call PT_Event("death:" + I2S(GetUnitTypeId(GetTriggerUnit())))
				endfunction

				function PT_XpCheck takes string k, integer xp returns nothing
				    call SetHeroXP(PT_hero, xp, false)
				    call PT_EqI(k, GetHeroLevel(PT_hero))
				endfunction

				function PT_KillFor takes string k, player owner, integer typeId, integer victimLevel, integer killerLevel returns nothing
				    local real x = GetStartLocationX(0)
				    local real y = GetStartLocationY(0) + 300.0
				    local unit killer = CreateUnit(Player(0), 'Hmkg', x, y, 0.0)
				    local unit victim = CreateUnit(owner, typeId, x + 150.0, y, 180.0)
				    local integer before = 0
				    call PauseUnit(killer, true)
				    call PauseUnit(victim, true)
				    if killerLevel > 1 then
				        call SetHeroLevel(killer, killerLevel, false)
				    endif
				    if victimLevel > 1 then
				        call SetHeroLevel(victim, victimLevel, false)
				    endif
				    set before = GetHeroXP(killer)
				    call UnitDamageTarget(killer, victim, 100000.0, true, false, ATTACK_TYPE_CHAOS, DAMAGE_TYPE_UNIVERSAL, WEAPON_TYPE_WHOKNOWS)
				    call PT_EqI(k, GetHeroXP(killer) - before)
				    call RemoveUnit(killer)
				    call RemoveUnit(victim)
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_EqI("level_event_count", PT_levelCount)
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local trigger tl = CreateTrigger()
				    local trigger td = CreateTrigger()
				    local unit am = null
				    local unit a = null
				    local unit b = null
				    local unit victim = null
				    local integer before1 = 0
				    local integer before2 = 0
				    call PT_Meta("suite", "%s")
				    call SetPlayerAlliance(Player(0), Player(1), ALLIANCE_PASSIVE, false)
				    call SetPlayerAlliance(Player(1), Player(0), ALLIANCE_PASSIVE, false)
				    call PT_RegAll(tl, EVENT_PLAYER_HERO_LEVEL)
				    call TriggerAddAction(tl, function PT_OnLevel)
				    call PT_RegAll(td, EVENT_PLAYER_UNIT_DEATH)
				    call TriggerAddAction(td, function PT_OnDeath)
				    set PT_hero = CreateUnit(Player(0), 'Hpal', sx, sy, 0.0)
				    call PauseUnit(PT_hero, true)
				    call PT_XpCheck("lvl_xp_199", 199)
				    call PT_XpCheck("lvl_xp_200", 200)
				    call PT_XpCheck("lvl_xp_499", 499)
				    call PT_XpCheck("lvl_xp_500", 500)
				    call PT_XpCheck("lvl_xp_899", 899)
				    call PT_XpCheck("lvl_xp_900", 900)
				    call PT_XpCheck("lvl_xp_1399", 1399)
				    call PT_XpCheck("lvl_xp_1400", 1400)
				    call PT_XpCheck("lvl_xp_1999", 1999)
				    call PT_XpCheck("lvl_xp_2000", 2000)
				    call PT_XpCheck("lvl_xp_2699", 2699)
				    call PT_XpCheck("lvl_xp_2700", 2700)
				    call PT_XpCheck("lvl_xp_3499", 3499)
				    call PT_XpCheck("lvl_xp_3500", 3500)
				    call PT_XpCheck("lvl_xp_4399", 4399)
				    call PT_XpCheck("lvl_xp_4400", 4400)
				    call PT_XpCheck("lvl_xp_5399", 5399)
				    call PT_XpCheck("lvl_xp_5400", 5400)
				    call PT_XpCheck("lvl_xp_9000", 9000)
				    call PT_EqI("xp_after_9000", GetHeroXP(PT_hero))
				    call PT_EqI("lvl_events_after_thresholds", PT_levelCount)
				    call PT_EqI("skillpts_lvl10", GetHeroSkillPoints(PT_hero))
				    call PT_EqI("str_lvl10", GetHeroStr(PT_hero, false))
				    call PT_EqI("agi_lvl10", GetHeroAgi(PT_hero, false))
				    call PT_EqI("int_lvl10", GetHeroInt(PT_hero, false))
				    call PT_EqI("maxhp_lvl10", R2I(GetUnitState(PT_hero, UNIT_STATE_MAX_LIFE) + 0.5))
				    call PT_EqI("maxmp_lvl10", R2I(GetUnitState(PT_hero, UNIT_STATE_MAX_MANA) + 0.5))
				    call RemoveUnit(PT_hero)
				    set am = CreateUnit(Player(0), 'Hamg', sx + 100.0, sy, 0.0)
				    call PauseUnit(am, true)
				    call SetHeroLevel(am, 5, false)
				    call PT_EqI("setlvl5_level", GetHeroLevel(am))
				    call PT_EqI("setlvl5_xp", GetHeroXP(am))
				    call PT_EqI("setlvl5_skillpts", GetHeroSkillPoints(am))
				    call PT_EqI("setlvl5_int", GetHeroInt(am, false))
				    call PT_EqB("strip2_ok", UnitStripHeroLevel(am, 2))
				    call PT_EqI("strip2_level", GetHeroLevel(am))
				    call PT_EqI("strip2_xp", GetHeroXP(am))
				    call PT_EqI("strip2_skillpts", GetHeroSkillPoints(am))
				    call PT_EqI("strip2_int", GetHeroInt(am, false))
				    call PT_EqB("modify_skillpts_ok", UnitModifySkillPoints(am, 2))
				    call PT_EqI("modify_skillpts", GetHeroSkillPoints(am))
				    call SetHeroLevel(am, 2, false)
				    call PT_EqI("setlvl_lower_result", GetHeroLevel(am))
				    call SetPlayerAbilityAvailable(Player(0), 'AHbz', false)
				    call SelectHeroSkill(am, 'AHbz')
				    call PT_EqI("unavailable_blizzard_lvl", GetUnitAbilityLevel(am, 'AHbz'))
				    call SetPlayerAbilityAvailable(Player(0), 'AHbz', true)
				    call SelectHeroSkill(am, 'AHbz')
				    call PT_EqI("available_blizzard_lvl", GetUnitAbilityLevel(am, 'AHbz'))
				    call RemoveUnit(am)
				    call PT_KillFor("xp_kill_lvl1_peasant", Player(1), 'hpea', 1, 1)
				    call PT_KillFor("xp_kill_lvl2_footman", Player(1), 'hfoo', 1, 1)
				    call PT_KillFor("xp_kill_lvl3_grunt", Player(1), 'ogru', 1, 1)
				    call PT_KillFor("xp_kill_lvl4_knight", Player(1), 'hkni', 1, 1)
				    call PT_KillFor("xp_kill_lvl5_tauren", Player(1), 'otau', 1, 1)
				    call PT_KillFor("xp_kill_hero_lvl1", Player(1), 'Obla', 1, 1)
				    call PT_KillFor("xp_kill_hero_lvl3", Player(1), 'Obla', 3, 1)
				    call PT_KillFor("xp_kill_hero_lvl7", Player(1), 'Obla', 7, 1)
				    call PT_KillFor("xp_kill_grunt_by_lvl3", Player(1), 'ogru', 1, 3)
				    call PT_KillFor("xp_kill_grunt_by_lvl5", Player(1), 'ogru', 1, 5)
				    call PT_KillFor("xp_kill_creep_lvl4_by_lvl1", Player(PLAYER_NEUTRAL_AGGRESSIVE), 'nfrl', 1, 1)
				    call PT_KillFor("xp_kill_creep_lvl4_by_lvl3", Player(PLAYER_NEUTRAL_AGGRESSIVE), 'nfrl', 1, 3)
				    call PT_KillFor("xp_kill_creep_lvl4_by_lvl5", Player(PLAYER_NEUTRAL_AGGRESSIVE), 'nfrl', 1, 5)
				    call PT_KillFor("xp_kill_creep_lvl1_by_lvl1", Player(PLAYER_NEUTRAL_AGGRESSIVE), 'nmrl', 1, 1)
				    set a = CreateUnit(Player(0), 'Hmkg', sx, sy - 400.0, 0.0)
				    set b = CreateUnit(Player(0), 'Hpal', sx + 200.0, sy - 400.0, 0.0)
				    call PauseUnit(a, true)
				    call PauseUnit(b, true)
				    set victim = CreateUnit(Player(1), 'ogru', sx + 100.0, sy - 300.0, 180.0)
				    call PauseUnit(victim, true)
				    set before1 = GetHeroXP(a)
				    set before2 = GetHeroXP(b)
				    call UnitDamageTarget(a, victim, 100000.0, true, false, ATTACK_TYPE_CHAOS, DAMAGE_TYPE_UNIVERSAL, WEAPON_TYPE_WHOKNOWS)
				    call PT_EqI("xp_split_killer", GetHeroXP(a) - before1)
				    call PT_EqI("xp_split_other", GetHeroXP(b) - before2)
				    set victim = CreateUnit(Player(1), 'ogru', sx + 100.0, sy - 300.0, 180.0)
				    call PauseUnit(victim, true)
				    set before1 = GetHeroXP(a)
				    set before2 = GetHeroXP(b)
				    call UnitDamageTarget(CreateUnit(Player(0), 'hfoo', sx, sy - 300.0, 0.0), victim, 100000.0, true, false, ATTACK_TYPE_CHAOS, DAMAGE_TYPE_UNIVERSAL, WEAPON_TYPE_WHOKNOWS)
				    call PT_EqI("xp_nonhero_kill_hero_a", GetHeroXP(a) - before1)
				    call PT_EqI("xp_nonhero_kill_hero_b", GetHeroXP(b) - before2)
				    set PT_u1 = CreateUnit(Player(0), 'Hpal', sx - 300.0, sy, 0.0)
				    call SetHeroLevel(PT_u1, 3, false)
				    call KillUnit(PT_u1)
				    call PT_EqB("hero_dead_life_zero", GetWidgetLife(PT_u1) <= 0.405)
				    call PT_EqB("revive_ok", ReviveHero(PT_u1, sx - 250.0, sy, false))
				    call PT_EqI("revive_level", GetHeroLevel(PT_u1))
				    call PT_EqI("revive_life", R2I(GetWidgetLife(PT_u1) + 0.5))
				    call PT_EqI("revive_mana", R2I(GetUnitState(PT_u1, UNIT_STATE_MANA) + 0.5))
				    call PT_Approx("revive_x", GetUnitX(PT_u1) - sx, 32.0)
				    call KillUnit(PT_u1)
				    call PT_EqB("revive_loc_ok", ReviveHeroLoc(PT_u1, Location(sx - 300.0, sy + 100.0), false))
				    call PT_EqI("revive_loc_life", R2I(GetWidgetLife(PT_u1) + 0.5))
				    call PT_EqB("revive_alive_hero_result", ReviveHero(PT_u1, sx, sy, false))
				    call TimerStart(CreateTimer(), 0.5, false, function PT_Finish)
				endfunction
				""".formatted(name);
		return spec(name, description, body, template, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// spell_events: order, timing and mana of CHANNEL/CAST/EFFECT/FINISH/ENDCAST for the legacy spells
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec spellEvents() {
		final String body = """
				function PT_SpellStamp takes string tag returns nothing
				    local string k = I2S(PT_evSeq) + "_" + tag
				    set PT_evSeq = PT_evSeq + 1
				    call PT_Event(tag + ":" + I2S(GetSpellAbilityId()) + ":" + I2S(GetUnitTypeId(GetSpellAbilityUnit())))
				    call PT_Approx("t" + k, TimerGetElapsed(PT_clock), 0.06)
				    call PT_Approx("mana" + k, GetUnitState(GetSpellAbilityUnit(), UNIT_STATE_MANA), 1.0)
				    call PT_EqI("tgt" + k, GetUnitTypeId(GetSpellTargetUnit()))
				endfunction

				function PT_OnChannel takes nothing returns nothing
				    call PT_SpellStamp("channel")
				endfunction

				function PT_OnCast takes nothing returns nothing
				    call PT_SpellStamp("cast")
				    if PT_abort then
				        set PT_abort = false
				        call IssueImmediateOrder(GetSpellAbilityUnit(), "stop")
				    endif
				endfunction

				function PT_OnEffect takes nothing returns nothing
				    call PT_SpellStamp("effect")
				endfunction

				function PT_OnFinish takes nothing returns nothing
				    call PT_SpellStamp("finish")
				endfunction

				function PT_OnEndcast takes nothing returns nothing
				    call PT_SpellStamp("endcast")
				endfunction

				function PT_S1 takes nothing returns nothing
				    call PT_Event("s1_holylight")
				    call TimerStart(PT_clock, 1000.0, false, null)
				    call PT_EqB("s1_issue", IssueTargetOrder(PT_caster, "holybolt", PT_ally))
				endfunction

				function PT_S2 takes nothing returns nothing
				    call PT_Approx("s1_ally_hp", GetWidgetLife(PT_ally), 1.0)
				    call PT_Event("s2_stormbolt")
				    call TimerStart(PT_clock, 1000.0, false, null)
				    call PT_EqB("s2_issue", IssueTargetOrder(PT_hero, "thunderbolt", PT_target))
				endfunction

				function PT_S3 takes nothing returns nothing
				    call PT_Event("s3_blizzard")
				    call TimerStart(PT_clock, 1000.0, false, null)
				    call PT_EqB("s3_issue", IssuePointOrder(PT_u1, "blizzard", GetUnitX(PT_u1) - 400.0, GetUnitY(PT_u1) + 300.0))
				endfunction

				function PT_S3Stop takes nothing returns nothing
				    call PT_Event("s3_stop")
				    call PT_EqB("s3_stop_issue", IssueImmediateOrder(PT_u1, "stop"))
				endfunction

				function PT_S4 takes nothing returns nothing
				    call PT_Event("s4_abort_at_cast")
				    call TimerStart(PT_clock, 1000.0, false, null)
				    set PT_abort = true
				    call PT_EqB("s4_issue", IssueTargetOrder(PT_u2, "holybolt", PT_ally))
				endfunction

				function PT_S5 takes nothing returns nothing
				    call PT_Approx("s4_mana_after_abort", GetUnitState(PT_u2, UNIT_STATE_MANA), 1.0)
				    call PT_Approx("s4_ally_hp", GetWidgetLife(PT_ally), 1.0)
				    call PT_Event("s5_thunderclap")
				    call TimerStart(PT_clock, 1000.0, false, null)
				    call PT_EqB("s5_issue", IssueImmediateOrder(PT_hero, "thunderclap"))
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_EqI("spell_event_total", PT_evSeq)
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local trigger t1 = CreateTrigger()
				    local trigger t2 = CreateTrigger()
				    local trigger t3 = CreateTrigger()
				    local trigger t4 = CreateTrigger()
				    local trigger t5 = CreateTrigger()
				    call PT_Meta("suite", "spell_events")
				    call SetPlayerAlliance(Player(0), Player(1), ALLIANCE_PASSIVE, false)
				    call SetPlayerAlliance(Player(1), Player(0), ALLIANCE_PASSIVE, false)
				    set PT_clock = CreateTimer()
				    call PT_RegAll(t1, EVENT_PLAYER_UNIT_SPELL_CHANNEL)
				    call TriggerAddAction(t1, function PT_OnChannel)
				    call PT_RegAll(t2, EVENT_PLAYER_UNIT_SPELL_CAST)
				    call TriggerAddAction(t2, function PT_OnCast)
				    call PT_RegAll(t3, EVENT_PLAYER_UNIT_SPELL_EFFECT)
				    call TriggerAddAction(t3, function PT_OnEffect)
				    call PT_RegAll(t4, EVENT_PLAYER_UNIT_SPELL_FINISH)
				    call TriggerAddAction(t4, function PT_OnFinish)
				    call PT_RegAll(t5, EVENT_PLAYER_UNIT_SPELL_ENDCAST)
				    call TriggerAddAction(t5, function PT_OnEndcast)
				    set PT_caster = CreateUnit(Player(0), 'Hpal', sx, sy, 0.0)
				    set PT_ally = CreateUnit(Player(0), 'hfoo', sx + 128.0, sy, 180.0)
				    set PT_hero = CreateUnit(Player(0), 'Hmkg', sx, sy + 400.0, 0.0)
				    set PT_target = CreateUnit(Player(1), 'ogru', sx + 220.0, sy + 400.0, 180.0)
				    set PT_u1 = CreateUnit(Player(0), 'Hamg', sx - 300.0, sy, 0.0)
				    set PT_u2 = CreateUnit(Player(0), 'Hpal', sx, sy - 300.0, 0.0)
				    call PauseUnit(PT_ally, true)
				    call PauseUnit(PT_target, true)
				    call SetWidgetLife(PT_ally, 100.0)
				    call SetHeroLevel(PT_hero, 2, false)
				    call SelectHeroSkill(PT_caster, 'AHhb')
				    call SelectHeroSkill(PT_u2, 'AHhb')
				    call SelectHeroSkill(PT_hero, 'AHtb')
				    call SelectHeroSkill(PT_hero, 'AHtc')
				    call SelectHeroSkill(PT_u1, 'AHbz')
				    call PT_EqI("learned_holylight", GetUnitAbilityLevel(PT_caster, 'AHhb'))
				    call PT_EqI("learned_stormbolt", GetUnitAbilityLevel(PT_hero, 'AHtb'))
				    call PT_EqI("learned_thunderclap", GetUnitAbilityLevel(PT_hero, 'AHtc'))
				    call PT_EqI("learned_blizzard", GetUnitAbilityLevel(PT_u1, 'AHbz'))
				    call TimerStart(CreateTimer(), 0.20, false, function PT_S1)
				    call TimerStart(CreateTimer(), 2.00, false, function PT_S2)
				    call TimerStart(CreateTimer(), 4.00, false, function PT_S3)
				    call TimerStart(CreateTimer(), 5.50, false, function PT_S3Stop)
				    call TimerStart(CreateTimer(), 7.00, false, function PT_S4)
				    call TimerStart(CreateTimer(), 8.50, false, function PT_S5)
				    call TimerStart(CreateTimer(), 10.50, false, function PT_Finish)
				endfunction
				""";
		return spec("spell_events",
				"Order, timing and mana of the five spell events for Holy Light, Storm Bolt, Blizzard (interrupted), an aborted cast and Thunder Clap",
				body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// triggers_and_events: synchronous dispatch, conditions, sleeps in handlers, regions, orders, ownership,
	// unit state, items, self-destroying triggers, enumeration, timers, null handles
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec triggersAndEvents() {
		final String body = """
				function PT_OnDeathSync takes nothing returns nothing
				    set PT_deathCount = PT_deathCount + 1
				    call PT_Event("death:" + I2S(GetUnitTypeId(GetDyingUnit())))
				endfunction

				function PT_OnDamagedSync takes nothing returns nothing
				    set PT_lastDmg = GetEventDamage()
				    set PT_lifeInHandler = GetWidgetLife(GetTriggerUnit())
				    call PT_EqB("dmg_source_is_hero", GetEventDamageSource() == PT_hero)
				endfunction

				function PT_CondA takes nothing returns boolean
				    set PT_condCount = PT_condCount + 1
				    call PT_Event("condA")
				    return false
				endfunction

				function PT_CondB takes nothing returns boolean
				    set PT_condCount = PT_condCount + 10
				    call PT_Event("condB")
				    return true
				endfunction

				function PT_CondAction takes nothing returns nothing
				    call PT_Event("cond_action")
				endfunction

				function PT_SleepyHandler takes nothing returns nothing
				    call PT_Event("h_before_sleep")
				    call TriggerSleepAction(0.0)
				    call PT_Event("h_after_sleep")
				endfunction

				function PT_OnEnter takes nothing returns nothing
				    set PT_enterCount = PT_enterCount + 1
				    call PT_Event("enter:" + I2S(GetUnitTypeId(GetEnteringUnit())))
				endfunction

				function PT_OnLeave takes nothing returns nothing
				    set PT_leaveCount = PT_leaveCount + 1
				    call PT_Event("leave:" + I2S(GetUnitTypeId(GetLeavingUnit())))
				endfunction

				function PT_OnOrder takes nothing returns nothing
				    set PT_orderCount = PT_orderCount + 1
				    call PT_Event("order:" + I2S(GetIssuedOrderId()))
				endfunction

				function PT_OnOwner takes nothing returns nothing
				    set PT_ownerCount = PT_ownerCount + 1
				    call PT_Event("owner:" + I2S(GetPlayerId(GetChangingUnitPrevOwner())) + ">" + I2S(GetPlayerId(GetOwningPlayer(GetChangingUnit()))) + ":trig" + I2S(GetPlayerId(GetTriggerPlayer())))
				endfunction

				function PT_OnState takes nothing returns nothing
				    set PT_stateCount = PT_stateCount + 1
				    call PT_Event("state_life_lt_200")
				endfunction

				function PT_OnItem takes nothing returns nothing
				    set PT_itemCount = PT_itemCount + 1
				    call PT_Event("item:" + I2S(GetItemTypeId(GetManipulatedItem())))
				endfunction

				function PT_OnSelfDestroy takes nothing returns nothing
				    set PT_n = PT_n + 1
				    call DestroyTrigger(GetTriggeringTrigger())
				endfunction

				function PT_TimerEventTrig takes nothing returns nothing
				    call PT_Event("timer_event_trigger")
				endfunction

				function PT_TimerCallback takes nothing returns nothing
				    call PT_Event("timer_callback")
				endfunction

				function PT_EnumCount takes nothing returns nothing
				    set PT_groupCount = PT_groupCount + 1
				endfunction

				function PT_FilterFootman takes nothing returns boolean
				    return GetUnitTypeId(GetFilterUnit()) == 'hfoo'
				endfunction

				function PT_Later takes nothing returns nothing
				    call PT_EqI("enter_count_later", PT_enterCount)
				    call PT_EqI("leave_count_later", PT_leaveCount)
				    call PT_EqI("death_count_later", PT_deathCount)
				    call PT_EqI("order_count_later", PT_orderCount)
				    call PT_EqI("self_destroy_count_later", PT_n)
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local trigger td = CreateTrigger()
				    local trigger tg = CreateTrigger()
				    local trigger tc = CreateTrigger()
				    local trigger ts = CreateTrigger()
				    local trigger te = CreateTrigger()
				    local trigger tlv = CreateTrigger()
				    local trigger to = CreateTrigger()
				    local trigger tw = CreateTrigger()
				    local trigger tst = CreateTrigger()
				    local trigger ti = CreateTrigger()
				    local trigger tx = CreateTrigger()
				    local trigger tt = CreateTrigger()
				    local region rgn = CreateRegion()
				    local group g = CreateGroup()
				    local item itm = null
				    local unit v1 = null
				    local unit v2 = null
				    call PT_Meta("suite", "triggers_and_events")
				    call SetPlayerAlliance(Player(0), Player(1), ALLIANCE_PASSIVE, false)
				    call SetPlayerAlliance(Player(1), Player(0), ALLIANCE_PASSIVE, false)
				    call PT_RegAll(td, EVENT_PLAYER_UNIT_DEATH)
				    call TriggerAddAction(td, function PT_OnDeathSync)
				    set PT_hero = CreateUnit(Player(0), 'Hpal', sx, sy, 0.0)
				    call PauseUnit(PT_hero, true)
				    set PT_u1 = CreateUnit(Player(1), 'hfoo', sx + 150.0, sy, 180.0)
				    call PauseUnit(PT_u1, true)
				    call TriggerRegisterUnitEvent(tg, PT_u1, EVENT_UNIT_DAMAGED)
				    call TriggerAddAction(tg, function PT_OnDamagedSync)
				    call UnitDamageTarget(PT_hero, PT_u1, 100.0, true, false, ATTACK_TYPE_NORMAL, DAMAGE_TYPE_NORMAL, WEAPON_TYPE_WHOKNOWS)
				    call PT_Approx("dmg_event_sync", PT_lastDmg, 0.25)
				    call PT_Approx("dmg_life_in_handler", PT_lifeInHandler, 0.5)
				    call PT_Approx("dmg_life_after", GetWidgetLife(PT_u1), 0.5)
				    call KillUnit(PT_u1)
				    call PT_EqI("death_count_sync", PT_deathCount)
				    set PT_u2 = CreateUnit(Player(1), 'hfoo', sx + 150.0, sy + 150.0, 180.0)
				    call RemoveUnit(PT_u2)
				    call PT_EqI("death_count_after_remove", PT_deathCount)
				    call PT_EqI("removed_unit_typeid", GetUnitTypeId(PT_u2))
				    call PT_Approx("removed_unit_life", GetWidgetLife(PT_u2), 0.01)
				    call PT_EqI("null_unit_typeid", GetUnitTypeId(null))
				    call PT_Approx("null_unit_life", GetWidgetLife(null), 0.01)
				    call PT_EqB("null_unit_owner_null", GetOwningPlayer(null) == null)
				    call PT_EqI("null_handle_id", GetHandleId(null))
				    call PT_EqB("null_unit_is_hero", IsUnitType(null, UNIT_TYPE_HERO))
				    call PT_Approx("null_unit_x", GetUnitX(null), 0.01)
				    call TriggerAddCondition(tc, Condition(function PT_CondA))
				    call TriggerAddCondition(tc, Condition(function PT_CondB))
				    call TriggerAddAction(tc, function PT_CondAction)
				    call PT_EqB("cond_eval_result", TriggerEvaluate(tc))
				    call PT_EqI("cond_count", PT_condCount)
				    set PT_u3 = CreateUnit(Player(1), 'hfoo', sx + 150.0, sy - 150.0, 180.0)
				    call TriggerRegisterUnitEvent(ts, PT_u3, EVENT_UNIT_DEATH)
				    call TriggerAddAction(ts, function PT_SleepyHandler)
				    call KillUnit(PT_u3)
				    call PT_Event("caller_after_kill")
				    call RegionAddRect(rgn, Rect(sx - 500.0, sy + 300.0, sx - 300.0, sy + 500.0))
				    call TriggerRegisterEnterRegion(te, rgn, null)
				    call TriggerAddAction(te, function PT_OnEnter)
				    call TriggerRegisterLeaveRegion(tlv, rgn, null)
				    call TriggerAddAction(tlv, function PT_OnLeave)
				    set PT_u4 = CreateUnit(Player(0), 'hfoo', sx - 800.0, sy + 400.0, 0.0)
				    call SetUnitPosition(PT_u4, sx - 400.0, sy + 400.0)
				    call PT_EqI("enter_count_sync", PT_enterCount)
				    call PT_EqB("unit_in_region", IsUnitInRegion(rgn, PT_u4))
				    call SetUnitPosition(PT_u4, sx - 800.0, sy + 400.0)
				    call PT_EqI("leave_count_sync", PT_leaveCount)
				    set PT_u2 = CreateUnit(Player(0), 'hrif', sx - 400.0, sy + 400.0, 0.0)
				    call PT_EqI("enter_count_after_create", PT_enterCount)
				    call PT_RegAll(to, EVENT_PLAYER_UNIT_ISSUED_POINT_ORDER)
				    call PT_RegAll(to, EVENT_PLAYER_UNIT_ISSUED_ORDER)
				    call PT_RegAll(to, EVENT_PLAYER_UNIT_ISSUED_TARGET_ORDER)
				    call TriggerAddAction(to, function PT_OnOrder)
				    call PT_EqB("issue_move_ok", IssuePointOrder(PT_u4, "move", sx - 800.0, sy + 200.0))
				    call PT_EqI("order_count_sync", PT_orderCount)
				    call PT_EqI("current_order_move", GetUnitCurrentOrder(PT_u4))
				    call PT_EqB("issue_stop_ok", IssueImmediateOrder(PT_u4, "stop"))
				    call PT_EqI("order_count_after_stop", PT_orderCount)
				    call PT_EqB("issue_bogus_ok", IssueImmediateOrder(PT_u4, "thunderclap"))
				    call PT_EqI("order_count_after_bogus", PT_orderCount)
				    call PT_EqI("current_order_after_stop", GetUnitCurrentOrder(PT_u4))
				    call PT_RegAll(tw, EVENT_PLAYER_UNIT_CHANGE_OWNER)
				    call TriggerAddAction(tw, function PT_OnOwner)
				    call SetUnitOwner(PT_u2, Player(1), true)
				    call PT_EqI("owner_count_sync", PT_ownerCount)
				    call PT_EqI("owner_after", GetPlayerId(GetOwningPlayer(PT_u2)))
				    call TriggerRegisterUnitStateEvent(tst, PT_u4, UNIT_STATE_LIFE, LESS_THAN, 200.0)
				    call TriggerAddAction(tst, function PT_OnState)
				    call SetWidgetLife(PT_u4, 150.0)
				    call PT_EqI("state_count_sync", PT_stateCount)
				    call SetWidgetLife(PT_u4, 120.0)
				    call PT_EqI("state_count_second", PT_stateCount)
				    call PT_RegAll(ti, EVENT_PLAYER_UNIT_PICKUP_ITEM)
				    call PT_RegAll(ti, EVENT_PLAYER_UNIT_DROP_ITEM)
				    call TriggerAddAction(ti, function PT_OnItem)
				    set PT_caster = CreateUnit(Player(0), 'Hpal', sx + 300.0, sy + 300.0, 0.0)
				    set itm = CreateItem('rst1', sx + 300.0, sy + 300.0)
				    call PT_EqB("unit_add_item_ok", UnitAddItem(PT_caster, itm))
				    call PT_EqI("item_count_after_add", PT_itemCount)
				    call UnitRemoveItem(PT_caster, itm)
				    call PT_EqI("item_count_after_remove", PT_itemCount)
				    call PT_EqI("item_charges_rst1", GetItemCharges(itm))
				    call PT_RegAll(tx, EVENT_PLAYER_UNIT_DEATH)
				    call TriggerAddAction(tx, function PT_OnSelfDestroy)
				    set v1 = CreateUnit(Player(1), 'hfoo', sx + 200.0, sy - 300.0, 180.0)
				    set v2 = CreateUnit(Player(1), 'hfoo', sx + 300.0, sy - 300.0, 180.0)
				    call KillUnit(v1)
				    call KillUnit(v2)
				    call PT_EqI("self_destroy_sync", PT_n)
				    call PT_EqI("death_count_after_selfdestroy", PT_deathCount)
				    set PT_groupCount = 0
				    call GroupEnumUnitsInRange(g, sx, sy, 2000.0, Filter(function PT_FilterFootman))
				    call ForGroup(g, function PT_EnumCount)
				    call PT_EqI("enum_footmen_incl_dead", PT_groupCount)
				    call TriggerRegisterTimerEvent(tt, 0.2, false)
				    call TriggerAddAction(tt, function PT_TimerEventTrig)
				    call TimerStart(CreateTimer(), 0.2, false, function PT_TimerCallback)
				    call TimerStart(CreateTimer(), 0.5, false, function PT_Later)
				endfunction
				""";
		return spec("triggers_and_events",
				"Synchronous event dispatch, conditions, handler sleeps, regions, orders, ownership, unit state, items, self-destroying triggers, enumeration, timers, null handles",
				body, null, 0);
	}

	// ------------------------------------------------------------------------------------------------
	// ai_and_economy: player state, food, costs, training, construction, harvesting, tech limits
	// ------------------------------------------------------------------------------------------------
	private static MicroTestSpec aiAndEconomy() {
		final String body = """
				function PT_OnTrainStart takes nothing returns nothing
				    call PT_Event("train_start:" + I2S(GetTrainedUnitType()))
				endfunction

				function PT_OnTrainFinish takes nothing returns nothing
				    call PT_Event("train_finish:" + I2S(GetUnitTypeId(GetTrainedUnit())))
				    call PT_Approx("t_train_finish", TimerGetElapsed(PT_clock), 0.6)
				endfunction

				function PT_OnConstructStart takes nothing returns nothing
				    call PT_Event("construct_start:" + I2S(GetUnitTypeId(GetConstructingStructure())))
				    call PT_Approx("t_construct_start", TimerGetElapsed(PT_clock), 1.5)
				endfunction

				function PT_OnConstructFinish takes nothing returns nothing
				    call PT_Event("construct_finish:" + I2S(GetUnitTypeId(GetConstructedStructure())))
				    call PT_Approx("t_construct_finish", TimerGetElapsed(PT_clock), 1.5)
				    call PT_EqI("food_cap_after_farm", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_CAP))
				endfunction

				function PT_CountDestructable takes nothing returns nothing
				    set PT_n = PT_n + 1
				endfunction

				function PT_CountUnit takes nothing returns nothing
				    set PT_groupCount = PT_groupCount + 1
				endfunction

				function PT_Mid takes nothing returns nothing
				    call PT_Approx("gold_mined_at_25s", I2R(GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD) - PT_phase), 20.0)
				    call PT_Approx("mine_left_at_25s", I2R(GetResourceAmount(PT_target)), 20.0)
				endfunction

				function PT_Finish takes nothing returns nothing
				    call PT_EqI("food_used_end", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_USED))
				    call PT_EqI("food_cap_end", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_CAP))
				    call PT_EqI("lumber_end", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_LUMBER))
				    call PT_Flush()
				endfunction

				function PT_StartTest takes nothing returns nothing
				    local real sx = GetStartLocationX(0)
				    local real sy = GetStartLocationY(0)
				    local trigger t1 = CreateTrigger()
				    local trigger t2 = CreateTrigger()
				    local trigger t3 = CreateTrigger()
				    local trigger t4 = CreateTrigger()
				    local group g = CreateGroup()
				    local unit hall = null
				    local unit bar = null
				    local unit p1 = null
				    local unit p2 = null
				    local unit p3 = null
				    call PT_Meta("suite", "ai_and_economy")
				    set PT_clock = CreateTimer()
				    call TimerStart(PT_clock, 1000.0, false, null)
				    set PT_groupCount = 0
				    call GroupEnumUnitsInRect(g, GetWorldBounds(), null)
				    call ForGroup(g, function PT_CountUnit)
				    call PT_EqI("units_on_map_at_start", PT_groupCount)
				    set PT_n = 0
				    call EnumDestructablesInRect(GetWorldBounds(), null, function PT_CountDestructable)
				    call PT_EqI("destructables_on_map", PT_n)
				    call PT_EqI("gold_initial", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD))
				    call PT_EqI("lumber_initial", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_LUMBER))
				    call PT_EqI("food_cap_initial", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_CAP))
				    call PT_EqI("food_max_initial", GetPlayerState(Player(0), PLAYER_STATE_FOOD_CAP_CEILING))
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD, 2000)
				    call SetPlayerState(Player(0), PLAYER_STATE_RESOURCE_LUMBER, 1000)
				    call PT_EqI("gold_after_set", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD))
				    call PT_RegAll(t1, EVENT_PLAYER_UNIT_TRAIN_START)
				    call TriggerAddAction(t1, function PT_OnTrainStart)
				    call PT_RegAll(t2, EVENT_PLAYER_UNIT_TRAIN_FINISH)
				    call TriggerAddAction(t2, function PT_OnTrainFinish)
				    call PT_RegAll(t3, EVENT_PLAYER_UNIT_CONSTRUCT_START)
				    call TriggerAddAction(t3, function PT_OnConstructStart)
				    call PT_RegAll(t4, EVENT_PLAYER_UNIT_CONSTRUCT_FINISH)
				    call TriggerAddAction(t4, function PT_OnConstructFinish)
				    set hall = CreateUnit(Player(0), 'htow', sx, sy, 270.0)
				    call PT_EqI("food_cap_townhall", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_CAP))
				    set PT_target = CreateUnit(Player(PLAYER_NEUTRAL_PASSIVE), 'ngol', sx + 700.0, sy, 270.0)
				    call SetResourceAmount(PT_target, 5000)
				    call PT_EqI("mine_amount", GetResourceAmount(PT_target))
				    set p1 = CreateUnit(Player(0), 'hpea', sx + 350.0, sy + 100.0, 0.0)
				    set p2 = CreateUnit(Player(0), 'hpea', sx + 350.0, sy - 100.0, 0.0)
				    set p3 = CreateUnit(Player(0), 'hpea', sx - 300.0, sy - 300.0, 0.0)
				    call PT_EqI("food_used_3peasants", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_USED))
				    call PT_EqB("harvest_p1_ok", IssueTargetOrder(p1, "harvest", PT_target))
				    call PT_EqB("harvest_p2_ok", IssueTargetOrder(p2, "harvest", PT_target))
				    set bar = CreateUnit(Player(0), 'hbar', sx - 100.0, sy + 600.0, 270.0)
				    call PT_EqB("train_footman_ok", IssueImmediateOrderById(bar, 'hfoo'))
				    call PT_EqI("gold_after_train_order", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD))
				    call PT_EqI("food_used_after_train_order", GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_FOOD_USED))
				    call PT_EqB("build_farm_ok", IssueBuildOrderById(p3, 'hhou', sx - 500.0, sy - 500.0))
				    set PT_phase = GetPlayerState(Player(0), PLAYER_STATE_RESOURCE_GOLD)
				    call SetPlayerTechMaxAllowed(Player(0), 'hkni', 0)
				    call PT_EqI("tech_max_knight", GetPlayerTechMaxAllowed(Player(0), 'hkni'))
				    call PT_EqB("train_knight_blocked", IssueImmediateOrderById(bar, 'hkni'))
				    call AddPlayerTechResearched(Player(0), 'Rhme', 1)
				    call PT_EqI("tech_count_rhme", GetPlayerTechCount(Player(0), 'Rhme', true))
				    call TimerStart(CreateTimer(), 25.0, false, function PT_Mid)
				    call TimerStart(CreateTimer(), 45.0, false, function PT_Finish)
				endfunction
				""";
		return spec("ai_and_economy",
				"Player state, food, costs, training and construction timing, gold harvesting, tech limits, preplaced units/destructables",
				body, null, 90);
	}
}
