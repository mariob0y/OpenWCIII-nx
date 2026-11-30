package com.etheller.warsmash.viewer5.handlers.w3x.simulation;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.etheller.interpreter.ast.util.CHandle;
import com.etheller.warsmash.util.War3ID;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.StoredUnitData.StoredAbilityData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.StoredUnitData.StoredItemData;

/**
 * In-memory gamecache for campaign hero carry-over and inter-map persistent
 * state. Mirrors the WC3 gamecache handle behaviour: values are keyed by
 * (missionKey, key) string pairs and stored per type (integer, real, boolean,
 * string, unit).
 *
 * <p>Disk persistence is provided via {@link #save(File)} and
 * {@link #tryLoadFromFile(File, String)}.  The binary format uses a custom
 * magic/version header so stale or corrupt files are silently ignored.</p>
 */
public final class CGameCache implements CHandle {
	private static final int FILE_MAGIC = 0x57335630; // "W3V0"
	/** v1: primitives + unit stats/items. v2: adds learned hero abilities. */
	private static final int FILE_VERSION = 2;

	private static final AtomicInteger HANDLE_ID_COUNTER = new AtomicInteger(0);
	public static int getHandleCounter() { return HANDLE_ID_COUNTER.get(); }
	public static void restoreHandleCounter(final int value) { HANDLE_ID_COUNTER.set(value); }

	private final String name;
	private final int handleId;
	/**
	 * The values, shared by every handle InitGameCache returned for this cache name: in Warcraft III each
	 * InitGameCache call gives a new handle onto the same data (differential parity suite jass_natives).
	 */
	private final Data data;

	private static final class Data {
		private final Map<String, Map<String, Integer>> integers = new HashMap<>();
		private final Map<String, Map<String, Float>> reals = new HashMap<>();
		private final Map<String, Map<String, Boolean>> booleans = new HashMap<>();
		private final Map<String, Map<String, String>> strings = new HashMap<>();
		private final Map<String, Map<String, StoredUnitData>> units = new HashMap<>();
		/** FlushGameCache destroys the cache: every handle onto it then ignores stores and reads nothing. */
		private boolean destroyed;
	}

	public CGameCache(final String name) {
		this(name, new Data());
	}

	private CGameCache(final String name, final Data data) {
		this.name = name;
		this.data = data;
		this.handleId = HANDLE_ID_COUNTER.incrementAndGet();
	}

	/** A new handle onto this cache's values, as a further InitGameCache of the same name returns. */
	public CGameCache newHandle() {
		return new CGameCache(this.name, this.data);
	}

	public boolean sharesDataWith(final CGameCache other) {
		return (other != null) && (other.data == this.data);
	}

	/**
	 * FlushGameCache: drops every value and kills the cache, so its handles stay non-null but no longer store
	 * or read anything; InitGameCache of the same name then starts an empty cache.
	 */
	public void destroy() {
		flushAll();
		this.data.destroyed = true;
	}

	public boolean isDestroyed() {
		return this.data.destroyed;
	}

	/** Mission and value keys are case-insensitive in Warcraft III ("Mission"/"Key" = "mission"/"KEY"). */
	private static String norm(final String key) {
		return key == null ? null : key.toLowerCase(java.util.Locale.ROOT);
	}

	@Override
	public int getHandleId() {
		return this.handleId;
	}

	public String getName() {
		return this.name;
	}

	// ---- integer ----

	public void storeInteger(final String missionKey, final String key, final int value) {
		if (this.data.destroyed) {
			return;
		}
		getOrCreate(this.data.integers, norm(missionKey)).put(norm(key), value);
	}

	public int getStoredInteger(final String missionKey, final String key) {
		final Map<String, Integer> mission = this.data.integers.get(norm(missionKey));
		if (mission == null) {
			return 0;
		}
		final Integer v = mission.get(norm(key));
		return v != null ? v : 0;
	}

	public boolean haveStoredInteger(final String missionKey, final String key) {
		final Map<String, Integer> mission = this.data.integers.get(norm(missionKey));
		return mission != null && mission.containsKey(norm(key));
	}

	public void flushStoredInteger(final String missionKey, final String key) {
		final Map<String, Integer> mission = this.data.integers.get(norm(missionKey));
		if (mission != null) {
			mission.remove(norm(key));
		}
	}

	// ---- real ----

	public void storeReal(final String missionKey, final String key, final float value) {
		if (this.data.destroyed) {
			return;
		}
		getOrCreate(this.data.reals, norm(missionKey)).put(norm(key), value);
	}

	public float getStoredReal(final String missionKey, final String key) {
		final Map<String, Float> mission = this.data.reals.get(norm(missionKey));
		if (mission == null) {
			return 0f;
		}
		final Float v = mission.get(norm(key));
		return v != null ? v : 0f;
	}

	public boolean haveStoredReal(final String missionKey, final String key) {
		final Map<String, Float> mission = this.data.reals.get(norm(missionKey));
		return mission != null && mission.containsKey(norm(key));
	}

	public void flushStoredReal(final String missionKey, final String key) {
		final Map<String, Float> mission = this.data.reals.get(norm(missionKey));
		if (mission != null) {
			mission.remove(norm(key));
		}
	}

	// ---- boolean ----

	public void storeBoolean(final String missionKey, final String key, final boolean value) {
		if (this.data.destroyed) {
			return;
		}
		getOrCreate(this.data.booleans, norm(missionKey)).put(norm(key), value);
	}

	public boolean getStoredBoolean(final String missionKey, final String key) {
		final Map<String, Boolean> mission = this.data.booleans.get(norm(missionKey));
		if (mission == null) {
			return false;
		}
		final Boolean v = mission.get(norm(key));
		return v != null ? v : false;
	}

	public boolean haveStoredBoolean(final String missionKey, final String key) {
		final Map<String, Boolean> mission = this.data.booleans.get(norm(missionKey));
		return mission != null && mission.containsKey(norm(key));
	}

	public void flushStoredBoolean(final String missionKey, final String key) {
		final Map<String, Boolean> mission = this.data.booleans.get(norm(missionKey));
		if (mission != null) {
			mission.remove(norm(key));
		}
	}

	// ---- string ----

	public void storeString(final String missionKey, final String key, final String value) {
		if (this.data.destroyed) {
			return;
		}
		getOrCreate(this.data.strings, norm(missionKey)).put(norm(key), value != null ? value : "");
	}

	public String getStoredString(final String missionKey, final String key) {
		final Map<String, String> mission = this.data.strings.get(norm(missionKey));
		if (mission == null) {
			return "";
		}
		final String v = mission.get(norm(key));
		return v != null ? v : "";
	}

	public boolean haveStoredString(final String missionKey, final String key) {
		final Map<String, String> mission = this.data.strings.get(norm(missionKey));
		return mission != null && mission.containsKey(norm(key));
	}

	public void flushStoredString(final String missionKey, final String key) {
		final Map<String, String> mission = this.data.strings.get(norm(missionKey));
		if (mission != null) {
			mission.remove(norm(key));
		}
	}

	// ---- mission flush ----

	/**
	 * Removes all values for a given missionKey across all types including units.
	 */
	public void flushStoredMission(final String missionKey) {
		this.data.integers.remove(norm(missionKey));
		this.data.reals.remove(norm(missionKey));
		this.data.booleans.remove(norm(missionKey));
		this.data.strings.remove(norm(missionKey));
		this.data.units.remove(norm(missionKey));
	}

	/**
	 * Returns true if any value (of any type) is stored under {@code missionKey}.
	 * Registered as {@code HaveStoredMission} for campaign scripts that probe
	 * whether a mission bucket exists.
	 */
	public boolean haveStoredMission(final String missionKey) {
		if (missionKey == null) {
			return false;
		}
		return hasAny(this.data.integers, norm(missionKey)) || hasAny(this.data.reals, norm(missionKey)) || hasAny(this.data.booleans, norm(missionKey))
				|| hasAny(this.data.strings, norm(missionKey)) || hasAny(this.data.units, norm(missionKey));
	}

	private static <V> boolean hasAny(final Map<String, Map<String, V>> outer, final String missionKey) {
		final Map<String, V> mission = outer.get(norm(missionKey));
		return (mission != null) && !mission.isEmpty();
	}

	/**
	 * Removes all values across all mission keys and types.
	 */
	public void flushAll() {
		this.data.integers.clear();
		this.data.reals.clear();
		this.data.booleans.clear();
		this.data.strings.clear();
		this.data.units.clear();
	}

	// ---- unit ----

	public void storeUnit(final String missionKey, final String key, final StoredUnitData unitData) {
		if (this.data.destroyed) {
			return;
		}
		getOrCreate(this.data.units, norm(missionKey)).put(norm(key), unitData);
	}

	public StoredUnitData getStoredUnit(final String missionKey, final String key) {
		final Map<String, StoredUnitData> mission = this.data.units.get(norm(missionKey));
		if (mission == null) {
			return null;
		}
		return mission.get(norm(key));
	}

	public boolean haveStoredUnit(final String missionKey, final String key) {
		final Map<String, StoredUnitData> mission = this.data.units.get(norm(missionKey));
		return mission != null && mission.containsKey(norm(key));
	}

	public void flushStoredUnit(final String missionKey, final String key) {
		final Map<String, StoredUnitData> mission = this.data.units.get(norm(missionKey));
		if (mission != null) {
			mission.remove(norm(key));
		}
	}

	// ---- disk persistence ----

	/**
	 * Saves this gamecache to {@code file} using a compact binary format.
	 * Creates parent directories as needed.
	 *
	 * @param file target file; overwritten if it already exists
	 * @throws IOException on any I/O error
	 */
	public void save(final File file) throws IOException {
		final File parent = file.getParentFile();
		if (parent != null) {
			// warsmash-nx: Files, not File.mkdirs (Clearwing's mkdirs fails on a new tree)
			java.nio.file.Files.createDirectories(parent.toPath());
		}
		try (final DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
			out.writeInt(FILE_MAGIC);
			out.writeInt(FILE_VERSION);

			// integers
			int totalInts = 0;
			for (final Map<String, Integer> map : this.data.integers.values()) {
				totalInts += map.size();
			}
			out.writeInt(totalInts);
			for (final Map.Entry<String, Map<String, Integer>> missionEntry : this.data.integers.entrySet()) {
				for (final Map.Entry<String, Integer> entry : missionEntry.getValue().entrySet()) {
					out.writeUTF(missionEntry.getKey());
					out.writeUTF(entry.getKey());
					out.writeInt(entry.getValue());
				}
			}

			// reals
			int totalReals = 0;
			for (final Map<String, Float> map : this.data.reals.values()) {
				totalReals += map.size();
			}
			out.writeInt(totalReals);
			for (final Map.Entry<String, Map<String, Float>> missionEntry : this.data.reals.entrySet()) {
				for (final Map.Entry<String, Float> entry : missionEntry.getValue().entrySet()) {
					out.writeUTF(missionEntry.getKey());
					out.writeUTF(entry.getKey());
					out.writeFloat(entry.getValue());
				}
			}

			// booleans
			int totalBools = 0;
			for (final Map<String, Boolean> map : this.data.booleans.values()) {
				totalBools += map.size();
			}
			out.writeInt(totalBools);
			for (final Map.Entry<String, Map<String, Boolean>> missionEntry : this.data.booleans.entrySet()) {
				for (final Map.Entry<String, Boolean> entry : missionEntry.getValue().entrySet()) {
					out.writeUTF(missionEntry.getKey());
					out.writeUTF(entry.getKey());
					out.writeBoolean(entry.getValue());
				}
			}

			// strings
			int totalStrings = 0;
			for (final Map<String, String> map : this.data.strings.values()) {
				totalStrings += map.size();
			}
			out.writeInt(totalStrings);
			for (final Map.Entry<String, Map<String, String>> missionEntry : this.data.strings.entrySet()) {
				for (final Map.Entry<String, String> entry : missionEntry.getValue().entrySet()) {
					out.writeUTF(missionEntry.getKey());
					out.writeUTF(entry.getKey());
					out.writeUTF(entry.getValue() != null ? entry.getValue() : "");
				}
			}

			// units
			int totalUnits = 0;
			for (final Map<String, StoredUnitData> map : this.data.units.values()) {
				totalUnits += map.size();
			}
			out.writeInt(totalUnits);
			for (final Map.Entry<String, Map<String, StoredUnitData>> missionEntry : this.data.units.entrySet()) {
				for (final Map.Entry<String, StoredUnitData> entry : missionEntry.getValue().entrySet()) {
					final StoredUnitData data = entry.getValue();
					out.writeUTF(missionEntry.getKey());
					out.writeUTF(entry.getKey());
					out.writeInt(data.unitTypeId.getValue());
					out.writeInt(data.xp);
					out.writeInt(data.skillPoints);
					out.writeInt(data.strengthBase);
					out.writeInt(data.agilityBase);
					out.writeInt(data.intelligenceBase);
					out.writeInt(data.strengthBonus);
					out.writeInt(data.agilityBonus);
					out.writeInt(data.intelligenceBonus);
					out.writeUTF(data.properName != null ? data.properName : "");
					final int itemCount = countNonNullItems(data.items);
					out.writeInt(itemCount);
					if (data.items != null) {
						for (int slot = 0; slot < data.items.length; slot++) {
							final StoredItemData item = data.items[slot];
							if (item != null) {
								out.writeInt(slot);
								out.writeInt(item.typeId.getValue());
								out.writeInt(item.charges);
							}
						}
					}
					final int abilityCount = data.abilities != null ? data.abilities.length : 0;
					out.writeInt(abilityCount);
					if (data.abilities != null) {
						for (final StoredAbilityData ability : data.abilities) {
							out.writeInt(ability.abilityId.getValue());
							out.writeInt(ability.level);
						}
					}
				}
			}
		}
	}

	/**
	 * Attempts to load a gamecache from {@code file}.  Returns {@code null}
	 * silently if the file does not exist, is empty, or has an unrecognised
	 * format, so callers always fall back to an empty cache rather than crashing.
	 *
	 * @param file      source file
	 * @param cacheName name for the returned {@link CGameCache} instance
	 * @return populated cache, or {@code null} on any load failure
	 */
	public static CGameCache tryLoadFromFile(final File file, final String cacheName) {
		if (!file.exists() || file.length() == 0) {
			return null;
		}
		try {
			return tryLoadFromBytes(java.nio.file.Files.readAllBytes(file.toPath()), cacheName);
		}
		catch (final IOException error) { return null; }
	}

	public static CGameCache tryLoadFromBytes(final byte[] bytes, final String cacheName) {
		if (bytes == null || bytes.length == 0) return null;
		try (final DataInputStream in = new DataInputStream(new java.io.ByteArrayInputStream(bytes))) {
			final int magic = in.readInt();
			final int version = in.readInt();
			if (magic != FILE_MAGIC || (version != 1 && version != FILE_VERSION)) {
				return null;
			}
			final CGameCache cache = new CGameCache(cacheName);

			// integers
			final int intCount = checkedCount(in, 1000000);
			for (int i = 0; i < intCount; i++) {
				final String mk = in.readUTF();
				final String k = in.readUTF();
				final int v = in.readInt();
				cache.storeInteger(mk, k, v);
			}

			// reals
			final int realCount = checkedCount(in, 1000000);
			for (int i = 0; i < realCount; i++) {
				final String mk = in.readUTF();
				final String k = in.readUTF();
				final float v = in.readFloat();
				cache.storeReal(mk, k, v);
			}

			// booleans
			final int boolCount = checkedCount(in, 1000000);
			for (int i = 0; i < boolCount; i++) {
				final String mk = in.readUTF();
				final String k = in.readUTF();
				final boolean v = in.readBoolean();
				cache.storeBoolean(mk, k, v);
			}

			// strings
			final int strCount = checkedCount(in, 1000000);
			for (int i = 0; i < strCount; i++) {
				final String mk = in.readUTF();
				final String k = in.readUTF();
				final String v = in.readUTF();
				cache.storeString(mk, k, v);
			}

			// units
			final int unitCount = checkedCount(in, 100000);
			for (int i = 0; i < unitCount; i++) {
				final String mk = in.readUTF();
				final String k = in.readUTF();
				final War3ID typeId = new War3ID(in.readInt());
				final int xp = in.readInt();
				final int skillPoints = in.readInt();
				final int strBase = in.readInt();
				final int agiBase = in.readInt();
				final int intBase = in.readInt();
				final int strBonus = in.readInt();
				final int agiBonus = in.readInt();
				final int intBonus = in.readInt();
				final String properName = in.readUTF();
				final int itemCount = checkedCount(in, 6);
				StoredItemData[] items = null;
				if (itemCount > 0) {
					items = new StoredItemData[6];
					for (int s = 0; s < itemCount; s++) {
						final int slot = in.readInt();
						final War3ID itemTypeId = new War3ID(in.readInt());
						final int charges = in.readInt();
						if (slot >= 0 && slot < items.length) {
							items[slot] = new StoredItemData(itemTypeId, charges);
						}
					}
				}
				StoredAbilityData[] abilities = null;
				if (version >= 2) {
					final int abilityCount = checkedCount(in, 10000);
					if (abilityCount > 0) {
						abilities = new StoredAbilityData[abilityCount];
						for (int a = 0; a < abilityCount; a++) {
							final War3ID abilityId = new War3ID(in.readInt());
							final int level = in.readInt();
							abilities[a] = new StoredAbilityData(abilityId, level);
						}
					}
				}
				cache.storeUnit(mk, k, new StoredUnitData(typeId, xp, skillPoints, strBase, agiBase, intBase,
						strBonus, agiBonus, intBonus, properName, items, abilities));
			}
			return cache;
		}
		catch (final IOException e) {
			System.err.println("CGameCache: failed to read " + cacheName + ": " + e.getMessage());
			return null;
		}
	}

	private static int checkedCount(final DataInputStream in, final int max) throws IOException {
		final int value = in.readInt();
		if (value < 0 || value > max) throw new IOException("Invalid cache count");
		return value;
	}

	// ---- helpers ----

	private static <V> Map<String, V> getOrCreate(final Map<String, Map<String, V>> parent, final String key) {
		Map<String, V> child = parent.get(key);
		if (child == null) {
			child = new HashMap<>();
			parent.put(key, child);
		}
		return child;
	}

	private static int countNonNullItems(final StoredItemData[] items) {
		if (items == null) {
			return 0;
		}
		int count = 0;
		for (final StoredItemData item : items) {
			if (item != null) {
				count++;
			}
		}
		return count;
	}
}
