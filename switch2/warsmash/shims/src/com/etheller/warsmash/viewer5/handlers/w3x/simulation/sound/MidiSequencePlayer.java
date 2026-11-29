package com.etheller.warsmash.viewer5.handlers.w3x.simulation.sound;

import com.etheller.warsmash.datasources.DataSource;

/**
 * warsmash-nx console build: stand-in for MidiSequencePlayer (Clearwing has no javax.sound.midi). The
 * console plays the 1.30+ data's pre-rendered WAV ambience (CMIDISound); a .mid sequence alone stays
 * silent.
 */
public final class MidiSequencePlayer {
	private MidiSequencePlayer() {
	}

	public static MidiSequencePlayer load(final DataSource assets, final String label, final String sequencePath,
			final String soundbankPath) {
		System.err.println("MIDI sound '" + label + "': no pre-rendered WAV beside " + sequencePath
				+ ", and the console cannot play MIDI");
		return null;
	}

	public float getDurationSeconds() {
		return 0;
	}

	public boolean open(final String label, final boolean looping, final float tempo, final float gain) {
		return false;
	}

	public boolean isOpen() {
		return false;
	}

	public boolean isRunning() {
		return false;
	}

	public void applyGain(final float gain) {
	}

	public void setTempo(final float tempo) {
	}

	public void setPositionMillis(final int milliseconds) {
	}

	public float getRemainingSeconds() {
		return 0;
	}

	public void close() {
	}
}
