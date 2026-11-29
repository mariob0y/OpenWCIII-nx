package net.warsmash.parsers.jass.util;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;

/**
 * warsmash-nx: JASS reads an integer with a leading 0 as octal ("PlayerEx(03)" in The Founding of Durotar's
 * o02_06x10.ai / o02_06x11.ai). The generated lexer only knows 0, decimal, 0x and $ hex, so those scripts failed
 * to parse and their AI never ran. This rewrites each octal literal to its decimal value before lexing, leaving
 * strings, 'rawcodes', comments, reals and hex untouched. Lines and columns stay where they were: the decimal
 * is never longer than the literal, and is padded with spaces to its width.
 */
public final class JassOctalLiterals {
	private JassOctalLiterals() {
	}

	public static Reader rewrite(final Reader reader) throws IOException {
		final StringBuilder in = new StringBuilder();
		final char[] buffer = new char[8192];
		int read;
		while ((read = reader.read(buffer)) != -1) {
			in.append(buffer, 0, read);
		}
		return new StringReader(rewrite(in.toString()));
	}

	public static String rewrite(final String source) {
		StringBuilder out = null;
		final int length = source.length();
		int i = 0;
		int copiedUpTo = 0;
		while (i < length) {
			final char c = source.charAt(i);
			if ((c == '/') && ((i + 1) < length) && (source.charAt(i + 1) == '/')) {
				while ((i < length) && (source.charAt(i) != '\n')) {
					i++;
				}
			}
			else if (c == '"') {
				i++;
				while ((i < length) && (source.charAt(i) != '"')) {
					if ((source.charAt(i) == '\\') && ((i + 1) < length)) {
						i++;
					}
					i++;
				}
				i++;
			}
			else if (c == '\'') {
				i++;
				while ((i < length) && (source.charAt(i) != '\'')) {
					i++;
				}
				i++;
			}
			else if ((c == '0') && ((i == 0) || startsNumber(source.charAt(i - 1)))) {
				int end = i + 1;
				while ((end < length) && Character.isDigit(source.charAt(end))) {
					end++;
				}
				final boolean followedByWord = (end < length)
						&& (isWordChar(source.charAt(end)) || (source.charAt(end) == '.'));
				if (((end - i) > 1) && !followedByWord && isOctal(source, i + 1, end)) {
					final String decimal = Long.toString(Long.parseLong(source.substring(i + 1, end), 8));
					if (out == null) {
						out = new StringBuilder(length);
					}
					out.append(source, copiedUpTo, i);
					out.append(decimal);
					for (int pad = decimal.length(); pad < (end - i); pad++) {
						out.append(' ');
					}
					copiedUpTo = end;
				}
				i = end;
			}
			else if (isWordChar(c)) {
				while ((i < length) && isWordChar(source.charAt(i))) {
					i++;
				}
			}
			else {
				i++;
			}
		}
		if (out == null) {
			return source;
		}
		out.append(source, copiedUpTo, length);
		return out.toString();
	}

	private static boolean isOctal(final String source, final int start, final int end) {
		for (int k = start; k < end; k++) {
			final char d = source.charAt(k);
			if ((d < '0') || (d > '7')) {
				return false;
			}
		}
		return true;
	}

	/** Not after a word, a real's "." ("1.05") or a "$" hex ("$07"). */
	private static boolean startsNumber(final char previous) {
		return !isWordChar(previous) && (previous != '.') && (previous != '$');
	}

	private static boolean isWordChar(final char c) {
		return Character.isLetterOrDigit(c) || (c == '_');
	}
}
