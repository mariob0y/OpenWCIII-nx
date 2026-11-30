package com.etheller.warsmash.desktop.tools.parity;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.etheller.warsmash.parsers.jass.PreloadGenBuffer;

/**
 * Process runners for launching the identical map in retail Warcraft III 1.31.1
 * and in OpenWCIII, waiting for the {@code PreloadGenEnd} trace output file,
 * and terminating cleanly.
 */
public final class EngineRunners {
	private EngineRunners() {
	}

	public static final class RunResult {
		public final Path traceFile;
		public final Path logFile;
		public final long elapsedMs;
		public final boolean timedOut;
		public final String error;

		public RunResult(
				final Path traceFile,
				final Path logFile,
				final long elapsedMs,
				final boolean timedOut,
				final String error) {
			this.traceFile = traceFile;
			this.logFile = logFile;
			this.elapsedMs = elapsedMs;
			this.timedOut = timedOut;
			this.error = error;
		}
	}

	public static Path defaultRetailWc3Exe() {
		final Path[] candidates = {
				Paths.get("C:\\VSCode_projects\\warsmash\\Warcraft III\\x86_64\\Warcraft III.exe"),
				Paths.get("..\\Warcraft III\\x86_64\\Warcraft III.exe"),
				Paths.get("Warcraft III\\x86_64\\Warcraft III.exe")
		};
		for (final Path p : candidates) {
			if (Files.isRegularFile(p)) {
				return p.toAbsolutePath().normalize();
			}
		}
		return candidates[0];
	}

	public static Path defaultRetailCustomMapDataDir() {
		final String userHome = System.getProperty("user.home", ".");
		return Paths.get(userHome, "Documents", "Warcraft III", "CustomMapData");
	}

	/** Retail's sound options (1.26–1.31 read them from here, not from War3Preferences.txt). */
	static final String RETAIL_SOUND_KEY = "HKCU\\Software\\Blizzard Entertainment\\Warcraft III\\Sound";
	/** Every switch and volume under {@link #RETAIL_SOUND_KEY}; all set to 0 before each launch. */
	static final String[] RETAIL_SOUND_VALUES = {
			"music", "musicvolume", "sfx", "sfxvolume", "ambient", "movement", "unit", "environmental", "positional"
	};

	/**
	 * Turns all of retail's sound off (music, effects, voices, ambience, volumes 0) in the registry.
	 *
	 * @return null when done, else why it failed (the caller then does not launch)
	 */
	static String muteRetailWc3() throws IOException, InterruptedException {
		for (final String value : RETAIL_SOUND_VALUES) {
			final Process p = new ProcessBuilder("reg", "add", RETAIL_SOUND_KEY, "/v", value, "/t", "REG_DWORD",
					"/d", "0", "/f").redirectErrorStream(true).start();
			p.getInputStream().readAllBytes();
			if (!p.waitFor(30, TimeUnit.SECONDS) || p.exitValue() != 0) {
				p.destroyForcibly();
				return "could not set " + RETAIL_SOUND_KEY + "\\" + value + " to 0";
			}
		}
		return null;
	}

	/**
	 * Runs a map in retail Warcraft III via {@code -loadfile}.
	 * For 1.31.1 uses {@code -launch -windowmode windowed -loadfile};
	 * for legacy 1.26–1.27 uses {@code -window -loadfile}.
	 */
	public static RunResult runRetailWc3(
			final Path wc3Exe,
			final Path mapFile,
			final String relativeTracePath,
			final Path customMapDataDir,
			final Path logFile,
			final long timeoutSeconds,
			final boolean legacyFlags,
			final boolean dismissLoadingScreen) throws IOException, InterruptedException {
		if (!Files.isRegularFile(wc3Exe)) {
			return new RunResult(null, logFile, 0L, false, "Retail Warcraft III executable not found: " + wc3Exe);
		}
		final Path expectedTrace = customMapDataDir.resolve(relativeTracePath);
		Files.deleteIfExists(expectedTrace);
		if (expectedTrace.getParent() != null) {
			Files.createDirectories(expectedTrace.getParent());
		}
		if (logFile.getParent() != null) {
			Files.createDirectories(logFile.getParent());
		}

		// Retail always runs muted: all sound off in the registry before every launch; no launch if that fails.
		final String muteError = muteRetailWc3();
		if (muteError != null) {
			return new RunResult(null, logFile, 0L, false, "Refusing to launch retail Warcraft III unmuted: " + muteError);
		}

		final List<String> cmd = new ArrayList<>();
		cmd.add(wc3Exe.toAbsolutePath().toString());
		if (legacyFlags) {
			cmd.add("-window");
		}
		else {
			cmd.add("-windowmode");
			cmd.add("windowed");
			cmd.add("-nowfpause");
		}
		cmd.add("-loadfile");
		cmd.add(mapFile.toAbsolutePath().toString());

		final ProcessBuilder pb = new ProcessBuilder(cmd);
		pb.directory(wc3Exe.getParent().toFile());
		pb.redirectErrorStream(true);
		pb.redirectOutput(logFile.toFile());

		// keep retail from holding the user's mouse: it gets no focus during the run (see retail-cursor-guard.ps1)
		final Process cursorGuard = startRetailCursorGuard();
		final long startNanos = System.nanoTime();
		final Process process;
		try {
			process = pb.start();
		}
		catch (final IOException e) {
			if (cursorGuard != null) {
				cursorGuard.destroyForcibly();
			}
			throw e;
		}
		boolean completed = false;
		int dismissSent = 0;
		try {
			final long deadlineNanos = startNanos + TimeUnit.SECONDS.toNanos(timeoutSeconds);
			while (System.nanoTime() < deadlineNanos) {
				if (TraceParser.fileContainsDoneMarker(expectedTrace)) {
					completed = true;
					// Allow a brief moment for final OS flush before stopping WC3.
					Thread.sleep(250);
					break;
				}
				if (dismissLoadingScreen && isWindows() && (dismissSent < 3)) {
					final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
					final long nextAtMs = 4000L + (dismissSent * 2000L);
					if (elapsedMs >= nextAtMs) {
						dismissSent++;
						sendSpaceToWc3Window();
					}
				}
				if (!process.isAlive()) {
					// Give filesystem one last check after process exit.
					if (TraceParser.fileContainsDoneMarker(expectedTrace)) {
						completed = true;
					}
					break;
				}
				Thread.sleep(150);
			}
		}
		finally {
			destroyTree(process);
			if (cursorGuard != null) {
				cursorGuard.destroyForcibly();
			}
		}
		final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
		if (!completed) {
			final String msg = Files.isRegularFile(expectedTrace)
					? "Retail WC3 trace incomplete (missing PARITY_TRACE_DONE) at " + expectedTrace
					: "Retail WC3 did not produce trace file within " + timeoutSeconds + "s: " + expectedTrace;
			return new RunResult(expectedTrace, logFile, elapsedMs, true, msg);
		}
		return new RunResult(expectedTrace, logFile, elapsedMs, false, null);
	}

	/**
	 * Starts {@code retail-cursor-guard.ps1} and waits until it has noted the user's foreground window, so retail
	 * can be launched without taking the mouse. Returns null (and the run goes ahead) if it can't be started.
	 */
	private static Process startRetailCursorGuard() {
		if (!isWindows()) {
			return null;
		}
		final String rel = "desktop/src/com/etheller/warsmash/desktop/tools/parity/retail-cursor-guard.ps1";
		Path script = null;
		for (final Path candidate : new Path[] { Paths.get(rel), Paths.get("OpenWCIII-nx").resolve(rel) }) {
			if (Files.isRegularFile(candidate)) {
				script = candidate.toAbsolutePath();
				break;
			}
		}
		if (script == null) {
			System.err.println("WARNING: retail-cursor-guard.ps1 not found; retail Warcraft III may hold the mouse");
			return null;
		}
		try {
			final Process guard = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
					"-ExecutionPolicy", "Bypass", "-File", script.toString()).redirectErrorStream(true).start();
			final java.util.concurrent.CompletableFuture<Boolean> ready = java.util.concurrent.CompletableFuture
					.supplyAsync(() -> {
						// not closed here: the guard keeps its stdout until it is killed
						final java.io.BufferedReader r = new java.io.BufferedReader(
								new java.io.InputStreamReader(guard.getInputStream(), StandardCharsets.UTF_8));
						try {
							String line;
							while ((line = r.readLine()) != null) {
								if ("READY".equals(line.trim())) {
									// keep draining so the guard never blocks on a full pipe
									final Thread drain = new Thread(() -> {
										try {
											while (r.readLine() != null) {
												// discard
											}
										}
										catch (final IOException ignored) {
										}
									}, "retail-cursor-guard-drain");
									drain.setDaemon(true);
									drain.start();
									return Boolean.TRUE;
								}
							}
						}
						catch (final IOException ignored) {
						}
						return Boolean.FALSE;
					});
			if (Boolean.TRUE.equals(ready.get(30, TimeUnit.SECONDS))) {
				return guard;
			}
			guard.destroyForcibly();
		}
		catch (final Exception e) {
			System.err.println("WARNING: retail cursor guard did not start: " + e);
		}
		return null;
	}

	private static void sendSpaceToWc3Window() {
		try {
			final String ps = "Add-Type -TypeDefinition @'\n"
					+ "using System;\n"
					+ "using System.Runtime.InteropServices;\n"
					+ "public class W3K {\n"
					+ "  [DllImport(\"user32.dll\")] public static extern IntPtr FindWindow(string c, string t);\n"
					+ "  [DllImport(\"user32.dll\")] public static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);\n"
					+ "}\n"
					+ "'@\n"
					+ "$h = [W3K]::FindWindow('OsWindow', 'Warcraft III')\n"
					+ "if ($h -ne [IntPtr]::Zero) {\n"
					+ "  [W3K]::PostMessage($h, 0x0100, [IntPtr]0x20, [IntPtr]::Zero) | Out-Null\n"
					+ "  Start-Sleep -Milliseconds 40\n"
					+ "  [W3K]::PostMessage($h, 0x0101, [IntPtr]0x20, [IntPtr]::Zero) | Out-Null\n"
					+ "}\n";
			final String encoded = java.util.Base64.getEncoder()
					.encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
			final Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-EncodedCommand", encoded)
					.redirectErrorStream(true)
					.start();
			p.waitFor(5, TimeUnit.SECONDS);
		}
		catch (final Exception ignored) {
			// Best-effort helper for campaign "Press any key to continue" screen.
		}
	}

	/**
	 * Runs the exact same map in OpenWCIII ({@code DesktopLauncher}) with isolated
	 * {@code PreloadGenEnd} output directory and automatic exit on {@code PARITY_TRACE_DONE}.
	 */
	public static RunResult runOpenWciii(
			final Path assetsDir,
			final Path iniFile,
			final Path mapFile,
			final String relativeTracePath,
			final Path preloadOutDir,
			final Path isolatedHome,
			final Path logFile,
			final long timeoutSeconds) throws IOException, InterruptedException {
		final Path expectedTrace = preloadOutDir.resolve(relativeTracePath);
		Files.deleteIfExists(expectedTrace);
		Files.createDirectories(preloadOutDir);
		if (expectedTrace.getParent() != null) {
			Files.createDirectories(expectedTrace.getParent());
		}
		Files.createDirectories(isolatedHome.resolve(".warsmash"));
		Files.writeString(isolatedHome.resolve(".warsmash").resolve("options.properties"),
				"musicEnabled=false\nsoundEnabled=false\n", StandardCharsets.UTF_8);
		if (logFile.getParent() != null) {
			Files.createDirectories(logFile.getParent());
		}

		final String javaBin = Paths.get(System.getProperty("java.home"), "bin",
				isWindows() ? "java.exe" : "java").toString();
		final String classpath = System.getProperty("java.class.path");

		final List<String> cmd = new ArrayList<>();
		cmd.add(javaBin);
		cmd.add("-Xmx2048m");
		cmd.add("-Duser.home=" + isolatedHome.toAbsolutePath());
		cmd.add("-D" + PreloadGenBuffer.PRELOAD_GEN_DIR_PROP + "=" + preloadOutDir.toAbsolutePath());
		cmd.add("-D" + PreloadGenBuffer.EXIT_MARKER_PROP + "=" + TraceParser.DONE_MARKER);
		cmd.add("-cp");
		cmd.add(classpath);
		cmd.add("com.etheller.warsmash.desktop.DesktopLauncher");
		cmd.add("-profile");
		cmd.add("safe");
		cmd.add("-window");
		cmd.add("640");
		cmd.add("360");
		cmd.add("-fps");
		cmd.add("60");
		cmd.add("-novsync");
		cmd.add("-nolog");
		cmd.add("-mute"); // test runs are always silent (OpenAL listener gain 0: music, effects and voices)
		cmd.add("-ini");
		cmd.add(iniFile.toAbsolutePath().toString());
		cmd.add("-loadfile");
		cmd.add(mapFile.toAbsolutePath().toString());

		final ProcessBuilder pb = new ProcessBuilder(cmd);
		pb.directory(assetsDir.toFile());
		pb.redirectErrorStream(true);
		pb.redirectOutput(logFile.toFile());

		final long startNanos = System.nanoTime();
		final Process process = pb.start();
		boolean completed = false;
		try {
			final long deadlineNanos = startNanos + TimeUnit.SECONDS.toNanos(timeoutSeconds);
			while (System.nanoTime() < deadlineNanos) {
				if (TraceParser.fileContainsDoneMarker(expectedTrace)) {
					completed = true;
					process.waitFor(3, TimeUnit.SECONDS);
					break;
				}
				if (!process.isAlive()) {
					if (TraceParser.fileContainsDoneMarker(expectedTrace)) {
						completed = true;
					}
					break;
				}
				Thread.sleep(100);
			}
		}
		finally {
			destroyTree(process);
		}
		final long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
		if (!completed) {
			final String msg = Files.isRegularFile(expectedTrace)
					? "OpenWCIII trace incomplete (missing PARITY_TRACE_DONE) at " + expectedTrace
					: "OpenWCIII did not produce trace file within " + timeoutSeconds + "s: " + expectedTrace
							+ " (see log: " + logFile + ")";
			return new RunResult(expectedTrace, logFile, elapsedMs, true, msg);
		}
		return new RunResult(expectedTrace, logFile, elapsedMs, false, null);
	}

	private static void destroyTree(final Process process) {
		if (process == null) {
			return;
		}
		try {
			final ProcessHandle handle = process.toHandle();
			handle.descendants().forEach(ProcessHandle::destroy);
			process.destroy();
			if (!process.waitFor(2, TimeUnit.SECONDS)) {
				handle.descendants().forEach(ProcessHandle::destroyForcibly);
				process.destroyForcibly();
				process.waitFor(2, TimeUnit.SECONDS);
			}
		}
		catch (final InterruptedException e) {
			Thread.currentThread().interrupt();
			process.destroyForcibly();
		}
	}

	private static boolean isWindows() {
		return File.separatorChar == '\\';
	}
}
