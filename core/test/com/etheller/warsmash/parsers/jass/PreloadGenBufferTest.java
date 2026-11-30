package com.etheller.warsmash.parsers.jass;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PreloadGenBufferTest {
	@Test
	void writesRetailFormattedPreloadScriptAndDetectsExitMarker(@TempDir final Path tempDir) throws IOException {
		final String prevDir = System.getProperty(PreloadGenBuffer.PRELOAD_GEN_DIR_PROP);
		final String prevMarker = System.getProperty(PreloadGenBuffer.EXIT_MARKER_PROP);
		try {
			System.setProperty(PreloadGenBuffer.PRELOAD_GEN_DIR_PROP, tempDir.toString());
			System.setProperty(PreloadGenBuffer.EXIT_MARKER_PROP, "PARITY_TRACE_DONE");

			final PreloadGenBuffer buf = new PreloadGenBuffer();
			assertFalse(buf.isActive());
			buf.clear();
			buf.start();
			assertTrue(buf.isActive());
			buf.record("EQ|arith_add|22");
			buf.record("PARITY_TRACE_DONE");

			final File written = buf.end("sub/test_out.txt");
			assertFalse(buf.isActive());
			assertTrue(buf.containsExitMarker());
			assertEquals(tempDir.resolve("sub").resolve("test_out.txt").toFile().getCanonicalFile(),
					written.getCanonicalFile());

			final String text = Files.readString(written.toPath(), StandardCharsets.UTF_8);
			assertTrue(text.contains("function PreloadFiles takes nothing returns nothing"));
			assertTrue(text.contains("call PreloadStart(  )"));
			assertTrue(text.contains("call Preload( \"EQ|arith_add|22\" )"));
			assertTrue(text.contains("call Preload( \"PARITY_TRACE_DONE\" )"));
			assertTrue(text.contains("call PreloadEnd( 0.0 )"));
			assertTrue(text.contains("endfunction"));
		}
		finally {
			restoreProp(PreloadGenBuffer.PRELOAD_GEN_DIR_PROP, prevDir);
			restoreProp(PreloadGenBuffer.EXIT_MARKER_PROP, prevMarker);
		}
	}

	@Test
	void rejectsDirectoryTraversalPaths(@TempDir final Path tempDir) {
		final String prevDir = System.getProperty(PreloadGenBuffer.PRELOAD_GEN_DIR_PROP);
		try {
			System.setProperty(PreloadGenBuffer.PRELOAD_GEN_DIR_PROP, tempDir.toString());
			final PreloadGenBuffer buf = new PreloadGenBuffer();
			buf.start();
			buf.record("x");
			assertThrows(IOException.class, () -> buf.end("../escape.txt"));
			assertThrows(IOException.class, () -> buf.end("C:/abs/path.txt"));
		}
		finally {
			restoreProp(PreloadGenBuffer.PRELOAD_GEN_DIR_PROP, prevDir);
		}
	}

	private static void restoreProp(final String key, final String value) {
		if (value == null) {
			System.clearProperty(key);
		}
		else {
			System.setProperty(key, value);
		}
	}
}
