package com.etheller.warsmash.parsers.jass;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;

/**
 * String and number conversions as retail Warcraft III 1.31 performs them (each rule below was recorded by
 * the jass_core / jass_natives differential parity micro-tests). Java 8 compatible (Switch 2 build).
 */
public final class JassStringNatives {
	private JassStringNatives() {
	}

	/**
	 * S2I: like C {@code strtol(s, 10)}: leading whitespace, an optional sign and the leading digits; anything
	 * after them is ignored ("123abc" = 123, "1.9" = 1, "0x1F" = 0, " - 3" = 0); out-of-range values clamp.
	 */
	public static int s2i(final String s) {
		if (s == null) {
			return 0;
		}
		final int n = s.length();
		int i = 0;
		while ((i < n) && isCSpace(s.charAt(i))) {
			i++;
		}
		boolean negative = false;
		if ((i < n) && ((s.charAt(i) == '+') || (s.charAt(i) == '-'))) {
			negative = s.charAt(i) == '-';
			i++;
		}
		long value = 0;
		boolean overflow = false;
		while ((i < n) && (s.charAt(i) >= '0') && (s.charAt(i) <= '9')) {
			if (!overflow) {
				value = (value * 10) + (s.charAt(i) - '0');
				if (value > (1L << 31)) {
					overflow = true;
				}
			}
			i++;
		}
		if (negative) {
			value = -value;
		}
		if (overflow || (value > Integer.MAX_VALUE)) {
			return negative ? Integer.MIN_VALUE : Integer.MAX_VALUE;
		}
		if (value < Integer.MIN_VALUE) {
			return Integer.MIN_VALUE;
		}
		return (int) value;
	}

	private static boolean isCSpace(final char c) {
		return (c == ' ') || (c == '\t') || (c == '\n') || (c == '\r') || (c == '\f') || (c == 0x0B);
	}

	/**
	 * S2R: an optional sign, digits and a fractional part at the very start of the string; no leading
	 * whitespace ("  3.75" = 0) and no exponent ("1e3" = 1); trailing text is ignored ("1.5abc" = 1.5).
	 */
	public static double s2r(final String s) {
		if (s == null) {
			return 0;
		}
		final int n = s.length();
		int i = 0;
		final StringBuilder number = new StringBuilder();
		if ((i < n) && ((s.charAt(i) == '+') || (s.charAt(i) == '-'))) {
			if (s.charAt(i) == '-') {
				number.append('-');
			}
			i++;
		}
		boolean digits = false;
		while ((i < n) && (s.charAt(i) >= '0') && (s.charAt(i) <= '9')) {
			number.append(s.charAt(i++));
			digits = true;
		}
		if ((i < n) && (s.charAt(i) == '.')) {
			number.append('.');
			i++;
			while ((i < n) && (s.charAt(i) >= '0') && (s.charAt(i) <= '9')) {
				number.append(s.charAt(i++));
				digits = true;
			}
		}
		if (!digits) {
			return 0;
		}
		return com.etheller.interpreter.ast.value.RealJassValue.parseDecimal(number.toString());
	}

	/** R2S: the 32-bit real with three decimals ("1.414", "-0.001", "1000000.000"). */
	public static String r2s(final double value) {
		return fixed((float) value, 3);
	}

	/**
	 * R2SW: the 32-bit real with {@code precision} decimals, its integer part right-aligned in
	 * {@code width - precision} characters (R2SW(1.5, 8, 2) = "     1.50", nine characters). With no decimals
	 * Warcraft III rounds half away from zero and still prints one ("2.5" = "3.0").
	 */
	public static String r2sw(final double value, final int width, final int precision) {
		final float f = (float) value;
		final String text;
		if (precision <= 0) {
			text = new BigDecimal(f).setScale(0, RoundingMode.HALF_UP).toPlainString() + ".0";
		}
		else {
			text = fixed(f, precision);
		}
		final int dot = text.indexOf('.');
		final int integerLength = dot < 0 ? text.length() : dot;
		final StringBuilder padded = new StringBuilder();
		for (int i = integerLength; i < (width - Math.max(precision, 0)); i++) {
			padded.append(' ');
		}
		return padded.append(text).toString();
	}

	private static String fixed(final float value, final int decimals) {
		if (Float.isNaN(value) || Float.isInfinite(value)) {
			return Float.toString(value);
		}
		// the exact binary value rounded to the decimals, as C's printf("%.*f") does
		String text = new BigDecimal(value).setScale(decimals, RoundingMode.HALF_EVEN).toPlainString();
		if (text.startsWith("-") && (new BigDecimal(text).signum() == 0)) {
			text = text.substring(1);
		}
		return text;
	}

	/** R2I: truncation through a 64-bit integer, keeping the low 32 bits (3000000000.0 = -1294967296). */
	public static int r2i(final double value) {
		return (int) (long) value;
	}

	/** StringLength: the length of the string in bytes (UTF-8), not characters. */
	public static int stringLength(final String s) {
		if (s == null) {
			return 0;
		}
		if (isAscii(s)) {
			return s.length();
		}
		return s.getBytes(StandardCharsets.UTF_8).length;
	}

	/**
	 * SubString over the string's bytes: a negative or past-the-end start gives "", and an end past the string
	 * or before the start means "to the end" (SubString("Warcraft", 5, 2) = "aft").
	 */
	public static String subString(final String s, final int start, int end) {
		if (s == null) {
			return null;
		}
		final boolean ascii = isAscii(s);
		final byte[] bytes = ascii ? null : s.getBytes(StandardCharsets.UTF_8);
		final int length = ascii ? s.length() : bytes.length;
		if ((start < 0) || (start > length)) {
			return "";
		}
		if ((end > length) || (end < start)) {
			end = length;
		}
		if (ascii) {
			return s.substring(start, end);
		}
		return new String(bytes, start, end - start, StandardCharsets.UTF_8);
	}

	private static boolean isAscii(final String s) {
		for (int i = 0, n = s.length(); i < n; i++) {
			if (s.charAt(i) >= 0x80) {
				return false;
			}
		}
		return true;
	}

	/**
	 * StringHash: Blizzard's SStrHash2, Bob Jenkins' lookup2 hash (seed 0) of the string upper-cased with '/'
	 * read as '\' ("hello" and "HELLO" both = -1801350911).
	 */
	public static int stringHash(final String s) {
		if (s == null) {
			return 0;
		}
		final byte[] k = s.getBytes(StandardCharsets.UTF_8);
		for (int i = 0; i < k.length; i++) {
			final byte b = k[i];
			if ((b >= 'a') && (b <= 'z')) {
				k[i] = (byte) (b - 32);
			}
			else if (b == '/') {
				k[i] = '\\';
			}
		}
		int a = 0x9e3779b9;
		int b = 0x9e3779b9;
		int c = 0;
		int i = 0;
		int n = k.length;
		while (n >= 12) {
			a += word(k, i);
			b += word(k, i + 4);
			c += word(k, i + 8);
			a -= b; a -= c; a ^= (c >>> 13);
			b -= c; b -= a; b ^= (a << 8);
			c -= a; c -= b; c ^= (b >>> 13);
			a -= b; a -= c; a ^= (c >>> 12);
			b -= c; b -= a; b ^= (a << 16);
			c -= a; c -= b; c ^= (b >>> 5);
			a -= b; a -= c; a ^= (c >>> 3);
			b -= c; b -= a; b ^= (a << 10);
			c -= a; c -= b; c ^= (b >>> 15);
			i += 12;
			n -= 12;
		}
		c += k.length;
		switch (n) {
		case 11: c += (k[i + 10] & 0xFF) << 24; // fall through
		case 10: c += (k[i + 9] & 0xFF) << 16; // fall through
		case 9: c += (k[i + 8] & 0xFF) << 8; // fall through
		case 8: b += (k[i + 7] & 0xFF) << 24; // fall through
		case 7: b += (k[i + 6] & 0xFF) << 16; // fall through
		case 6: b += (k[i + 5] & 0xFF) << 8; // fall through
		case 5: b += k[i + 4] & 0xFF; // fall through
		case 4: a += (k[i + 3] & 0xFF) << 24; // fall through
		case 3: a += (k[i + 2] & 0xFF) << 16; // fall through
		case 2: a += (k[i + 1] & 0xFF) << 8; // fall through
		case 1: a += k[i] & 0xFF; // fall through
		default:
			break;
		}
		a -= b; a -= c; a ^= (c >>> 13);
		b -= c; b -= a; b ^= (a << 8);
		c -= a; c -= b; c ^= (b >>> 13);
		a -= b; a -= c; a ^= (c >>> 12);
		b -= c; b -= a; b ^= (a << 16);
		c -= a; c -= b; c ^= (b >>> 5);
		a -= b; a -= c; a ^= (c >>> 3);
		b -= c; b -= a; b ^= (a << 10);
		c -= a; c -= b; c ^= (b >>> 15);
		return c;
	}

	private static int word(final byte[] k, final int i) {
		return (k[i] & 0xFF) | ((k[i + 1] & 0xFF) << 8) | ((k[i + 2] & 0xFF) << 16) | ((k[i + 3] & 0xFF) << 24);
	}
}
