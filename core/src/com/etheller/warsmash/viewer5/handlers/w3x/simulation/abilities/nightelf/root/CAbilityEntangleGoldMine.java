package com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.nightelf.root;

import java.util.EnumSet;
import java.util.List;

import com.etheller.interpreter.ast.function.JassFunction;
import com.etheller.interpreter.ast.scope.GlobalScope;
import com.etheller.interpreter.ast.scope.TriggerExecutionScope;
import com.etheller.interpreter.ast.scope.trigger.RemovableTriggerEvent;
import com.etheller.interpreter.ast.scope.trigger.Trigger;
import com.etheller.interpreter.ast.value.JassValue;
import com.etheller.warsmash.units.GameObject;
import com.etheller.warsmash.util.War3ID;
import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.AnimationTokens.PrimaryTag;
import com.etheller.warsmash.viewer5.handlers.w3x.AnimationTokens.SecondaryTag;
import com.etheller.warsmash.viewer5.handlers.w3x.SequenceUtils;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CWidget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.CAbility;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.build.CAbilityBuildInProgress;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.mine.CAbilityGoldMinable;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.skills.CAbilityTargetSpellBase;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityTarget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityTargetVisitor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.types.definitions.impl.AbilityFields;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehavior;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehaviorCategory;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehaviorVisitor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CRangedBehavior;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.build.AbilityDisableWhileUnderConstructionVisitor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.CTargetType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.orders.OrderIds;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CMapControl;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.enumtypes.CEffectType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.AbilityActivationReceiver;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.AbilityTargetCheckReceiver;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.CommandStringErrorKeys;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.SimulationRenderComponent;

public class CAbilityEntangleGoldMine extends CAbilityTargetSpellBase {
	private War3ID resultingTypeId;

	private RemovableTriggerEvent mineDeathEvent;
	private final Trigger mineDeathTrigger = new Trigger();
	private CUnit entangledMine;
	private SimulationRenderComponent unitRootsRenderComponent;
	private int autoEntangleStartTick = -1;

	public CAbilityEntangleGoldMine(final int handleId, final War3ID alias) {
		super(handleId, alias);
	}

	@Override
	public void onRemoveDisabled(final CSimulation game, final CUnit unit) {
		if (this.entangledMine != null) {
			unentangle(game);
		}
	}

	@Override
	public void onAdd(final CSimulation game, final CUnit unit) {
		super.onAdd(game, unit);
		this.autoEntangleStartTick = game.getGameTurnTick();
	}

	/**
	 * A computer player's tree entangles a gold mine in range by itself, with no order and no AI script: it
	 * looks every 0.5 s from when it is made, and the nearest mine is replaced by an entangled one at once (parity
	 * suite ai_entangle:
	 * trees made at run time entangle 0.50-0.58 s later, ones made during map initialization by 0.55 s; a mine
	 * 500 away is taken, one 800 away is not, the user's tree never takes one; campaign nightelf06: players 5
	 * and 11 own entangled mines by 2 s next to their corrupted trees).
	 */
	@Override
	public void onTick(final CSimulation game, final CUnit unit) {
		super.onTick(game, unit);
		if ((this.entangledMine != null) || (this.autoEntangleStartTick < 0)) {
			return;
		}
		final int elapsed = game.getGameTurnTick() - this.autoEntangleStartTick;
		if ((elapsed <= 0) || ((elapsed % AUTO_ENTANGLE_PERIOD_TICKS) != 0)) {
			return;
		}
		if (isDisabled() || unit.isDead() || unit.isHidden() || unit.isConstructing()
				|| (game.getPlayer(unit.getPlayerIndex()).getController() != CMapControl.COMPUTER)) {
			return;
		}
		CUnit best = null;
		double bestDistance = Double.MAX_VALUE;
		for (final CUnit mine : game.getUnits()) {
			final CAbilityGoldMinable goldMineData = mine.getGoldMineData();
			if ((goldMineData == null) || !goldMineData.isBaseMine() || mine.isDead() || mine.isHidden()
					|| !unit.canReach(mine, getCastRange())) {
				continue;
			}
			final double distance = unit.distance(mine);
			if (distance < bestDistance) {
				best = mine;
				bestDistance = distance;
			}
		}
		if (best != null) {
			entangle(game, unit, best, true);
		}
		else if (!this.aiTownMineOrdered && (game.getAiEnvironment(unit.getPlayerIndex()) != null)) {
			orderAiTownMine(game, unit);
		}
	}

	/**
	 * A computer player running an AI sends its tree to the town's mine: the base mine nearest the player's start
	 * location within AI_TOWN_MINE_RADIUS, taken by the player's rooted tree nearest that mine, ordered at the 0.5 s
	 * check (parity suite ai_entangle_campaign: the tree on the start location holds the entangle order from 0.55 s
	 * for the mine 780 away; campaign nightelf02: player 4's Tree of Ages entangles the mine 1690 from its start
	 * location; parity suite ai_entangle_reach: no tree goes to a mine 2380 or more from the start location. The
	 * radius lies between those two; 2000 is not measured).
	 */
	private void orderAiTownMine(final CSimulation game, final CUnit unit) {
		final CAbilityRoot root = unit.getFirstAbilityOfType(CAbilityRoot.class);
		final float[] start = game.getPlayer(unit.getPlayerIndex()).getStartLocation();
		if ((root == null) || !root.isRooted() || (start == null)) {
			return;
		}
		CUnit townMine = null;
		double townMineDistance = AI_TOWN_MINE_RADIUS;
		for (final CUnit mine : game.getUnits()) {
			final CAbilityGoldMinable goldMineData = mine.getGoldMineData();
			if ((goldMineData == null) || !goldMineData.isBaseMine() || mine.isDead() || mine.isHidden()) {
				continue;
			}
			final double distance = StrictMath.hypot(mine.getX() - start[0], mine.getY() - start[1]);
			if (distance <= townMineDistance) {
				townMine = mine;
				townMineDistance = distance;
			}
		}
		if (townMine == null) {
			return;
		}
		final double ownDistance = StrictMath.hypot(unit.getX() - townMine.getX(), unit.getY() - townMine.getY());
		for (final CUnit other : game.getUnits()) {
			if ((other == unit) || other.isDead() || (other.getPlayerIndex() != unit.getPlayerIndex())) {
				continue;
			}
			final CAbilityRoot otherRoot = other.getFirstAbilityOfType(CAbilityRoot.class);
			if ((otherRoot == null) || !otherRoot.isRooted()
					|| (other.getFirstAbilityOfType(CAbilityEntangleGoldMine.class) == null)) {
				continue;
			}
			if (StrictMath.hypot(other.getX() - townMine.getX(), other.getY() - townMine.getY()) < ownDistance) {
				return;
			}
		}
		this.aiTownMineOrdered = true;
		game.getDefaultPlayerUnitOrderExecutor(unit.getPlayerIndex()).issueTargetOrder(unit.getHandleId(),
				getHandleId(), OrderIds.entangle, townMine.getHandleId(), false);
	}

	private static final int AUTO_ENTANGLE_PERIOD_TICKS = Math.round(0.5f / WarsmashConstants.SIMULATION_STEP_TIME);
	private static final double AI_TOWN_MINE_RADIUS = 2000;
	private boolean aiTownMineOrdered;

	@Override
	public int getBaseOrderId() {
		return OrderIds.entangle;
	}

	@Override
	public void populateData(final GameObject worldEditorAbility, final int level) {
		final String resultingType = worldEditorAbility.getFieldAsString(AbilityFields.UNIT_ID + level, 0);
		this.resultingTypeId = resultingType.length() == 4 ? War3ID.fromString(resultingType) : War3ID.NONE;

		setCastingPrimaryTag(PrimaryTag.STAND);
		setCastingSecondaryTags(SequenceUtils.EMPTY);

		final EnumSet<CTargetType> targetsAllowed = getTargetsAllowed();
		// this ability ignores vulnerabilities, and will target invulnerable mines
		targetsAllowed.add(CTargetType.INVULNERABLE);
		targetsAllowed.add(CTargetType.VULNERABLE);
		setTargetsAllowed(targetsAllowed);
	}

	@Override
	public void checkCanTarget(final CSimulation game, final CUnit unit, int orderId, final CWidget target,
			final AbilityTargetCheckReceiver<CWidget> receiver) {
		if (orderId == OrderIds.entangleinstant) {
			if (target instanceof CUnit mine && mine.getGoldMineData() != null
					&& mine.getGoldMineData().isBaseMine() && !mine.isHidden()) {
				if (mine.canBeTargetedBy(game, unit, false, getTargetsAllowed(), receiver)) receiver.targetOk(mine);
			}
			else {
				receiver.targetCheckFailed(CommandStringErrorKeys.MUST_TARGET_A_GOLD_MINE);
			}
			return;
		}
		super.checkCanTarget(game, unit, orderId, target, receiver);
	}

	@Override
	protected void innerCheckCanTarget(final CSimulation game, final CUnit unit, final int orderId,
			final CWidget target, final AbilityTargetCheckReceiver<CWidget> receiver) {
		final CUnit unitTarget = target.visit(AbilityTargetVisitor.UNIT);
		if (unitTarget != null) {
			if (unitTarget.getGoldMineData() != null && unitTarget.getGoldMineData().isBaseMine() && !unitTarget.isHidden()) {
				if (unit.getFirstAbilityOfType(CAbilityRoot.class) != null) {
					// a tree takes the order whatever the range, and on a mine its player cannot see; begin
					// decides what comes of it (parity suite entangle_far_order: IssueTargetOrder returns true
					// for a mine 780 from a rooted Tree of Ages at midnight, the mine masked for its player)
					if (unitTarget.canBeTargetedBy(game, unit, false, getTargetsAllowed(), receiver)) {
						receiver.targetOk(target);
					}
				}
				else {
					super.innerCheckCanTarget(game, unit, orderId, target, receiver);
				}
			}
			else {
				receiver.targetCheckFailed(CommandStringErrorKeys.MUST_TARGET_A_GOLD_MINE);
			}
		}
		else {
			receiver.targetCheckFailed(CommandStringErrorKeys.MUST_TARGET_A_UNIT_WITH_THIS_ACTION);
		}
	}

	@Override
	protected void innerCheckCanUse(final CSimulation game, final CUnit unit, final int orderId,
			final AbilityActivationReceiver receiver) {
		if (this.entangledMine != null) {
			receiver.disabled();
		}
		else {
			super.innerCheckCanUse(game, unit, orderId, receiver);
		}
	}

	@Override
	public boolean checkBeforeQueue(final CSimulation game, final CUnit caster, final int orderId, final AbilityTarget target) {
		if (orderId == OrderIds.entangleinstant) {
			if (!isDisabled() && this.entangledMine == null && target instanceof CUnit mine && !mine.isDead()
					&& !mine.isHidden()) {
				entangle(game, caster, mine, true);
			}
			return false;
		}
		return super.checkBeforeQueue(game, caster, orderId, target);
	}

	/**
	 * A tree's entangle order (parity suite entangle_far_order): a rooted tree in range entangles the mine at
	 * once, ignoring its cast point (the mine is a 10% construction within 0.25 s and the order is over); a
	 * computer player's rooted tree out of range uproots, walks into range, roots and then entangles, all under
	 * the entangle order; any other tree drops the order.
	 */
	@Override
	public CBehavior begin(final CSimulation game, final CUnit caster, final int orderId, final CWidget target) {
		final CAbilityRoot root = caster.getFirstAbilityOfType(CAbilityRoot.class);
		if ((root == null) || !(target instanceof CUnit)) {
			return super.begin(game, caster, orderId, target);
		}
		final CUnit mine = (CUnit) target;
		if (root.isRooted() && (this.entangledMine == null)) {
			if (caster.canReach(mine, getCastRange())) {
				entangle(game, caster, mine, false);
			}
			else if (game.getPlayer(caster.getPlayerIndex()).getController() == CMapControl.COMPUTER) {
				return new CBehaviorEntangleFromAfar(caster, root, mine);
			}
		}
		return caster.pollNextOrderBehavior(game);
	}

	@Override
	public boolean doEffect(final CSimulation simulation, final CUnit unit, final AbilityTarget target) {
		if (target instanceof CUnit mine) entangle(simulation, unit, mine, false);
		return false;
	}

	private void entangle(final CSimulation simulation, final CUnit unit, final CUnit unitTarget, final boolean instant) {
		final CAbilityGoldMinable goldMineData = unitTarget.getGoldMineData();
		if (goldMineData != null && goldMineData.isBaseMine()) {
			unitTarget.setHidden(true);
			unitTarget.setPaused(true);
			// == stuff copied from build behavior ==
			this.entangledMine = simulation.createUnit(this.resultingTypeId, unit.getPlayerIndex(),
					unitTarget.getX(), unitTarget.getY(), simulation.getGameplayConstants().getBuildingAngle());

			if (!instant) {
				this.entangledMine.setConstructing(true);
				this.entangledMine.setLife(simulation,
						this.entangledMine.getMaximumLife() * WarsmashConstants.BUILDING_CONSTRUCT_START_LIFE);
				this.entangledMine.add(simulation,
						new CAbilityBuildInProgress(simulation.getHandleIdAllocator().createId()));
				for (final CAbility ability : this.entangledMine.getAbilities()) {
					ability.visit(AbilityDisableWhileUnderConstructionVisitor.INSTANCE);
				}
				unit.checkDisabledAbilities(simulation, true);
				simulation.getPlayer(unit.getPlayerIndex()).addTechtreeInProgress(this.resultingTypeId);
			}
			else {
				simulation.getPlayer(unit.getPlayerIndex()).addTechtreeUnlocked(simulation, this.resultingTypeId);
			}
			this.entangledMine.setFoodUsed(this.entangledMine.getUnitType().getFoodUsed());
			simulation.unitConstructedEvent(unit, this.entangledMine);
			// == end stuff copied from build behavior (this was noted in case it refactors
			// to a common subroutine later) ==

			this.entangledMine.getOverlayedGoldMineData().setParentMine(unitTarget, goldMineData);
			this.unitRootsRenderComponent = simulation.createPersistentSpellEffectOnUnit(unit, getAlias(),
					CEffectType.CASTER, 0);

			setIconShowing(false);
			setPermanent(true);
			// TODO maybe don't literally use a Trigger type (?) or else use it for
			// everything to be consistent:
			if (this.mineDeathEvent != null) {
				this.mineDeathEvent.remove();
			}
			this.mineDeathTrigger.reset();
			this.mineDeathEvent = this.entangledMine.addDeathEvent(simulation.getGlobalScope(),
					this.mineDeathTrigger);
			this.mineDeathTrigger.addAction(new JassFunction() {
				@Override
				public JassValue call(final List<JassValue> arguments, final GlobalScope globalScope,
						final TriggerExecutionScope triggerScope) {
					unentangle(simulation);
					return null;
				}
			});
		}
	}

	public void unentangle(final CSimulation game) {
		if (this.entangledMine != null) {
			this.entangledMine.kill(game);
			this.entangledMine = null;
		}
		if (this.unitRootsRenderComponent != null) {
			this.unitRootsRenderComponent.remove();
		}
		setIconShowing(true);
		setPermanent(false);
		if (this.mineDeathEvent != null) {
			this.mineDeathEvent.remove();
			this.mineDeathEvent = null;
		}
	}

	/**
	 * A computer player's rooted tree going to a mine out of range (parity suite entangle_far_order: a Tree of
	 * Ages ordered at 0.5 s stands until 3.0 s while it uproots (its uproot time, 2.5 s), walks at its speed until
	 * the mine is in range, stands 2.5 s while it roots (its root time) and then entangles: the mine is a 10%
	 * construction at about 12 s; GetUnitCurrentOrder reads entangle throughout).
	 */
	private final class CBehaviorEntangleFromAfar implements CRangedBehavior {
		private static final int UPROOTING = 0;
		private static final int WALKING = 1;
		private static final int ROOTING = 2;

		private final CUnit unit;
		private final CAbilityRoot root;
		private final CUnit mine;
		private int phase = UPROOTING;
		private int phaseEndTick = -1;

		CBehaviorEntangleFromAfar(final CUnit unit, final CAbilityRoot root, final CUnit mine) {
			this.unit = unit;
			this.root = root;
			this.mine = mine;
		}

		@Override
		public CBehavior update(final CSimulation game) {
			if (this.mine.isDead() || this.mine.isHidden() || (CAbilityEntangleGoldMine.this.entangledMine != null)) {
				return this.unit.pollNextOrderBehavior(game);
			}
			final int now = game.getGameTurnTick();
			switch (this.phase) {
			case UPROOTING:
				if (this.phaseEndTick < 0) {
					final float duration = this.root.getOffDuration();
					this.phaseEndTick = now + (int) (duration / WarsmashConstants.SIMULATION_STEP_TIME);
					this.unit.getUnitAnimationListener().playAnimationWithDuration(true, PrimaryTag.MORPH,
							SequenceUtils.EMPTY, duration, true);
					return this;
				}
				if (now < this.phaseEndTick) {
					return this;
				}
				this.root.setRooted(false, this.unit, game);
				this.unit.getUnitAnimationListener().playAnimation(false, PrimaryTag.STAND, SequenceUtils.EMPTY, 1.0f,
						true);
				if (this.unit.getUnitAnimationListener().removeSecondaryTag(SecondaryTag.ALTERNATE)) {
					this.unit.getUnitAnimationListener().forceResetCurrentAnimation();
				}
				this.phase = WALKING;
				return this.unit.getMoveBehavior().reset(this.mine, this, false);
			case WALKING:
				if (!isWithinRange(game)) {
					return this.unit.getMoveBehavior().reset(this.mine, this, false);
				}
				this.phase = ROOTING;
				final float duration = this.root.getDuration();
				this.phaseEndTick = now + (int) (duration / WarsmashConstants.SIMULATION_STEP_TIME);
				this.unit.getUnitAnimationListener().playAnimationWithDuration(true, PrimaryTag.MORPH,
						SequenceUtils.EMPTY, duration, true);
				return this;
			default:
				if (now < this.phaseEndTick) {
					return this;
				}
				this.unit.setFacing(game.getGameplayConstants().getRootAngle());
				this.root.setRooted(true, this.unit, game);
				this.unit.getUnitAnimationListener().addSecondaryTag(SecondaryTag.ALTERNATE);
				this.unit.getUnitAnimationListener().playAnimation(false, PrimaryTag.STAND, SequenceUtils.EMPTY, 1.0f,
						true);
				entangle(game, this.unit, this.mine, false);
				return this.unit.pollNextOrderBehavior(game);
			}
		}

		/**
		 * The walking tree's centre within range of the mine's footprint, not counting the tree's own size (parity
		 * suite entangle_far_order: the Tree of Ages walks on at 629 from the mine's centre and stops at 614; with
		 * its collision size counted it would stop near 694).
		 */
		@Override
		public boolean isWithinRange(final CSimulation simulation) {
			return this.unit.canReachToPathing(getCastRange(), this.mine.getFacing(),
					this.mine.getUnitType().getBuildingPathingPixelMap(), this.mine.getX(), this.mine.getY());
		}

		@Override
		public void endMove(final CSimulation game, final boolean interrupted) {
		}

		@Override
		public AbilityTarget getTarget() {
			return this.mine;
		}

		@Override
		public void begin(final CSimulation game) {
		}

		@Override
		public void end(final CSimulation game, final boolean interrupted) {
		}

		@Override
		public int getHighlightOrderId() {
			return OrderIds.entangle;
		}

		@Override
		public boolean interruptable() {
			return true;
		}

		@Override
		public CBehaviorCategory getBehaviorCategory() {
			return CBehaviorCategory.SPELL;
		}

		@Override
		public <T> T visit(final CBehaviorVisitor<T> visitor) {
			return visitor.accept((CRangedBehavior) this);
		}
	}

	@Override
	public void onSetUnitType(final CSimulation game, final CUnit cUnit) {
		super.onSetUnitType(game, cUnit);
		if (this.entangledMine != null) {
			// NOTE: this is getting used here as a quick solution to a problem that is
			// better solved later by making setters (setIconShowing, etc, whatever)
			// use some type of increasing/decreasing count
			setIconShowing(false);
		}
	}

}
