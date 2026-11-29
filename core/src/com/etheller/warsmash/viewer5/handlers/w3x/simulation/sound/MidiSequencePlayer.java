package com.etheller.warsmash.viewer5.handlers.w3x.simulation.sound;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Receiver;
import javax.sound.midi.Sequence;
import javax.sound.midi.Sequencer;
import javax.sound.midi.Soundbank;
import javax.sound.midi.Synthesizer;
import javax.sound.midi.SysexMessage;

import com.etheller.warsmash.datasources.DataSource;

/**
 * warsmash-nx: OpenWCIII's MIDI playback (javax.sound.midi with the map's DLS soundbank), moved out of
 * {@link CMIDISound} so that class builds on the console, which has no javax.sound.midi (there,
 * switch2/warsmash/shims has a stand-in whose {@link #load} returns null). Only classic (MPQ) data
 * needs it: 1.30+ data ships the same ambience pre-rendered as WAV files.
 */
public final class MidiSequencePlayer {
	private final Sequence sequence;
	private final Soundbank soundbank;
	private Sequencer sequencer;
	private Synthesizer synthesizer;
	private Receiver receiver;
	private int lastGain = -1;

	private MidiSequencePlayer(final Sequence sequence, final Soundbank soundbank) {
		this.sequence = sequence;
		this.soundbank = soundbank;
	}

	/** The sequence and its soundbank, or null (with a message) when they cannot be read. */
	public static MidiSequencePlayer load(final DataSource assets, final String label, final String sequencePath,
			final String soundbankPath) {
		try {
			final Sequence sequence;
			try (InputStream stream = openAsset(assets, sequencePath)) {
				sequence = MidiSystem.getSequence(stream);
			}
			Soundbank soundbank = null;
			if (!soundbankPath.isEmpty()) {
				try (InputStream stream = openAsset(assets, soundbankPath)) {
					soundbank = MidiSoundbankReader.read(stream);
				}
			}
			return new MidiSequencePlayer(sequence, soundbank);
		}
		catch (final IOException | InvalidMidiDataException | RuntimeException error) {
			System.err.println("Unable to load MIDI sound '" + label + "': " + error);
			return null;
		}
	}

	private static InputStream openAsset(final DataSource assets, final String path) throws IOException {
		final InputStream stream = (path.isEmpty() || (assets == null)) ? null : assets.getResourceAsStream(path);
		if (stream == null) {
			throw new IOException(path.isEmpty() ? "MIDI label has no sequence" : "Missing asset " + path);
		}
		return new BufferedInputStream(stream);
	}

	public float getDurationSeconds() {
		return this.sequence.getMicrosecondLength() / 1_000_000f;
	}

	/** Starts playing; false (with a message) when no synthesizer can play it. */
	public boolean open(final String label, final boolean looping, final float tempo, final float gain) {
		try {
			this.sequencer = MidiSystem.getSequencer(false);
			this.synthesizer = MidiSystem.getSynthesizer();
			this.synthesizer.open();
			if ((this.soundbank != null) && !this.synthesizer.loadAllInstruments(this.soundbank)) {
				throw new MidiUnavailableException("Cannot load the authored soundbank");
			}
			this.receiver = this.synthesizer.getReceiver();
			this.sequencer.open();
			this.sequencer.setSequence(this.sequence);
			this.sequencer.getTransmitter().setReceiver(this.receiver);
			this.sequencer.setTempoFactor(tempo);
			this.sequencer.setLoopCount(looping ? Sequencer.LOOP_CONTINUOUSLY : 0);
			applyGain(gain);
			this.sequencer.start();
			return true;
		}
		catch (final MidiUnavailableException | InvalidMidiDataException | RuntimeException error) {
			close();
			System.err.println("Unable to play MIDI sound '" + label + "': " + error);
			return false;
		}
	}

	public boolean isOpen() {
		return this.sequencer != null;
	}

	public boolean isRunning() {
		return (this.sequencer != null) && this.sequencer.isRunning();
	}

	public void applyGain(final float gain) {
		final int level = Math.round(gain * 16383);
		if ((level == this.lastGain) || (this.receiver == null)) {
			return;
		}
		try {
			final byte[] message = { (byte) 0xf0, 0x7f, 0x7f, 0x04, 0x01, (byte) (level & 127), (byte) (level >> 7),
					(byte) 0xf7 };
			this.receiver.send(new SysexMessage(message, message.length), -1);
			this.lastGain = level;
		}
		catch (final InvalidMidiDataException error) {
			throw new IllegalStateException("Invalid MIDI master volume", error);
		}
	}

	public void setTempo(final float tempo) {
		if ((this.sequencer != null) && this.sequencer.isOpen()) {
			this.sequencer.setTempoFactor(tempo);
		}
	}

	public void setPositionMillis(final int milliseconds) {
		final long microseconds = milliseconds * 1000L;
		if ((microseconds >= 0) && isRunning() && (microseconds < this.sequencer.getMicrosecondLength())) {
			this.sequencer.setMicrosecondPosition(microseconds);
		}
	}

	public float getRemainingSeconds() {
		if (this.sequencer == null) {
			return 0;
		}
		return (this.sequencer.getMicrosecondLength() - this.sequencer.getMicrosecondPosition()) / 1_000_000f;
	}

	public void close() {
		this.lastGain = -1;
		if (this.sequencer != null) {
			this.sequencer.close();
			this.sequencer = null;
		}
		if (this.receiver != null) {
			this.receiver.close();
			this.receiver = null;
		}
		if (this.synthesizer != null) {
			this.synthesizer.close();
			this.synthesizer = null;
		}
	}
}
