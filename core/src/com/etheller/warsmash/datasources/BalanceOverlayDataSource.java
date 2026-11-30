package com.etheller.warsmash.datasources;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

/**
 * The game-balance layer Warcraft III 1.31 puts over its stock data for a map: Reign of Chaos maps load
 * {@code _balance/custom_v0.w3mod} (custom) or {@code _balance/melee_v0.w3mod} (melee), Frozen Throne custom
 * maps {@code _balance/custom_v1.w3mod}; Frozen Throne melee maps use the stock files. The map's own files
 * still win over this layer.
 * <p>
 * The layer is stock game data, so it does not count as a map override for the parsed-table caches; those
 * key their entries with {@link #getBalanceKey()} instead (see {@link CompoundDataSource#balanceKey}).
 */
public final class BalanceOverlayDataSource extends SubdirDataSource {
	private final String balanceKey;
	private final DataSource mapContents;

	/**
	 * @param gameData    the game's own files (not the map)
	 * @param subdir      the overlay folder within them, ending in a separator
	 * @param balanceKey  identifies the overlay in cache keys, e.g. {@code custom_v0}
	 * @param mapContents the map archive's files, which take priority over the overlay; may be null
	 */
	public BalanceOverlayDataSource(final DataSource gameData, final String subdir, final String balanceKey,
			final DataSource mapContents) {
		super(gameData, subdir);
		this.balanceKey = balanceKey;
		this.mapContents = mapContents;
	}

	public String getBalanceKey() {
		return this.balanceKey;
	}

	private boolean mapHas(final String filepath) {
		return (this.mapContents != null) && this.mapContents.has(filepath);
	}

	@Override
	public File getFile(final String filepath) throws IOException {
		return mapHas(filepath) ? null : super.getFile(filepath);
	}

	@Override
	public ByteBuffer read(final String path) throws IOException {
		return mapHas(path) ? null : super.read(path);
	}

	@Override
	public InputStream getResourceAsStream(final String filepath) throws IOException {
		return mapHas(filepath) ? null : super.getResourceAsStream(filepath);
	}

	@Override
	public boolean has(final String filepath) {
		return !mapHas(filepath) && super.has(filepath);
	}

	@Override
	public void close() throws IOException {
		// the game files belong to the caller and are reused by later maps
	}
}
