package com.etheller.warsmash.desktop.tools.parity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.etheller.warsmash.desktop.tools.parity.MicroTestGenerator.MicroTestSpec;
import com.etheller.warsmash.desktop.tools.parity.TraceDiffer.DiffResult;
import com.etheller.warsmash.desktop.tools.parity.TraceParser.ParityTrace;

/**
 * Computes honest, objective coverage and parity percentages comparing OpenWCIII
 * against retail Warcraft III 1.31.1 across two separate axes:
 *
 * <ol>
 *   <li><b>Test Coverage %</b>: how much of the 97-map campaign surface area
 *       (maps, reachable {@code common.j} natives, mechanic domains) has actually
 *       been differentially tested against retail WC3.</li>
 *   <li><b>Observed Parity %</b>: what fraction of assertions and suites match
 *       retail WC3 within the tested surface, plus strict lower-bound
 *       ({@code coverage * matchRate}) scores.</li>
 * </ol>
 */
public final class ParityScorecardGenerator {
	private static final Pattern NATIVE_DECL = Pattern.compile(
			"^\\s*(?:constant\\s+)?native\\s+([A-Za-z_]\\w*)\\s+takes", Pattern.MULTILINE);
	private static final Pattern FUNC_DEF = Pattern.compile(
			"^\\s*(?:constant\\s+)?function\\s+([A-Za-z_]\\w*)\\s+takes(.*?)^\\s*endfunction",
			Pattern.MULTILINE | Pattern.DOTALL);
	private static final Pattern CALL_SITE = Pattern.compile("\\b([A-Za-z_]\\w*)\\s*\\(");
	private static final Pattern FUNC_REF = Pattern.compile("\\bfunction\\s+([A-Za-z_]\\w*)");
	private static final Pattern LINE_COMMENT = Pattern.compile("//[^\\r\\n]*");
	private static final Pattern REGISTERED_NATIVE = Pattern.compile("createNative\\(\\s*\"([A-Za-z0-9_]+)\"");

	private static final String[] PLANNED_MICRO_DOMAINS = {
			"jass_core", "combat_mechanics", "spells_and_orders", "ai_and_economy", "triggers_and_events"
	};

	private ParityScorecardGenerator() {
	}

	/** The planned domains that have a baselined suite (more suites than domains is not more than 100%). */
	private static int countBaselinedDomains(final java.util.Collection<String> suiteKeys) {
		int count = 0;
		for (final String domain : PLANNED_MICRO_DOMAINS) {
			for (final String key : suiteKeys) {
				if (key.equals(domain) || key.endsWith(":" + domain)) {
					count++;
					break;
				}
			}
		}
		return count;
	}

	public static void main(final String[] args) throws Exception {
		Path repoDir = Paths.get(".").toAbsolutePath().normalize();
		Path wc3ModDir = defaultWc3ModDir();
		Path baselineDir = Paths.get("desktop", "build", "parity-baselines").toAbsolutePath().normalize();
		Path openTracesDir = Paths.get("desktop", "build", "parity-work", "openwciii-traces").toAbsolutePath().normalize();
		Path mdOut = Paths.get("desktop", "build", "parity-scorecard.md").toAbsolutePath().normalize();
		Path jsonOut = Paths.get("desktop", "build", "parity-scorecard.json").toAbsolutePath().normalize();

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
			case "--repo":
				repoDir = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--wc3mod":
				wc3ModDir = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--baseline-dir":
				baselineDir = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--open-traces-dir":
				openTracesDir = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--out-md":
				mdOut = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--out-json":
				jsonOut = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			default:
				throw new IllegalArgumentException("Unknown argument: " + args[i]);
			}
		}

		// 1. Parse common.j & blizzard.j call graph.
		final Set<String> commonNatives = parseDeclaredNatives(wc3ModDir.resolve("scripts").resolve("common.j"));
		final Map<String, Set<String>> blizzardGraph = parseFunctionCalls(
				wc3ModDir.resolve("scripts").resolve("blizzard.j"));
		final Set<String> registeredNatives = parseRegisteredNatives(repoDir);

		// 2. Scan all retail campaign maps in wc3data/war3.w3mod/campaign/.
		final Path campaignDir = wc3ModDir.resolve("campaign");
		final List<Path> campaignMaps = listCampaignMaps(campaignDir);
		final Map<String, Set<String>> mapToNatives = new TreeMap<>();
		final Map<String, Integer> nativeCampaignFreq = new HashMap<>();

		for (final Path mapPath : campaignMaps) {
			final String mapKey = stripExtension(mapPath.getFileName().toString()).toLowerCase(Locale.ROOT);
			final String script = readMapScript(mapPath);
			if (script == null) {
				mapToNatives.put(mapKey, Set.of());
				continue;
			}
			final Set<String> reachable = collectReachableNatives(script, commonNatives, blizzardGraph);
			mapToNatives.put(mapKey, reachable);
			for (final String n : reachable) {
				nativeCampaignFreq.merge(n, 1, Integer::sum);
			}
		}

		final Set<String> campaignUsedNatives = new TreeSet<>(nativeCampaignFreq.keySet());
		final Set<String> campaignRegisteredNatives = new TreeSet<>();
		for (final String n : campaignUsedNatives) {
			if (registeredNatives.contains(n)) {
				campaignRegisteredNatives.add(n);
			}
		}

		// 3. Pair retail baselines with OpenWCIII traces and compute live diffs.
		final Map<String, MicroTestSpec> microSpecs = MicroTestGenerator.allSpecs();
		final Map<String, DiffResult> layer1Diffs = new LinkedHashMap<>();
		final Map<String, DiffResult> layer2Diffs = new LinkedHashMap<>();
		final Set<String> testedCampaignMaps = new TreeSet<>();
		final Set<String> passingCampaignMaps = new TreeSet<>();
		final Set<String> differentiallyTestedNatives = new TreeSet<>();

		if (Files.isDirectory(baselineDir)) {
			try (Stream<Path> s = Files.list(baselineDir)) {
				final List<Path> baselines = s.filter(p -> p.getFileName().toString().endsWith(".txt"))
						.sorted()
						.toList();
				for (final Path baseFile : baselines) {
					final String fname = baseFile.getFileName().toString();
					final Path openFile = openTracesDir.resolve(fname);
					if (!Files.isRegularFile(openFile)) {
						continue;
					}
					final ParityTrace retail = TraceParser.parseFile(baseFile);
					final ParityTrace open = TraceParser.parseFile(openFile);
					if (fname.startsWith("parity_camp_")) {
						final String mapKey = fname.substring("parity_camp_".length(), fname.length() - 4)
								.toLowerCase(Locale.ROOT);
						final DiffResult diff = TraceDiffer.diff("campaign:" + mapKey, retail, open);
						layer2Diffs.put(mapKey, diff);
						testedCampaignMaps.add(mapKey);
						if (diff.passed()) {
							passingCampaignMaps.add(mapKey);
						}
						final Set<String> mapNatives = mapToNatives.get(mapKey);
						if (mapNatives != null) {
							differentiallyTestedNatives.addAll(mapNatives);
						}
					}
					else if (fname.startsWith("parity_")) {
						final String specName = fname.substring("parity_".length(), fname.length() - 4);
						final DiffResult diff = TraceDiffer.diff(specName, retail, open);
						layer1Diffs.put(specName, diff);
						final MicroTestSpec spec = microSpecs.get(specName);
						if (spec != null) {
							differentiallyTestedNatives.addAll(
									collectReachableNatives(spec.jassBody, commonNatives, blizzardGraph));
						}
					}
				}
			}
		}

		// Intersect differentiallyTestedNatives with campaignUsedNatives for fair coverage %
		final Set<String> testedCampaignNatives = new TreeSet<>(differentiallyTestedNatives);
		testedCampaignNatives.retainAll(campaignUsedNatives);

		// 4. Aggregate metrics.
		int l1Matched = 0, l1Total = 0, l1SuitesPassed = 0;
		for (final DiffResult d : layer1Diffs.values()) {
			l1Matched += d.matched;
			l1Total += d.total;
			if (d.passed()) {
				l1SuitesPassed++;
			}
		}
		int l2Matched = 0, l2Total = 0, l2SuitesPassed = 0;
		for (final DiffResult d : layer2Diffs.values()) {
			l2Matched += d.matched;
			l2Total += d.total;
			if (d.passed()) {
				l2SuitesPassed++;
			}
		}

		final int allMatched = l1Matched + l2Matched;
		final int allTotal = l1Total + l2Total;
		final int allSuites = layer1Diffs.size() + layer2Diffs.size();
		final int allSuitesPassed = l1SuitesPassed + l2SuitesPassed;

		final double mapCoveragePct = pct(testedCampaignMaps.size(), campaignMaps.size());
		final double nativeRegPct = pct(campaignRegisteredNatives.size(), campaignUsedNatives.size());
		final double nativeDiffCovPct = pct(testedCampaignNatives.size(), campaignUsedNatives.size());
		final int baselinedDomains = countBaselinedDomains(layer1Diffs.keySet());
		final double microDomainCovPct = pct(baselinedDomains, PLANNED_MICRO_DOMAINS.length);

		final double l1MatchPct = pct(l1Matched, l1Total);
		final double l2MatchPct = pct(l2Matched, l2Total);
		final double overallMatchPct = pct(allMatched, allTotal);
		final double suitePassPct = pct(allSuitesPassed, allSuites);

		// Strict lower bounds: Coverage * Observed Match Rate (untested surface counts as 0%)
		final double nativeLowerBoundPct = (nativeDiffCovPct / 100.0) * (overallMatchPct / 100.0) * 100.0;
		final double mapLowerBoundPct = (mapCoveragePct / 100.0) * (l2MatchPct / 100.0) * 100.0;

		// Top 25 untested campaign natives ranked by map frequency.
		final List<Map.Entry<String, Integer>> untestedNatives = new ArrayList<>();
		for (final Map.Entry<String, Integer> e : nativeCampaignFreq.entrySet()) {
			if (!testedCampaignNatives.contains(e.getKey())) {
				untestedNatives.add(e);
			}
		}
		untestedNatives.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue)
				.reversed()
				.thenComparing(Map.Entry::getKey));

		// 5. Render Markdown & JSON reports.
		final String md = buildMarkdown(
				campaignMaps.size(), testedCampaignMaps.size(), passingCampaignMaps.size(),
				campaignUsedNatives.size(), campaignRegisteredNatives.size(), testedCampaignNatives.size(),
				layer1Diffs, layer2Diffs,
				l1Matched, l1Total, l1SuitesPassed,
				l2Matched, l2Total, l2SuitesPassed,
				allMatched, allTotal, allSuites, allSuitesPassed,
				mapCoveragePct, nativeRegPct, nativeDiffCovPct, microDomainCovPct,
				l1MatchPct, l2MatchPct, overallMatchPct, suitePassPct,
				nativeLowerBoundPct, mapLowerBoundPct,
				untestedNatives);

		final String json = buildJson(
				campaignMaps.size(), testedCampaignMaps.size(), passingCampaignMaps.size(),
				campaignUsedNatives.size(), campaignRegisteredNatives.size(), testedCampaignNatives.size(),
				baselinedDomains, PLANNED_MICRO_DOMAINS.length,
				l1Matched, l1Total, l1SuitesPassed,
				l2Matched, l2Total, l2SuitesPassed,
				allMatched, allTotal, allSuites, allSuitesPassed,
				mapCoveragePct, nativeRegPct, nativeDiffCovPct, microDomainCovPct,
				l1MatchPct, l2MatchPct, overallMatchPct, suitePassPct,
				nativeLowerBoundPct, mapLowerBoundPct);

		if (mdOut.getParent() != null) {
			Files.createDirectories(mdOut.getParent());
		}
		Files.writeString(mdOut, md, StandardCharsets.UTF_8);
		Files.writeString(jsonOut, json, StandardCharsets.UTF_8);

		System.out.println(md);
		System.out.println("Wrote scorecard markdown : " + mdOut);
		System.out.println("Wrote scorecard json     : " + jsonOut);
	}

	private static String buildMarkdown(
			final int totalMaps, final int testedMaps, final int passingMaps,
			final int campaignNatives, final int regNatives, final int testedNatives,
			final Map<String, DiffResult> l1Diffs, final Map<String, DiffResult> l2Diffs,
			final int l1Matched, final int l1Total, final int l1Passed,
			final int l2Matched, final int l2Total, final int l2Passed,
			final int allMatched, final int allTotal, final int allSuites, final int allPassed,
			final double mapCovPct, final double nativeRegPct, final double nativeDiffCovPct, final double microCovPct,
			final double l1MatchPct, final double l2MatchPct, final double overallMatchPct, final double suitePassPct,
			final double nativeLowerBoundPct, final double mapLowerBoundPct,
			final List<Map.Entry<String, Integer>> untestedNatives) {
		final StringBuilder sb = new StringBuilder();
		sb.append("# OpenWCIII Differential Parity Scorecard\n\n");
		sb.append("Measures **Test Coverage** (how much of retail Warcraft III's campaign surface we have tested) ");
		sb.append("separately from **Observed Parity** (how closely OpenWCIII matches retail WC3 `1.31.1` on what we tested).\n\n");

		sb.append("## 1. Axis A — Test Coverage (\"How much have we tested?\")\n\n");
		sb.append("| Metric | Covered | Total | Coverage % |\n");
		sb.append("|---|---:|---:|---:|\n");
		sb.append(String.format(Locale.US, "| Campaign maps differentially tested vs. retail WC3 | %d | %d | **%.1f%%** |\n",
				testedMaps, totalMaps, mapCovPct));
		sb.append(String.format(Locale.US, "| Campaign maps at 100%% differential pass | %d | %d | **%.1f%%** |\n",
				passingMaps, totalMaps, pct(passingMaps, totalMaps)));
		sb.append(String.format(Locale.US, "| Campaign `common.j` natives exercised in differential runs | %d | %d | **%.1f%%** |\n",
				testedNatives, campaignNatives, nativeDiffCovPct));
		sb.append(String.format(Locale.US, "| Campaign `common.j` natives registered in engine source | %d | %d | **%.1f%%** |\n",
				regNatives, campaignNatives, nativeRegPct));
		sb.append(String.format(Locale.US, "| Layer 1 core mechanic domains implemented & baselined | %d | %d | **%.1f%%** |\n\n",
				countBaselinedDomains(l1Diffs.keySet()), PLANNED_MICRO_DOMAINS.length, microCovPct));

		sb.append("## 2. Axis B — Observed Parity (\"How much matches original WC3 1.31.1?\")\n\n");
		sb.append("| Layer / Scope | Matched | Total | Match % | Suites 100% Pass |\n");
		sb.append("|---|---:|---:|---:|---:|\n");
		sb.append(String.format(Locale.US, "| Layer 1: Engine mechanic micro-tests | %d | %d | **%.1f%%** | %d / %d |\n",
				l1Matched, l1Total, l1MatchPct, l1Passed, l1Diffs.size()));
		sb.append(String.format(Locale.US, "| Layer 2: Instrumented campaign maps | %d | %d | **%.1f%%** | %d / %d |\n",
				l2Matched, l2Total, l2MatchPct, l2Passed, l2Diffs.size()));
		sb.append(String.format(Locale.US, "| **Combined Tested Surface** | **%d** | **%d** | **%.1f%%** | **%d / %d (%.1f%%)** |\n\n",
				allMatched, allTotal, overallMatchPct, allPassed, allSuites, suitePassPct));

		sb.append("## 3. Proven End-to-End Parity (Strict Lower Bound = Coverage × Match Rate)\n\n");
		sb.append("Untested maps/natives count as `0%` proven until differentially verified:\n\n");
		sb.append(String.format(Locale.US, "- **Native-weighted proven parity (lower bound):** `%.1f%%` (`%.1f%%` native diff coverage × `%.1f%%` assertion match)\n",
				nativeLowerBoundPct, nativeDiffCovPct, overallMatchPct));
		sb.append(String.format(Locale.US, "- **Campaign-map-weighted proven parity (lower bound):** `%.1f%%` (`%.1f%%` map diff coverage × `%.1f%%` campaign assertion match)\n\n",
				mapLowerBoundPct, mapCovPct, l2MatchPct));

		sb.append("## 4. Per-Suite Live Diff Breakdown\n\n");
		sb.append("| Suite | Status | Matched | Total | Match % | Mismatches |\n");
		sb.append("|---|---|---:|---:|---:|---:|\n");
		for (final DiffResult d : l1Diffs.values()) {
			sb.append(String.format(Locale.US, "| `L1:%s` | %s | %d | %d | %.1f%% | %d |\n",
					d.testName, d.passed() ? "PASS" : "FAIL", d.matched, d.total, pct(d.matched, d.total), d.mismatches.size()));
		}
		for (final DiffResult d : l2Diffs.values()) {
			sb.append(String.format(Locale.US, "| `L2:%s` | %s | %d | %d | %.1f%% | %d |\n",
					d.testName, d.passed() ? "PASS" : "FAIL", d.matched, d.total, pct(d.matched, d.total), d.mismatches.size()));
		}
		sb.append('\n');

		sb.append("## 5. Top 20 Untested Campaign Natives (Highest Impact Next Targets)\n\n");
		sb.append("| Rank | Native | Campaign Maps Calling It |\n");
		sb.append("|---:|---|---:|\n");
		final int limit = Math.min(20, untestedNatives.size());
		for (int i = 0; i < limit; i++) {
			final Map.Entry<String, Integer> e = untestedNatives.get(i);
			sb.append(String.format(Locale.US, "| %d | `%s` | %d / %d |\n",
					i + 1, e.getKey(), e.getValue(), totalMaps));
		}
		return sb.toString();
	}

	private static String buildJson(
			final int totalMaps, final int testedMaps, final int passingMaps,
			final int campaignNatives, final int regNatives, final int testedNatives,
			final int l1DomainsDone, final int l1DomainsTotal,
			final int l1Matched, final int l1Total, final int l1Passed,
			final int l2Matched, final int l2Total, final int l2Passed,
			final int allMatched, final int allTotal, final int allSuites, final int allPassed,
			final double mapCovPct, final double nativeRegPct, final double nativeDiffCovPct, final double microCovPct,
			final double l1MatchPct, final double l2MatchPct, final double overallMatchPct, final double suitePassPct,
			final double nativeLowerBoundPct, final double mapLowerBoundPct) {
		return String.format(Locale.US, "{\n"
				+ "  \"coverage\": {\n"
				+ "    \"campaignMapsTested\": %d,\n"
				+ "    \"campaignMapsPassing\": %d,\n"
				+ "    \"campaignMapsTotal\": %d,\n"
				+ "    \"campaignMapCoveragePct\": %.2f,\n"
				+ "    \"campaignNativesExercised\": %d,\n"
				+ "    \"campaignNativesRegistered\": %d,\n"
				+ "    \"campaignNativesTotal\": %d,\n"
				+ "    \"campaignNativeDiffCoveragePct\": %.2f,\n"
				+ "    \"campaignNativeRegisteredPct\": %.2f,\n"
				+ "    \"microDomainsImplemented\": %d,\n"
				+ "    \"microDomainsPlanned\": %d,\n"
				+ "    \"microDomainCoveragePct\": %.2f\n"
				+ "  },\n"
				+ "  \"observedParity\": {\n"
				+ "    \"layer1Matched\": %d,\n"
				+ "    \"layer1Total\": %d,\n"
				+ "    \"layer1MatchPct\": %.2f,\n"
				+ "    \"layer1SuitesPassed\": %d,\n"
				+ "    \"layer2Matched\": %d,\n"
				+ "    \"layer2Total\": %d,\n"
				+ "    \"layer2MatchPct\": %.2f,\n"
				+ "    \"layer2SuitesPassed\": %d,\n"
				+ "    \"overallMatched\": %d,\n"
				+ "    \"overallTotal\": %d,\n"
				+ "    \"overallMatchPct\": %.2f,\n"
				+ "    \"suitesPassed\": %d,\n"
				+ "    \"suitesTotal\": %d,\n"
				+ "    \"suitePassPct\": %.2f\n"
				+ "  },\n"
				+ "  \"provenLowerBound\": {\n"
				+ "    \"nativeWeightedPct\": %.2f,\n"
				+ "    \"campaignMapWeightedPct\": %.2f\n"
				+ "  }\n"
				+ "}\n",
				testedMaps, passingMaps, totalMaps, mapCovPct,
				testedNatives, regNatives, campaignNatives, nativeDiffCovPct, nativeRegPct,
				l1DomainsDone, l1DomainsTotal, microCovPct,
				l1Matched, l1Total, l1MatchPct, l1Passed,
				l2Matched, l2Total, l2MatchPct, l2Passed,
				allMatched, allTotal, overallMatchPct, allPassed, allSuites, suitePassPct,
				nativeLowerBoundPct, mapLowerBoundPct);
	}

	private static Set<String> parseDeclaredNatives(final Path commonJ) throws IOException {
		final Set<String> natives = new HashSet<>();
		if (!Files.isRegularFile(commonJ)) {
			return natives;
		}
		final String src = stripComments(Files.readString(commonJ, StandardCharsets.UTF_8));
		final Matcher m = NATIVE_DECL.matcher(src);
		while (m.find()) {
			natives.add(m.group(1));
		}
		return natives;
	}

	private static Map<String, Set<String>> parseFunctionCalls(final Path blizzardJ) throws IOException {
		final Map<String, Set<String>> graph = new HashMap<>();
		if (!Files.isRegularFile(blizzardJ)) {
			return graph;
		}
		final String src = stripComments(Files.readString(blizzardJ, StandardCharsets.UTF_8));
		final Matcher fm = FUNC_DEF.matcher(src);
		while (fm.find()) {
			final String name = fm.group(1);
			final String body = fm.group(2);
			final Set<String> refs = extractIdentifiers(body);
			graph.put(name, refs);
		}
		return graph;
	}

	private static Set<String> parseRegisteredNatives(final Path repoDir) throws IOException {
		final Set<String> reg = new HashSet<>();
		final String[] sources = {
				"core/src/com/etheller/warsmash/parsers/jass/Jass2.java",
				"core/src/com/etheller/warsmash/parsers/jass/JassAIEnvironment.java"
		};
		for (final String rel : sources) {
			final Path p = repoDir.resolve(rel);
			if (!Files.isRegularFile(p)) {
				continue;
			}
			final String src = Files.readString(p, StandardCharsets.UTF_8);
			final Matcher m = REGISTERED_NATIVE.matcher(src);
			while (m.find()) {
				reg.add(m.group(1));
			}
		}
		return reg;
	}

	private static Set<String> collectReachableNatives(
			final String jassSource,
			final Set<String> commonNatives,
			final Map<String, Set<String>> blizzardGraph) {
		final Set<String> result = new HashSet<>();
		final Set<String> visitedFuncs = new HashSet<>();
		final Deque<String> queue = new ArrayDeque<>();

		for (final String id : extractIdentifiers(stripComments(jassSource))) {
			if (commonNatives.contains(id)) {
				result.add(id);
			}
			else if (blizzardGraph.containsKey(id) && visitedFuncs.add(id)) {
				queue.add(id);
			}
		}
		while (!queue.isEmpty()) {
			final String fn = queue.poll();
			final Set<String> callees = blizzardGraph.get(fn);
			if (callees == null) {
				continue;
			}
			for (final String c : callees) {
				if (commonNatives.contains(c)) {
					result.add(c);
				}
				else if (blizzardGraph.containsKey(c) && visitedFuncs.add(c)) {
					queue.add(c);
				}
			}
		}
		return result;
	}

	private static Set<String> extractIdentifiers(final String code) {
		final Set<String> ids = new HashSet<>();
		final Matcher cm = CALL_SITE.matcher(code);
		while (cm.find()) {
			ids.add(cm.group(1));
		}
		final Matcher fm = FUNC_REF.matcher(code);
		while (fm.find()) {
			ids.add(fm.group(1));
		}
		return ids;
	}

	private static String stripComments(final String src) {
		return LINE_COMMENT.matcher(src).replaceAll("");
	}

	private static List<Path> listCampaignMaps(final Path campaignDir) throws IOException {
		final List<Path> maps = new ArrayList<>();
		if (!Files.isDirectory(campaignDir)) {
			return maps;
		}
		try (Stream<Path> s = Files.walk(campaignDir)) {
			s.filter(Files::isRegularFile)
					.filter(p -> {
						final String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
						return n.endsWith(".w3m") || n.endsWith(".w3x");
					})
					.sorted()
					.forEach(maps::add);
		}
		return maps;
	}

	private static String readMapScript(final Path mapPath) {
		try {
			byte[] bytes = MpqMapPatcher.readEntry(mapPath, "war3map.j");
			if (bytes == null) {
				bytes = MpqMapPatcher.readEntry(mapPath, "scripts\\war3map.j");
			}
			return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
		}
		catch (final IOException e) {
			return null;
		}
	}

	private static Path defaultWc3ModDir() {
		final Path[] candidates = {
				Paths.get("C:\\VSCode_projects\\warsmash\\wc3data\\war3.w3mod"),
				Paths.get("..\\wc3data\\war3.w3mod"),
				Paths.get("wc3data\\war3.w3mod")
		};
		for (final Path p : candidates) {
			if (Files.isDirectory(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0];
	}

	private static String stripExtension(final String name) {
		final int dot = name.lastIndexOf('.');
		return dot > 0 ? name.substring(0, dot) : name;
	}

	private static double pct(final int num, final int den) {
		if (den <= 0) {
			return 0.0;
		}
		return (100.0 * num) / den;
	}
}
