package com.etheller.warsmash.desktop.tools.parity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses {@code PreloadGenEnd} trace files emitted by either retail Warcraft III
 * 1.31.1 or OpenWCIII into a canonical {@link ParityTrace}.
 */
public final class TraceParser {
	public static final String DONE_MARKER = "PARITY_TRACE_DONE";

	private static final Pattern PRELOAD_CALL = Pattern.compile(
			"^\\s*call\\s+Preload\\s*\\(\\s*\"(.*)\"\\s*\\)\\s*$");

	private TraceParser() {
	}

	public static final class ApproxValue {
		public final double value;
		public final double tolerance;
		public final String raw;

		public ApproxValue(final double value, final double tolerance, final String raw) {
			this.value = value;
			this.tolerance = tolerance;
			this.raw = raw;
		}
	}

	public static final class ParityTrace {
		public final Map<String, String> meta = new LinkedHashMap<>();
		public final Map<String, String> exact = new LinkedHashMap<>();
		public final Map<String, ApproxValue> approx = new LinkedHashMap<>();
		public final List<String> events = new ArrayList<>();
		public final List<String> rawLines = new ArrayList<>();
		public boolean complete = false;

		public int totalAssertions() {
			return this.exact.size() + this.approx.size() + this.events.size();
		}
	}

	public static ParityTrace parseFile(final Path file) throws IOException {
		final List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
		return parseLines(lines);
	}

	public static ParityTrace parseLines(final List<String> fileLines) {
		final ParityTrace trace = new ParityTrace();
		for (final String raw : fileLines) {
			final Matcher matcher = PRELOAD_CALL.matcher(raw);
			if (!matcher.matches()) {
				continue;
			}
			final String payload = unescapeJassString(matcher.group(1));
			trace.rawLines.add(payload);
			if (DONE_MARKER.equals(payload)) {
				trace.complete = true;
				continue;
			}
			final String[] parts = payload.split("\\|", -1);
			if (parts.length == 0) {
				continue;
			}
			final String kind = parts[0];
			if ("META".equals(kind) && (parts.length >= 3)) {
				trace.meta.put(parts[1], parts[2]);
			}
			else if ("EQ".equals(kind) && (parts.length >= 3)) {
				trace.exact.put(parts[1], parts[2]);
			}
			else if ("APPROX".equals(kind) && (parts.length >= 4)) {
				try {
					final double val = Double.parseDouble(parts[2].trim());
					final double tol = Double.parseDouble(parts[3].trim());
					trace.approx.put(parts[1], new ApproxValue(val, tol, parts[2]));
				}
				catch (final NumberFormatException ignored) {
					trace.exact.put(parts[1], parts[2]);
				}
			}
			else if ("EVENT".equals(kind) && (parts.length >= 2)) {
				final StringBuilder sb = new StringBuilder();
				for (int i = 1; i < parts.length; i++) {
					if (i > 1) {
						sb.append('|');
					}
					sb.append(parts[i]);
				}
				trace.events.add(sb.toString());
			}
			else if ("SNAP".equals(kind) && (parts.length >= 5)) {
				final String key = "t" + parts[1] + "." + parts[2];
				final double tol = parseDoubleOrZero(parts[4]);
				if (tol > 0.0) {
					try {
						final double val = Double.parseDouble(parts[3].trim());
						trace.approx.put(key, new ApproxValue(val, tol, parts[3]));
					}
					catch (final NumberFormatException ignored) {
						trace.exact.put(key, parts[3]);
					}
				}
				else {
					trace.exact.put(key, parts[3]);
				}
			}
		}
		return trace;
	}

	public static boolean fileContainsDoneMarker(final Path file) {
		if (!Files.isRegularFile(file)) {
			return false;
		}
		try {
			final String content = Files.readString(file, StandardCharsets.UTF_8);
			return content.contains(DONE_MARKER);
		}
		catch (final IOException e) {
			return false;
		}
	}

	public static List<String> extractPayloads(final List<String> fileLines) {
		return Collections.unmodifiableList(parseLines(fileLines).rawLines);
	}

	private static String unescapeJassString(final String s) {
		final StringBuilder out = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			final char c = s.charAt(i);
			if ((c == '\\') && ((i + 1) < s.length())) {
				final char next = s.charAt(i + 1);
				if ((next == '\\') || (next == '"')) {
					out.append(next);
					i++;
					continue;
				}
			}
			out.append(c);
		}
		return out.toString();
	}

	private static double parseDoubleOrZero(final String s) {
		try {
			return Double.parseDouble(s.trim());
		}
		catch (final NumberFormatException e) {
			return 0.0;
		}
	}
}
