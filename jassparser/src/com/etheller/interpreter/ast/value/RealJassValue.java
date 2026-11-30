package com.etheller.interpreter.ast.value;

public class RealJassValue implements JassValue {
	public static final JassValue ZERO = new RealJassValue(0);
	private final double value;

	public RealJassValue(final double value) {
		// JASS reals are 32-bit floats in Warcraft III: 16777216.0 + 1.0 stays 16777216.0 and the literal
		// 123456.789 prints as 123456.781 (differential parity suite jass_natives)
		this.value = (float) value;
	}

	public double getValue() {
		return this.value;
	}

	@Override
	public <TYPE> TYPE visit(final JassValueVisitor<TYPE> visitor) {
		return visitor.accept(this);
	}

	@Override
	public String toString() {
		return Double.toString(this.value);
	}

	public static RealJassValue of(final double value) {
		return new RealJassValue(value);
	}

	/**
	 * An integer as a 32-bit real the way Warcraft III converts it, rounding toward zero: I2R(123456789) is
	 * 123456784.0, not the nearest float 123456792.0 (differential parity suite jass_natives).
	 */
	public static float towardZero(final long value) {
		if ((value >= -(1L << 24)) && (value <= (1L << 24))) {
			return value; // exact
		}
		float f = value;
		if (new java.math.BigDecimal(f).abs().compareTo(java.math.BigDecimal.valueOf(value).abs()) > 0) {
			f = Math.nextAfter(f, 0.0);
		}
		return f;
	}

	/**
	 * A decimal number ("123.45", "-.5", "7.") as Warcraft III reads a real literal or S2R text: its digits as an
	 * integer converted toward zero, then divided by the power of ten of its decimals. So 123456.789 is
	 * 123456.78125 ("123456.781" in R2S) while -0.0005 keeps the nearest float (parity suite jass_natives).
	 */
	public static float parseDecimal(final String text) {
		int i = 0;
		boolean negative = false;
		if (text.startsWith("-") || text.startsWith("+")) {
			negative = text.charAt(0) == '-';
			i = 1;
		}
		long mantissa = 0;
		int decimals = 0;
		boolean afterDot = false;
		for (; i < text.length(); i++) {
			final char c = text.charAt(i);
			if (c == '.') {
				afterDot = true;
				continue;
			}
			if ((c < '0') || (c > '9') || (mantissa > ((Long.MAX_VALUE - 9) / 10)) || (decimals >= 18)) {
				final String plain = text.endsWith(".") ? text + "0" : text;
				return (float) Double.parseDouble(plain.startsWith(".") ? "0" + plain : plain);
			}
			mantissa = (mantissa * 10) + (c - '0');
			if (afterDot) {
				decimals++;
			}
		}
		final float value = (float) (towardZero(mantissa) / Math.pow(10, decimals));
		return negative ? -value : value;
	}
}
