package com.etheller.warsmash.parsers.jass;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Implements Warcraft III's PreloadGenClear / PreloadGenStart / Preload / PreloadGenEnd
 * file-generation buffer. Matches retail WC3's {@code PreloadFiles} output format and
 * supports an optional test-harness auto-exit marker via {@code warsmash.exitOnPreloadGenMarker}.
 */
public final class PreloadGenBuffer {
	public static final String PRELOAD_GEN_DIR_PROP = "warsmash.preloadGenDir";
	public static final String EXIT_MARKER_PROP = "warsmash.exitOnPreloadGenMarker";

	private final List<String> lines = new ArrayList<String>();
	private boolean active = false;

	public void clear() {
		this.lines.clear();
	}

	public void start() {
		this.active = true;
	}

	public boolean isActive() {
		return this.active;
	}

	public void record(final String line) {
		if (line != null) {
			this.lines.add(line);
		}
	}

	public List<String> getLines() {
		return Collections.unmodifiableList(this.lines);
	}

	public File end(final String filename) throws IOException {
		this.active = false;
		if ((filename == null) || filename.trim().isEmpty()) {
			return null;
		}
		final File rootDir = resolveOutputRoot();
		final File target = resolveSafeTarget(rootDir, filename);
		if (target == null) {
			throw new IOException("Rejected unsafe PreloadGenEnd path: " + filename);
		}
		final File parent = target.getParentFile();
		if ((parent != null) && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
			throw new IOException("Failed to create PreloadGenEnd directory: " + parent);
		}
		final File tmp = new File(parent, target.getName() + ".tmp");
		final BufferedWriter writer = new BufferedWriter(
				new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8));
		try {
			writer.write("function PreloadFiles takes nothing returns nothing\n\n");
			writer.write("\tcall PreloadStart(  )\n");
			for (int i = 0; i < this.lines.size(); i++) {
				writer.write("\tcall Preload( \"");
				writer.write(this.lines.get(i));
				writer.write("\" )\n");
			}
			writer.write("\tcall PreloadEnd( 0.0 )\n\n");
			writer.write("endfunction\n\n");
		}
		finally {
			writer.close();
		}
		if (target.exists() && !target.delete()) {
			// Fall back to direct overwrite if rename cannot replace an existing file on Windows.
			final BufferedWriter direct = new BufferedWriter(
					new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8));
			try {
				direct.write("function PreloadFiles takes nothing returns nothing\n\n");
				direct.write("\tcall PreloadStart(  )\n");
				for (int i = 0; i < this.lines.size(); i++) {
					direct.write("\tcall Preload( \"");
					direct.write(this.lines.get(i));
					direct.write("\" )\n");
				}
				direct.write("\tcall PreloadEnd( 0.0 )\n\n");
				direct.write("endfunction\n\n");
			}
			finally {
				direct.close();
			}
			tmp.delete();
		}
		else if (!tmp.renameTo(target)) {
			throw new IOException("Failed to move PreloadGenEnd output into place: " + target);
		}
		return target;
	}

	public boolean containsExitMarker() {
		final String marker = System.getProperty(EXIT_MARKER_PROP);
		if ((marker == null) || marker.isEmpty()) {
			return false;
		}
		for (int i = 0; i < this.lines.size(); i++) {
			if (this.lines.get(i).contains(marker)) {
				return true;
			}
		}
		return false;
	}

	public static File resolveOutputRoot() {
		final String configured = System.getProperty(PRELOAD_GEN_DIR_PROP);
		if ((configured != null) && !configured.trim().isEmpty()) {
			return new File(configured.trim());
		}
		final String home = System.getProperty("user.home", ".");
		return new File(new File(home, ".warsmash"), "CustomMapData");
	}

	static File resolveSafeTarget(final File rootDir, final String filename) throws IOException {
		final String normalized = filename.trim().replace('\\', '/');
		if (normalized.isEmpty() || normalized.startsWith("/") || (normalized.indexOf(':') >= 0)) {
			return null;
		}
		final String[] parts = normalized.split("/");
		File current = rootDir.getCanonicalFile();
		final String canonicalRoot = current.getPath();
		for (int i = 0; i < parts.length; i++) {
			final String part = parts[i];
			if (part.isEmpty() || ".".equals(part)) {
				continue;
			}
			if ("..".equals(part)) {
				return null;
			}
			current = new File(current, part);
		}
		final File canonicalTarget = current.getCanonicalFile();
		final String targetPath = canonicalTarget.getPath();
		if (!targetPath.equals(canonicalRoot)
				&& !targetPath.startsWith(canonicalRoot + File.separator)) {
			return null;
		}
		return canonicalTarget;
	}
}
