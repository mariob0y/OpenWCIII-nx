package com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.skills;

import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CWidget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.inventory.CAbilityInventory;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.skills.CAbilitySpellBase;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityPointTarget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityTargetStillAliveAndTargetableVisitor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CAbstractRangedBehavior;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehavior;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehaviorCategory;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.CommandStringErrorKeys;

public class CBehaviorTargetSpellBase extends CAbstractRangedBehavior {
	protected final CAbilitySpellBase ability;
	private final AbilityTargetStillAliveAndTargetableVisitor stillAliveVisitor;
	private int castStartTick = 0;
	private boolean doneEffect = false;
	private boolean channeling = false;
	private final CSpellCastEvents spellEvents;

	public CBehaviorTargetSpellBase(final CUnit unit, final CAbilitySpellBase ability) {
		super(unit);
		this.ability = ability;
		this.stillAliveVisitor = new AbilityTargetStillAliveAndTargetableVisitor();
		this.spellEvents = new CSpellCastEvents(unit, ability);
	}

	public CBehavior reset(CSimulation game, final CWidget target) {
		this.castStartTick = 0;
		this.doneEffect = false;
		this.channeling = false;
		this.spellEvents.reset(target);
		return innerReset(game, target, false);
	}

	public CBehavior reset(CSimulation game, final AbilityPointTarget target) {
		this.castStartTick = 0;
		this.doneEffect = false;
		this.channeling = false;
		this.spellEvents.reset(target);
		return innerReset(game, target, false);
	}

	@Override
	public boolean isWithinRange(final CSimulation simulation) {
		if (this.channeling) {
			return true; // dont run away after channeling begins
		}
		final float castRange = this.ability.getCastRange();
		return this.unit.canReach(this.target, castRange);
	}

	@Override
	protected CBehavior update(final CSimulation simulation, final boolean withinFacingWindow) {
		this.unit.getUnitAnimationListener().playAnimation(false, this.ability.getCastingPrimaryTag(),
				this.ability.getCastingSecondaryTags(), 1.0f, true);
		if ((this.castStartTick == 0) && !withinFacingWindow) {
			// the caster turns to face its target before the cast (and its spell events) begin
			return this;
		}
		if (this.castStartTick == 0) {
			if (!this.spellEvents.isStarted()) {
				final CBehavior replaced = this.spellEvents.begin(simulation);
				if (replaced != null) {
					return replaced;
				}
			}
			this.castStartTick = simulation.getGameTurnTick();
		}
		final int castDelayTicks = (int) (this.ability.getCastDelay() / WarsmashConstants.SIMULATION_STEP_TIME);
		final int ticksSinceCast = simulation.getGameTurnTick() - this.castStartTick - castDelayTicks;
		final int castPointTicks = CSpellCastEvents.ticks(this.unit.getUnitType().getCastPoint());
		final int backswingTicks = CSpellCastEvents.ticks(this.unit.getUnitType().getCastBackswingPoint());
		if ((ticksSinceCast >= castPointTicks) || (ticksSinceCast >= backswingTicks)) {
			boolean wasEffectDone = this.doneEffect;
			boolean wasChanneling = this.channeling;
			if (!wasEffectDone) {
				final CBehavior replaced = this.spellEvents.effect(simulation);
				if (replaced != null) {
					return replaced;
				}
				this.doneEffect = true;
				if (!this.unit.chargeManaForSpell(simulation, this.ability.getManaCost(this.target))) {
					simulation.getCommandErrorListener().showInterfaceError(this.unit.getPlayerIndex(),
							CommandStringErrorKeys.NOT_ENOUGH_MANA);
					return this.unit.pollNextOrderBehavior(simulation);
				}
				this.unit.beginCooldown(simulation, this.ability.getCooldownId(), this.ability.getCooldown());
				// warsmash-nx: a spell cast from an item uses up its charge only now, when it takes effect
				if (!this.ability.consumesItemChargeOnEffect()) {
					CAbilityInventory.useItemCharge(simulation, this.unit, this.ability.getItem());
				}
				this.channeling = this.ability.doEffect(simulation, this.unit, this.target);
				this.spellEvents.effectApplied(this.channeling);
				if (this.channeling) {
					simulation.unitLoopSoundEffectEvent(this.unit, this.ability.getAlias());
				}
				else {
					simulation.unitSoundEffectEvent(this.unit, this.ability.getAlias());
				}
			}
			this.channeling = this.channeling && this.ability.doChannelTick(simulation, this.unit, this.target);
			if (wasEffectDone && wasChanneling && !this.channeling) {
				endChannel(simulation, false);
			}
		}
		// the caster is busy for the backswing after the cast point, as in Warcraft III
		if (this.doneEffect && (ticksSinceCast >= (castPointTicks + backswingTicks)) && !this.channeling) {
			this.spellEvents.completed(simulation);
			return this.unit.pollNextOrderBehavior(simulation);
		}
		return this;
	}

	@Override
	protected CBehavior updateOnInvalidTarget(final CSimulation simulation) {
		return this.unit.pollNextOrderBehavior(simulation);
	}

	@Override
	protected boolean checkTargetStillValid(final CSimulation simulation) {
		/*
		 * BELOW: "doneEffect" allows us to channel "at" something that died, if you hit
		 * a bug with that, then fix it here
		 */
		return this.doneEffect || this.target.visit(this.stillAliveVisitor.reset(simulation, this.unit,
				this.ability.getTargetsAllowed()));
	}

	@Override
	protected void resetBeforeMoving(final CSimulation simulation) {
		this.castStartTick = 0;
	}

	@Override
	public void begin(final CSimulation game) {
	}

	@Override
	public void end(final CSimulation game, final boolean interrupted) {
		checkEndChannel(game, interrupted);
		this.spellEvents.interrupted(game);
	}

	@Override
	public void endMove(final CSimulation game, final boolean interrupted) {
		checkEndChannel(game, interrupted);
	}

	private void checkEndChannel(final CSimulation game, final boolean interrupted) {
		if (this.channeling) {
			this.channeling = false;
			endChannel(game, interrupted);
		}
	}

	private void endChannel(CSimulation game, boolean interrupted) {
		game.unitStopSoundEffectEvent(this.unit, this.ability.getAlias());
		this.ability.doChannelEnd(game, this.unit, this.target, interrupted);
	}

	@Override
	public int getHighlightOrderId() {
		return this.ability.getBaseOrderId();
	}

	public CAbilitySpellBase getAbility() {
		return this.ability;
	}

	@Override
	public boolean interruptable() {
		return true;
	}

	@Override
	public boolean acceptsOrders() {
		return !this.channeling || !this.ability.blocksOrdersWhileChanneling();
	}

	@Override
	public CBehaviorCategory getBehaviorCategory() {
		return CBehaviorCategory.SPELL;
	}
}
