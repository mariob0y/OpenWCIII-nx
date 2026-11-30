package com.etheller.warsmash.desktop.tools.parity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import mpq.ArchivedFile;
import mpq.ArchivedFileExtractor;
import mpq.ArchivedFileStream;
import mpq.BlockTable;
import mpq.HashLookup;
import mpq.MPQArchive;
import mpq.MPQException;
import mpq.util.Cryption;

/**
 * Pure-Java MPQ v1 reader/writer for non-destructively cloning Warcraft III
 * {@code .w3m}/{@code .w3x} maps while replacing or injecting entries (such as
 * {@code war3map.j}). Produces uncompressed MPQ v1 archives with preserved
 * {@code HM3W} headers readable by both retail Warcraft III 1.31.1 and OpenWCIII.
 */
public final class MpqMapPatcher {
	private static final int HM3W_HEADER_SIZE = 512;
	private static final int MPQ_HEADER_SIZE_V1 = 32;
	private static final int HASH_ENTRY_SIZE = 16;
	private static final int BLOCK_ENTRY_SIZE = 16;

	private static final String[] STANDARD_MAP_FILES = {
			"war3map.w3e", "war3map.w3i", "war3map.wtg", "war3map.wct", "war3map.wts",
			"war3map.j", "scripts\\war3map.j", "war3map.shd", "war3mapMap.blp", "war3mapMap.tga",
			"war3mapPreview.tga", "war3map.mmp", "war3mapPath.tga", "war3map.wpm",
			"war3map.doo", "war3mapUnits.doo", "war3map.w3r", "war3map.w3c", "war3map.w3s",
			"war3map.w3u", "war3map.w3t", "war3map.w3b", "war3map.w3d", "war3map.w3a",
			"war3map.w3h", "war3map.w3q", "war3map.imp", "war3mapMisc.txt", "war3mapSkin.txt",
			"war3mapExtra.txt", "war3map.wai", "war3map.lua", "scripts\\war3map.lua"
	};

	private MpqMapPatcher() {
	}

	public static byte[] readEntry(final Path mapPath, final String entryName) throws IOException {
		try (SeekableByteChannel channel = Files.newByteChannel(mapPath, StandardOpenOption.READ)) {
			final MPQArchive archive = new MPQArchive(channel);
			final ArchivedFileExtractor extractor = new ArchivedFileExtractor();
			return extractOrNull(archive, extractor, channel, entryName);
		}
		catch (final MPQException e) {
			throw new IOException("Failed to read MPQ entry '" + entryName + "' from " + mapPath, e);
		}
	}

	public static Map<String, byte[]> readAllEntries(final Path mapPath) throws IOException {
		final Map<String, byte[]> result = new LinkedHashMap<>();
		try (SeekableByteChannel channel = Files.newByteChannel(mapPath, StandardOpenOption.READ)) {
			final MPQArchive archive = new MPQArchive(channel);
			final ArchivedFileExtractor extractor = new ArchivedFileExtractor();
			final Set<String> candidateNames = new LinkedHashSet<>();

			final byte[] listfileBytes = extractOrNull(archive, extractor, channel, "(listfile)");
			if (listfileBytes != null) {
				final String text = new String(listfileBytes, StandardCharsets.UTF_8);
				for (final String rawLine : text.split("\\r?\\n")) {
					final String trimmed = rawLine.trim();
					if (!trimmed.isEmpty() && !"(listfile)".equalsIgnoreCase(trimmed)
							&& !"(attributes)".equalsIgnoreCase(trimmed)
							&& !"(signature)".equalsIgnoreCase(trimmed)) {
						candidateNames.add(normalizeMpqPath(trimmed));
					}
				}
			}
			for (final String std : STANDARD_MAP_FILES) {
				candidateNames.add(std);
			}

			final Set<String> seenLower = new LinkedHashSet<>();
			for (final String name : candidateNames) {
				final String keyLower = name.toLowerCase(Locale.ROOT);
				if (seenLower.contains(keyLower)) {
					continue;
				}
				final byte[] bytes = extractOrNull(archive, extractor, channel, name);
				if (bytes != null) {
					seenLower.add(keyLower);
					result.put(name, bytes);
				}
			}
		}
		catch (final MPQException e) {
			throw new IOException("Failed to read MPQ archive " + mapPath, e);
		}
		return result;
	}

	/**
	 * Clones {@code sourceMap} into {@code outputMap}, applying case-insensitive entry
	 * replacements/additions from {@code overrides}. Entries mapped to {@code null} in
	 * {@code overrides} are removed.
	 */
	public static void writePatchedMap(
			final Path sourceMap,
			final Path outputMap,
			final Map<String, byte[]> overrides) throws IOException {
		final byte[] hm3wHeader = readHm3wHeader(sourceMap);
		final Map<String, byte[]> entries = readAllEntries(sourceMap);

		if (overrides != null) {
			for (final Map.Entry<String, byte[]> ov : overrides.entrySet()) {
				final String normName = normalizeMpqPath(ov.getKey());
				removeCaseInsensitive(entries, normName);
				if (ov.getValue() != null) {
					entries.put(normName, ov.getValue());
				}
			}
		}

		writeArchive(outputMap, hm3wHeader, entries);
	}

	public static void writeArchive(
			final Path outputMap,
			final byte[] hm3wHeader,
			final Map<String, byte[]> userEntries) throws IOException {
		final Map<String, byte[]> entries = new LinkedHashMap<>(userEntries);
		// Build fresh (listfile) matching the exact written entries.
		removeCaseInsensitive(entries, "(listfile)");
		removeCaseInsensitive(entries, "(attributes)");
		removeCaseInsensitive(entries, "(signature)");

		final StringBuilder listfile = new StringBuilder();
		for (final String name : entries.keySet()) {
			listfile.append(name).append("\r\n");
		}
		entries.put("(listfile)", listfile.toString().getBytes(StandardCharsets.UTF_8));

		final List<String> names = new ArrayList<>(entries.keySet());
		final List<byte[]> payloads = new ArrayList<>(entries.size());
		for (final String name : names) {
			payloads.add(entries.get(name));
		}

		final int fileCount = names.size();
		final int hashTableCount = nextPowerOfTwo(Math.max(16, fileCount * 2));
		final int blockTableCount = fileCount;

		// Layout relative to MPQ header start (offset 512 in file):
		// [0 .. 31]                         MPQ v1 Header (32 bytes)
		// [32 .. dataEnd-1]                 Raw uncompressed file payloads
		// [hashTablePos .. blockTablePos-1] Encrypted Hash Table (hashTableCount * 16 bytes)
		// [blockTablePos .. archiveSize-1]  Encrypted Block Table (blockTableCount * 16 bytes)
		final int[] fileOffsets = new int[fileCount];
		int cursor = MPQ_HEADER_SIZE_V1;
		for (int i = 0; i < fileCount; i++) {
			fileOffsets[i] = cursor;
			cursor += payloads.get(i).length;
		}
		final int hashTablePos = cursor;
		final int hashTableBytes = hashTableCount * HASH_ENTRY_SIZE;
		final int blockTablePos = hashTablePos + hashTableBytes;
		final int blockTableBytes = blockTableCount * BLOCK_ENTRY_SIZE;
		final int archiveSize = blockTablePos + blockTableBytes;

		// Build Hash Table (empty entries are all 0xFF).
		final byte[] hashRaw = new byte[hashTableBytes];
		Arrays.fill(hashRaw, (byte) 0xFF);
		final ByteBuffer hashBuf = ByteBuffer.wrap(hashRaw).order(ByteOrder.LITTLE_ENDIAN);
		final boolean[] occupied = new boolean[hashTableCount];
		final int mask = hashTableCount - 1;

		for (int blockIndex = 0; blockIndex < fileCount; blockIndex++) {
			final String name = names.get(blockIndex);
			final int startSlot = Cryption.HashString(name, Cryption.MPQ_HASH_TABLE_OFFSET) & mask;
			final int hashA = Cryption.HashString(name, Cryption.MPQ_HASH_NAME_A);
			final int hashB = Cryption.HashString(name, Cryption.MPQ_HASH_NAME_B);
			int slot = startSlot;
			while (occupied[slot]) {
				slot = (slot + 1) & mask;
				if (slot == startSlot) {
					throw new IOException("MPQ hash table overflow");
				}
			}
			occupied[slot] = true;
			final int off = slot * HASH_ENTRY_SIZE;
			hashBuf.putInt(off, hashA);
			hashBuf.putInt(off + 4, hashB);
			hashBuf.putShort(off + 8, (short) 0); // neutral locale
			hashBuf.putShort(off + 10, (short) 0); // platform
			hashBuf.putInt(off + 12, blockIndex);
		}
		hashBuf.rewind();
		Cryption.encryptData(hashBuf, hashBuf, Cryption.KEY_HASH_TABLE);

		// Build Block Table.
		final byte[] blockRaw = new byte[blockTableBytes];
		final ByteBuffer blockBuf = ByteBuffer.wrap(blockRaw).order(ByteOrder.LITTLE_ENDIAN);
		for (int i = 0; i < fileCount; i++) {
			final int size = payloads.get(i).length;
			final int off = i * BLOCK_ENTRY_SIZE;
			blockBuf.putInt(off, fileOffsets[i]);
			blockBuf.putInt(off + 4, size); // compressedSize == fileSize (uncompressed)
			blockBuf.putInt(off + 8, size);
			blockBuf.putInt(off + 12, BlockTable.FLAG_EXISTS);
		}
		blockBuf.rewind();
		Cryption.encryptData(blockBuf, blockBuf, Cryption.KEY_BLOCK_TABLE);

		// Build MPQ v1 Header (32 bytes).
		final byte[] mpqHeader = new byte[MPQ_HEADER_SIZE_V1];
		final ByteBuffer hdr = ByteBuffer.wrap(mpqHeader).order(ByteOrder.LITTLE_ENDIAN);
		hdr.put((byte) 'M').put((byte) 'P').put((byte) 'Q').put((byte) 0x1A);
		hdr.putInt(MPQ_HEADER_SIZE_V1);
		hdr.putInt(archiveSize);
		hdr.putShort((short) 0); // formatVersion = 0 (MPQ v1)
		hdr.putShort((short) 3); // sectorSizeShift = 3 (4096-byte sectors)
		hdr.putInt(hashTablePos);
		hdr.putInt(blockTablePos);
		hdr.putInt(hashTableCount);
		hdr.putInt(blockTableCount);

		final Path parent = outputMap.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		final ByteArrayOutputStream out = new ByteArrayOutputStream(HM3W_HEADER_SIZE + archiveSize);
		final byte[] header512 = new byte[HM3W_HEADER_SIZE];
		if (hm3wHeader != null) {
			System.arraycopy(hm3wHeader, 0, header512, 0, Math.min(hm3wHeader.length, HM3W_HEADER_SIZE));
		}
		else {
			header512[0] = 'H';
			header512[1] = 'M';
			header512[2] = '3';
			header512[3] = 'W';
		}
		out.write(header512);
		out.write(mpqHeader);
		for (final byte[] payload : payloads) {
			out.write(payload);
		}
		out.write(hashRaw);
		out.write(blockRaw);

		Files.write(outputMap, out.toByteArray());
	}

	private static byte[] readHm3wHeader(final Path sourceMap) throws IOException {
		final byte[] allHead = new byte[HM3W_HEADER_SIZE];
		try (InputStream in = Files.newInputStream(sourceMap)) {
			int read = 0;
			while (read < HM3W_HEADER_SIZE) {
				final int n = in.read(allHead, read, HM3W_HEADER_SIZE - read);
				if (n < 0) {
					break;
				}
				read += n;
			}
		}
		if (allHead[0] == 'H' && allHead[1] == 'M' && allHead[2] == '3' && allHead[3] == 'W') {
			return allHead;
		}
		return null;
	}

	private static byte[] extractOrNull(
			final MPQArchive archive,
			final ArchivedFileExtractor extractor,
			final SeekableByteChannel channel,
			final String entryName) throws IOException {
		try {
			final ArchivedFile file = archive.lookupHash2(new HashLookup(entryName));
			try (InputStream stream = Channels.newInputStream(new ArchivedFileStream(channel, extractor, file))) {
				final ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(64, file.fileSize));
				final byte[] buf = new byte[8192];
				int n;
				while ((n = stream.read(buf)) >= 0) {
					baos.write(buf, 0, n);
				}
				return baos.toByteArray();
			}
		}
		catch (final MPQException notFound) {
			return null;
		}
	}

	private static void removeCaseInsensitive(final Map<String, byte[]> map, final String key) {
		String existingKey = null;
		for (final String k : map.keySet()) {
			if (k.equalsIgnoreCase(key)) {
				existingKey = k;
				break;
			}
		}
		if (existingKey != null) {
			map.remove(existingKey);
		}
	}

	public static String normalizeMpqPath(final String path) {
		return path.replace('/', '\\');
	}

	private static int nextPowerOfTwo(final int n) {
		int p = 1;
		while (p < n) {
			p <<= 1;
		}
		return p;
	}
}
