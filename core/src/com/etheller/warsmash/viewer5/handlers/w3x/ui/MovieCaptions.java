package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.etheller.warsmash.datasources.DataSource;

/**
 * warsmash-nx: a movie's captions. Warcraft III 1.30+ (CASC) keeps them as SubRip files beside the
 * soundtrack in the locale's folder ({@code Movies\IntroX.avi} -> {@code Movies\captions\IntroX.srt},
 * UTF-8 with a BOM, CRLF lines); only enUS ships them. Free of LibGDX types; the callers ({@link MeleeUI},
 * {@link CampaignMovieScreen}) draw {@link #textAt} with {@link MovieCaptionOverlay}.
 */
public final class MovieCaptions {
	private static final Pattern TIMING = Pattern.compile(
			"(\\d+):(\\d{1,2}):(\\d{1,2})[,.](\\d{1,3})\\s*-->\\s*(\\d+):(\\d{1,2}):(\\d{1,2})[,.](\\d{1,3})");
	/** Markup a caption may carry: HTML-ish tags (<i>, <font ...>) and ASS overrides ({\an8}). */
	private static final Pattern MARKUP = Pattern.compile("<[^>]*>|\\{\\\\[^}]*\\}");

	private final double[] starts;
	private final double[] ends;
	private final String[] texts;

	private MovieCaptions(final List<double[]> times, final List<String> texts) {
		final int count = texts.size();
		this.starts = new double[count];
		this.ends = new double[count];
		this.texts = new String[count];
		for (int i = 0; i < count; i++) {
			this.starts[i] = times.get(i)[0];
			this.ends[i] = times.get(i)[1];
			this.texts[i] = texts.get(i);
		}
	}

	/**
	 * Where 1.30+ data keeps a movie's captions, for the movie file's name (IntroX.avi ->
	 * Movies\captions\IntroX.srt).
	 */
	public static List<String> captionPaths(final String movieFileName) {
		final List<String> candidates = new ArrayList<>();
		if ((movieFileName == null) || movieFileName.isEmpty()) {
			return candidates;
		}
		final int dot = movieFileName.lastIndexOf('.');
		final String base = dot >= 0 ? movieFileName.substring(0, dot) : movieFileName;
		candidates.add("Movies\\captions\\" + base + ".srt");
		return candidates;
	}

	/** The movie's captions, or null when the data has none (classic data, or a locale without them). */
	public static MovieCaptions load(final DataSource source, final String movieFileName) {
		for (final String path : captionPaths(movieFileName)) {
			try {
				if (!source.has(path)) {
					continue;
				}
				final InputStream stream = source.getResourceAsStream(path);
				if (stream == null) {
					continue;
				}
				final MovieCaptions captions;
				try {
					captions = parse(new String(readAll(stream), StandardCharsets.UTF_8));
				}
				finally {
					stream.close();
				}
				return captions.size() > 0 ? captions : null;
			}
			catch (final IOException | RuntimeException e) {
				System.err.println("Movie captions " + path + " could not be read: " + e.getMessage());
			}
		}
		return null;
	}

	/** Parses SubRip text; cues without a readable timing line are skipped. */
	public static MovieCaptions parse(final String srt) {
		final List<double[]> times = new ArrayList<>();
		final List<String> texts = new ArrayList<>();
		String text = srt;
		if (!text.isEmpty() && (text.charAt(0) == '﻿')) {
			text = text.substring(1);
		}
		final String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
		int i = 0;
		while (i < lines.length) {
			final Matcher timing = TIMING.matcher(lines[i]);
			if (!timing.find()) {
				i++; // a cue number, or a stray line
				continue;
			}
			final double start = seconds(timing, 1);
			final double end = seconds(timing, 5);
			final StringBuilder cue = new StringBuilder();
			i++;
			while ((i < lines.length) && !lines[i].trim().isEmpty()) {
				final String line = MARKUP.matcher(lines[i]).replaceAll("").trim();
				if (!line.isEmpty()) {
					if (cue.length() > 0) {
						cue.append('\n');
					}
					cue.append(line);
				}
				i++;
			}
			if ((cue.length() > 0) && (end > start)) {
				times.add(new double[] { start, end });
				texts.add(cue.toString());
			}
		}
		sortByStart(times, texts);
		return new MovieCaptions(times, texts);
	}

	private static double seconds(final Matcher timing, final int group) {
		final String millis = timing.group(group + 3);
		double fraction = Integer.parseInt(millis);
		for (int digits = millis.length(); digits < 3; digits++) {
			fraction *= 10; // "1,5" is 1.500 s
		}
		return (Integer.parseInt(timing.group(group)) * 3600) + (Integer.parseInt(timing.group(group + 1)) * 60)
				+ Integer.parseInt(timing.group(group + 2)) + (fraction / 1000.0);
	}

	/** Insertion sort: SubRip files are nearly always in order already. */
	private static void sortByStart(final List<double[]> times, final List<String> texts) {
		for (int i = 1; i < times.size(); i++) {
			for (int j = i; (j > 0) && (times.get(j - 1)[0] > times.get(j)[0]); j--) {
				final double[] time = times.get(j);
				times.set(j, times.get(j - 1));
				times.set(j - 1, time);
				final String cue = texts.get(j);
				texts.set(j, texts.get(j - 1));
				texts.set(j - 1, cue);
			}
		}
	}

	private static byte[] readAll(final InputStream stream) throws IOException {
		final ByteArrayOutputStream out = new ByteArrayOutputStream();
		final byte[] buffer = new byte[4096];
		int read;
		while ((read = stream.read(buffer)) != -1) {
			out.write(buffer, 0, read);
		}
		return out.toByteArray();
	}

	public int size() {
		return this.texts.length;
	}

	/**
	 * The caption showing at {@code seconds} into the movie (lines joined by '\n'), or null between cues.
	 * Overlapping cues show the one that started last.
	 */
	public String textAt(final double seconds) {
		// the last cue starting at or before the time
		int low = 0;
		int high = this.starts.length - 1;
		int found = -1;
		while (low <= high) {
			final int mid = (low + high) >>> 1;
			if (this.starts[mid] <= seconds) {
				found = mid;
				low = mid + 1;
			}
			else {
				high = mid - 1;
			}
		}
		for (int i = found; i >= 0; i--) {
			if (seconds < this.ends[i]) {
				return this.texts[i];
			}
			if ((found - i) >= 4) {
				break; // overlaps reach back a cue or two at most
			}
		}
		return null;
	}
}
