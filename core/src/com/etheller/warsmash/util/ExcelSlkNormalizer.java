package com.etheller.warsmash.util;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Rewrites an SLK table saved by Excel into the plain layout of the stock Warcraft III tables.
 * <p>
 * The 1.31 balance layers ({@code _balance/melee_v0.w3mod} and the others) were saved by Excel: format records
 * ({@code P;}, {@code F;}), cells that only carry a note ({@code C;Y1;X1;A...}, no value) and cells that rely on
 * the cursor a format record moved. The stock tables have none of this: a {@code B;} size record, then value
 * cells, with the row number on the first cell of each row. Tables in the stock layout pass through untouched.
 */
public final class ExcelSlkNormalizer {
	private ExcelSlkNormalizer() {
	}

	/** {@code input} itself when it is already in the stock layout, otherwise the same cells in that layout. */
	public static InputStream normalize(final InputStream input) throws IOException {
		if (input == null) {
			return null;
		}
		final byte[] data = readAll(input);
		if (!isExcelLayout(data)) {
			return new ByteArrayInputStream(data);
		}
		return new ByteArrayInputStream(rewrite(data));
	}

	private static byte[] readAll(final InputStream input) throws IOException {
		try {
			final ByteArrayOutputStream out = new ByteArrayOutputStream();
			final byte[] buffer = new byte[65536];
			int read;
			while ((read = input.read(buffer)) != -1) {
				out.write(buffer, 0, read);
			}
			return out.toByteArray();
		}
		finally {
			input.close();
		}
	}

	/** Excel writes format records right after the ID record; the stock tables go straight to {@code B;}. */
	static boolean isExcelLayout(final byte[] data) {
		int lineStart = 0;
		int lines = 0;
		for (int i = 0; (i <= data.length) && (lines < 400); i++) {
			if ((i == data.length) || (data[i] == '\n')) {
				if (((i - lineStart) >= 2) && (data[lineStart + 1] == ';')) {
					final byte record = data[lineStart];
					if ((record == 'P') || (record == 'F')) {
						return true;
					}
					if ((record == 'C') || (record == 'B')) {
						return false;
					}
				}
				lineStart = i + 1;
				lines++;
			}
		}
		return false;
	}

	private static byte[] rewrite(final byte[] data) throws IOException {
		final Map<Integer, Map<Integer, String>> rows = new TreeMap<>();
		int x = 1;
		int y = 1;
		final BufferedReader reader = new BufferedReader(
				new InputStreamReader(new ByteArrayInputStream(data), StandardCharsets.UTF_8));
		String line;
		while ((line = reader.readLine()) != null) {
			if (line.startsWith("E") && ((line.length() == 1) || (line.charAt(1) == '\r'))) {
				break;
			}
			if ((line.length() < 2) || (line.charAt(1) != ';')) {
				continue;
			}
			final char record = line.charAt(0);
			if ((record != 'C') && (record != 'F')) {
				continue;
			}
			String value = null;
			for (final String field : fields(line.substring(2))) {
				if (field.isEmpty()) {
					continue;
				}
				final char op = field.charAt(0);
				if (op == 'X') {
					x = parseOr(field.substring(1), x);
				}
				else if (op == 'Y') {
					y = parseOr(field.substring(1), y);
				}
				else if ((op == 'K') && (record == 'C')) {
					value = field.substring(1);
				}
			}
			if (value != null) {
				Map<Integer, String> row = rows.get(y);
				if (row == null) {
					row = new TreeMap<>();
					rows.put(y, row);
				}
				row.put(x, value);
			}
		}
		int maxX = 1;
		int maxY = 1;
		for (final Map.Entry<Integer, Map<Integer, String>> row : rows.entrySet()) {
			maxY = Math.max(maxY, row.getKey());
			for (final Integer column : row.getValue().keySet()) {
				maxX = Math.max(maxX, column);
			}
		}
		final StringBuilder out = new StringBuilder(data.length / 2);
		out.append("ID;PWXL;N;E\n");
		out.append("B;X").append(maxX).append(";Y").append(maxY).append(";D0\n");
		for (final Map.Entry<Integer, Map<Integer, String>> row : rows.entrySet()) {
			final Map<Integer, String> cells = row.getValue();
			if (!cells.containsKey(1)) {
				continue; // a row without its key in the first column cannot be looked up
			}
			for (final Map.Entry<Integer, String> cell : cells.entrySet()) {
				out.append("C;X").append(cell.getKey());
				if (cell.getKey() == 1) {
					out.append(";Y").append(row.getKey());
				}
				out.append(";K").append(cell.getValue()).append('\n');
			}
		}
		out.append("E\n");
		return out.toString().getBytes(StandardCharsets.UTF_8);
	}

	/** Splits a record's fields at ';', keeping an escaped ";;" (a literal semicolon) inside its field. */
	static List<String> fields(final String text) {
		final List<String> fields = new ArrayList<>();
		final StringBuilder current = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			final char c = text.charAt(i);
			if (c == ';') {
				if (((i + 1) < text.length()) && (text.charAt(i + 1) == ';')) {
					current.append(";;");
					i++;
					continue;
				}
				fields.add(current.toString());
				current.setLength(0);
			}
			else if (c != '\r') {
				current.append(c);
			}
		}
		fields.add(current.toString());
		return fields;
	}

	private static int parseOr(final String text, final int fallback) {
		try {
			return Integer.parseInt(text.trim());
		}
		catch (final NumberFormatException e) {
			return fallback;
		}
	}
}
