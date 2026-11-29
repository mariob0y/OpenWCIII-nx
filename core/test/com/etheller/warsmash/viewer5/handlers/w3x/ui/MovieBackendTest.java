package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.etheller.warsmash.datasources.FolderDataSource;

/** warsmash-nx: MovieBackend finds the movie and, for 1.30+ data, its separate soundtrack. */
class MovieBackendTest {
	@TempDir
	Path data;

	@Test
	void soundtrackIsTheLocaleMp3BesideTheMovie() {
		final List<String> paths = MoviePlayer.soundtrackPaths("introx.avi");
		assertEquals("Movies\\audio\\introx.mp3", paths.get(0));
		assertTrue(paths.contains("Movies\\audio\\introx.wav"));
		assertTrue(MoviePlayer.soundtrackPaths("").isEmpty());
	}

	@Test
	void opensTheMovieWithItsSoundtrack() throws IOException {
		Files.createDirectories(this.data.resolve("movies/audio"));
		Files.write(this.data.resolve("movies/introx.avi"), new byte[] { 1 });
		Files.write(this.data.resolve("movies/audio/introx.mp3"), new byte[] { 2 });
		final List<File[]> opened = new ArrayList<>();
		final MovieBackend previous = MovieBackend.get();
		MovieBackend.set(new MovieBackend() {
			@Override
			protected Movie open(final File video, final File soundtrack) {
				opened.add(new File[] { video, soundtrack });
				return new Movie(null, null, video);
			}
		});
		try {
			MovieBackend.open(new FolderDataSource(this.data), "IntroX");
		}
		finally {
			MovieBackend.set(previous);
		}
		assertEquals(1, opened.size());
		assertEquals("introx.avi", opened.get(0)[0].getName().toLowerCase());
		assertEquals("introx.mp3", opened.get(0)[1].getName().toLowerCase());
	}

	@Test
	void aClassicMovieHasNoSeparateSoundtrack() throws IOException {
		Files.createDirectories(this.data.resolve("movies"));
		Files.write(this.data.resolve("movies/humanop.avi"), new byte[] { 1 });
		final File[] soundtrack = { new File("unset") };
		final MovieBackend previous = MovieBackend.get();
		MovieBackend.set(new MovieBackend() {
			@Override
			protected Movie open(final File video, final File track) {
				soundtrack[0] = track;
				return new Movie(null, null, video);
			}
		});
		try {
			MovieBackend.open(new FolderDataSource(this.data), "Movies\\HumanOp.avi");
		}
		finally {
			MovieBackend.set(previous);
		}
		assertNull(soundtrack[0]);
	}

	@Test
	void aMissingMovieSaysSo() {
		final IOException error = assertThrows(IOException.class,
				() -> MovieBackend.open(new FolderDataSource(this.data), "NoSuchMovie"));
		assertTrue(error.getMessage().contains("NoSuchMovie"));
	}
}
