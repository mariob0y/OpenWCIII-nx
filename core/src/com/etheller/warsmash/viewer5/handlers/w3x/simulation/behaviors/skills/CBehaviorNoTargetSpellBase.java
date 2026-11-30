package com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.skills;

import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.inventory.CAbilityInventory;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.skills.CAbilitySpellBase;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehavior;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehaviorCategory;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehaviorVisitor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.CommandStringErrorKeys;

public class CBehaviorNoTargetSpellBase implements CBehavior {
	protected final CUnit unit;
	protected final CAbilitySpellBase ability;
	private int castStartTick = 0;
	private boolean doneEffect = false;
	private boolean channeling = true;
	private final CSpellCastEvents spellEvents;

	public CBehaviorNoTargetSpellBase(final CUnit unit, final CAbilitySpellBase ability) {
		this.unit = unit;
		this.ability = ability;
		this.spellEvents = new CSpellCastEvents(unit, ability);
	}

	public CBehaviorNoTargetSpellBase reset() {
		this.castStartTick = 0;
		this.doneEffect = false;
		this.channeling = true;
		this.spellEvents.reset(null);
		return this;
	}

	@Override
	public CBehavior update(final CSimulation simulation) {
		this.unit.getUnitAnimationListener().playAnimation(false, this.ability.getCastingPrimaryTag(),
				this.ability.getCastingSecondaryTags(), 1.0f, true);
		if (this.castStartTick == 0) {
			if (!this.spellEvents.isStarted()) {
				final CBehavior replaced = this.spellEvents.begin(simulation);
				if (replaced != null) {
					return replaced;
				}
			}
			this.castStartTick = simulation.getGameTurnTick();
		}
		final int ticksSinceCast = simulation.getGameTurnTick() - this.castStartTick;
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
				if (!this.unit.chargeManaForSpell(simulation, this.ability.getManaCost())) {
					simulation.getCommandErrorListener().showInterfaceError(this.unit.getPlayerIndex(), CommandStringErrorKeys.NOT_ENOUGH_MANA);
					return this.unit.pollNextOrderBehavior(simulation);
				}
				this.unit.beginCooldown(simulation, this.ability.getCooldownId(), this.ability.getCooldown());
				// warsmash-nx: a spell cast from an item uses up its charge only now, when it takes effect
				if (!this.ability.consumesItemChargeOnEffect()) {
					CAbilityInventory.useItemCharge(simulation, this.unit, this.ability.getItem());
				}
				this.channeling = this.ability.doEffect(simulation, this.unit, null);
				this.spellEvents.effectApplied(this.channeling);
				if (this.channeling) {
					simulation.unitLoopSoundEffectEvent(this.unit, this.ability.getAlias());
				} else {
					simulation.unitSoundEffectEvent(this.unit, this.ability.getAlias());
				}
			}
			this.channeling = this.channeling && this.ability.doChannelTick(simulation, this.unit, null);
			if (wasEffectDone && wasChanneling && !this.channeling) {
				this.ability.doChannelEnd(simulation, this.unit, null, false);
				simulation.unitStopSoundEffectEvent(this.unit, this.ability.getAlias());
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
	public void begin(final CSimulation game) {
	}

	@Override
	public void end(final CSimulation game, final boolean interrupted) {
		if (this.doneEffect && this.channeling) {
			this.channeling = false;
			this.ability.doChannelEnd(game, this.unit, null, interrupted);
			game.unitStopSoundEffectEvent(this.unit, this.ability.getAlias());
		}
		this.spellEvents.interrupted(game);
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
	public <T> T visit(final CBehaviorVisitor<T> visitor) {
		return visitor.accept(this);
	}

	@Override
	public CBehaviorCategory getBehaviorCategory() {
		return CBehaviorCategory.SPELL;
	}
}
