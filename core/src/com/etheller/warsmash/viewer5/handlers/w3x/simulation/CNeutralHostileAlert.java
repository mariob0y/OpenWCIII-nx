package com.etheller.warsmash.viewer5.handlers.w3x.simulation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.data.CUnitRace;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CAllianceType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayer;

/**
 * Warcraft III's alert on a Neutral Hostile structure (parity suite hostile_zero_damage, campaign human03).
 * Every structure scans every 3 s, the first time 3 s plus a fraction of a second (a whole number of ticks
 * under 1 s, drawn per structure in creation order) after it is made. When it is Neutral Hostile's, every unit
 * that was not in range at its previous scan raises one EVENT_UNIT_DAMAGED on it for 0 from that unit. In range:
 * centre to centre within 800 plus the unit's collision size. Counted: living units of a player Neutral Hostile
 * treats as an enemy, not structures, not hidden, not paused, not critters; invulnerable units count. Neutral
 * Passive's and other players' structures raise nothing, and neither do Neutral Hostile's units.
 */
public final class CNeutralHostileAlert {
	private static final int PERIOD_TICKS = Math.round(3f / WarsmashConstants.SIMULATION_STEP_TIME);
	private static final int PHASE_TICKS = Math.round(1f / WarsmashConstants.SIMULATION_STEP_TIME);
	private static final float RANGE = 800f;
	private static final int NEUTRAL_HOSTILE = WarsmashConstants.MAX_PLAYERS - 4;

	private int nextScanTick;
	private Set<CUnit> inRange = new HashSet<>();

	public CNeutralHostileAlert(final CSimulation game) {
		this.nextScanTick = game.getGameTurnTick() + PERIOD_TICKS
				+ game.getStructureAlertRandom().nextInt(PHASE_TICKS);
	}

	public void update(final CSimulation game, final CUnit structure) {
		if (game.getGameTurnTick() < this.nextScanTick) {
			return;
		}
		this.nextScanTick += PERIOD_TICKS;
		if (structure.getPlayerIndex() != NEUTRAL_HOSTILE) {
			this.inRange.clear();
			return;
		}
		final CPlayer neutralHostile = game.getPlayer(NEUTRAL_HOSTILE);
		final Set<CUnit> found = new HashSet<>();
		final List<CUnit> alerts = new ArrayList<>();
		for (final CUnit unit : game.getUnits()) {
			if ((unit == structure) || unit.isDead() || unit.isHidden() || unit.isPaused() || unit.isBuilding()
					|| (unit.getUnitType().getRace() == CUnitRace.CRITTERS)
					|| neutralHostile.hasAlliance(unit.getPlayerIndex(), CAllianceType.PASSIVE)
					|| (StrictMath.hypot(unit.getX() - structure.getX(), unit.getY() - structure.getY()) > (RANGE
							+ unit.getUnitType().getCollisionSize()))) {
				continue;
			}
			found.add(unit);
			if (!this.inRange.contains(unit)) {
				alerts.add(unit);
			}
		}
		this.inRange = found;
		for (final CUnit source : alerts) {
			if (structure.isDead()) {
				return;
			}
			structure.fireZeroDamageEvent(source);
		}
	}
}
