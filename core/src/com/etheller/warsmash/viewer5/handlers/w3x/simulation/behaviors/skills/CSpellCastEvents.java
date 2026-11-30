package com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.skills;

import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.skills.CAbilitySpellBase;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityTarget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehavior;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.timers.CTimer;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.JassGameEventsWar3;

/**
 * The five spell events of one cast by a {@link CAbilitySpellBase} spell, as retail Warcraft III 1.31 raises
 * them (recorded by the spell_events parity micro-test):
 * <ul>
 * <li>CHANNEL then CAST when the caster begins the cast; a handler that gives the caster another order there
 * cancels the spell before any mana is spent;</li>
 * <li>EFFECT at the cast point, before the mana is spent and the effect applied;</li>
 * <li>FINISH then ENDCAST once the backswing after the cast point is over (or a channel ends by itself);
 * from the effect on, GetSpellTargetUnit is null in them for a unit-target spell;</li>
 * <li>a cast cancelled before its effect raises ENDCAST at once (target still known) and FINISH at the
 * moment the effect would have come; a cast cancelled during its backswing raises ENDCAST at once and FINISH
 * when the backswing would have ended; an interrupted channel raises ENDCAST only.</li>
 * </ul>
 * A no-target spell reports its caster as GetSpellTargetUnit in every event.
 */
final class CSpellCastEvents {
	private final CUnit unit;
	private final CAbilitySpellBase ability;
	private AbilityTarget target;
	private boolean started;
	private boolean effectDone;
	private boolean channelSpell;
	private boolean ended;
	private int startTick;

	CSpellCastEvents(final CUnit unit, final CAbilitySpellBase ability) {
		this.unit = unit;
		this.ability = ability;
	}

	/** A new cast at the given target (null for a no-target spell). */
	void reset(final AbilityTarget target) {
		this.target = target;
		this.started = false;
		this.effectDone = false;
		this.channelSpell = false;
		this.ended = false;
		this.startTick = 0;
	}

	boolean isStarted() {
		return this.started;
	}

	/**
	 * CHANNEL then CAST.
	 *
	 * @return the caster's new behavior if a handler replaced the cast, else null
	 */
	CBehavior begin(final CSimulation game) {
		this.started = true;
		this.startTick = game.getGameTurnTick();
		final CBehavior before = this.unit.getCurrentBehavior();
		fire(game, JassGameEventsWar3.EVENT_UNIT_SPELL_CHANNEL, this.target);
		if (this.unit.getCurrentBehavior() != before) {
			return this.unit.getCurrentBehavior();
		}
		fire(game, JassGameEventsWar3.EVENT_UNIT_SPELL_CAST, this.target);
		if (this.unit.getCurrentBehavior() != before) {
			return this.unit.getCurrentBehavior();
		}
		return null;
	}

	/**
	 * EFFECT, before the mana is spent.
	 *
	 * @return the caster's new behavior if a handler replaced the cast, else null
	 */
	CBehavior effect(final CSimulation game) {
		final CBehavior before = this.unit.getCurrentBehavior();
		fire(game, JassGameEventsWar3.EVENT_UNIT_SPELL_EFFECT, this.target);
		if (this.unit.getCurrentBehavior() != before) {
			return this.unit.getCurrentBehavior();
		}
		return null;
	}

	/** The effect was applied; a channeling spell keeps the caster busy until its channel ends. */
	void effectApplied(final boolean channeling) {
		this.effectDone = true;
		this.channelSpell = channeling;
	}

	/** The cast ran to its end: FINISH then ENDCAST. */
	void completed(final CSimulation game) {
		if (!this.started || this.ended) {
			return;
		}
		this.ended = true;
		fireTargetCleared(game, JassGameEventsWar3.EVENT_UNIT_SPELL_FINISH);
		fireTargetCleared(game, JassGameEventsWar3.EVENT_UNIT_SPELL_ENDCAST);
	}

	/** The caster's cast behavior ended before {@link #completed}: cancelled by another order, a stun, death... */
	void interrupted(final CSimulation game) {
		if (!this.started || this.ended) {
			return;
		}
		this.ended = true;
		final int castPointTicks = ticks(this.unit.getUnitType().getCastPoint());
		if (!this.effectDone) {
			fire(game, JassGameEventsWar3.EVENT_UNIT_SPELL_ENDCAST, this.target);
			scheduleFinish(game, this.startTick + castPointTicks);
		}
		else {
			fireTargetCleared(game, JassGameEventsWar3.EVENT_UNIT_SPELL_ENDCAST);
			if (!this.channelSpell) {
				scheduleFinish(game,
						this.startTick + castPointTicks + ticks(this.unit.getUnitType().getCastBackswingPoint()));
			}
		}
	}

	private void scheduleFinish(final CSimulation game, final int fireTick) {
		final AbilityTarget castTarget = this.target;
		final CTimer timer = new CTimer() {
			@Override
			public void onFire(final CSimulation simulation) {
				fireTargetCleared(simulation, JassGameEventsWar3.EVENT_UNIT_SPELL_FINISH, castTarget);
			}
		};
		timer.setTimeoutTime(Math.max(0, fireTick - game.getGameTurnTick()) * WarsmashConstants.SIMULATION_STEP_TIME);
		timer.start(game);
	}

	/**
	 * A cast point or backswing in whole game ticks, rounded up: 0.5 s is 10 ticks (not the 9 that truncating
	 * 0.5f / 0.05f gives) and the Paladin's 1.67 s backswing ends on the 34th tick, after a Storm Bolt cast at
	 * the same moment takes effect (parity suite spell_events).
	 */
	static int ticks(final float seconds) {
		return (int) Math.ceil((seconds / WarsmashConstants.SIMULATION_STEP_TIME) - 0.001f);
	}

	private void fire(final CSimulation game, final JassGameEventsWar3 eventId, final AbilityTarget eventTarget) {
		this.unit.fireSpellEvents(game, eventId, this.ability, eventTarget);
	}

	private void fireTargetCleared(final CSimulation game, final JassGameEventsWar3 eventId) {
		fireTargetCleared(game, eventId, this.target);
	}

	private void fireTargetCleared(final CSimulation game, final JassGameEventsWar3 eventId,
			final AbilityTarget castTarget) {
		if (this.unit.isDead() && (eventId == JassGameEventsWar3.EVENT_UNIT_SPELL_FINISH)) {
			return;
		}
		if (castTarget == null) {
			// a no-target spell keeps reporting its caster
			this.unit.fireSpellEvents(game, eventId, this.ability, null);
		}
		else {
			this.unit.fireSpellEventsTargetCleared(game, eventId, this.ability);
		}
	}
}
