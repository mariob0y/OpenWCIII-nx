package com.etheller.warsmash.datasources;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class CompoundDataSource implements DataSource {
	private final List<DataSource> mpqList = new ArrayList<>();

	public CompoundDataSource(final List<DataSource> dataSources) {
		if (dataSources != null) {
			for (final DataSource dataSource : dataSources) {
				this.mpqList.add(dataSource);
			}
		}
	}

	Map<String, File> cache = new HashMap<>();
	private final Map<String, Boolean> hasCache = new java.util.concurrent.ConcurrentHashMap<>();

	@Override
	public File getFile(final String filepath) {
		if (this.cache.containsKey(filepath)) {
			return this.cache.get(filepath);
		}
		try {
			for (int i = this.mpqList.size() - 1; i >= 0; i--) {
				final DataSource mpq = this.mpqList.get(i);
				final File tempProduct = mpq.getFile(filepath);
				if (tempProduct != null) {
					this.cache.put(filepath, tempProduct);
					return tempProduct;
				}
			}
		}
		catch (final IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
		return null;
	}

	@Override
	public File getDirectory(String filepath) throws IOException {
		try {
			for (int i = this.mpqList.size() - 1; i >= 0; i--) {
				final DataSource mpq = this.mpqList.get(i);
				final File tempProduct = mpq.getDirectory(filepath);
				if (tempProduct != null) {
					return tempProduct;
				}
			}
		}
		catch (final IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
		return null;
	}

	@Override
	public ByteBuffer read(final String path) throws IOException {
		try {
			for (int i = this.mpqList.size() - 1; i >= 0; i--) {
				final DataSource mpq = this.mpqList.get(i);
				final ByteBuffer buffer = mpq.read(path);
				if (buffer != null) {
					return buffer;
				}
			}
		}
		catch (final IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
		return null;
	}

	@Override
	public InputStream getResourceAsStream(final String filepath) {
		try {
			for (int i = this.mpqList.size() - 1; i >= 0; i--) {
				final DataSource mpq = this.mpqList.get(i);
				final InputStream resourceAsStream = mpq.getResourceAsStream(filepath);
				if (resourceAsStream != null) {
					return resourceAsStream;
				}
			}
		}
		catch (final IOException e) {
			// TODO Auto-generated catch block
			e.printStackTrace();
		}
		return null;
	}

	@Override
	public boolean has(final String filepath) {
		if (filepath == null) {
			return false;
		}
		final Boolean cached = this.hasCache.get(filepath);
		if (cached != null) {
			return cached;
		}
		if (this.cache.containsKey(filepath)) {
			this.hasCache.put(filepath, Boolean.TRUE);
			return true;
		}
		for (int i = this.mpqList.size() - 1; i >= 0; i--) {
			final DataSource mpq = this.mpqList.get(i);
			if (mpq.has(filepath)) {
				this.hasCache.put(filepath, Boolean.TRUE);
				return true;
			}
		}
		this.hasCache.put(filepath, Boolean.FALSE);
		return false;
	}

	public void refresh(final List<DataSourceDescriptor> dataSourceDescriptors) {
		for (final DataSource dataSource : this.mpqList) {
			try {
				dataSource.close();
			}
			catch (final NullPointerException e) {
				e.printStackTrace();
			}
			catch (final IOException e) {
				e.printStackTrace();
			}
		}
		this.cache.clear();
		this.hasCache.clear();
		this.mpqList.clear();
		if (dataSourceDescriptors != null) {
			for (final DataSourceDescriptor descriptor : dataSourceDescriptors) {
				this.mpqList.add(descriptor.createDataSource());
			}
		}
	}

	public interface LoadedMPQ {
		void unload();

		boolean hasListfile();

		boolean has(String path);
	}

	public Set<String> getMergedListfile() {
		final Set<String> listfile = new HashSet<>();
		for (final DataSource mpqGuy : this.mpqList) {
			final Collection<String> dataSourceListfile = mpqGuy.getListfile();
			if (dataSourceListfile != null) {
				for (final String element : dataSourceListfile) {
					listfile.add(element);
				}
			}
		}
		return listfile;
	}

	@Override
	public Collection<String> getListfile() {
		return getMergedListfile();
	}

	/**
	 * warsmash-nx: true if any non-folder layer (e.g. a map MPQ or tileset subdir) in {@code dataSource}
	 * contains {@code path}. Used to verify that cached base-game parses (FDFs, SLKs) are not overridden.
	 */
	public static boolean hasNonFolderOverride(final DataSource dataSource, final String path) {
		if ((dataSource == null) || (dataSource instanceof FolderDataSource)
				|| (dataSource instanceof BalanceOverlayDataSource)) {
			// a balance overlay is stock data too: caches tell overlays apart by balanceKey()
			return false;
		}
		if (dataSource instanceof com.etheller.warsmash.parsers.w3x.War3Map) {
			// a map is no layer itself: its has() answers for the game folders too, so ask its layers
			return hasNonFolderOverride(((com.etheller.warsmash.parsers.w3x.War3Map) dataSource).getDataSource(), path);
		}
		if (dataSource instanceof CompoundDataSource) {
			final CompoundDataSource compound = (CompoundDataSource) dataSource;
			for (int i = 0, n = compound.mpqList.size(); i < n; i++) {
				if (hasNonFolderOverride(compound.mpqList.get(i), path)) {
					return true;
				}
			}
			return false;
		}
		return dataSource.has(path);
	}

	/**
	 * The {@link BalanceOverlayDataSource#getBalanceKey() key} of the balance overlay in this source's layers,
	 * or "" when it has none; caches of parsed stock tables include it in their keys.
	 */
	public static String balanceKey(final DataSource dataSource) {
		if (dataSource instanceof BalanceOverlayDataSource) {
			return ((BalanceOverlayDataSource) dataSource).getBalanceKey();
		}
		if (dataSource instanceof com.etheller.warsmash.parsers.w3x.War3Map) {
			return balanceKey(((com.etheller.warsmash.parsers.w3x.War3Map) dataSource).getDataSource());
		}
		if (dataSource instanceof CompoundDataSource) {
			final CompoundDataSource compound = (CompoundDataSource) dataSource;
			for (int i = 0, n = compound.mpqList.size(); i < n; i++) {
				final String key = balanceKey(compound.mpqList.get(i));
				if (!key.isEmpty()) {
					return key;
				}
			}
		}
		return "";
	}

	@Override
	public void close() throws IOException {
		for (final DataSource mpqGuy : this.mpqList) {
			mpqGuy.close();
		}
	}
}
