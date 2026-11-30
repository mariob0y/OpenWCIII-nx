package com.etheller.warsmash.desktop.tools.parity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.etheller.warsmash.desktop.tools.parity.TraceParser.ApproxValue;
import com.etheller.warsmash.desktop.tools.parity.TraceParser.ParityTrace;

/**
 * Two-tier differential comparator between a retail Warcraft III 1.31.1 baseline
 * {@link ParityTrace} and an OpenWCIII {@link ParityTrace}.
 */
public final class TraceDiffer {
	private TraceDiffer() {
	}

	public static final class Mismatch {
		public final String kind;
		public final String key;
		public final String expected;
		public final String actual;
		public final String detail;

		public Mismatch(
				final String kind,
				final String key,
				final String expected,
				final String actual,
				final String detail) {
			this.kind = kind;
			this.key = key;
			this.expected = expected;
			this.actual = actual;
			this.detail = detail;
		}

		@Override
		public String toString() {
			final StringBuilder sb = new StringBuilder();
			sb.append('[').append(this.kind).append("] ").append(this.key)
					.append(": retail=").append(this.expected)
					.append(" vs openwciii=").append(this.actual);
			if ((this.detail != null) && !this.detail.isEmpty()) {
				sb.append(" (").append(this.detail).append(')');
			}
			return sb.toString();
		}
	}

	public static final class DiffResult {
		public final String testName;
		public final int matched;
		public final int total;
		public final List<Mismatch> mismatches = new ArrayList<>();

		public DiffResult(final String testName, final int matched, final int total) {
			this.testName = testName;
			this.matched = matched;
			this.total = total;
		}

		public boolean passed() {
			return this.mismatches.isEmpty() && (this.total > 0);
		}

		public String formatReport() {
			final StringBuilder sb = new StringBuilder();
			sb.append(passed() ? "PASS" : "FAIL")
					.append(" [").append(this.testName).append("] ")
					.append(this.matched).append('/').append(this.total).append(" checks matched");
			if (!this.mismatches.isEmpty()) {
				sb.append(" (").append(this.mismatches.size()).append(" mismatches)");
				for (final Mismatch m : this.mismatches) {
					sb.append("\n  - ").append(m);
				}
			}
			return sb.toString();
		}
	}

	public static DiffResult diff(
			final String testName,
			final ParityTrace retail,
			final ParityTrace openWciii) {
		final List<Mismatch> mismatches = new ArrayList<>();
		int matched = 0;
		int total = 0;

		if (!retail.complete) {
			mismatches.add(new Mismatch("META", "complete", "true", "false",
					"Retail WC3 trace missing PARITY_TRACE_DONE"));
		}
		if (!openWciii.complete) {
			mismatches.add(new Mismatch("META", "complete", "true", "false",
					"OpenWCIII trace missing PARITY_TRACE_DONE"));
		}

		// 1. Strict EQ keys.
		final Set<String> eqKeys = new LinkedHashSet<>();
		eqKeys.addAll(retail.exact.keySet());
		eqKeys.addAll(openWciii.exact.keySet());
		for (final String key : eqKeys) {
			total++;
			final String exp = retail.exact.get(key);
			final String act = openWciii.exact.get(key);
			if (Objects.equals(exp, act)) {
				matched++;
			}
			else {
				mismatches.add(new Mismatch("EQ", key, String.valueOf(exp), String.valueOf(act), ""));
			}
		}

		// 2. Bounded-tolerance APPROX keys.
		final Set<String> approxKeys = new LinkedHashSet<>();
		approxKeys.addAll(retail.approx.keySet());
		approxKeys.addAll(openWciii.approx.keySet());
		for (final String key : approxKeys) {
			total++;
			final ApproxValue exp = retail.approx.get(key);
			final ApproxValue act = openWciii.approx.get(key);
			if ((exp == null) || (act == null)) {
				mismatches.add(new Mismatch("APPROX", key,
						exp == null ? "<missing>" : exp.raw,
						act == null ? "<missing>" : act.raw,
						"missing entry"));
			}
			else {
				final double tol = Math.max(exp.tolerance, act.tolerance);
				final double delta = Math.abs(exp.value - act.value);
				if (delta <= tol) {
					matched++;
				}
				else {
					mismatches.add(new Mismatch("APPROX", key, exp.raw, act.raw,
							String.format("delta=%.4f > tol=%.4f", delta, tol)));
				}
			}
		}

		// 3. Ordered EVENT sequence.
		final int maxEvents = Math.max(retail.events.size(), openWciii.events.size());
		for (int i = 0; i < maxEvents; i++) {
			total++;
			final String exp = i < retail.events.size() ? retail.events.get(i) : "<missing>";
			final String act = i < openWciii.events.size() ? openWciii.events.get(i) : "<missing>";
			if (Objects.equals(exp, act)) {
				matched++;
			}
			else {
				mismatches.add(new Mismatch("EVENT", "#" + i, exp, act, ""));
			}
		}

		final DiffResult result = new DiffResult(testName, matched, total);
		result.mismatches.addAll(mismatches);
		return result;
	}
}
