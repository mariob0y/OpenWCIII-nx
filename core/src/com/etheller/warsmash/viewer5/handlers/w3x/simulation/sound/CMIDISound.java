package com.etheller.warsmash.viewer5.handlers.w3x.simulation.sound;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.etheller.warsmash.datasources.DataSource;
import com.etheller.warsmash.units.Element;
import com.etheller.warsmash.util.DataSourceFileHandle;
import com.etheller.warsmash.viewer5.AudioBufferSource;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.OptionsSettingsStore;

/**
 * A MIDISounds.slk label: the terrain's day and night ambience (SetAmbientDaySound and
 * SetAmbientNightSound create one each).
 *
 * <p>
 * warsmash-nx: Warcraft III 1.30+ (CASC) no longer ships the .mid sequences and .dls soundbanks the table
 * names; each is pre-rendered beside them as a WAV (Sound\Ambient\Ashenvale\AshenvaleDay.mid ->
 * AshenvaleDay.wav, all 34 labels of 1.31). That WAV plays as an ordinary looping sound, on the PC and
 * on the console alike. Classic (MPQ) data keeps OpenWCIII's MIDI playback ({@link MidiSequencePlayer},
 * PC only).
 */
public final class CMIDISound implements CSound {
	private final DataSource assets;
	private final String label;
	private final String sequencePath;
	private final String soundbankPath;
	private final String renderedPath;
	private final boolean looping;
	private final BooleanSupplier playbackAllowed;
	private final DoubleSupplier ambientVolumeScale;
	private int volume;
	private float pitch;
	private transient boolean requested;
	// the pre-rendered WAV (1.30+ data)
	private transient Boolean rendered;
	private transient float renderedDuration = -1;
	private transient Sound renderedSound;
	private transient long renderedVoice = -1;
	private transient float lastRenderedGain = -1;
	// the MIDI sequence (classic data)
	private transient boolean midiLoaded;
	private transient MidiSequencePlayer midi;

	public CMIDISound(final DataSource assets, final String label, final Element row,
			final BooleanSupplier playbackAllowed) {
		this(assets, label, row, playbackAllowed, () -> 1);
	}

	public CMIDISound(final DataSource assets, final String label, final Element row,
			final BooleanSupplier playbackAllowed, final DoubleSupplier ambientVolumeScale) {
		this.assets = assets;
		this.label = label;
		this.playbackAllowed = playbackAllowed;
		this.ambientVolumeScale = ambientVolumeScale;
		final String directory = row == null ? "" : row.getField("DirectoryBase");
		this.sequencePath = assetPath(directory, row == null ? "" : row.getField("MIDIFileName"));
		this.soundbankPath = assetPath(directory, row == null ? "" : row.getField("DLSFileName"));
		this.renderedPath = renderedPath(this.sequencePath);
		this.looping = row != null && Arrays.asList(row.getField("Flags").split(",")).contains("LOOPING");
		setVolume(row == null ? 127 : row.getFieldValue("Volume"));
		setPitch(row == null ? 1 : row.getFieldFloatValue("Pitch"));
	}

	private static String assetPath(final String directory, final String file) {
		if (file.isEmpty() || "_".equals(file)) {
			return "";
		}
		if (directory.isEmpty() || directory.endsWith("\\") || directory.endsWith("/")) {
			return directory + file;
		}
		return directory + "\\" + file;
	}

	/** Where 1.30+ data keeps the sequence rendered to audio: the same name with .wav. */
	static String renderedPath(final String sequencePath) {
		if (!sequencePath.toLowerCase(Locale.ROOT).endsWith(".mid")) {
			return "";
		}
		return sequencePath.substring(0, sequencePath.length() - 4) + ".wav";
	}

	private boolean hasRendered() {
		if (this.rendered == null) {
			this.rendered = (this.assets != null) && !this.renderedPath.isEmpty() && this.assets.has(this.renderedPath);
		}
		return this.rendered;
	}

	@Override
	public void start() {
		stop();
		this.requested = true;
		updatePlayback();
	}

	/** Called every game tick while requested; false once the sound has ended or was stopped. */
	public boolean updatePlayback() {
		if (!this.requested || !this.playbackAllowed.getAsBoolean()) {
			return this.requested;
		}
		final float gain = effectiveGain();
		if (hasRendered()) {
			updateRendered(gain);
		}
		else {
			updateMidi(gain);
		}
		return this.requested;
	}

	float effectiveGain() {
		return OptionsSettingsStore.get().isAmbientSounds()
				? AudioBufferSource.effectiveVolume(this.volume / 127f) * (float) this.ambientVolumeScale.getAsDouble()
				: 0;
	}

	// ---- the pre-rendered WAV ----

	private void updateRendered(final float gain) {
		if (this.renderedVoice != -1) {
			if (gain != this.lastRenderedGain) {
				this.renderedSound.setVolume(this.renderedVoice, gain);
				this.lastRenderedGain = gain;
			}
			return;
		}
		if (gain <= 0) {
			return; // muted: nothing is loaded until it can be heard
		}
		try {
			// Loaded when it starts and freed when it stops: a day or night lasts minutes, and each WAV
			// is ~15 MB of PCM, which a long chain of zone changes would otherwise keep twice per map.
			this.renderedSound = Gdx.audio.newSound(new DataSourceFileHandle(this.assets, this.renderedPath));
		}
		catch (final RuntimeException error) {
			System.err.println("Unable to load the ambience '" + this.label + "' (" + this.renderedPath + "): " + error);
			this.rendered = Boolean.FALSE; // try the MIDI sequence instead
			this.renderedSound = null;
			return;
		}
		// The ambience lasts the whole day or night: it loops whatever the table's flags say (the
		// rendered files are ~90 s long; the day/night switch stops it).
		this.renderedVoice = this.renderedSound.loop(gain, this.pitch, 0);
		this.lastRenderedGain = gain;
		if (this.renderedVoice == -1) {
			releaseRendered(); // no free voice: try again next tick
		}
	}

	private void releaseRendered() {
		if (this.renderedSound != null) {
			if (this.renderedVoice != -1) {
				this.renderedSound.stop(this.renderedVoice);
			}
			this.renderedSound.dispose();
		}
		this.renderedSound = null;
		this.renderedVoice = -1;
		this.lastRenderedGain = -1;
	}

	/** Seconds of the WAV from its header (a sound need not be loaded to tell its length). */
	private float renderedDuration() {
		if (this.renderedDuration < 0) {
			this.renderedDuration = 0;
			try (InputStream stream = this.assets.getResourceAsStream(this.renderedPath)) {
				if (stream != null) {
					this.renderedDuration = wavDuration(stream);
				}
			}
			catch (final IOException | RuntimeException error) {
				// unknown length
			}
		}
		return this.renderedDuration;
	}

	static float wavDuration(final InputStream stream) throws IOException {
		final byte[] header = new byte[4096];
		int length = 0;
		int read;
		while ((length < header.length) && ((read = stream.read(header, length, header.length - length)) > 0)) {
			length += read;
		}
		if ((length < 12) || (header[0] != 'R') || (header[8] != 'W')) {
			return 0;
		}
		long byteRate = 0;
		for (int i = 12; (i + 8) <= length;) {
			final long size = le32(header, i + 4);
			if ((header[i] == 'f') && (header[i + 1] == 'm') && (header[i + 2] == 't') && ((i + 20) <= length)) {
				byteRate = le32(header, i + 16);
			}
			else if ((header[i] == 'd') && (header[i + 1] == 'a') && (header[i + 2] == 't') && (header[i + 3] == 'a')) {
				return byteRate > 0 ? (float) size / byteRate : 0;
			}
			i += 8 + (int) size + (int) (size & 1);
		}
		return 0;
	}

	private static long le32(final byte[] b, final int i) {
		return (b[i] & 0xFFL) | ((b[i + 1] & 0xFFL) << 8) | ((b[i + 2] & 0xFFL) << 16) | ((b[i + 3] & 0xFFL) << 24);
	}

	// ---- the MIDI sequence (classic data, PC) ----

	private MidiSequencePlayer midi() {
		if (!this.midiLoaded) {
			this.midiLoaded = true;
			this.midi = MidiSequencePlayer.load(this.assets, this.label, this.sequencePath, this.soundbankPath);
		}
		return this.midi;
	}

	private void updateMidi(final float gain) {
		final MidiSequencePlayer player = midi();
		if (player == null) {
			this.requested = false;
			return;
		}
		if (player.isOpen()) {
			if (!player.isRunning()) {
				stop();
			}
			else {
				player.applyGain(gain);
			}
		}
		else if ((gain > 0) && !player.open(this.label, this.looping, this.pitch, gain)) {
			stop();
		}
	}

	@Override
	public void stop() {
		this.requested = false;
		releaseRendered();
		if (this.midi != null) {
			this.midi.close();
		}
	}

	@Override
	public void setVolume(final int volume) {
		this.volume = Math.max(0, Math.min(127, volume));
	}

	@Override
	public void setPitch(final float pitch) {
		this.pitch = (pitch > 0) && (pitch < Float.POSITIVE_INFINITY) ? Math.max(0.01f, Math.min(4, pitch)) : 1;
		if (this.renderedVoice != -1) {
			this.renderedSound.setPitch(this.renderedVoice, this.pitch);
		}
		if (this.midi != null) {
			this.midi.setTempo(this.pitch);
		}
	}

	@Override
	public void setPosition(final float x, final float y, final float z) {
		// MIDI ambience is a 2D mix.
	}

	@Override
	public void setPlayPosition(final int milliseconds) {
		// a playing Sound cannot seek; the rendered ambience loops anyway
		if (this.midi != null) {
			this.midi.setPositionMillis(milliseconds);
		}
	}

	@Override
	public boolean isPlaying() {
		if (this.renderedVoice != -1) {
			return true;
		}
		return (this.midi != null) && this.midi.isRunning();
	}

	@Override
	public float getPredictedDuration() {
		if (hasRendered()) {
			return renderedDuration();
		}
		final MidiSequencePlayer player = midi();
		return player == null ? 0 : player.getDurationSeconds();
	}

	@Override
	public float getRemainingTimeToPlayOnTheDesyncLocalComputer() {
		if (this.renderedVoice != -1) {
			return renderedDuration();
		}
		return this.midi == null ? 0 : this.midi.getRemainingSeconds();
	}
}
