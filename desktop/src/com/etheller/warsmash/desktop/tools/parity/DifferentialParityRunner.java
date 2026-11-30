package com.etheller.warsmash.desktop.tools.parity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.etheller.warsmash.desktop.tools.parity.EngineRunners.RunResult;
import com.etheller.warsmash.desktop.tools.parity.MicroTestGenerator.MicroTestSpec;
import com.etheller.warsmash.desktop.tools.parity.TraceDiffer.DiffResult;
import com.etheller.warsmash.desktop.tools.parity.TraceParser.ParityTrace;

/**
 * Main entry point for the OpenWCIII vs. retail Warcraft III 1.31.1
 * differential parity test suite (Layer 1 micro-tests & Layer 2 instrumented
 * campaign runs).
 */
public final class DifferentialParityRunner {
	private DifferentialParityRunner() {
	}

	public static void main(final String[] args) throws Exception {
		String suite = "micro"; // micro | campaign
		String mode = "both"; // both | retail | openwciii
		String filter = null;
		String campaignMapArg = "human01.w3m";
		int durationSeconds = 12;
		int sampleInterval = 2;
		int difficulty = 1; // Normal
		long timeoutSeconds = 60;
		boolean saveBaselines = true;
		boolean legacyWc3 = false;

		Path wc3Exe = EngineRunners.defaultRetailWc3Exe();
		Path customMapDataDir = EngineRunners.defaultRetailCustomMapDataDir();
		Path templateMap = MicroTestGenerator.defaultTemplateMap();
		Path campaignDir = defaultCampaignDir();
		Path assetsDir = defaultAssetsDir();
		Path iniFile = defaultIniFile();
		Path workDir = Paths.get("desktop", "build", "parity-work").toAbsolutePath().normalize();
		Path baselineDir = Paths.get("desktop", "build", "parity-baselines").toAbsolutePath().normalize();
		Path reportFile = Paths.get("desktop", "build", "parity-report.txt").toAbsolutePath().normalize();
		Path driverJassFile = null;

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
			case "--suite":
				suite = args[++i].toLowerCase(Locale.ROOT);
				break;
			case "--mode":
				mode = args[++i].toLowerCase(Locale.ROOT);
				break;
			case "--filter":
				filter = args[++i];
				break;
			case "--map":
				campaignMapArg = args[++i];
				break;
			case "--duration":
				durationSeconds = Integer.parseInt(args[++i]);
				break;
			case "--interval":
				sampleInterval = Integer.parseInt(args[++i]);
				break;
			case "--difficulty":
				difficulty = Integer.parseInt(args[++i]);
				break;
			case "--timeout":
				timeoutSeconds = Long.parseLong(args[++i]);
				break;
			case "--wc3-exe":
				wc3Exe = Paths.get(args[++i]);
				break;
			case "--wc3-legacy":
				legacyWc3 = true;
				break;
			case "--custom-map-data":
				customMapDataDir = Paths.get(args[++i]);
				break;
			case "--template-map":
				templateMap = Paths.get(args[++i]);
				break;
			case "--campaign-dir":
				campaignDir = Paths.get(args[++i]);
				break;
			case "--assets-dir":
				assetsDir = Paths.get(args[++i]);
				break;
			case "--ini":
				iniFile = Paths.get(args[++i]);
				break;
			case "--work-dir":
				workDir = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--baseline-dir":
				baselineDir = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			case "--save-baselines":
				saveBaselines = true;
				break;
			case "--no-save-baselines":
				saveBaselines = false;
				break;
			case "--driver-jass":
				driverJassFile = Paths.get(args[++i]);
				break;
			case "--report":
				reportFile = Paths.get(args[++i]).toAbsolutePath().normalize();
				break;
			default:
				throw new IllegalArgumentException("Unknown argument: " + args[i]);
			}
		}

		Files.createDirectories(workDir);
		Files.createDirectories(baselineDir);

		final List<TestCase> cases = new ArrayList<>();
		if ("micro".equals(suite)) {
			final Map<String, MicroTestSpec> all = MicroTestGenerator.allSpecs();
			for (final MicroTestSpec spec : all.values()) {
				if ((filter != null) && !matchesFilter(spec.name, filter)) {
					continue;
				}
				final Path outMap = workDir.resolve("maps")
						.resolve("parity_" + spec.name + spec.mapExtension(templateMap));
				MicroTestGenerator.materializeMap(spec, templateMap, outMap);
				final TestCase tc = new TestCase(spec.name, spec.description, outMap, spec.traceFilename);
				tc.timeoutSeconds = spec.timeoutSeconds;
				cases.add(tc);
			}
		}
		else if ("campaign".equals(suite)) {
			final String extraDriver = (driverJassFile != null)
					? Files.readString(driverJassFile, StandardCharsets.UTF_8)
					: null;
			for (final Path srcMap : resolveCampaignMaps(campaignDir, campaignMapArg)) {
				final String baseName = stripExtension(srcMap.getFileName().toString());
				final String ext = getExtension(srcMap.getFileName().toString());
				final String traceFile = "parity_camp_" + baseName + ".txt";
				final Path outMap = workDir.resolve("maps").resolve("parity_camp_" + baseName + ext);
				final TestCase tc = new TestCase("campaign:" + baseName,
						"Instrumented campaign differential run (" + durationSeconds + "s)", outMap, traceFile);
				try {
					CampaignInstrumenter.instrumentCampaignMap(srcMap, outMap,
							new CampaignInstrumenter.Options(traceFile, durationSeconds, sampleInterval, difficulty,
									extraDriver));
				}
				catch (final IOException | RuntimeException e) {
					tc.setupError = "instrumenting " + srcMap.getFileName() + " failed: " + e;
				}
				cases.add(tc);
			}
		}
		else {
			throw new IllegalArgumentException("Unknown --suite: " + suite + " (expected micro|campaign)");
		}

		if (cases.isEmpty()) {
			System.err.println("No parity test cases matched.");
			System.exit(2);
		}

		System.out.println("===============================================================================");
		System.out.println("  OPENWCIII DIFFERENTIAL PARITY SUITE (suite=" + suite + ", mode=" + mode + ")");
		System.out.println("  Retail WC3 : " + wc3Exe);
		System.out.println("  OpenWCIII  : " + iniFile);
		System.out.println("  Cases      : " + cases.size());
		System.out.println("===============================================================================");

		final StringBuilder report = new StringBuilder();
		int passedCount = 0;
		int failedCount = 0;

		for (final TestCase tc : cases) {
			System.out.println("\n--- [" + tc.name + "] " + tc.description + " ---");
			System.out.println("Map: " + tc.mapFile);

			if (tc.setupError != null) {
				System.err.println("ERROR: " + tc.setupError);
				report.append("ERROR [").append(tc.name).append("] ").append(tc.setupError).append('\n');
				failedCount++;
				continue;
			}

			final Path baselineTraceFile = baselineDir.resolve(tc.traceFilename);
			final long caseTimeout = Math.max(timeoutSeconds, tc.timeoutSeconds);
			ParityTrace retailTrace = null;
			ParityTrace openTrace = null;

			if ("both".equals(mode) || "retail".equals(mode)) {
				final Path retailLog = workDir.resolve("logs").resolve(sanitize(tc.name) + "_retail.log");
				final RunResult res = EngineRunners.runRetailWc3(
						wc3Exe, tc.mapFile, tc.traceFilename, customMapDataDir, retailLog, caseTimeout,
						legacyWc3, "campaign".equals(suite));
				if (res.error != null) {
					System.err.println("ERROR (Retail WC3): " + res.error);
					report.append("ERROR [").append(tc.name).append("] Retail WC3: ").append(res.error).append('\n');
					failedCount++;
					continue;
				}
				System.out.println("Retail WC3 finished in " + res.elapsedMs + " ms -> " + res.traceFile);
				if (saveBaselines) {
					Files.copy(res.traceFile, baselineTraceFile, StandardCopyOption.REPLACE_EXISTING);
				}
				retailTrace = TraceParser.parseFile(res.traceFile);
			}
			else if ("openwciii".equals(mode)) {
				if (!Files.isRegularFile(baselineTraceFile)) {
					final String err = "Missing retail baseline trace: " + baselineTraceFile
							+ " (run with --mode both or --mode retail first)";
					System.err.println("ERROR: " + err);
					report.append("ERROR [").append(tc.name).append("] ").append(err).append('\n');
					failedCount++;
					continue;
				}
				retailTrace = TraceParser.parseFile(baselineTraceFile);
			}

			if ("both".equals(mode) || "openwciii".equals(mode) || "dump".equals(mode)) {
				final Path preloadOut = workDir.resolve("openwciii-traces");
				final Path isoHome = workDir.resolve("openwciii-home-" + sanitize(tc.name));
				final Path openLog = workDir.resolve("logs").resolve(sanitize(tc.name) + "_openwciii.log");
				final RunResult res = EngineRunners.runOpenWciii(
						assetsDir, iniFile, tc.mapFile, tc.traceFilename, preloadOut, isoHome, openLog, caseTimeout);
				if (res.error != null) {
					System.err.println("ERROR (OpenWCIII): " + res.error);
					report.append("ERROR [").append(tc.name).append("] OpenWCIII: ").append(res.error).append('\n');
					failedCount++;
					continue;
				}
				System.out.println("OpenWCIII finished in " + res.elapsedMs + " ms -> " + res.traceFile);
				openTrace = TraceParser.parseFile(res.traceFile);
			}

			if ("retail".equals(mode)) {
				final String line = (saveBaselines ? "RECORDED [" : "TRACED (baseline not saved) [") + tc.name + "] "
						+ (retailTrace != null ? retailTrace.totalAssertions() : 0)
						+ " assertions -> " + (saveBaselines ? baselineTraceFile : retailTrace == null ? "-" : "retail trace");
				System.out.println(line);
				report.append(line).append('\n');
				passedCount++;
				continue;
			}

			if ("dump".equals(mode)) {
				final boolean ok = (openTrace != null) && openTrace.complete && (openTrace.totalAssertions() > 0);
				final StringBuilder dump = new StringBuilder();
				dump.append(ok ? "DUMP_OK" : "DUMP_FAIL")
						.append(" [").append(tc.name).append("] ")
						.append(openTrace != null ? openTrace.totalAssertions() : 0)
						.append(" assertions (complete=").append(openTrace != null && openTrace.complete).append(')');
				if (openTrace != null) {
					for (final String raw : openTrace.rawLines) {
						dump.append("\n  ").append(raw);
					}
				}
				System.out.println(dump);
				report.append(dump).append('\n');
				if (ok) {
					passedCount++;
				}
				else {
					failedCount++;
				}
				continue;
			}

			final DiffResult diff = TraceDiffer.diff(tc.name, retailTrace, openTrace);
			final String formatted = diff.formatReport();
			System.out.println(formatted);
			report.append(formatted).append('\n');
			if (diff.passed()) {
				passedCount++;
			}
			else {
				failedCount++;
			}
		}

		final String summary = String.format(
				"\n===============================================================================\n"
						+ "SUMMARY: %d passed, %d failed (total %d)\n"
						+ "Report : %s\n"
						+ "===============================================================================\n",
				passedCount, failedCount, cases.size(), reportFile);
		System.out.print(summary);
		report.append(summary);
		if (reportFile.getParent() != null) {
			Files.createDirectories(reportFile.getParent());
		}
		Files.writeString(reportFile, report.toString(), StandardCharsets.UTF_8);

		if (failedCount > 0) {
			System.exit(1);
		}
	}

	private static final class TestCase {
		final String name;
		final String description;
		final Path mapFile;
		final String traceFilename;
		int timeoutSeconds;
		String setupError;

		TestCase(final String name, final String description, final Path mapFile, final String traceFilename) {
			this.name = name;
			this.description = description;
			this.mapFile = mapFile;
			this.traceFilename = traceFilename;
		}
	}

	/**
	 * {@code --map}: a comma-separated list of map files, or of globs matched against the map paths under the
	 * campaign directory with forward slashes ({@code human0*}, {@code frozenthrone/*}, {@code *interlude*});
	 * {@code all} is every {@code .w3m}/{@code .w3x} there. A glob without a slash also matches by file name.
	 */
	private static List<Path> resolveCampaignMaps(final Path campaignDir, final String mapArg) throws IOException {
		final List<Path> all = new ArrayList<>();
		if (Files.isDirectory(campaignDir)) {
			try (java.util.stream.Stream<Path> s = Files.walk(campaignDir)) {
				s.filter(Files::isRegularFile).filter(p -> {
					final String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
					return n.endsWith(".w3m") || n.endsWith(".w3x");
				}).sorted().forEach(all::add);
			}
		}
		final java.util.LinkedHashSet<Path> picked = new java.util.LinkedHashSet<>();
		for (final String raw : mapArg.split(",")) {
			final String part = raw.trim();
			if (part.isEmpty()) {
				continue;
			}
			final Path direct = Paths.get(part);
			if (Files.isRegularFile(direct)) {
				picked.add(direct.toAbsolutePath().normalize());
				continue;
			}
			if (Files.isRegularFile(campaignDir.resolve(part))) {
				picked.add(campaignDir.resolve(part).toAbsolutePath().normalize());
				continue;
			}
			final String glob = "all".equalsIgnoreCase(part) ? "**" : part.replace('\\', '/');
			final java.nio.file.PathMatcher matcher = java.nio.file.FileSystems.getDefault()
					.getPathMatcher("glob:" + glob.toLowerCase(Locale.ROOT));
			boolean any = false;
			for (final Path p : all) {
				final String rel = campaignDir.relativize(p).toString().replace('\\', '/').toLowerCase(Locale.ROOT);
				final String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
				if (matcher.matches(Paths.get(rel)) || (!glob.contains("/") && matcher.matches(Paths.get(name)))
						|| "**".equals(glob)) {
					picked.add(p.toAbsolutePath().normalize());
					any = true;
				}
			}
			if (!any) {
				throw new IOException("Campaign map not found: " + part + " (under " + campaignDir + ")");
			}
		}
		return new ArrayList<>(picked);
	}

	private static Path defaultCampaignDir() {
		final Path[] candidates = {
				Paths.get("C:\\VSCode_projects\\warsmash\\wc3data\\war3.w3mod\\campaign"),
				Paths.get("..\\wc3data\\war3.w3mod\\campaign"),
				Paths.get("wc3data\\war3.w3mod\\campaign")
		};
		for (final Path p : candidates) {
			if (Files.isDirectory(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0];
	}

	private static Path defaultAssetsDir() {
		final Path[] candidates = {
				Paths.get("core", "assets"),
				Paths.get("OpenWCIII-nx", "core", "assets")
		};
		for (final Path p : candidates) {
			if (Files.isDirectory(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0].toAbsolutePath().normalize();
	}

	private static Path defaultIniFile() {
		final Path[] candidates = {
				Paths.get("switch2", "config", "openwciii-pc131.ini"),
				Paths.get("OpenWCIII-nx", "switch2", "config", "openwciii-pc131.ini")
		};
		for (final Path p : candidates) {
			if (Files.isRegularFile(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0].toAbsolutePath().normalize();
	}

	private static String stripExtension(final String name) {
		final int dot = name.lastIndexOf('.');
		return dot > 0 ? name.substring(0, dot) : name;
	}

	private static String getExtension(final String name) {
		final int dot = name.lastIndexOf('.');
		return dot > 0 ? name.substring(dot) : ".w3m";
	}

	private static String sanitize(final String name) {
		return name.replaceAll("[^A-Za-z0-9._-]", "_");
	}

	/** A comma-separated list of name fragments; a suite runs when its name contains any of them. */
	private static boolean matchesFilter(final String name, final String filter) {
		for (final String part : filter.split(",")) {
			if (!part.isBlank() && name.contains(part.trim())) {
				return true;
			}
		}
		return false;
	}
}
