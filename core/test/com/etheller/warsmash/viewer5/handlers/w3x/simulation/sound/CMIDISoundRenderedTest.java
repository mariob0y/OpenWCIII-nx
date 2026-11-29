package com.etheller.warsmash.viewer5.handlers.w3x.simulation.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.etheller.warsmash.datasources.FolderDataSource;

/** warsmash-nx: 1.30+ data plays a MIDI label's pre-rendered WAV. */
class CMIDISoundRenderedTest {
	@TempDir
	Path data;

	/** A 16-bit stereo 44.1 kHz WAV header (with a LIST chunk before the data) for `seconds` of sound. */
	private static byte[] wav(final float seconds, final boolean withPcm) {
		final int dataSize = Math.round(seconds * 176400) & ~3;
		final ByteBuffer b = ByteBuffer.allocate(44 + 12 + (withPcm ? dataSize : 0)).order(ByteOrder.LITTLE_ENDIAN);
		b.put("RIFF".getBytes()).putInt(36 + 12 + dataSize).put("WAVE".getBytes());
		b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2).putInt(44100).putInt(176400)
				.putShort((short) 4).putShort((short) 16);
		b.put("LIST".getBytes()).putInt(4).put("INFO".getBytes());
		b.put("data".getBytes()).putInt(dataSize);
		return b.array();
	}

	@Test
	void theRenderedFileIsTheSequenceWithWav() {
		assertEquals("Sound\\Ambient\\Ashenvale\\AshenvaleDay.wav",
				CMIDISound.renderedPath("Sound\\Ambient\\Ashenvale\\AshenvaleDay.mid"));
		assertEquals("", CMIDISound.renderedPath(""));
		assertEquals("", CMIDISound.renderedPath("Sound\\Music\\Theme.mp3"));
	}

	@Test
	void wavDurationComesFromTheHeader() throws IOException {
		assertEquals(90f, CMIDISound.wavDuration(new ByteArrayInputStream(wav(90, false))), 0.001f);
		assertEquals(0f, CMIDISound.wavDuration(new ByteArrayInputStream(new byte[] { 'O', 'g', 'g', 'S' })));
	}

	@Test
	void aLabelWithARenderedWavUsesItsLength() throws IOException {
		Files.createDirectories(this.data.resolve("sound/ambient/ashenvale"));
		Files.write(this.data.resolve("sound/ambient/ashenvale/ashenvaleday.wav"), wav(0.5f, true));
		final com.etheller.warsmash.units.Element row = new com.etheller.warsmash.units.Element("AshenvaleDay", null);
		row.setField("DirectoryBase", "Sound\\Ambient\\Ashenvale");
		row.setField("MIDIFileName", "AshenvaleDay.mid");
		row.setField("DLSFileName", "Ashenvale.dls");
		row.setField("Volume", "80");
		row.setField("Pitch", "1");
		row.setField("Flags", "CHANNELFULLPREEMPT");
		final CMIDISound sound = new CMIDISound(new FolderDataSource(this.data), "AshenvaleDay", row, () -> false);
		assertEquals(0.5f, sound.getPredictedDuration(), 0.01f);
		sound.start();
		assertTrue(sound.updatePlayback(), "The request waits while playback is not allowed");
		assertFalse(sound.isPlaying());
		sound.stop();
		assertFalse(sound.updatePlayback());
	}
}
