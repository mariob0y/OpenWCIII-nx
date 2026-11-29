package com.etheller.warsmash.viewer5.handlers.w3x.ui;

/**
 * warsmash-nx: a pre-rendered movie's clock, slaved to its soundtrack. Frame time alone drifts from the sound
 * (a slow frame, a hitch while loading, the console's 30 fps cap), and lips and captions then run off the
 * voice. While the soundtrack is playing (its position still moving) the clock is pulled to it: snapped when
 * more than {@link #SNAP_SECONDS} off, otherwise eased a little every frame so the picture never jumps. A
 * silent movie, or one whose sound has ended, runs on frame time.
 */
public final class MovieClock {
	static final float SNAP_SECONDS = 0.25f;
	private static final float EASE_PER_SECOND = 4f;

	private float seconds;
	private float lastAudioSeconds = -1f;

	public void reset() {
		this.seconds = 0f;
		this.lastAudioSeconds = -1f;
	}

	public float getSeconds() {
		return this.seconds;
	}

	/**
	 * Advances by a frame.
	 *
	 * @param audio the soundtrack, or null; its {@link MovieBackend.Audio#getSubmittedSeconds()} is the
	 *              position heard
	 */
	public void advance(final float deltaSeconds, final MovieBackend.Audio audio) {
		this.seconds += deltaSeconds;
		if (audio == null) {
			return;
		}
		final float heard = audio.getSubmittedSeconds();
		final boolean playing = (heard > 0f) && (heard != this.lastAudioSeconds);
		this.lastAudioSeconds = heard;
		if (playing) {
			follow(heard, deltaSeconds);
		}
	}

	/** Pulls the clock towards the soundtrack's position. */
	void follow(final float heard, final float deltaSeconds) {
		final float error = heard - this.seconds;
		if (Math.abs(error) > SNAP_SECONDS) {
			this.seconds = heard;
		}
		else {
			this.seconds += error * Math.min(1f, deltaSeconds * EASE_PER_SECOND);
		}
	}
}
