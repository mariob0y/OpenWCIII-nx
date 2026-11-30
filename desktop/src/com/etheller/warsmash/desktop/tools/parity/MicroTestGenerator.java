package com.etheller.warsmash.desktop.tools.parity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates Layer 1 standalone JASS differential micro-test maps ({@code .w3m})
 * by cloning a clean retail template map and replacing {@code war3map.j}.
 */
public final class MicroTestGenerator {
	private static final Pattern CONFIG_FUNCTION = Pattern.compile(
			"(function\\s+config\\s+takes\\s+nothing\\s+returns\\s+nothing[\\s\\S]*?endfunction)",
			Pattern.MULTILINE);

	private MicroTestGenerator() {
	}

	public static final class MicroTestSpec {
		public final String name;
		public final String description;
		public final String traceFilename;
		public final String jassBody;
		/** Template map to clone, or {@code null} for {@link #defaultTemplateMap()} (RoC melee). */
		public final Path templateMap;
		/** Per-engine process timeout this test needs, or 0 for the runner default. */
		public final int timeoutSeconds;

		public MicroTestSpec(
				final String name,
				final String description,
				final String traceFilename,
				final String jassBody) {
			this(name, description, traceFilename, jassBody, null, 0);
		}

		public MicroTestSpec(
				final String name,
				final String description,
				final String traceFilename,
				final String jassBody,
				final Path templateMap,
				final int timeoutSeconds) {
			this.name = name;
			this.description = description;
			this.traceFilename = traceFilename;
			this.jassBody = jassBody;
			this.templateMap = templateMap;
			this.timeoutSeconds = timeoutSeconds;
		}

		public Path resolveTemplate(final Path defaultTemplate) {
			return this.templateMap != null ? this.templateMap : defaultTemplate;
		}

		/** {@code .w3x} for a Frozen Throne template, else {@code .w3m}. */
		public String mapExtension(final Path defaultTemplate) {
			final String file = resolveTemplate(defaultTemplate).getFileName().toString().toLowerCase(java.util.Locale.ROOT);
			return file.endsWith(".w3x") ? ".w3x" : ".w3m";
		}
	}

	public static Path defaultTemplateMap() {
		final Path[] candidates = {
				Paths.get("C:\\VSCode_projects\\warsmash\\wc3data\\war3.w3mod\\maps\\(2)bootybay.w3m"),
				Paths.get("..\\wc3data\\war3.w3mod\\maps\\(2)bootybay.w3m"),
				Paths.get("wc3data\\war3.w3mod\\maps\\(2)bootybay.w3m")
		};
		for (final Path p : candidates) {
			if (Files.isRegularFile(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0];
	}

	/** A Frozen Throne melee template: maps cloned from it load the TFT balance data in both engines. */
	public static Path defaultTftTemplateMap() {
		final Path[] candidates = {
				Paths.get("C:\\VSCode_projects\\warsmash\\wc3data\\war3.w3mod\\maps\\frozenthrone\\(2)echoisles.w3x"),
				Paths.get("..\\wc3data\\war3.w3mod\\maps\\frozenthrone\\(2)echoisles.w3x"),
				Paths.get("wc3data\\war3.w3mod\\maps\\frozenthrone\\(2)echoisles.w3x")
		};
		for (final Path p : candidates) {
			if (Files.isRegularFile(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0];
	}

	public static Map<String, MicroTestSpec> allSpecs() {
		final Map<String, MicroTestSpec> specs = new LinkedHashMap<>();
		specs.put("jass_core", buildJassCoreSpec());
		specs.put("combat_mechanics", buildCombatMechanicsSpec());
		specs.put("spells_and_orders", buildSpellsAndOrdersSpec());
		MicroTestSpecsExtended.addAll(specs);
		return Collections.unmodifiableMap(specs);
	}

	public static Path materializeMap(
			final MicroTestSpec spec,
			Path templateMap,
			final Path outputMap) throws IOException {
		templateMap = spec.resolveTemplate(templateMap);
		final String configFn = extractConfigFunction(templateMap);
		final String fullJass = buildFullScript(spec, configFn);
		final Map<String, byte[]> overrides = new LinkedHashMap<>();
		final byte[] jassBytes = fullJass.getBytes(StandardCharsets.UTF_8);
		overrides.put("war3map.j", jassBytes);
		// Remove scripts\war3map.j if template had one so both engines load our script.
		overrides.put("scripts\\war3map.j", null);
		MpqMapPatcher.writePatchedMap(templateMap, outputMap, overrides);
		return outputMap;
	}

	private static final Pattern DEFINE_START_LOC = Pattern.compile(
			"(?m)^\\s*call\\s+DefineStartLocation\\s*\\([^\\r\\n]+\\)");

	private static String extractConfigFunction(final Path templateMap) throws IOException {
		String startLocs = "    call DefineStartLocation(0, 0.0, 0.0)\n"
				+ "    call DefineStartLocation(1, 512.0, 512.0)\n";
		byte[] bytes = MpqMapPatcher.readEntry(templateMap, "war3map.j");
		if (bytes == null) {
			bytes = MpqMapPatcher.readEntry(templateMap, "scripts\\war3map.j");
		}
		if (bytes != null) {
			final String src = new String(bytes, StandardCharsets.UTF_8);
			final Matcher m = DEFINE_START_LOC.matcher(src);
			final StringBuilder found = new StringBuilder();
			int count = 0;
			while (m.find() && (count < 2)) {
				found.append("    ").append(m.group().trim()).append('\n');
				count++;
			}
			if (count == 2) {
				startLocs = found.toString();
			}
		}
		return "function config takes nothing returns nothing\n"
				+ "    call SetMapName(\"ParityMicroTest\")\n"
				+ "    call SetMapDescription(\"Differential Parity Micro-Test\")\n"
				+ "    call SetPlayers(2)\n"
				+ "    call SetTeams(2)\n"
				+ "    call SetGamePlacement(MAP_PLACEMENT_USE_MAP_SETTINGS)\n"
				+ startLocs
				+ "    call SetPlayerStartLocation(Player(0), 0)\n"
				+ "    call SetPlayerColor(Player(0), ConvertPlayerColor(0))\n"
				+ "    call SetPlayerRacePreference(Player(0), RACE_PREF_HUMAN)\n"
				+ "    call SetPlayerRaceSelectable(Player(0), false)\n"
				+ "    call SetPlayerController(Player(0), MAP_CONTROL_USER)\n"
				+ "    call SetPlayerTeam(Player(0), 0)\n"
				+ "    call SetPlayerStartLocation(Player(1), 1)\n"
				+ "    call SetPlayerColor(Player(1), ConvertPlayerColor(1))\n"
				+ "    call SetPlayerRacePreference(Player(1), RACE_PREF_ORC)\n"
				+ "    call SetPlayerRaceSelectable(Player(1), false)\n"
				+ "    call SetPlayerController(Player(1), MAP_CONTROL_COMPUTER)\n"
				+ "    call SetPlayerTeam(Player(1), 1)\n"
				+ "endfunction\n";
	}

	private static String buildFullScript(final MicroTestSpec spec, final String configFn) {
		return "globals\n"
				+ "    string array PT_lines\n"
				+ "    integer PT_count = 0\n"
				+ "    string PT_outFile = \"" + spec.traceFilename + "\"\n"
				+ "    integer PT_seq = 0\n"
				+ "    integer PT_groupCount = 0\n"
				+ "    integer PT_sleepPhase = 0\n"
				+ "    unit PT_hero = null\n"
				+ "    unit PT_target = null\n"
				+ "    unit PT_ally = null\n"
				+ "    unit PT_undead = null\n"
				+ "    unit PT_caster = null\n"
				+ "    integer PT_deathCount = 0\n"
				+ "    integer PT_spellCount = 0\n"
				+ "    real PT_lastDmg = 0.0\n"
				+ "    timer PT_clock = null\n"
				+ "    integer PT_evSeq = 0\n"
				+ "    integer PT_enterCount = 0\n"
				+ "    integer PT_leaveCount = 0\n"
				+ "    integer PT_orderCount = 0\n"
				+ "    integer PT_stateCount = 0\n"
				+ "    integer PT_itemCount = 0\n"
				+ "    integer PT_levelCount = 0\n"
				+ "    integer PT_condCount = 0\n"
				+ "    integer PT_ownerCount = 0\n"
				+ "    integer PT_timerCount = 0\n"
				+ "    boolean PT_abort = false\n"
				+ "    real PT_lifeInHandler = 0.0\n"
				+ "    unit PT_u1 = null\n"
				+ "    unit PT_u2 = null\n"
				+ "    unit PT_u3 = null\n"
				+ "    unit PT_u4 = null\n"
				+ "    integer PT_phase = 0\n"
				+ "    integer PT_n = 0\n"
				+ "endglobals\n\n"
				+ "function PT_Raw takes string line returns nothing\n"
				+ "    set PT_lines[PT_count] = line\n"
				+ "    set PT_count = PT_count + 1\n"
				+ "endfunction\n\n"
				+ "function PT_Meta takes string k, string v returns nothing\n"
				+ "    call PT_Raw(\"META|\" + k + \"|\" + v)\n"
				+ "endfunction\n\n"
				+ "function PT_Eq takes string k, string v returns nothing\n"
				+ "    call PT_Raw(\"EQ|\" + k + \"|\" + v)\n"
				+ "endfunction\n\n"
				+ "function PT_EqI takes string k, integer v returns nothing\n"
				+ "    call PT_Eq(k, I2S(v))\n"
				+ "endfunction\n\n"
				+ "function PT_EqB takes string k, boolean v returns nothing\n"
				+ "    if v then\n"
				+ "        call PT_Eq(k, \"true\")\n"
				+ "    else\n"
				+ "        call PT_Eq(k, \"false\")\n"
				+ "    endif\n"
				+ "endfunction\n\n"
				+ "function PT_Approx takes string k, real v, real tol returns nothing\n"
				+ "    call PT_Raw(\"APPROX|\" + k + \"|\" + R2S(v) + \"|\" + R2S(tol))\n"
				+ "endfunction\n\n"
				+ "function PT_Event takes string tag returns nothing\n"
				+ "    call PT_Raw(\"EVENT|\" + tag)\n"
				+ "endfunction\n\n"
				+ "function PT_RegAll takes trigger trig, playerunitevent evt returns nothing\n"
				+ "    local integer i = 0\n"
				+ "    loop\n"
				+ "        exitwhen i >= 28\n"
				+ "        call TriggerRegisterPlayerUnitEvent(trig, Player(i), evt, null)\n"
				+ "        set i = i + 1\n"
				+ "    endloop\n"
				+ "endfunction\n\n"
				+ "function PT_Flush takes nothing returns nothing\n"
				+ "    local integer i = 0\n"
				+ "    call PreloadGenClear()\n"
				+ "    call PreloadGenStart()\n"
				+ "    loop\n"
				+ "        exitwhen i >= PT_count\n"
				+ "        call Preload(PT_lines[i])\n"
				+ "        set i = i + 1\n"
				+ "    endloop\n"
				+ "    call Preload(\"" + TraceParser.DONE_MARKER + "\")\n"
				+ "    call PreloadGenEnd(PT_outFile)\n"
				+ "endfunction\n\n"
				+ spec.jassBody + "\n\n"
				+ "function main takes nothing returns nothing\n"
				+ "    call SetCameraBounds(-3328.0, -3584.0, 3328.0, 3072.0, -3328.0, 3072.0, 3328.0, -3584.0)\n"
				+ "    call SetMapMusic(\"Music\", true, 0)\n"
				+ (spec.jassBody.contains("function PT_MainInit takes nothing returns nothing")
						? "    call PT_MainInit()\n" // runs during map initialization, like a map's init triggers
						: "")
				+ "    call TimerStart(CreateTimer(), 0.05, false, function PT_StartTest)\n"
				+ "endfunction\n\n"
				+ configFn + "\n";
	}

	private static MicroTestSpec buildJassCoreSpec() {
		final String body = ""
				+ "function PT_Fib takes integer n returns integer\n"
				+ "    if n <= 1 then\n"
				+ "        return n\n"
				+ "    endif\n"
				+ "    return PT_Fib(n - 1) + PT_Fib(n - 2)\n"
				+ "endfunction\n\n"
				+ "function PT_CondTrue takes nothing returns boolean\n"
				+ "    call PT_Event(\"cond_true\")\n"
				+ "    return true\n"
				+ "endfunction\n\n"
				+ "function PT_CondFalse takes nothing returns boolean\n"
				+ "    call PT_Event(\"cond_false\")\n"
				+ "    return false\n"
				+ "endfunction\n\n"
				+ "function PT_ExecAction takes nothing returns nothing\n"
				+ "    set PT_sleepPhase = PT_sleepPhase + 1\n"
				+ "    call PT_Event(\"exec_start:\" + I2S(PT_sleepPhase))\n"
				+ "    call TriggerSleepAction(0.15)\n"
				+ "    set PT_sleepPhase = PT_sleepPhase + 10\n"
				+ "    call PT_Event(\"exec_after_sleep:\" + I2S(PT_sleepPhase))\n"
				+ "endfunction\n\n"
				+ "function PT_CountGroupUnit takes nothing returns nothing\n"
				+ "    set PT_groupCount = PT_groupCount + 1\n"
				+ "endfunction\n\n"
				+ "function PT_FinishCore takes nothing returns nothing\n"
				+ "    call PT_EqI(\"sleep_final_phase\", PT_sleepPhase)\n"
				+ "    call PT_Event(\"timer_finish\")\n"
				+ "    call PT_Flush()\n"
				+ "endfunction\n\n"
				+ "function PT_StartTest takes nothing returns nothing\n"
				+ "    local integer a = 17\n"
				+ "    local integer b = 5\n"
				+ "    local real sx = GetStartLocationX(0)\n"
				+ "    local real sy = GetStartLocationY(0)\n"
				+ "    local trigger t1 = CreateTrigger()\n"
				+ "    local trigger t2 = CreateTrigger()\n"
				+ "    local group g = CreateGroup()\n"
				+ "    local unit u1 = null\n"
				+ "    local unit u2 = null\n"
				+ "    local gamecache gc = null\n"
				+ "    local unit restored = null\n"
				+ "    call PT_Meta(\"suite\", \"jass_core\")\n"
				+ "    call PT_EqI(\"arith_add\", a + b)\n"
				+ "    call PT_EqI(\"arith_div\", a / b)\n"
				+ "    call PT_EqI(\"arith_neg_div\", (-17) / 5)\n"
				+ "    call PT_EqI(\"fib_10\", PT_Fib(10))\n"
				+ "    call PT_EqI(\"s2i_valid\", S2I(\"42\"))\n"
				+ "    call PT_EqI(\"s2i_prefix\", S2I(\"123abc\"))\n"
				+ "    call PT_EqI(\"s2i_empty\", S2I(\"\"))\n"
				+ "    call PT_EqI(\"strlen\", StringLength(\"Warcraft III\"))\n"
				+ "    call PT_Eq(\"substr\", SubString(\"Warcraft III\", 3, 8))\n"
				+ "    call PT_Eq(\"case_lower\", StringCase(\"ArThAs\", false))\n"
				+ "    call PT_Eq(\"case_upper\", StringCase(\"ArThAs\", true))\n"
				+ "    call PT_EqI(\"fourcc_hfoo\", 'hfoo')\n"
				+ "    call PT_EqI(\"r2i_trunc_pos\", R2I(3.9))\n"
				+ "    call PT_EqI(\"r2i_trunc_neg\", R2I(-3.9))\n"
				+ "    call PT_Approx(\"sqroot_2\", SquareRoot(2.0), 0.002)\n"
				+ "    call TriggerAddCondition(t1, Condition(function PT_CondTrue))\n"
				+ "    call TriggerAddAction(t1, function PT_ExecAction)\n"
				+ "    call TriggerAddCondition(t2, Condition(function PT_CondFalse))\n"
				+ "    call PT_EqB(\"eval_true\", TriggerEvaluate(t1))\n"
				+ "    call PT_EqB(\"eval_false\", TriggerEvaluate(t2))\n"
				+ "    call DisableTrigger(t1)\n"
				+ "    call PT_EqB(\"eval_disabled\", TriggerEvaluate(t1))\n"
				+ "    call TriggerExecute(t1)\n"
				+ "    call PT_EqI(\"phase_immediately_after_exec\", PT_sleepPhase)\n"
				+ "    set u1 = CreateUnit(Player(0), 'hfoo', sx, sy, 270.0)\n"
				+ "    set u2 = CreateUnit(Player(0), 'hrif', sx + 128.0, sy, 270.0)\n"
				+ "    call GroupAddUnit(g, u1)\n"
				+ "    call GroupAddUnit(g, u2)\n"
				+ "    call GroupAddUnit(g, u1)\n"
				+ "    set PT_groupCount = 0\n"
				+ "    call ForGroup(g, function PT_CountGroupUnit)\n"
				+ "    call PT_EqI(\"group_unique_count\", PT_groupCount)\n"
				+ "    call PT_EqB(\"group_contains_u1\", IsUnitInGroup(u1, g))\n"
				+ "    call GroupRemoveUnit(g, u1)\n"
				+ "    call PT_EqB(\"group_removed_u1\", IsUnitInGroup(u1, g))\n"
				+ "    set gc = InitGameCache(\"parity_test.w3v\")\n"
				+ "    call FlushGameCache(gc)\n"
				+ "    call StoreInteger(gc, \"sec\", \"i\", 777)\n"
				+ "    call StoreReal(gc, \"sec\", \"r\", 12.5)\n"
				+ "    call StoreBoolean(gc, \"sec\", \"b\", true)\n"
				+ "    call StoreString(gc, \"sec\", \"s\", \"Lordaeron\")\n"
				+ "    call PT_EqI(\"gc_int\", GetStoredInteger(gc, \"sec\", \"i\"))\n"
				+ "    call PT_Approx(\"gc_real\", GetStoredReal(gc, \"sec\", \"r\"), 0.01)\n"
				+ "    call PT_EqB(\"gc_bool\", GetStoredBoolean(gc, \"sec\", \"b\"))\n"
				+ "    call PT_Eq(\"gc_str\", GetStoredString(gc, \"sec\", \"s\"))\n"
				+ "    call PT_EqB(\"gc_have_int\", HaveStoredInteger(gc, \"sec\", \"i\"))\n"
				+ "    call PT_EqB(\"gc_have_missing\", HaveStoredInteger(gc, \"sec\", \"nope\"))\n"
				+ "    set PT_hero = CreateUnit(Player(0), 'Hpal', sx - 128.0, sy, 270.0)\n"
				+ "    call AddHeroXP(PT_hero, 350, false)\n"
				+ "    call UnitAddItemById(PT_hero, 'rde1')\n"
				+ "    call StoreUnit(gc, \"heroes\", \"arthas\", PT_hero)\n"
				+ "    set restored = RestoreUnit(gc, \"heroes\", \"arthas\", Player(0), sx + 256.0, sy, 90.0)\n"
				+ "    call PT_EqB(\"gc_restored_nonnull\", restored != null)\n"
				+ "    call PT_EqI(\"gc_restored_type\", GetUnitTypeId(restored))\n"
				+ "    call PT_EqI(\"gc_restored_level\", GetHeroLevel(restored))\n"
				+ "    call PT_EqI(\"gc_restored_xp\", GetHeroXP(restored))\n"
				+ "    call PT_EqI(\"gc_restored_slot0_item\", GetItemTypeId(UnitItemInSlot(restored, 0)))\n"
				+ "    call TimerStart(CreateTimer(), 0.50, false, function PT_FinishCore)\n"
				+ "endfunction\n";
		return new MicroTestSpec("jass_core",
				"JASS arithmetic, strings, triggers, sleeps, groups, and GameCache parity",
				"parity_jass_core.txt",
				body);
	}

	private static MicroTestSpec buildCombatMechanicsSpec() {
		final String body = ""
				+ "function PT_OnDeath takes nothing returns nothing\n"
				+ "    set PT_deathCount = PT_deathCount + 1\n"
				+ "    call PT_Event(\"death:\" + I2S(GetUnitTypeId(GetTriggerUnit())) + \":by:\" + I2S(GetUnitTypeId(GetKillingUnit())))\n"
				+ "endfunction\n\n"
				+ "function PT_OnDamaged takes nothing returns nothing\n"
				+ "    set PT_lastDmg = GetEventDamage()\n"
				+ "endfunction\n\n"
				+ "function PT_FinishCombat takes nothing returns nothing\n"
				+ "    call PT_EqI(\"death_count\", PT_deathCount)\n"
				+ "    call PT_EqI(\"hero_level_after_kill\", GetHeroLevel(PT_hero))\n"
				+ "    call PT_EqI(\"hero_xp_after_kill\", GetHeroXP(PT_hero))\n"
				+ "    call PT_EqI(\"hero_skill_pts\", GetHeroSkillPoints(PT_hero))\n"
				+ "    call PT_Flush()\n"
				+ "endfunction\n\n"
				+ "function PT_RegAnyUnitEvent takes trigger trig, playerunitevent evt returns nothing\n"
				+ "    local integer i = 0\n"
				+ "    loop\n"
				+ "        exitwhen i >= 16\n"
				+ "        call TriggerRegisterPlayerUnitEvent(trig, Player(i), evt, null)\n"
				+ "        set i = i + 1\n"
				+ "    endloop\n"
				+ "endfunction\n\n"
				+ "function PT_StartTest takes nothing returns nothing\n"
				+ "    local real sx = GetStartLocationX(0)\n"
				+ "    local real sy = GetStartLocationY(0)\n"
				+ "    local trigger td = CreateTrigger()\n"
				+ "    local trigger tg = CreateTrigger()\n"
				+ "    local unit foot = null\n"
				+ "    local unit rifle = null\n"
				+ "    local unit grunt = null\n"
				+ "    local real hpBefore = 0.0\n"
				+ "    local real hpAfter = 0.0\n"
				+ "    call PT_Meta(\"suite\", \"combat_mechanics\")\n"
				+ "    call SetPlayerAlliance(Player(0), Player(1), ALLIANCE_PASSIVE, false)\n"
				+ "    call SetPlayerAlliance(Player(1), Player(0), ALLIANCE_PASSIVE, false)\n"
				+ "    call PT_RegAnyUnitEvent(td, EVENT_PLAYER_UNIT_DEATH)\n"
				+ "    call TriggerAddAction(td, function PT_OnDeath)\n"
				+ "    set PT_hero = CreateUnit(Player(0), 'Hpal', sx, sy, 0.0)\n"
				+ "    set foot = CreateUnit(Player(1), 'hfoo', sx + 160.0, sy, 180.0)\n"
				+ "    set rifle = CreateUnit(Player(1), 'hrif', sx + 280.0, sy, 180.0)\n"
				+ "    set grunt = CreateUnit(Player(1), 'ogru', sx + 400.0, sy, 180.0)\n"
				+ "    call PauseUnit(PT_hero, true)\n"
				+ "    call PauseUnit(foot, true)\n"
				+ "    call PauseUnit(rifle, true)\n"
				+ "    call PauseUnit(grunt, true)\n"
				+ "    call PT_EqI(\"paladin_max_hp\", R2I(GetUnitState(PT_hero, UNIT_STATE_MAX_LIFE) + 0.5))\n"
				+ "    call PT_EqI(\"paladin_max_mp\", R2I(GetUnitState(PT_hero, UNIT_STATE_MAX_MANA) + 0.5))\n"
				+ "    call PT_EqI(\"paladin_str\", GetHeroStr(PT_hero, false))\n"
				+ "    call PT_EqI(\"paladin_agi\", GetHeroAgi(PT_hero, false))\n"
				+ "    call PT_EqI(\"paladin_int\", GetHeroInt(PT_hero, false))\n"
				+ "    call PT_EqI(\"foot_max_hp\", R2I(GetUnitState(foot, UNIT_STATE_MAX_LIFE) + 0.5))\n"
				+ "    call PT_EqI(\"rifle_max_hp\", R2I(GetUnitState(rifle, UNIT_STATE_MAX_LIFE) + 0.5))\n"
				+ "    call PT_EqI(\"grunt_max_hp\", R2I(GetUnitState(grunt, UNIT_STATE_MAX_LIFE) + 0.5))\n"
				+ "    call TriggerRegisterUnitEvent(tg, foot, EVENT_UNIT_DAMAGED)\n"
				+ "    call TriggerAddAction(tg, function PT_OnDamaged)\n"
				+ "    // Heavy armor (Footman, 2 armor) vs HERO / PIERCE / MAGIC / SIEGE damage\n"
				+ "    set hpBefore = GetWidgetLife(foot)\n"
				+ "    call UnitDamageTarget(PT_hero, foot, 100.0, true, false, ATTACK_TYPE_HERO, DAMAGE_TYPE_NORMAL, WEAPON_TYPE_WHOKNOWS)\n"
				+ "    set hpAfter = GetWidgetLife(foot)\n"
				+ "    call PT_Approx(\"dmg_hero_vs_foot_taken\", hpBefore - hpAfter, 0.25)\n"
				+ "    call PT_Approx(\"dmg_hero_vs_foot_event\", PT_lastDmg, 0.25)\n"
				+ "    set hpBefore = GetWidgetLife(foot)\n"
				+ "    call UnitDamageTarget(PT_hero, foot, 100.0, true, false, ATTACK_TYPE_MAGIC, DAMAGE_TYPE_MAGIC, WEAPON_TYPE_WHOKNOWS)\n"
				+ "    set hpAfter = GetWidgetLife(foot)\n"
				+ "    call PT_Approx(\"dmg_magic_vs_foot_taken\", hpBefore - hpAfter, 0.25)\n"
				+ "    // Medium armor (Rifleman) vs NORMAL / PIERCE / MAGIC\n"
				+ "    set hpBefore = GetWidgetLife(rifle)\n"
				+ "    call UnitDamageTarget(PT_hero, rifle, 100.0, true, false, ATTACK_TYPE_NORMAL, DAMAGE_TYPE_NORMAL, WEAPON_TYPE_WHOKNOWS)\n"
				+ "    set hpAfter = GetWidgetLife(rifle)\n"
				+ "    call PT_Approx(\"dmg_normal_vs_rifle_taken\", hpBefore - hpAfter, 0.25)\n"
				+ "    set hpBefore = GetWidgetLife(rifle)\n"
				+ "    call UnitDamageTarget(PT_hero, rifle, 100.0, true, false, ATTACK_TYPE_PIERCE, DAMAGE_TYPE_NORMAL, WEAPON_TYPE_WHOKNOWS)\n"
				+ "    set hpAfter = GetWidgetLife(rifle)\n"
				+ "    call PT_Approx(\"dmg_pierce_vs_rifle_taken\", hpBefore - hpAfter, 0.25)\n"
				+ "    // Lethal damage to grunt by Paladin -> verify kill credit & hero XP\n"
				+ "    call UnitDamageTarget(PT_hero, grunt, 1000.0, true, false, ATTACK_TYPE_CHAOS, DAMAGE_TYPE_UNIVERSAL, WEAPON_TYPE_WHOKNOWS)\n"
				+ "    // Item stat bonus check (Gauntlets of Ogre Strength +3 = 'rst1')\n"
				+ "    call UnitAddItemById(PT_hero, 'rst1')\n"
				+ "    call PT_EqI(\"paladin_str_with_bonus\", GetHeroStr(PT_hero, true))\n"
				+ "    call PT_EqI(\"paladin_str_base\", GetHeroStr(PT_hero, false))\n"
				+ "    call TimerStart(CreateTimer(), 0.20, false, function PT_FinishCombat)\n"
				+ "endfunction\n";
		return new MicroTestSpec("combat_mechanics",
				"Unit base stats, attack/armor damage multipliers, kill credit, hero XP, and item stat bonuses",
				"parity_combat_mechanics.txt",
				body);
	}

	private static MicroTestSpec buildSpellsAndOrdersSpec() {
		final String body = ""
				+ "function PT_OnSpellEffect takes nothing returns nothing\n"
				+ "    set PT_spellCount = PT_spellCount + 1\n"
				+ "    call PT_Event(\"spell:\" + I2S(GetSpellAbilityId()))\n"
				+ "endfunction\n\n"
				+ "function PT_Step2 takes nothing returns nothing\n"
				+ "    // After Holy Light on injured ally, check healed HP and mana spent\n"
				+ "    call PT_Approx(\"ally_hp_after_heal\", GetWidgetLife(PT_ally), 1.0)\n"
				+ "    call PT_Approx(\"paladin_mp_after_heal\", GetUnitState(PT_caster, UNIT_STATE_MANA), 2.0)\n"
				+ "    call PT_EqI(\"spell_effect_count\", PT_spellCount)\n"
				+ "    // Now test Storm Bolt ('AHtb') on enemy Grunt via Mountain King ('Hmkg')\n"
				+ "    call SelectHeroSkill(PT_hero, 'AHtb')\n"
				+ "    call PT_EqI(\"mk_stormbolt_lvl\", GetUnitAbilityLevel(PT_hero, 'AHtb'))\n"
				+ "    call IssueTargetOrder(PT_hero, \"thunderbolt\", PT_target)\n"
				+ "endfunction\n\n"
				+ "function PT_FinishSpells takes nothing returns nothing\n"
				+ "    call PT_Approx(\"target_hp_after_bolt\", GetWidgetLife(PT_target), 2.0)\n"
				+ "    call PT_EqB(\"target_has_stun_buff\", GetUnitAbilityLevel(PT_target, 'BPSE') > 0)\n"
				+ "    call PT_EqI(\"spell_effect_total\", PT_spellCount)\n"
				+ "    call PT_Flush()\n"
				+ "endfunction\n\n"
				+ "function PT_RegSpellEvent takes trigger trig returns nothing\n"
				+ "    local integer i = 0\n"
				+ "    loop\n"
				+ "        exitwhen i >= 16\n"
				+ "        call TriggerRegisterPlayerUnitEvent(trig, Player(i), EVENT_PLAYER_UNIT_SPELL_EFFECT, null)\n"
				+ "        set i = i + 1\n"
				+ "    endloop\n"
				+ "endfunction\n\n"
				+ "function PT_StartTest takes nothing returns nothing\n"
				+ "    local real sx = GetStartLocationX(0)\n"
				+ "    local real sy = GetStartLocationY(0)\n"
				+ "    local trigger ts = CreateTrigger()\n"
				+ "    call PT_Meta(\"suite\", \"spells_and_orders\")\n"
				+ "    call SetPlayerAlliance(Player(0), Player(1), ALLIANCE_PASSIVE, false)\n"
				+ "    call SetPlayerAlliance(Player(1), Player(0), ALLIANCE_PASSIVE, false)\n"
				+ "    call PT_RegSpellEvent(ts)\n"
				+ "    call TriggerAddAction(ts, function PT_OnSpellEffect)\n"
				+ "    set PT_caster = CreateUnit(Player(0), 'Hpal', sx, sy, 0.0)\n"
				+ "    set PT_ally = CreateUnit(Player(0), 'hfoo', sx + 128.0, sy, 180.0)\n"
				+ "    set PT_hero = CreateUnit(Player(0), 'Hmkg', sx, sy + 180.0, 0.0)\n"
				+ "    set PT_target = CreateUnit(Player(1), 'ogru', sx + 220.0, sy + 180.0, 180.0)\n"
				+ "    call PauseUnit(PT_ally, true)\n"
				+ "    call PauseUnit(PT_target, true)\n"
				+ "    call SetWidgetLife(PT_ally, 100.0)\n"
				+ "    call SelectHeroSkill(PT_caster, 'AHhb')\n"
				+ "    call PT_EqI(\"paladin_holylight_lvl\", GetUnitAbilityLevel(PT_caster, 'AHhb'))\n"
				+ "    call PT_EqB(\"issue_holylight_ok\", IssueTargetOrder(PT_caster, \"holybolt\", PT_ally))\n"
				+ "    call TimerStart(CreateTimer(), 1.20, false, function PT_Step2)\n"
				+ "    call TimerStart(CreateTimer(), 2.80, false, function PT_FinishSpells)\n"
				+ "endfunction\n";
		return new MicroTestSpec("spells_and_orders",
				"Hero skill learning, Holy Light heal + mana, Storm Bolt damage + stun buff, spell events",
				"parity_spells_and_orders.txt",
				body);
	}
}
