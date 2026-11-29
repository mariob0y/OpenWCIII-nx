package wsnx.warsmash;

import java.io.File;
import java.io.IOException;

import com.etheller.warsmash.viewer5.handlers.w3x.ui.MovieBackend;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.OptionsSettingsStore;

/**
 * The console's movies: backend/native/nx_movie.cpp decodes the AVI in-process (libavcodec), and the
 * sound (1.30+'s separate MP3, or the classic AVI's own) plays on nx_audio's movie track, beside the
 * music. Installed by SwitchLauncher in place of the PC's ffmpeg backend.
 */
public final class NxMovieBackend extends MovieBackend {
	/*JNI
	#include "nx_movie.h"
	#include "nx_audio.h"
	#include <cstdlib>
	static const char *nxMovieError = "";
	*/

	public static void install() {
		MovieBackend.set(new NxMovieBackend());
	}

	@Override
	protected Movie open(final File video, final File soundtrack) throws IOException {
		final long movie = open0(video.getPath());
		if (movie == 0) {
			throw new IOException("The cinematic could not be decoded: " + video.getName() + " (" + lastError0() + ")");
		}
		final Picture picture = new Picture(movie, width0(movie), height0(movie), fps0(movie), duration0(movie));
		long track = embeddedTrack0(movie);
		if ((track == 0) && (soundtrack != null)) {
			track = fileTrack0(soundtrack.getPath());
			if (track == 0) {
				System.err.println("movie: the soundtrack " + soundtrack.getName() + " could not be read: " + lastError0());
			}
		}
		return new Movie(picture, track == 0 ? null : new Track(track), video);
	}

	/** The pictures, polled into one reused array (callers copy each before they poll the next). */
	private static final class Picture implements MovieBackend.Video {
		private long movie;
		private final int width;
		private final int height;
		private final double fps;
		private final double duration;
		private final byte[] frame;
		private boolean finished;

		Picture(final long movie, final int width, final int height, final double fps, final double duration) {
			this.movie = movie;
			this.width = width;
			this.height = height;
			this.fps = fps;
			this.duration = duration;
			this.frame = new byte[width * height * 3];
		}

		@Override
		public int getWidth() {
			return this.width;
		}

		@Override
		public int getHeight() {
			return this.height;
		}

		@Override
		public double getFps() {
			return this.fps;
		}

		@Override
		public double getDurationSeconds() {
			return this.duration;
		}

		// synchronized: the script's thread may stop the movie while the render thread polls it
		@Override
		public synchronized byte[] pollFrame() {
			if (this.movie == 0) {
				return null;
			}
			final int result = nextFrame0(this.movie, this.frame);
			if (result < 0) {
				this.finished = true;
			}
			return result > 0 ? this.frame : null;
		}

		@Override
		public synchronized boolean isFinished() {
			return this.finished || (this.movie == 0);
		}

		@Override
		public synchronized void stop() {
			if (this.movie != 0) {
				close0(this.movie);
				this.movie = 0;
			}
		}
	}

	/** The sound on nx_audio's movie track. */
	private static final class Track implements MovieBackend.Audio {
		private long track;
		private boolean started;

		Track(final long track) {
			this.track = track;
		}

		@Override
		public synchronized void start() {
			if ((this.track == 0) || this.started) {
				return;
			}
			this.started = true;
			trackVolume0(OptionsSettingsStore.get().getEffectiveSoundVolume() / 100f);
			trackPlay0(this.track);
		}

		@Override
		public synchronized void stop() {
			if (this.track != 0) {
				trackRelease0(this.track);
				this.track = 0;
			}
		}

		@Override
		public synchronized float getSubmittedSeconds() {
			return this.track == 0 ? 0 : (float) Math.max(0, trackSeconds0(this.track));
		}
	}

	private static native long open0(String path); /*
		// `path` arrives as a C string (Clearwing converts a native's String parameters)
		const char *error = nullptr;
		auto movie = nxmovie::open(path, &error);
		nxMovieError = error ? error : "";
		return (jlong) (intptr_t) movie;
	*/

	private static native String lastError0(); /*
		return (jobject) stringFromNative(ctx, nxMovieError);
	*/

	private static native int width0(long movie); /*
		return nxmovie::width((nxmovie::Movie *) (intptr_t) movie);
	*/

	private static native int height0(long movie); /*
		return nxmovie::height((nxmovie::Movie *) (intptr_t) movie);
	*/

	private static native double fps0(long movie); /*
		return nxmovie::fps((nxmovie::Movie *) (intptr_t) movie);
	*/

	private static native double duration0(long movie); /*
		return nxmovie::duration((nxmovie::Movie *) (intptr_t) movie);
	*/

	private static native int nextFrame0(long movie, byte[] frame); /*
		// `frame` is the array's own storage
		return nxmovie::nextFrame((nxmovie::Movie *) (intptr_t) movie, (uint8_t *) frame);
	*/

	private static native void close0(long movie); /*
		nxmovie::close((nxmovie::Movie *) (intptr_t) movie);
	*/

	/** The AVI's own sound as a movie track, or 0 when it has none. */
	private static native long embeddedTrack0(long movie); /*
		size_t size = 0;
		const uint8_t *data = nxmovie::embeddedAudio((nxmovie::Movie *) (intptr_t) movie, &size);
		if (!data)
			return 0;
		const char *error = nullptr;
		auto music = nxaudio::musicLoad(data, size, &error);
		nxMovieError = error ? error : "";
		return (jlong) (intptr_t) music;
	*/

	/** A separate sound file (MP3 or WAV) as a movie track, or 0. */
	private static native long fileTrack0(String path); /*
		uint8_t *data = nullptr;
		size_t size = 0;
		if (!nxmovie::readFile(path, &data, &size)) {
			nxMovieError = "cannot read the file";
			return 0;
		}
		const char *error = nullptr;
		auto music = nxaudio::musicLoad(data, size, &error); // keeps a copy
		free(data);
		nxMovieError = error ? error : "";
		return (jlong) (intptr_t) music;
	*/

	private static native void trackPlay0(long track); /*
		nxaudio::trackPlay((nxaudio::Music *) (intptr_t) track);
	*/

	private static native void trackVolume0(float volume); /*
		nxaudio::trackSetVolume(volume);
	*/

	private static native double trackSeconds0(long track); /*
		return nxaudio::trackSeconds((nxaudio::Music *) (intptr_t) track);
	*/

	private static native void trackRelease0(long track); /*
		nxaudio::trackStop((nxaudio::Music *) (intptr_t) track);
		nxaudio::musicRelease((nxaudio::Music *) (intptr_t) track);
	*/
}
