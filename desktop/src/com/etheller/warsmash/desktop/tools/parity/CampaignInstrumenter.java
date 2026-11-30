package com.etheller.warsmash.desktop.tools.parity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Layer 2 non-destructive campaign map instrumenter.
 *
 * <p>Clones any retail campaign {@code .w3m}/{@code .w3x} map and injects a JASS
 * state/event observer (and optional difficulty/driver hook) into {@code war3map.j}
 * without altering original triggers or JASS global/local declaration ordering.
 */
public final class CampaignInstrumenter {
	private static final Pattern GLOBALS_START = Pattern.compile(
			"(?m)^\\s*globals\\s*$");
	private static final Pattern MAIN_DECL = Pattern.compile(
			"(?m)^\\s*function\\s+main\\s+takes\\s+nothing\\s+returns\\s+nothing\\s*$");
	private static final Pattern ENDFUNCTION = Pattern.compile(
			"(?m)^\\s*endfunction\\s*$");

	private CampaignInstrumenter() {
	}

	public static final class Options {
		public final String traceFilename;
		public final int durationSeconds;
		public final int sampleIntervalSeconds;
		public final int difficulty; // -1 = leave default, 0 = easy, 1 = normal, 2 = hard
		public final String extraDriverJass;

		public Options(
				final String traceFilename,
				final int durationSeconds,
				final int sampleIntervalSeconds,
				final int difficulty,
				final String extraDriverJass) {
			this.traceFilename = traceFilename;
			this.durationSeconds = durationSeconds;
			this.sampleIntervalSeconds = Math.max(1, sampleIntervalSeconds);
			this.difficulty = difficulty;
			this.extraDriverJass = extraDriverJass;
		}
	}

	public static Path instrumentCampaignMap(
			final Path sourceMap,
			final Path outputMap,
			final Options options) throws IOException {
		String scriptEntry = "war3map.j";
		byte[] scriptBytes = MpqMapPatcher.readEntry(sourceMap, scriptEntry);
		if (scriptBytes == null) {
			scriptEntry = "scripts\\war3map.j";
			scriptBytes = MpqMapPatcher.readEntry(sourceMap, scriptEntry);
		}
		if (scriptBytes == null) {
			throw new IOException("No war3map.j or scripts\\war3map.j found in " + sourceMap);
		}
		final String original = new String(scriptBytes, StandardCharsets.UTF_8);
		final String instrumented = injectTracer(
				original,
				sourceMap.getFileName().toString(),
				options);

		final Map<String, byte[]> overrides = new LinkedHashMap<>();
		overrides.put(scriptEntry, instrumented.getBytes(StandardCharsets.UTF_8));
		MpqMapPatcher.writePatchedMap(sourceMap, outputMap, overrides);
		return outputMap;
	}

	static String injectTracer(
			final String originalJass,
			final String mapLabel,
			final Options options) throws IOException {
		final Matcher globalsMatcher = GLOBALS_START.matcher(originalJass);
		final Matcher mainMatcher = MAIN_DECL.matcher(originalJass);
		if (!mainMatcher.find()) {
			throw new IOException("Could not locate 'function main takes nothing returns nothing' in " + mapLabel);
		}
		final int mainStart = mainMatcher.start();
		final Matcher endMainMatcher = ENDFUNCTION.matcher(originalJass);
		if (!endMainMatcher.find(mainMatcher.end())) {
			throw new IOException("Could not locate 'endfunction' for main() in " + mapLabel);
		}
		final int mainEnd = endMainMatcher.start();

		final String injectedGlobals = buildInjectedGlobals(options);
		final String injectedFunctions = buildInjectedFunctions(mapLabel, options);
		final String mainHook = "\n    call PT_CampaignInit()\n";

		final StringBuilder out = new StringBuilder(originalJass.length() + injectedGlobals.length() + injectedFunctions.length() + 128);
		if (globalsMatcher.find() && (globalsMatcher.end() < mainStart)) {
			out.append(originalJass, 0, globalsMatcher.end());
			out.append('\n').append(injectedGlobals);
			out.append(originalJass, globalsMatcher.end(), mainStart);
		}
		else {
			out.append("globals\n").append(injectedGlobals).append("endglobals\n\n");
			out.append(originalJass, 0, mainStart);
		}
		out.append(injectedFunctions).append('\n');
		out.append(originalJass, mainStart, mainEnd);
		out.append(mainHook);
		out.append(originalJass, mainEnd, originalJass.length());
		return out.toString();
	}

	private static String buildInjectedGlobals(final Options options) {
		return "    // --- OpenWCIII Differential Parity Campaign Tracer ---\n"
				+ "    string array PT_lines\n"
				+ "    integer PT_count = 0\n"
				+ "    integer PT_elapsed = 0\n"
				+ "    integer PT_maxSec = " + options.durationSeconds + "\n"
				+ "    integer PT_stepSec = " + options.sampleIntervalSeconds + "\n"
				+ "    string PT_outFile = \"" + escapeJass(options.traceFilename) + "\"\n"
				+ "    boolean PT_flushed = false\n"
				+ "    integer PT_tmpCount = 0\n"
				+ "    integer PT_tmpHeroIdx = 0\n"
				+ "    integer PT_tmpSnapSec = 0\n"
				+ "    integer PT_deathCount = 0\n"
				+ "    player PT_userPlayer = null\n";
	}

	private static String buildInjectedFunctions(final String mapLabel, final Options options) {
		final StringBuilder sb = new StringBuilder();
		sb.append("// --- OpenWCIII Differential Parity Campaign Tracer Functions ---\n");
		sb.append("function PT_Raw takes string line returns nothing\n");
		sb.append("    if PT_count < 8000 then\n");
		sb.append("        set PT_lines[PT_count] = line\n");
		sb.append("        set PT_count = PT_count + 1\n");
		sb.append("    endif\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_SnapExact takes integer sec, string key, string val returns nothing\n");
		sb.append("    call PT_Raw(\"SNAP|\" + I2S(sec) + \"|\" + key + \"|\" + val + \"|0\")\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_SnapApprox takes integer sec, string key, real val, real tol returns nothing\n");
		sb.append("    call PT_Raw(\"SNAP|\" + I2S(sec) + \"|\" + key + \"|\" + R2S(val) + \"|\" + R2S(tol))\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_Event takes string tag returns nothing\n");
		sb.append("    call PT_Raw(\"EVENT|\" + tag)\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_Flush takes nothing returns nothing\n");
		sb.append("    local integer i = 0\n");
		sb.append("    if PT_flushed then\n");
		sb.append("        return\n");
		sb.append("    endif\n");
		sb.append("    set PT_flushed = true\n");
		sb.append("    call PreloadGenClear()\n");
		sb.append("    call PreloadGenStart()\n");
		sb.append("    loop\n");
		sb.append("        exitwhen i >= PT_count\n");
		sb.append("        call Preload(PT_lines[i])\n");
		sb.append("        set i = i + 1\n");
		sb.append("    endloop\n");
		sb.append("    call Preload(\"" + TraceParser.DONE_MARKER + "\")\n");
		sb.append("    call PreloadGenEnd(PT_outFile)\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_CountAliveCallback takes nothing returns nothing\n");
		sb.append("    if GetWidgetLife(GetEnumUnit()) > 0.405 then\n");
		sb.append("        set PT_tmpCount = PT_tmpCount + 1\n");
		sb.append("    endif\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_CountPlayerAlive takes player p returns integer\n");
		sb.append("    local group g = CreateGroup()\n");
		sb.append("    set PT_tmpCount = 0\n");
		sb.append("    call GroupEnumUnitsOfPlayer(g, p, null)\n");
		sb.append("    call ForGroup(g, function PT_CountAliveCallback)\n");
		sb.append("    call DestroyGroup(g)\n");
		sb.append("    return PT_tmpCount\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_LogHeroCallback takes nothing returns nothing\n");
		sb.append("    local unit u = GetEnumUnit()\n");
		sb.append("    local string pfx = \"\"\n");
		sb.append("    if IsUnitType(u, UNIT_TYPE_HERO) and GetWidgetLife(u) > 0.405 then\n");
		sb.append("        set pfx = \"hero\" + I2S(PT_tmpHeroIdx) + \"_\"\n");
		sb.append("        call PT_SnapExact(PT_tmpSnapSec, pfx + \"type\", I2S(GetUnitTypeId(u)))\n");
		sb.append("        call PT_SnapExact(PT_tmpSnapSec, pfx + \"lvl\", I2S(GetHeroLevel(u)))\n");
		sb.append("        call PT_SnapExact(PT_tmpSnapSec, pfx + \"xp\", I2S(GetHeroXP(u)))\n");
		sb.append("        call PT_SnapExact(PT_tmpSnapSec, pfx + \"str\", I2S(GetHeroStr(u, true)))\n");
		sb.append("        call PT_SnapExact(PT_tmpSnapSec, pfx + \"agi\", I2S(GetHeroAgi(u, true)))\n");
		sb.append("        call PT_SnapExact(PT_tmpSnapSec, pfx + \"int\", I2S(GetHeroInt(u, true)))\n");
		sb.append("        call PT_SnapApprox(PT_tmpSnapSec, pfx + \"hp\", GetWidgetLife(u), 2.0)\n");
		sb.append("        call PT_SnapApprox(PT_tmpSnapSec, pfx + \"mp\", GetUnitState(u, UNIT_STATE_MANA), 2.0)\n");
		sb.append("        call PT_SnapApprox(PT_tmpSnapSec, pfx + \"x\", GetUnitX(u), 64.0)\n");
		sb.append("        call PT_SnapApprox(PT_tmpSnapSec, pfx + \"y\", GetUnitY(u), 64.0)\n");
		sb.append("        set PT_tmpHeroIdx = PT_tmpHeroIdx + 1\n");
		sb.append("    endif\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_TakeSnapshot takes integer sec returns nothing\n");
		sb.append("    local integer p = 0\n");
		sb.append("    local integer userId = GetPlayerId(PT_userPlayer)\n");
		sb.append("    local integer totalOther = 0\n");
		sb.append("    local group g = CreateGroup()\n");
		sb.append("    set PT_tmpSnapSec = sec\n");
		sb.append("    call PT_SnapExact(sec, \"user_gold\", I2S(GetPlayerState(PT_userPlayer, PLAYER_STATE_RESOURCE_GOLD)))\n");
		sb.append("    call PT_SnapExact(sec, \"user_lumber\", I2S(GetPlayerState(PT_userPlayer, PLAYER_STATE_RESOURCE_LUMBER)))\n");
		sb.append("    call PT_SnapExact(sec, \"user_food_used\", I2S(GetPlayerState(PT_userPlayer, PLAYER_STATE_RESOURCE_FOOD_USED)))\n");
		sb.append("    call PT_SnapExact(sec, \"user_food_cap\", I2S(GetPlayerState(PT_userPlayer, PLAYER_STATE_RESOURCE_FOOD_CAP)))\n");
		sb.append("    call PT_SnapExact(sec, \"user_units\", I2S(PT_CountPlayerAlive(PT_userPlayer)))\n");
		sb.append("    set p = 0\n");
		sb.append("    loop\n");
		sb.append("        exitwhen p >= 12\n");
		sb.append("        if p != userId then\n");
		sb.append("            set totalOther = totalOther + PT_CountPlayerAlive(Player(p))\n");
		sb.append("        endif\n");
		sb.append("        set p = p + 1\n");
		sb.append("    endloop\n");
		sb.append("    call PT_SnapExact(sec, \"other_players_units\", I2S(totalOther))\n");
		sb.append("    call PT_SnapExact(sec, \"deaths_so_far\", I2S(PT_deathCount))\n");
		sb.append("    call PT_SnapApprox(sec, \"tod\", GetTimeOfDay(), 0.25)\n");
		sb.append("    set PT_tmpHeroIdx = 0\n");
		sb.append("    call GroupEnumUnitsOfPlayer(g, PT_userPlayer, null)\n");
		sb.append("    call ForGroup(g, function PT_LogHeroCallback)\n");
		sb.append("    call DestroyGroup(g)\n");
		sb.append("    call PT_SnapExact(sec, \"user_hero_count\", I2S(PT_tmpHeroIdx))\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_OnUnitDeath takes nothing returns nothing\n");
		sb.append("    set PT_deathCount = PT_deathCount + 1\n");
		sb.append("    call PT_Event(\"death:\" + I2S(GetPlayerId(GetOwningPlayer(GetTriggerUnit()))) + \":\" + I2S(GetUnitTypeId(GetTriggerUnit())))\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_OnHeroLevel takes nothing returns nothing\n");
		sb.append("    call PT_Event(\"level:\" + I2S(GetUnitTypeId(GetTriggerUnit())) + \":\" + I2S(GetHeroLevel(GetTriggerUnit())))\n");
		sb.append("endfunction\n\n");

		sb.append("function PT_OnTick takes nothing returns nothing\n");
		sb.append("    set PT_elapsed = PT_elapsed + PT_stepSec\n");
		sb.append("    call PT_TakeSnapshot(PT_elapsed)\n");
		sb.append("    if PT_elapsed >= PT_maxSec then\n");
		sb.append("        call PT_Flush()\n");
		sb.append("    endif\n");
		sb.append("endfunction\n\n");

		if ((options.extraDriverJass != null) && !options.extraDriverJass.isBlank()) {
			sb.append(options.extraDriverJass).append("\n\n");
		}

		sb.append("function PT_CampaignInit takes nothing returns nothing\n");
		sb.append("    local trigger td = CreateTrigger()\n");
		sb.append("    local trigger tl = CreateTrigger()\n");
		sb.append("    local integer i = 0\n");
		sb.append("    set PT_userPlayer = Player(0)\n");
		sb.append("    loop\n");
		sb.append("        exitwhen i >= 12\n");
		sb.append("        if GetPlayerController(Player(i)) == MAP_CONTROL_USER then\n");
		sb.append("            set PT_userPlayer = Player(i)\n");
		sb.append("            exitwhen true\n");
		sb.append("        endif\n");
		sb.append("        set i = i + 1\n");
		sb.append("    endloop\n");
		sb.append("    call PT_Raw(\"META|map|" + escapeJass(mapLabel) + "\")\n");
		sb.append("    call PT_Raw(\"EQ|user_slot|\" + I2S(GetPlayerId(PT_userPlayer)))\n");
		if (options.difficulty == 0) {
			sb.append("    call SetGameDifficulty(MAP_DIFFICULTY_EASY)\n");
		}
		else if (options.difficulty == 1) {
			sb.append("    call SetGameDifficulty(MAP_DIFFICULTY_NORMAL)\n");
		}
		else if (options.difficulty == 2) {
			sb.append("    call SetGameDifficulty(MAP_DIFFICULTY_HARD)\n");
		}
		sb.append("    set i = 0\n");
		sb.append("    loop\n");
		sb.append("        exitwhen i >= 12\n");
		sb.append("        call TriggerRegisterPlayerUnitEvent(td, Player(i), EVENT_PLAYER_UNIT_DEATH, null)\n");
		sb.append("        call TriggerRegisterPlayerUnitEvent(tl, Player(i), EVENT_PLAYER_HERO_LEVEL, null)\n");
		sb.append("        set i = i + 1\n");
		sb.append("    endloop\n");
		sb.append("    call TriggerAddAction(td, function PT_OnUnitDeath)\n");
		sb.append("    call TriggerAddAction(tl, function PT_OnHeroLevel)\n");
		sb.append("    call PT_TakeSnapshot(0)\n");
		if ((options.extraDriverJass != null) && options.extraDriverJass.contains("function PT_DriverInit")) {
			sb.append("    call PT_DriverInit()\n");
		}
		sb.append("    call TimerStart(CreateTimer(), I2R(PT_stepSec), true, function PT_OnTick)\n");
		sb.append("endfunction\n");
		return sb.toString();
	}

	private static String escapeJass(final String s) {
		return s.replace("\\", "\\\\").replace("\"", "\\\"");
	}
}
