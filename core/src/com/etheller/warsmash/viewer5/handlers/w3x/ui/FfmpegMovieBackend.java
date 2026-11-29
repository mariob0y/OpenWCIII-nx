package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import java.io.File;
import java.io.IOException;

/** warsmash-nx: OpenWCIII's movie playback through a user-provided ffmpeg (see {@link MoviePlayer}). */
public final class FfmpegMovieBackend extends MovieBackend {
	@Override
	protected Movie open(final File video, final File soundtrack) throws IOException {
		final String decoder = MoviePlayer.findFfmpeg();
		if (decoder == null) {
			throw new IOException("Cinematic playback requires FFmpeg. Configure WARSMASH_FFMPEG and restart the game.");
		}
		final String probe = MoviePlayer.probeOutput(decoder, video);
		final int[] size = MoviePlayer.parseVideoSize(probe);
		final double fps = MoviePlayer.parseFps(probe);
		final double duration = MoviePlayer.parseDurationSeconds(probe);
		if ((size == null) || (fps <= 0) || (duration <= 0)) {
			throw new IOException("The cinematic could not be decoded: " + video.getName());
		}
		final MoviePlayer.Session session = MoviePlayer.Session.start(decoder, video, size[0], size[1], fps, duration);
		if (session == null) {
			throw new IOException("The cinematic could not be started: " + video.getName());
		}
		final File audioFile = MoviePlayer.hasAudioStream(probe) ? video : soundtrack;
		return new Movie(session, audioFile == null ? null : new MovieAudioPlayback(decoder, audioFile), video);
	}
}
