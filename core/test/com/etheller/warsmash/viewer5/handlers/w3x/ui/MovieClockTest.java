package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MovieClockTest {
	private static final class FakeAudio implements MovieBackend.Audio {
		float heard;

		@Override
		public void start() {
		}

		@Override
		public void stop() {
		}

		@Override
		public float getSubmittedSeconds() {
			return this.heard;
		}
	}

	@Test
	void silentMovieRunsOnFrameTime() {
		final MovieClock clock = new MovieClock();
		for (int i = 0; i < 30; i++) {
			clock.advance(1f / 30, null);
		}
		assertEquals(1f, clock.getSeconds(), 1e-4f);
	}

	@Test
	void snapsToTheSoundAfterAHitch() {
		final MovieClock clock = new MovieClock();
		final FakeAudio audio = new FakeAudio();
		clock.advance(0.1f, audio); // sound not started yet: frame time
		audio.heard = 1.5f; // a long load hitch: the sound ran on
		clock.advance(0.1f, audio);
		assertEquals(1.5f, clock.getSeconds(), 1e-4f);
	}

	@Test
	void easesSmallDriftWithoutJumping() {
		final MovieClock clock = new MovieClock();
		final FakeAudio audio = new FakeAudio();
		float heard = 0f;
		// frames come 10% slow against the sound
		for (int i = 0; i < 300; i++) {
			heard += 1f / 30;
			audio.heard = heard;
			final float before = clock.getSeconds();
			clock.advance(0.9f / 30, audio);
			assertTrue(clock.getSeconds() - before < 0.1f, "no visible jump");
		}
		// easing closes 4 x delta of the gap a frame, so 10% slow frames settle ~28 ms behind the sound
		// (0.1 * 1/30 / 0.12); a real drift is far smaller, and under ~45 ms is not seen on lips
		assertEquals(heard, clock.getSeconds(), 0.035f);
		assertTrue(clock.getSeconds() <= heard, "trails the sound, never overshoots");
	}

	@Test
	void runsOnFrameTimeOnceTheSoundEnds() {
		final MovieClock clock = new MovieClock();
		final FakeAudio audio = new FakeAudio();
		audio.heard = 2f;
		clock.advance(0f, audio);
		assertEquals(2f, clock.getSeconds(), 1e-4f);
		// the soundtrack is shorter than the pictures: its position stops moving
		clock.advance(0.5f, audio);
		clock.advance(0.5f, audio);
		assertEquals(3f, clock.getSeconds(), 0.2f);
		assertTrue(clock.getSeconds() > 2.9f);
	}
}
