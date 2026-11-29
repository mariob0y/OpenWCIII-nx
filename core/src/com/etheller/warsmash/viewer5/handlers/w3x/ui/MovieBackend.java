package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import java.io.File;
import java.io.IOException;

import com.etheller.warsmash.datasources.DataSource;

/**
 * warsmash-nx: who decodes a movie. The PC launches ffmpeg ({@link FfmpegMovieBackend}, the default);
 * the console decodes in-process (the launcher sets its own backend with {@link #set}). Callers
 * ({@link MeleeUI}, {@link CampaignMovieScreen}) see only {@link Video} and {@link Audio}.
 *
 * <p>
 * Warcraft III 1.30+ (CASC) stores each movie as a silent AVI (VP9 video) with its soundtrack beside it
 * in the locale's folder: {@code Movies\IntroX.avi} plays with {@code Movies\audio\IntroX.mp3}. Classic
 * (MPQ) movies carry their sound inside the AVI. {@link #open} finds both, and the captions
 * ({@code Movies\captions\IntroX.srt}, see {@link MovieCaptions}).
 */
public abstract class MovieBackend {
	/** The pictures: RGB888 frames, rows from the top, polled in order at {@link #getFps()}. */
	public interface Video {
		int getWidth();

		int getHeight();

		double getFps();

		double getDurationSeconds();

		/** The next frame, or null when none is decoded yet. */
		byte[] pollFrame();

		/** True once every frame has been polled. */
		boolean isFinished();

		void stop();
	}

	/** The sound, started with the first frame. */
	public interface Audio {
		void start();

		void stop();

		/**
		 * The soundtrack's position: seconds of sound played so far (handed to the output, less what is still
		 * queued there). The movie clock follows it (MovieClock).
		 */
		float getSubmittedSeconds();
	}

	/**
	 * An opened movie; {@code audio} is null for a silent one, {@code captions} null when the data has
	 * none.
	 */
	public static final class Movie {
		public final Video video;
		public final Audio audio;
		public final File file;
		public final MovieCaptions captions;

		public Movie(final Video video, final Audio audio, final File file) {
			this(video, audio, file, null);
		}

		public Movie(final Video video, final Audio audio, final File file, final MovieCaptions captions) {
			this.video = video;
			this.audio = audio;
			this.file = file;
			this.captions = captions;
		}
	}

	private static MovieBackend current = new FfmpegMovieBackend();

	public static void set(final MovieBackend backend) {
		current = backend;
	}

	public static MovieBackend get() {
		return current;
	}

	/**
	 * Opens the movie a PlayCinematic or menu path names. Throws with a message for the player when the
	 * file is missing or cannot be decoded.
	 */
	public static Movie open(final DataSource source, final String moviePath) throws IOException {
		final File video = find(source, MoviePlayer.candidatePaths(moviePath));
		if (video == null) {
			throw new IOException("The cinematic file is missing: " + moviePath);
		}
		final Movie movie = current.open(video, find(source, MoviePlayer.soundtrackPaths(video.getName())));
		return new Movie(movie.video, movie.audio, movie.file, MovieCaptions.load(source, video.getName()));
	}

	private static File find(final DataSource source, final Iterable<String> candidates) {
		for (final String candidate : candidates) {
			try {
				if (source.has(candidate)) {
					final File file = source.getFile(candidate);
					if ((file != null) && file.isFile()) {
						return file;
					}
				}
			}
			catch (final IOException e) {
				// try the next candidate
			}
		}
		return null;
	}

	/**
	 * Opens a movie file; {@code soundtrack} is the separate sound file of 1.30+ data, or null. The AVI's
	 * own sound, when it has some, comes first.
	 */
	protected abstract Movie open(File video, File soundtrack) throws IOException;
}
