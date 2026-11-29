package com.etheller.warsmash.parsers.jass;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import net.warsmash.parsers.jass.util.JassOctalLiterals;

class JassOctalLiteralsTest {
	@Test
	void octalBecomesDecimalInPlace() {
		// o02_06x10.ai: "player user = PlayerEx(03)"; 010 = 8, 0777 = 511
		assertEquals("    player user = PlayerEx(3 )", JassOctalLiterals.rewrite("    player user = PlayerEx(03)"));
		assertEquals("set a = 8   + 511 ", JassOctalLiterals.rewrite("set a = 010 + 0777"));
	}

	@Test
	void everythingElseIsLeftAlone() {
		final String[] same = { "set a = 0", "set a = 105", "set r = 1.05", "set r = 00.5", "set h = 0x1F",
				"set h = $07", "set c = '0012'", "set s = \"call 012\"", "// 012 in a comment", "set v = var012",
				"set n = 09", "set e = \"\\\"012\\\"\"" };
		for (final String line : same) {
			assertEquals(line, JassOctalLiterals.rewrite(line));
		}
	}

	@Test
	void linesAndColumnsKeepTheirPlace() {
		final String source = "globals\n    integer x = 017\nendglobals\n";
		final String rewritten = JassOctalLiterals.rewrite(source);
		assertEquals(source.length(), rewritten.length());
		assertEquals("globals\n    integer x = 15 \nendglobals\n", rewritten);
	}
}
