package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.etheller.warsmash.datasources.FolderDataSource;

/** warsmash-nx: the 1.30+ data's SubRip captions, parsed and found beside the movie. */
class MovieCaptionsTest {
	/** The start of 1.31's enUS IntroX.srt, as stored: UTF-8 with a BOM, CRLF lines. */
	private static final String INTRO = "﻿1\r\n00:00:10,230 --> 00:00:13,110\r\nBetrayer\r\n\r\n"
			+ "2\r\n00:00:15,030 --> 00:00:20,000\r\nIn truth, it was I who was betrayed.\r\n\r\n"
			+ "9\r\n00:02:55,020 --> 00:02:57,150\r\nUpon all those \r\n\r\n";

	@TempDir
	Path data;

	@Test
	void showsEachCueBetweenItsTimes() {
		final MovieCaptions captions = MovieCaptions.parse(INTRO);
		assertEquals(3, captions.size());
		assertNull(captions.textAt(0));
		assertNull(captions.textAt(10.2));
		assertEquals("Betrayer", captions.textAt(10.23));
		assertEquals("Betrayer", captions.textAt(13.0));
		assertNull(captions.textAt(13.11));
		assertEquals("In truth, it was I who was betrayed.", captions.textAt(17));
		assertEquals("Upon all those", captions.textAt(176), "trailing spaces trimmed");
		assertNull(captions.textAt(200));
	}

	@Test
	void keepsLineBreaksAndDropsMarkup() {
		final MovieCaptions captions = MovieCaptions.parse(
				"1\n00:00:01,000 --> 00:00:02,500\n<i>First</i> line\n{\\an8}second line\n\n"
						+ "2\n00:00:03.5 --> 00:00:04.000\nshort millis\n");
		assertEquals("First line\nsecond line", captions.textAt(1.5));
		assertNull(captions.textAt(3.4));
		assertEquals("short millis", captions.textAt(3.5));
	}

	@Test
	void overlappingAndUnorderedCuesShowTheLatestStart() {
		final MovieCaptions captions = MovieCaptions.parse("2\n00:00:05,000 --> 00:00:06,000\nlater\n\n"
				+ "1\n00:00:01,000 --> 00:00:10,000\nlong\n\nbroken\nnot a timing line\n");
		assertEquals(2, captions.size());
		assertEquals("long", captions.textAt(2));
		assertEquals("later", captions.textAt(5.5));
		assertEquals("long", captions.textAt(7));
	}

	@Test
	void foundBesideTheMovie() throws IOException {
		Files.createDirectories(this.data.resolve("movies/captions"));
		Files.write(this.data.resolve("movies/introx.avi"), new byte[] { 1 });
		Files.write(this.data.resolve("movies/captions/introx.srt"), INTRO.getBytes(StandardCharsets.UTF_8));
		final MovieBackend previous = MovieBackend.get();
		MovieBackend.set(new MovieBackend() {
			@Override
			protected Movie open(final File video, final File soundtrack) {
				return new Movie(null, null, video);
			}
		});
		final MovieBackend.Movie movie;
		try {
			movie = MovieBackend.open(new FolderDataSource(this.data), "IntroX");
		}
		finally {
			MovieBackend.set(previous);
		}
		assertNotNull(movie.captions);
		assertEquals("Betrayer", movie.captions.textAt(11));
		assertEquals("Movies\\captions\\IntroX.srt", MovieCaptions.captionPaths("IntroX.avi").get(0));
	}

	@Test
	void noCaptionsFileMeansNone() throws IOException {
		Files.createDirectories(this.data.resolve("movies"));
		Files.write(this.data.resolve("movies/humanop.avi"), new byte[] { 1 });
		assertNull(MovieCaptions.load(new FolderDataSource(this.data), "humanop.avi"));
		assertEquals(0, MovieCaptions.parse("").size());
	}
}
