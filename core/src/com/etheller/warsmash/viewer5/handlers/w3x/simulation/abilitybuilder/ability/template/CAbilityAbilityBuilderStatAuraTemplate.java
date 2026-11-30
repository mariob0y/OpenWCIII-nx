package com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.ability.template;

import com.etheller.warsmash.util.JavaCompat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.badlogic.gdx.math.Rectangle;
import com.etheller.warsmash.util.War3ID;
import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnitEnumFunction;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.generic.AbilityGenericSingleIconPassiveAbility;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.generic.CBuff;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.buff.ABGenericAuraBuff;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.core.ABLocalStoreKeys;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.parser.template.MeleeRangeTargetOverride;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.parser.template.StatBuffFromDataField;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.parser.template.StatBuffType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilitybuilder.types.impl.CAbilityTypeAbilityBuilderLevelData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.CTargetType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.enumtypes.CEffectType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.unit.CUnitTypeJass;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.unit.NonStackingStatBuff;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.unit.NonStackingStatBuffType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.CWidgetAbilityTargetCheckReceiver;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.SimulationRenderComponent;

public class CAbilityAbilityBuilderStatAuraTemplate extends AbilityGenericSingleIconPassiveAbility {

	private List<CAbilityTypeAbilityBuilderLevelData> levelData;
	private Map<String, Object> localStore;

	private Set<CUnit> auraGroup;
	// Warcraft III 1.31 (parity suite aura_move_speed and its probes): an aura's bonus lasts a while after its last
	// refresh. A sweep every ENTER_GROUP_TICKS refreshes the units in range; a unit no sweep refreshed for
	// BUFF_DURATION_TICKS loses it (Unholy Aura made unavailable with SetPlayerAbilityAvailable stops sweeping, and the
	// hero keeps the bonus until between 3.5 and 4 s later; campaign undeadx07a's intro walks Arthas the same way).
	private final Map<CUnit, Integer> lastRefreshTick = new HashMap<>();
	private int nextSweepTick;
	private int addTick = -1;
	private int pendingLevelTick = -1;
	private static final int SAME_TICK_LEVEL_LAG_TICKS = (int) (2.0 / WarsmashConstants.SIMULATION_STEP_TIME) + 1;

	private static final Rectangle recycleRect = new Rectangle();
	private EnumSet<CTargetType> targetsAllowed = null;
	private float range = 0;

	private War3ID buffId;
	private CBuff buff;

	private SimulationRenderComponent fx;

	private boolean targetMelee = false;
	private boolean targetRange = false;
	private MeleeRangeTargetOverride rangeOverride;

	private String auraStackingKey;

	private List<StatBuffFromDataField> statBuffDataFields;
	private final boolean grantsAttackDamage;
	private float researchDamageBonus;

	private static final int ENTER_GROUP_TICKS = (int) (0.4 / WarsmashConstants.SIMULATION_STEP_TIME);
	private static final int BUFF_DURATION_TICKS = (int) (4.0 / WarsmashConstants.SIMULATION_STEP_TIME);

	// ⚡ Bolt: Cache enum function to prevent per-tick garbage collection overhead
	private CSimulation tickGame;
	private CUnit tickUnit;
	private final CUnitEnumFunction enterAuraEnumFunction = new CUnitEnumFunction() {
		@Override
		public boolean call(final CUnit enumUnit) {
			if (isEligible(tickGame, tickUnit, enumUnit)) {
				if (!auraGroup.contains(enumUnit)) {
					addUnitToAura(tickGame, enumUnit);
				}
				lastRefreshTick.put(enumUnit, tickGame.getGameTurnTick());
			}
			return false;
		}
	};

	private boolean isEligible(final CSimulation game, final CUnit source, final CUnit target) {
		final boolean weaponRestricted = this.grantsAttackDamage || this.rangeOverride != null;
		return source.canReach(target, this.range)
				&& (!weaponRestricted
						|| this.targetMelee && target.isUnitType(CUnitTypeJass.MELEE_ATTACKER)
						|| this.targetRange && target.isUnitType(CUnitTypeJass.RANGED_ATTACKER))
				&& target.canBeTargetedBy(game, source, weaponRestricted, this.targetsAllowed,
						CWidgetAbilityTargetCheckReceiver.INSTANCE.reset());
	}

	public CAbilityAbilityBuilderStatAuraTemplate(int handleId, War3ID code, War3ID alias,
			List<CAbilityTypeAbilityBuilderLevelData> levelData, Map<String, Object> localStore,
			List<StatBuffFromDataField> statBuffDataFields, MeleeRangeTargetOverride meleeRangeTargetOverride) {
		super(code, alias, handleId);
		this.levelData = levelData;
		this.localStore = localStore;
		this.rangeOverride = meleeRangeTargetOverride;
		this.targetsAllowed = levelData.get(getLevel() - 1).getTargetsAllowed();
		this.range = levelData.get(getLevel() - 1).getArea();
		this.auraStackingKey = code.asStringValue();

		this.statBuffDataFields = new ArrayList<>();
		for (StatBuffFromDataField statBuff : statBuffDataFields) {
			this.statBuffDataFields.add(new StatBuffFromDataField(statBuff));
		}
		this.grantsAttackDamage = JavaCompat.anyMatch(this.statBuffDataFields, statBuff -> statBuff.getType() == StatBuffType.ATK);

		if (!this.levelData.get(getLevel() - 1).getBuffs().isEmpty()) {
			buffId = this.levelData.get(getLevel() - 1).getBuffs().get(0);
			this.auraStackingKey = buffId.asStringValue();
		}

		for (StatBuffFromDataField statBuff : this.statBuffDataFields) {
			createNewBuffs(statBuff);
		}

		if (this.rangeOverride != null) {
			this.targetMelee = this.rangeOverride.isTargetMelee();
			this.targetRange = this.rangeOverride.isTargetRange();
		}
	}

	private void removeExistingBuffs(StatBuffFromDataField statBuff) {
		for (CUnit unit : auraGroup) {
			unit.removeNonStackingStatBuff(statBuff.getBuff());
			if (statBuff.getSecondAtkBuff() != null) {
				unit.removeNonStackingStatBuff(statBuff.getSecondAtkBuff());
			}
		}
	}
	
	private void addNewBuffs(StatBuffFromDataField statBuff) {
		for (CUnit unit : auraGroup) {
			unit.addNonStackingStatBuff(statBuff.getBuff());
			if (statBuff.getSecondAtkBuff() != null) {
				unit.addNonStackingStatBuff(statBuff.getSecondAtkBuff());
			}
		}
	}

	private void createNewBuffs(StatBuffFromDataField parsedBuff) {
		NonStackingStatBuffType type = parsedBuff.convertToNonStackingType(levelData.get(getLevel() - 1));
		NonStackingStatBuff newBuff = null;
		parsedBuff.setSecondAtkBuff(null);
		switch (type) {
		case RNGDATK:
		case RNGDATKPCT:
			newBuff = new NonStackingStatBuff(type, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setBuff(newBuff);
			targetRange = true;
			break;
		case MELEEATK:
		case MELEEATKPCT:
			newBuff = new NonStackingStatBuff(type, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setBuff(newBuff);
			targetMelee = true;
			break;
		case ALLATK:
			newBuff = new NonStackingStatBuff(NonStackingStatBuffType.MELEEATK, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setBuff(newBuff);
			newBuff = new NonStackingStatBuff(NonStackingStatBuffType.RNGDATK, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setSecondAtkBuff(newBuff);
			targetMelee = true;
			targetRange = true;
			break;
		case ALLATKPCT:
			newBuff = new NonStackingStatBuff(NonStackingStatBuffType.MELEEATKPCT, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setBuff(newBuff);
			newBuff = new NonStackingStatBuff(NonStackingStatBuffType.RNGDATKPCT, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setSecondAtkBuff(newBuff);
			targetMelee = true;
			targetRange = true;
			break;
		default:
			newBuff = new NonStackingStatBuff(type, this.auraStackingKey, Float
					.parseFloat(levelData.get(getLevel() - 1).getData().get(parsedBuff.getDataField().getIndex())));
			parsedBuff.setBuff(newBuff);
			targetMelee = true;
			targetRange = true;
		}
	}

	@Override
	public void setLevel(CSimulation game, CUnit unit, int level) {
		super.setLevel(game, unit, level);
		localStore.put(ABLocalStoreKeys.CURRENTLEVEL, level);
		targetsAllowed = levelData.get(getLevel() - 1).getTargetsAllowed();
		range = levelData.get(getLevel() - 1).getArea();
		// learned and levelled in the same tick (CreateUnit, SetHeroLevel, three SelectHeroSkill): the units keep
		// the first level's bonus for about 2 s (parity suite aura_move_speed: 264, not 312, for 2 s after a level 3
		// Unholy Aura is learned that way; a level learned in a later tick shows at once)
		if ((game != null) && (this.auraGroup != null) && !this.auraGroup.isEmpty()
				&& (game.getGameTurnTick() == this.addTick)) {
			this.pendingLevelTick = this.addTick + SAME_TICK_LEVEL_LAG_TICKS;
			return;
		}
		this.pendingLevelTick = -1;
		applyLevelStats();
	}

	private void applyLevelStats() {
		this.targetMelee = false;
		this.targetRange = false;
		for (StatBuffFromDataField statBuff : this.statBuffDataFields) {
			NonStackingStatBuffType type = statBuff.convertToNonStackingType(levelData.get(getLevel() - 1));
			if (type == null) {
				continue;
			}
			switch (type) {
			case ALLATK:
				if (statBuff.getSecondAtkBuff() == null) {
					removeExistingBuffs(statBuff);
					createNewBuffs(statBuff);
					addNewBuffs(statBuff);
				} else if (statBuff.getBuff().getBuffType() != NonStackingStatBuffType.MELEEATK) {
					removeExistingBuffs(statBuff);
					createNewBuffs(statBuff);
					addNewBuffs(statBuff);
				} else {
					statBuff.getBuff().setValue(Float.parseFloat(
							levelData.get(getLevel() - 1).getData().get(statBuff.getDataField().getIndex())));
					targetMelee = true;
					targetRange = true;
				}
				break;
			case ALLATKPCT:
				if (statBuff.getSecondAtkBuff() == null) {
					removeExistingBuffs(statBuff);
					createNewBuffs(statBuff);
					addNewBuffs(statBuff);
				} else if (statBuff.getBuff().getBuffType() != NonStackingStatBuffType.MELEEATKPCT) {
					removeExistingBuffs(statBuff);
					createNewBuffs(statBuff);
					addNewBuffs(statBuff);
				} else {
					statBuff.getBuff().setValue(Float.parseFloat(
							levelData.get(getLevel() - 1).getData().get(statBuff.getDataField().getIndex())));
					targetMelee = true;
					targetRange = true;
				}
				break;
			default:
				if (statBuff.getSecondAtkBuff() != null) {
					removeExistingBuffs(statBuff);
					createNewBuffs(statBuff);
					addNewBuffs(statBuff);
				} else if (type != statBuff.getBuff().getBuffType()) {
					removeExistingBuffs(statBuff);
					createNewBuffs(statBuff);
					addNewBuffs(statBuff);
				} else {
					float parsedFloat;
					try {
						parsedFloat = Float.parseFloat(
								levelData.get(getLevel() - 1).getData().get(statBuff.getDataField().getIndex()));
					} catch (NumberFormatException exc) {
						parsedFloat = 0;
					}
					statBuff.getBuff().setValue(parsedFloat);
					if (type == NonStackingStatBuffType.MELEEATK || type == NonStackingStatBuffType.MELEEATKPCT) {
						targetMelee = true;
					} else if (type == NonStackingStatBuffType.RNGDATK || type == NonStackingStatBuffType.RNGDATKPCT) {
						targetRange = true;
					} else {
						targetMelee = true;
						targetRange = true;
					}
				}
			}
			if (auraGroup != null) {
				for (CUnit unitA : auraGroup) {
					unitA.computeDerivedFields(statBuff.getBuff().getBuffType());
				}
			}
		}
		if (this.rangeOverride != null) {
			this.targetMelee = this.rangeOverride.isTargetMelee();
			this.targetRange = this.rangeOverride.isTargetRange();
		}
		updateAttackBuffAmounts();
	}

	private void updateAttackBuffAmounts() {
		for (final StatBuffFromDataField statBuff : this.statBuffDataFields) {
			if (statBuff.getType() != StatBuffType.ATK) continue;
			final float amount = Float.parseFloat(this.levelData.get(getLevel() - 1).getData()
					.get(statBuff.getDataField().getIndex())) + this.researchDamageBonus;
			final NonStackingStatBuff first = statBuff.getBuff();
			final NonStackingStatBuff second = statBuff.getSecondAtkBuff();
			first.setValue(amount);
			if (second != null) second.setValue(amount);
			if (this.auraGroup != null) {
				for (final CUnit target : this.auraGroup) {
					target.computeDerivedFields(first.getBuffType());
					if (second != null) target.computeDerivedFields(second.getBuffType());
				}
			}
		}
	}

	@Override
	public void onAdd(CSimulation game, CUnit unit) {
		if ((this.buffId != null) && (this.buff == null)) {
			this.buff = new ABGenericAuraBuff(game.getHandleIdAllocator().createId(), this.buffId, unit);
		}
		game.getAbilityData().createAbility(getAlias(), game.getHandleIdAllocator().createId());
		if (this.auraGroup == null) {
			this.auraGroup = new HashSet<>();
			localStore.put(ABLocalStoreKeys.AURAGROUP, auraGroup);
		}
		this.fx = game.createPersistentSpellEffectOnUnit(unit, this.getAlias(), CEffectType.TARGET);
		// the source has the bonus the moment the aura is learned or enabled; other units get it at the first sweep,
		// a sweep period later (a Crypt Lord next to a hero whose aura was disabled 0.05 s after it was learned never
		// got it)
		final int now = game.getGameTurnTick();
		this.addTick = now;
		if (isEligible(game, unit, unit)) {
			if (!this.auraGroup.contains(unit)) {
				addUnitToAura(game, unit);
			}
			this.lastRefreshTick.put(unit, now);
		}
		this.nextSweepTick = now + ENTER_GROUP_TICKS;
	}

	@Override
	public void onRemove(CSimulation game, CUnit unit) {
		this.fx.remove();
		if (!isDisabled() && (this.auraGroup != null)) {
			emptyAura(game, unit);
		}
		// disabled (SetPlayerAbilityAvailable, an unmet requirement): the bonuses given run out in onTick
	}

	@Override
	public void onRemoveDisabled(CSimulation game, CUnit unit) {
		super.onRemoveDisabled(game, unit);
		if (this.auraGroup != null) {
			emptyAura(game, unit);
		}
	}

	@Override
	public void onTick(CSimulation game, CUnit unit) {
		if (this.auraGroup == null) {
			return;
		}
		final int now = game.getGameTurnTick();
		if ((this.pendingLevelTick >= 0) && (now >= this.pendingLevelTick)) {
			this.pendingLevelTick = -1;
			applyLevelStats();
		}
		if (!isDisabled() && (now >= this.nextSweepTick)) {
			if (this.grantsAttackDamage) {
				final float bonus = game.getUpgradeData().getAuraDamageBonus(unit.getUnitType(),
						game.getPlayer(unit.getPlayerIndex()), getAlias(), getCode());
				if (bonus != this.researchDamageBonus) {
					this.researchDamageBonus = bonus;
					updateAttackBuffAmounts();
				}
			}
			recycleRect.set(unit.getX() - range, unit.getY() - range, range * 2, range * 2);

			// ⚡ Bolt: Explicitly set parameters for cached callback and clear after to prevent memory leak
			this.tickGame = game;
			this.tickUnit = unit;
			game.getWorldCollision().enumUnitsInRect(recycleRect, enterAuraEnumFunction);
			this.tickGame = null;
			this.tickUnit = null;
			this.nextSweepTick = now + ENTER_GROUP_TICKS;
		}
		if (!this.auraGroup.isEmpty()) {
			List<CUnit> unitList = new ArrayList<>(auraGroup);
			for (CUnit iter : unitList) {
				final Integer refreshed = this.lastRefreshTick.get(iter);
				if ((refreshed == null) || ((now - refreshed) >= BUFF_DURATION_TICKS) || iter.isDead()) {
					removeUnitFromAura(game, iter);
				}
			}
		}
	}

	public void emptyAura(CSimulation game, CUnit unit) {
		List<CUnit> unitList = new ArrayList<>(auraGroup);
		for (CUnit iter : unitList) {
			removeUnitFromAura(game, iter);
		}
	}

	public void addUnitToAura(CSimulation game, CUnit unit) {
		for (StatBuffFromDataField statBuff : this.statBuffDataFields) {
			unit.addNonStackingStatBuff(statBuff.getBuff());
			if (statBuff.getSecondAtkBuff() != null) {
				unit.addNonStackingStatBuff(statBuff.getSecondAtkBuff());
			}
		}
		if (buff != null) {
			unit.addNonStackingDisplayBuff(game, auraStackingKey, buff);
		}
		auraGroup.add(unit);
	}

	public void removeUnitFromAura(CSimulation game, CUnit unit) {
		if (buff != null) {
			unit.removeNonStackingDisplayBuff(game, auraStackingKey, buff);
		}
		for (StatBuffFromDataField statBuff : this.statBuffDataFields) {
			unit.removeNonStackingStatBuff(statBuff.getBuff());
			if (statBuff.getSecondAtkBuff() != null) {
				unit.removeNonStackingStatBuff(statBuff.getSecondAtkBuff());
			}
		}
		auraGroup.remove(unit);
		lastRefreshTick.remove(unit);
	}

	@Override
	public void onDeath(CSimulation game, CUnit unit) {
		emptyAura(game, unit);
	}

	@Override
	public boolean isUniversal() {
		return true;
	}

}
