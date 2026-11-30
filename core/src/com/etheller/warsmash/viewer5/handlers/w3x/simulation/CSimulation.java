package com.etheller.warsmash.viewer5.handlers.w3x.simulation;

import com.etheller.warsmash.util.JavaCompat;
import com.etheller.warsmash.util.geom.Point2D;
import com.etheller.warsmash.util.image.PixelImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ObjIntConsumer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.etheller.interpreter.ast.scope.GlobalScope;
import com.etheller.interpreter.ast.scope.TriggerExecutionScope;
import com.etheller.interpreter.ast.scope.trigger.RemovableTriggerEvent;
import com.etheller.interpreter.ast.scope.trigger.Trigger;
import com.etheller.interpreter.ast.scope.trigger.TriggerBooleanExpression;
import com.etheller.interpreter.ast.scope.variableevent.CLimitOp;
import com.etheller.interpreter.ast.scope.variableevent.VariableEvent;
import com.etheller.warsmash.parsers.jass.scope.CommonTriggerExecutionScope;
import com.etheller.warsmash.units.DataTable;
import com.etheller.warsmash.units.ObjectData;
import com.etheller.warsmash.util.ObjectPool;
import com.etheller.warsmash.util.War3ID;
import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.viewer5.handlers.w3x.AnimationTokens.PrimaryTag;
import com.etheller.warsmash.viewer5.handlers.w3x.SequenceUtils;
import com.etheller.warsmash.viewer5.handlers.w3x.TextTag;
import com.etheller.warsmash.viewer5.handlers.w3x.environment.PathingGrid;
import com.etheller.warsmash.viewer5.handlers.w3x.environment.PathingGrid.RemovablePathingMapInstance;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.CAbility;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.CAbilityAttack;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.CAbilityMove;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.cargohold.CAbilityMeatWagonCargo;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.hero.CAbilityHero;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.skills.nightelf.CAbilityTreeOfLifeUpgradeEffects;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.skills.util.CBuffTimedLife;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityPointTarget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.targeting.AbilityTarget;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.behaviors.CBehaviorMove;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.attacks.CUnitAttackInstant;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.attacks.CUnitAttackListener;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.attacks.CUnitAttackMissile;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CAbilityCollisionProjectileListener;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CAbilityProjectile;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CAbilityProjectileListener;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CAttackProjectile;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CCollisionProjectile;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CEffect;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CJassProjectile;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.combat.projectile.CPsuedoProjectile;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.config.CBasePlayer;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.config.CPlayerAPI;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.config.War3MapConfig;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.config.War3MapConfigStartLoc;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.data.CAbilityData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.data.CDestructableData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.data.CItemData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.data.CUnitData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.data.CUpgradeData;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.pathing.CPathfindingProcessor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CAllianceType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CMapControl;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayer;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerColor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerJass;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerScore;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerState;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerUnitOrderExecutor;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CRace;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CRaceManagerEntry;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CRacePreference;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.vision.CFogModifier;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.vision.CPlayerFogOfWar;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.vision.UnitVision;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.region.CRegionManager;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.state.FalseTimeOfDay;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.timers.CTimer;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.CPlayerStateEvent;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.CUnitInRangeEvent;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.JassGameEventsWar3;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.enumtypes.CEffectType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.enumtypes.CFogState;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.ResourceType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.SimulationRenderComponent;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.SimulationRenderComponentLightning;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.SimulationRenderComponentModel;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.SimulationRenderController;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.util.TextTagConfigType;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.command.CommandErrorListener;

public class CSimulation implements CPlayerAPI, CFogMaskSettings {
	private com.etheller.warsmash.viewer5.handlers.w3x.simulation.save.MissionCheckpoint missionCheckpoint;
	private boolean updating;
	public void setMissionCheckpoint(final com.etheller.warsmash.viewer5.handlers.w3x.simulation.save.MissionCheckpoint value) { this.missionCheckpoint = value; }
	public com.etheller.warsmash.viewer5.handlers.w3x.simulation.save.MissionCheckpoint getMissionCheckpoint() { return this.missionCheckpoint; }
	public boolean isUpdating() { return this.updating; }

	private boolean nxUnlogged;

	/**
	 * warsmash-nx, PC tests (NX_DEBUG steps): runs work without logging the inputs it makes itself (the step is
	 * logged and replayed as one entry), as a trigger's are not logged inside a tick. A SaveGame it reaches is still
	 * written at once (deferring it to after the tick wrote it after the level change had begun).
	 */
	public void runUnlogged(final Runnable work) {
		final boolean was = this.nxUnlogged;
		this.nxUnlogged = true;
		try { work.run(); }
		finally { this.nxUnlogged = was; }
	}
	public void recordMissionInput(final int kind, final int a, final int b, final int c, final int d,
			final int e, final float x, final float y, final boolean queue, final String text) {
		if (this.missionCheckpoint != null && !this.updating && !this.nxUnlogged) this.missionCheckpoint.record(kind, a, b, c, d, e, x, y, queue, text);
	}
	private final CAbilityData abilityData;
	private final CUnitData unitData;
	private final CDestructableData destructableData;
	private final CItemData itemData;
	private final CUpgradeData upgradeData;
	private final List<CUnit> units;
	private final List<CUnit> newUnits;
	private final List<CUnit> removedUnits;
	private final List<CDestructable> destructables;
	private final List<CDestructable> removedDestructables;
	private final List<CItem> items;
	private final List<CPlayer> players;
	private final List<CPlayerUnitOrderExecutor> defaultPlayerUnitOrderExecutors;
	private final List<CEffect> projectiles;
	private final List<CEffect> newProjectiles;
	private final HandleIdAllocator handleIdAllocator;
	private transient final SimulationRenderController simulationRenderController;
	private int gameTurnTick = 0;
	private final PathingGrid pathingGrid;
	private final CWorldCollision worldCollision;
	private final CPathfindingProcessor[] pathfindingProcessors;
	private final int mapVersion;
	private final CGameplayConstants gameplayConstants;
	private final Random seededRandom;
	private Random structureAlertRandom;
	private float currentGameDayTimeElapsed;
	private final Map<Integer, CUnit> handleIdToUnit = new HashMap<>();
	private final Map<Integer, CDestructable> handleIdToDestructable = new HashMap<>();
	private final Map<Integer, CItem> handleIdToItem = new HashMap<>();
	private final Map<Integer, CAbility> handleIdToAbility = new HashMap<>();
	private final LinkedList<CTimer> activeTimers = new LinkedList<>();
	private final List<CTimer> addedTimers = new ArrayList<>();
	private final List<CTimer> removedTimers = new ArrayList<>();
	private final List<Trigger> addedOnTickTriggers = new ArrayList<>();
	private final List<Trigger> removedOnTickTriggers = new ArrayList<>();
	private final LinkedList<Trigger> onTickTriggers = new LinkedList<>();
	private transient CommandErrorListener commandErrorListener;
	private final CRegionManager regionManager;
	private final List<TimeOfDayEvent> timeOfDayVariableEvents = new ArrayList<>();
	private final List<CUnitInRangeEvent> unitInRangeEvents = new ArrayList<>();
	private final List<CPlayerStateEvent> playerStateEvents = new ArrayList<>();
	private final java.util.Set<CPlayer> playerStateWatchedPlayers = new java.util.HashSet<>();
	private final EnumMap<JassGameEventsWar3, List<CGlobalEvent>> eventTypeToEvents = new EnumMap<>(
			JassGameEventsWar3.class);
	private boolean timeOfDaySuspended;
	private float timeOfDayScale = 1.0f;
	private boolean gamePaused;
	private Float nextGameTime = null;
	private FalseTimeOfDay falseTimeOfDay = null;
	private boolean daytime;
	private final Set<CDestructable> ownedTreeSet = new HashSet<>();
	private GlobalScope globalScope;
	private final java.util.Map<Integer, com.etheller.warsmash.parsers.jass.JassAIEnvironment> aiEnvironments = new java.util.TreeMap<>();
	private final List<GlobalScope> aiGlobalScopes = new ArrayList<>();
	// warsmash-nx: PauseCompAI (PauseAllUnitsBJ around every cinematic): those players' AI scripts wait
	private final java.util.Set<Integer> pausedAiPlayers = new java.util.HashSet<>();
	private final java.util.Set<GlobalScope> pausedAiScopes = new java.util.HashSet<>();
	private boolean fogMaskEnabled = true;
	private boolean fogEnabled = true;
	private final List<Runnable> postUpdateCallbacks = new ArrayList<>();
	private final List<Runnable> runningPostUpdateCallbacks = new ArrayList<>();
	private final List<ObjIntConsumer<CUnit>> spellManaListeners = new ArrayList<>();
	private final ObjectPool<Set<CTimer>> timerSetPool = new ObjectPool<>(2, HashSet::new);
	/** The player that triggered the most recent CustomVictory call, or null. */
	private CPlayer winningPlayer = null;

	public CSimulation(final War3MapConfig config, final int mapVersion, final DataTable miscData,
			final ObjectData parsedUnitData, final ObjectData parsedItemData, final ObjectData parsedDestructableData,
			final ObjectData parsedAbilityData, final ObjectData parsedUpgradeData,
			final DataTable standardUpgradeEffectMeta, final SimulationRenderController simulationRenderController,
			final PathingGrid pathingGrid, final Rectangle entireMapBounds, final Random seededRandom,
			final CommandErrorListener commandErrorListener) {
		this.mapVersion = mapVersion;
		this.gameplayConstants = new CGameplayConstants(miscData);
		CFogModifier.setConstants(this.gameplayConstants);
		this.simulationRenderController = simulationRenderController;
		this.pathingGrid = pathingGrid;
		this.abilityData = new CAbilityData(parsedAbilityData);
		this.upgradeData = new CUpgradeData(this.gameplayConstants, parsedUpgradeData, standardUpgradeEffectMeta);
		this.unitData = new CUnitData(this.gameplayConstants, parsedUnitData, this.abilityData, this.upgradeData,
				this.simulationRenderController);
		this.destructableData = new CDestructableData(parsedDestructableData, simulationRenderController);
		this.itemData = new CItemData(parsedItemData);
		this.units = new ArrayList<>();
		this.newUnits = new ArrayList<>();
		this.removedUnits = new ArrayList<>();
		this.destructables = new ArrayList<>();
		this.removedDestructables = new ArrayList<>();
		this.items = new ArrayList<>();
		this.projectiles = new ArrayList<>();
		this.newProjectiles = new ArrayList<>();
		this.handleIdAllocator = new HandleIdAllocator();
		this.worldCollision = new CWorldCollision(entireMapBounds, this.gameplayConstants.getMaxCollisionRadius());
		this.regionManager = new CRegionManager(entireMapBounds, pathingGrid);
		final CPathfindingProcessor.Node[][] pathfindingNodes = CPathfindingProcessor.createNodes(pathingGrid);
		final CPathfindingProcessor.Node[][] pathfindingCornerNodes = CPathfindingProcessor.createCornerNodes(pathingGrid);
		final AtomicInteger sharedPathfindJobId = new AtomicInteger();
		this.pathfindingProcessors = new CPathfindingProcessor[WarsmashConstants.MAX_PLAYERS];
		for (int i = 0; i < WarsmashConstants.MAX_PLAYERS; i++) {
			this.pathfindingProcessors[i] = new CPathfindingProcessor(pathingGrid, this.worldCollision,
					pathfindingNodes, pathfindingCornerNodes, sharedPathfindJobId);
		}
		this.seededRandom = seededRandom;
		this.players = new ArrayList<>();
		this.defaultPlayerUnitOrderExecutors = new ArrayList<>();
		final List<CPlayer> neutralPlayers = new ArrayList<>();
		for (int i = 0; i < WarsmashConstants.MAX_PLAYERS; i++) {
			final CBasePlayer configPlayer = config.getPlayer(i);
			final War3MapConfigStartLoc startLoc = config.getStartLoc(configPlayer.getStartLocationIndex());
			CRace defaultRace = null;
			if (configPlayer.isRacePrefSet(WarsmashConstants.RACE_MANAGER.getRandomRacePreference())) {
				final CRaceManagerEntry raceEntry = WarsmashConstants.RACE_MANAGER
						.get(seededRandom.nextInt(WarsmashConstants.RACE_MANAGER.getEntryCount()));
				defaultRace = WarsmashConstants.RACE_MANAGER.getRace(raceEntry.getRaceId());
			}
			else {
				for (int j = 0; j < WarsmashConstants.RACE_MANAGER.getEntryCount(); j++) {
					final CRaceManagerEntry entry = WarsmashConstants.RACE_MANAGER.get(j);
					final CRace race = WarsmashConstants.RACE_MANAGER.getRace(entry.getRaceId());
					final CRacePreference racePreference = WarsmashConstants.RACE_MANAGER
							.getRacePreferenceById(entry.getRacePrefId());
					if (configPlayer.isRacePrefSet(racePreference)) {
						defaultRace = race;
						break;
					}
				}
			}
			final CPlayer newPlayer = new CPlayer(defaultRace, new float[] { startLoc.getX(), startLoc.getY() },
					configPlayer, new CPlayerFogOfWar(pathingGrid));
			newPlayer.setAIDifficulty(configPlayer.getAIDifficulty());
			newPlayer.setSimulation(this);
			this.players.add(newPlayer);
			this.defaultPlayerUnitOrderExecutors.add(new CPlayerUnitOrderExecutor(this, i));
			if ((newPlayer.getController() == CMapControl.NEUTRAL) && (i < (WarsmashConstants.MAX_PLAYERS - 4))) {
				neutralPlayers.add(newPlayer);
			}
		}
		final CPlayer neutralAggressive = this.players.get(this.players.size() - 4);
		neutralAggressive.setName(miscData.getLocalizedString("WESTRING_PLAYER_NA"));
		neutralAggressive.setPlayerState(this, CPlayerState.GIVES_BOUNTY, 1);
		this.players.get(this.players.size() - 3).setName(miscData.getLocalizedString("WESTRING_PLAYER_NV"));
		this.players.get(this.players.size() - 2).setName(miscData.getLocalizedString("WESTRING_PLAYER_NE"));
		final CPlayer neutralPassive = this.players.get(this.players.size() - 1);
		neutralPassive.setName(miscData.getLocalizedString("WESTRING_PLAYER_NP"));

		for (int i = 0; i < WarsmashConstants.MAX_PLAYERS; i++) {
			final CPlayer cPlayer = this.players.get(i);
			cPlayer.setAlliance(neutralPassive, CAllianceType.PASSIVE, true);
			neutralPassive.setAlliance(cPlayer, CAllianceType.PASSIVE, true);
			for (final CPlayer otherNeutral : neutralPlayers) {
				cPlayer.setAlliance(otherNeutral, CAllianceType.PASSIVE, true);
				otherNeutral.setAlliance(cPlayer, CAllianceType.PASSIVE, true);
			}
		}

		this.commandErrorListener = commandErrorListener;

		final CTimer fogUpdateTimer = new CTimer() {
			@Override
			public void onFire(final CSimulation simulation) {
				updateFogOfWar();
			}
		};
		fogUpdateTimer.setRepeats(true);
		fogUpdateTimer.setTimeoutTime(1.0f);
		fogUpdateTimer.start(this);
	}

	public CUnitData getUnitData() {
		return this.unitData;
	}

	public CUpgradeData getUpgradeData() {
		return this.upgradeData;
	}

	public CAbilityData getAbilityData() {
		return this.abilityData;
	}

	public CDestructableData getDestructableData() {
		return this.destructableData;
	}

	public CItemData getItemData() {
		return this.itemData;
	}

	public List<CUnit> getUnits() {
		return this.units;
	}

	/** Snapshot at a script boundary, including creations/removals pending this tick. */
	public List<CUnit> getUnitsForSave() {
		return getUnitsIncludingPending();
	}

	/** Snapshot including units created during this tick, excluding queued removals. */
	public List<CUnit> getUnitsIncludingPending() {
		final List<CUnit> snapshot = new ArrayList<>(this.units);
		snapshot.addAll(this.newUnits);
		snapshot.removeAll(this.removedUnits);
		return snapshot;
	}

	public List<CDestructable> getDestructables() {
		return this.destructables;
	}

	public List<CItem> getItems() {
		return this.items;
	}

	public void registerTimer(final CTimer timer) {
		this.removedTimers.remove(timer);
		if (!this.addedTimers.contains(timer)) this.addedTimers.add(timer);
	}

	public void unregisterTimer(final CTimer timer) {
		this.addedTimers.remove(timer);
		if (!this.removedTimers.contains(timer)) this.removedTimers.add(timer);
	}

	private void internalRegisterTimer(final CTimer timer) {
		if (this.activeTimers.contains(timer)) {
			this.activeTimers.remove(timer);
		}
		final ListIterator<CTimer> listIterator = this.activeTimers.listIterator();
		while (listIterator.hasNext()) {
			final CTimer nextTimer = listIterator.next();
			if (nextTimer.getEngineFireTick() > timer.getEngineFireTick()) {
				listIterator.previous();
				listIterator.add(timer);
				return;
			}
		}
		this.activeTimers.addLast(timer);
	}

	public void internalUnregisterTimer(final CTimer timer) {
		this.activeTimers.remove(timer);
	}

	public CUnit internalCreateUnit(final War3ID typeId, final int playerIndex, final float x, final float y,
			final float facing, final PixelImage buildingPathingPixelMap) {
		final CUnit unit = this.unitData.create(this, playerIndex, typeId, x, y, facing, buildingPathingPixelMap,
				this.handleIdAllocator);
		this.newUnits.add(unit);
		this.handleIdToUnit.put(unit.getHandleId(), unit);
		return unit;
	}

	public CDestructable internalCreateDestructable(final War3ID typeId, final float x, final float y,
			final RemovablePathingMapInstance pathingInstance, final RemovablePathingMapInstance pathingInstanceDeath) {
		final CDestructable dest = this.destructableData.create(this, typeId, x, y, this.handleIdAllocator,
				pathingInstance, pathingInstanceDeath);
		this.handleIdToDestructable.put(dest.getHandleId(), dest);
		this.worldCollision.addDestructable(dest);
		this.destructables.add(dest);
		dest.setBlighted(dest.checkIsOnBlight(this));
		return dest;
	}

	public CItem internalCreateItem(final War3ID alias, final float unitX, final float unitY) {
		final CItem item = this.itemData.create(this, alias, unitX, unitY, this.handleIdAllocator.createId());
		this.handleIdToItem.put(item.getHandleId(), item);
		this.items.add(item);
		this.worldCollision.addItem(item);
		return item;
	}

	public CItem createItem(final War3ID alias, final float unitX, final float unitY) {
		return this.simulationRenderController.createItem(this, alias, unitX, unitY);
	}

	public CUnit createUnit(final War3ID typeId, final int playerIndex, final float x, final float y,
			final float facing) {
		final CUnit createdUnit = this.simulationRenderController.createUnit(this, typeId, playerIndex, x, y, facing);
		if (createdUnit != null) {
			setupCreatedUnit(createdUnit);
			if (createdUnit.getCollisionRectangle() == null) {
				this.worldCollision.addUnit(createdUnit);
			} // else the unit was probably injected into collision before default behaviors
			// Warcraft III gives a new unit its sight at once (IsUnitVisible is true right after CreateUnit and
			// units auto-acquire what it sees); the fog of war refresh here only runs once a second (parity suite
			// spells_and_orders)
			createdUnit.updateFogOfWar(this);
			createdUnit.performDefaultBehavior(this);
			if (createdUnit.isHero()) {
				heroCreateEvent(createdUnit);
			}
			createdUnit.fireComputerGuardOrderEvents(this);
		}
		return createdUnit;
	}

	public CUnit createIllusion(final CUnit original, final float x, final float y, final float damageDealt,
			final float damageTaken, final float duration, final War3ID buffId) {
		final CUnit image = this.simulationRenderController.createUnit(this, original.getTypeId(),
				original.getPlayerIndex(), x, y, original.getFacing());
		if (image == null) return null;
		image.markIllusion(original, damageDealt, damageTaken);
		setupCreatedUnit(image);
		for (final CAbility ability : JavaCompat.listCopyOf(image.getAbilities())) {
			if (!(ability instanceof CAbilityAttack || ability instanceof CAbilityMove || ability instanceof CAbilityHero)) {
				image.remove(this, ability);
			}
		}
		if (image.getHeroData() != null && original.getHeroData() != null) {
			image.getHeroData().copyIllusionIdentity(this, image, original.getHeroData());
		}
		image.getClassifications().add(CUnitClassification.SUMMONED);
		image.setRaisable(false);
		image.setDecays(false);
		image.setMaximumLife(original.getMaximumLife());
		image.setLife(this, original.getLife());
		image.setMaximumMana(original.getMaximumMana());
		image.setMana(original.getMana());
		image.setSpeed(original.getSpeed());
		image.setTemporaryDefenseBonus(original.getDefense() - image.getDefense());
		image.add(this, new CBuffTimedLife(this.handleIdAllocator.createId(), buffId, duration, true));
		if (image.getCollisionRectangle() == null) this.worldCollision.addUnit(image);
		image.setPointAndCheckUnstuck(x, y, this);
		image.performDefaultBehavior(this);
		return image;
	}

	public CUnit createUnitSimple(final War3ID typeId, final int playerIndex, final float x, final float y,
			final float facing) {
		final CUnit newUnit = createUnit(typeId, playerIndex, x, y, facing);
		if (newUnit != null) {
			final CPlayer player = getPlayer(playerIndex);
			final CUnitType newUnitType = newUnit.getUnitType();
			final int foodUsed = newUnitType.getFoodUsed();
			final int foodMade = newUnitType.getFoodMade();
			newUnit.setFoodUsed(foodUsed);
			newUnit.setFoodMade(foodMade);
			player.setFoodUsed(player.getFoodUsed() + foodUsed);
			if (newUnitType.getFoodMade() != 0) {
				player.setFoodCap(player.getFoodCap() + newUnitType.getFoodMade());
			}
			player.addTechtreeUnlocked(this, typeId);
			// nudge unit
			newUnit.setPointAndCheckUnstuck(x, y, this);
			if (!newUnit.isBuilding()) {
				newUnit.getUnitAnimationListener().playAnimation(false, PrimaryTag.BIRTH, SequenceUtils.EMPTY, 1.0f,
						true);
				newUnit.getUnitAnimationListener().queueAnimation(PrimaryTag.STAND, SequenceUtils.EMPTY, true);
			}
		}
		return newUnit;
	}

	public CDestructable createDestructable(final War3ID typeId, final float x, final float y, final float facing,
			final float scale, final int variation) {
		return this.simulationRenderController.createDestructable(typeId, x, y, facing, scale, variation);
	}

	public CDestructable createDestructableZ(final War3ID typeId, final float x, final float y, final float z,
			final float facing, final float scale, final int variation) {
		return this.simulationRenderController.createDestructableZ(typeId, x, y, z, facing, scale, variation);
	}

	public CUnit getUnit(final int handleId) {
		return this.handleIdToUnit.get(handleId);
	}

	public CAbility getAbility(final int handleId) {
		return this.handleIdToAbility.get(handleId);
	}

	protected void onAbilityAddedToUnit(final CUnit unit, final CAbility ability) {
		this.handleIdToAbility.put(ability.getHandleId(), ability);
	}

	protected void onAbilityRemovedFromUnit(final CUnit unit, final CAbility ability) {
		this.handleIdToAbility.remove(ability.getHandleId());
	}

	public CAttackProjectile createProjectile(final CUnit source, final float launchX, final float launchY,
			final float launchFacing, final CUnitAttackMissile attack, final AbilityTarget target, final float damage,
			final int bounceIndex, final CUnitAttackListener attackListener) {
		final CAttackProjectile projectile = this.simulationRenderController.createAttackProjectile(this, launchX,
				launchY, launchFacing, source, attack, target, damage, bounceIndex, attackListener);
		this.newProjectiles.add(projectile);
		return projectile;
	}

	public CAbilityProjectile createProjectile(final CUnit source, final War3ID spellAlias, final float launchX,
			final float launchY, final float launchFacing, final float speed, final boolean homing,
			final AbilityTarget target, final CAbilityProjectileListener projectileListener) {
		final CAbilityProjectile projectile = this.simulationRenderController.createProjectile(this, launchX, launchY,
				launchFacing, speed, homing, source, spellAlias, target, projectileListener);
		this.newProjectiles.add(projectile);
		projectileListener.onLaunch(this, projectile, target);
		return projectile;
	}

	public CJassProjectile createProjectile(final CUnit source, final War3ID spellAlias, final float launchX,
			final float launchY, final float launchFacing, final float speed, final boolean homing,
			final AbilityTarget target) {
		final CJassProjectile projectile = this.simulationRenderController.createJassProjectile(this, launchX, launchY,
				launchFacing, speed, homing, source, spellAlias, target);
		this.newProjectiles.add(projectile);
		return projectile;
	}

	public CCollisionProjectile createCollisionProjectile(final CUnit source, final War3ID spellAlias,
			final float launchX, final float launchY, final float launchFacing, final float speed, final boolean homing,
			final AbilityTarget target, final int maxHits, final int hitsPerTarget, final float startingRadius,
			final float finalRadius, final float collisionInterval,
			final CAbilityCollisionProjectileListener projectileListener, final boolean provideCounts) {
		final CCollisionProjectile projectile = this.simulationRenderController.createCollisionProjectile(this, launchX,
				launchY, launchFacing, speed, homing, source, spellAlias, target, maxHits, hitsPerTarget,
				startingRadius, finalRadius, collisionInterval, projectileListener, provideCounts);
		this.newProjectiles.add(projectile);
		projectileListener.onLaunch(this, projectile, target);
		return projectile;
	}

	public CPsuedoProjectile createPseudoProjectile(final CUnit source, final War3ID spellAlias,
			final CEffectType effectType, final int effectArtIndex, final float launchX, final float launchY,
			final float launchFacing, final float speed, final float projectileStepInterval,
			final int projectileArtSkip, final boolean homing, final AbilityTarget target, final int maxHits,
			final int hitsPerTarget, final float startingRadius, final float finalRadius,
			final CAbilityCollisionProjectileListener projectileListener, final boolean provideCounts) {
		final CPsuedoProjectile projectile = this.simulationRenderController.createPseudoProjectile(this, launchX,
				launchY, launchFacing, speed, projectileStepInterval, projectileArtSkip, homing, source, spellAlias,
				effectType, effectArtIndex, target, maxHits, hitsPerTarget, startingRadius, finalRadius,
				projectileListener, provideCounts);
		this.newProjectiles.add(projectile);
		projectileListener.onLaunch(this, projectile, target);
		return projectile;
	}

	public void registerEffect(final CEffect effect) {
		this.newProjectiles.add(effect);
	}

	public SimulationRenderComponentLightning createLightning(final CUnit source, final War3ID lightningId,
			final CUnit target) {
		return this.simulationRenderController.createLightning(this, lightningId, source, target);
	}

	public SimulationRenderComponentLightning createLightning(final CUnit source, final War3ID lightningId,
			final CUnit target, final Float duration) {
		return this.simulationRenderController.createLightning(this, lightningId, source, target, duration);
	}

	public SimulationRenderComponentLightning createAbilityLightning(final CUnit source, final War3ID lightningId,
			final int lightningIndex, final CUnit target) {
		return this.simulationRenderController.createAbilityLightning(this, lightningId, source, target,
				lightningIndex);
	}

	public SimulationRenderComponentLightning createAbilityLightning(final CUnit source, final War3ID lightningId,
			final int lightningIndex, final CUnit target, final Float duration) {
		return this.simulationRenderController.createAbilityLightning(this, lightningId, source, target, lightningIndex,
				duration);
	}

	public void createInstantAttackEffect(final CUnit source, final CUnitAttackInstant attack, final CWidget target) {
		this.simulationRenderController.createInstantAttackEffect(this, source, attack, target);
	}

	public PathingGrid getPathingGrid() {
		return this.pathingGrid;
	}

	public void findNaiveSlowPath(final CUnit ignoreIntersectionsWithThisUnit,
			final CUnit ignoreIntersectionsWithThisSecondUnit, final float startX, final float startY,
			final Point2D.Float goal, final PathingGrid.MovementType movementType, final float collisionSize,
			final boolean allowSmoothing, final CBehaviorMove queueItem) {
		final int playerIndex = queueItem.getUnit().getPlayerIndex();
		this.pathfindingProcessors[playerIndex].findNaiveSlowPath(ignoreIntersectionsWithThisUnit,
				ignoreIntersectionsWithThisSecondUnit, startX, startY, goal, movementType, collisionSize,
				allowSmoothing, queueItem);
	}

	public void removeFromPathfindingQueue(final CBehaviorMove behaviorMove, final int playerIndex) {
		this.pathfindingProcessors[playerIndex].removeFromPathfindingQueue(behaviorMove);
	}

	private final UnitVision unitVision = new UnitVision();

	protected void updateFogOfWar() {
		for (final CPlayer player : this.players) {
			player.getFogOfWar().convertVisibleToFogged();
			player.updateFogModifiers(this);
		}
		// warsmash-nx: the same cells with the same result, much faster (UnitVision)
		if (!this.unitVision.run(this, this.units)) {
			for (final CUnit unit : this.units) {
				unit.updateFogOfWar(this);
			}
		}
		for (final CPlayer player : this.players) {
			player.updateFogModifiersAfterUnits(this);
		}
	}

	public void update() {
		this.updating = true;
		try { updateStep(); }
		finally { this.updating = false; }
		if (this.missionCheckpoint != null) this.missionCheckpoint.afterTick();
	}

	private void updateStep() {
		if (this.gamePaused) {
			this.gameTurnTick++;
			for (final CTimer timer : this.addedTimers) {
				internalRegisterTimer(timer);
			}
			this.addedTimers.clear();
			for (final CTimer timer : this.removedTimers) {
				internalUnregisterTimer(timer);
			}
			this.removedTimers.clear();
			while (!this.activeTimers.isEmpty() && (this.activeTimers.peek().getEngineFireTick() <= this.gameTurnTick)) {
				this.activeTimers.pop().fire(this);
			}
			if (this.globalScope != null) {
				this.globalScope.runThreads();
			}
			for (final GlobalScope aiScope : this.aiGlobalScopes) {
				if (!this.pausedAiScopes.contains(aiScope)) {
					aiScope.runThreads();
				}
			}
			return;
		}
		final Iterator<CUnit> unitIterator = this.units.iterator();
		while (unitIterator.hasNext()) {
			final CUnit unit = unitIterator.next();
			if (unit.update(this)) {
				unitIterator.remove();
				for (final CAbility ability : unit.getAbilities()) {
					this.handleIdToAbility.remove(ability.getHandleId());
				}
				this.handleIdToUnit.remove(unit.getHandleId());
				this.simulationRenderController.removeUnit(unit);
				getPlayerHeroes(unit.getPlayerIndex()).remove(unit);
				unit.onRemove(this);
			}
		}
		finishAddingNewUnits();
		for (final CDestructable destructable : this.removedDestructables) {
			this.simulationRenderController.removeDestructable(destructable);
			destructable.onRemove(this);
			this.worldCollision.removeDestructable(destructable);
			this.destructables.remove(destructable);
			this.handleIdToDestructable.remove(destructable.getHandleId());
		}
		this.removedDestructables.clear();
		final Iterator<CEffect> projectileIterator = this.projectiles.iterator();
		while (projectileIterator.hasNext()) {
			final CEffect projectile = projectileIterator.next();
			if (projectile.update(this)) {
				projectileIterator.remove();
			}
		}
		this.projectiles.addAll(this.newProjectiles);
		this.newProjectiles.clear();
		for (final CPathfindingProcessor pathfindingProcessor : this.pathfindingProcessors) {
			pathfindingProcessor.update(this);
		}
		for (int i = 0; i < this.unitInRangeEvents.size(); i++) {
			this.unitInRangeEvents.get(i).update(this);
		}
		for (int i = 0; i < this.playerStateEvents.size(); i++) {
			this.playerStateEvents.get(i).update(this);
		}
		this.gameTurnTick++;
		final float timeOfDayBefore = getGameTimeOfDay();
		if (this.falseTimeOfDay != null) {
			if (this.nextGameTime != null) {
				this.falseTimeOfDay.setTimeOfDay(this.nextGameTime);
				this.nextGameTime = null;
			}
			if (!this.falseTimeOfDay.tick()) {
				this.falseTimeOfDay = null;
			}
		}
		else {
			if (this.nextGameTime != null) {
				this.currentGameDayTimeElapsed = (this.nextGameTime / this.gameplayConstants.getGameDayHours())
						* this.gameplayConstants.getGameDayLength();
				this.nextGameTime = null;
			}
			else if (!this.timeOfDaySuspended) {
				this.currentGameDayTimeElapsed = (this.currentGameDayTimeElapsed
						+ (WarsmashConstants.SIMULATION_STEP_TIME * this.timeOfDayScale))
						% this.gameplayConstants.getGameDayLength();
			}
		}
		final float timeOfDayAfter = getGameTimeOfDay();
		this.daytime = (timeOfDayAfter >= this.gameplayConstants.getDawnTimeGameHours())
				&& (timeOfDayAfter < this.gameplayConstants.getDuskTimeGameHours());
		for (final CTimer timer : this.addedTimers) {
			internalRegisterTimer(timer);
		}
		this.addedTimers.clear();
		for (final CTimer timer : this.removedTimers) {
			internalUnregisterTimer(timer);
		}
		this.removedTimers.clear();
		if (WarsmashConstants.ENABLE_DEBUG) {
			verifyNoDuplicateTimers();
		}
		if (!this.nextTickActions.isEmpty()) {
			final List<Runnable> actions = new ArrayList<>(this.nextTickActions);
			this.nextTickActions.clear();
			for (final Runnable action : actions) {
				action.run();
			}
		}
		if (this.globalScope != null) {
			// region enter/leave triggers raised during the last tick (see GlobalScope.queueTriggerNextTick)
			this.globalScope.runNextTickTriggers();
		}
		while (!this.activeTimers.isEmpty() && (this.activeTimers.peek().getEngineFireTick() <= this.gameTurnTick)) {
			this.activeTimers.pop().fire(this);
		}
		checkTimeOfDayEvents(timeOfDayBefore, timeOfDayAfter);
		this.onTickTriggers.addAll(this.addedOnTickTriggers);
		this.addedOnTickTriggers.clear();
		for (int i = 0, l = this.onTickTriggers.size(); i < l; i++) {
			evaluateOnTickTrigger(this.onTickTriggers.get(i));
		}
		if (!this.removedOnTickTriggers.isEmpty()) {
			this.onTickTriggers.removeAll(this.removedOnTickTriggers);
			this.removedOnTickTriggers.clear();
		}

		if (this.globalScope != null) {
			this.globalScope.runThreads();
		}
		for (final GlobalScope aiScope : this.aiGlobalScopes) {
			if (!this.pausedAiScopes.contains(aiScope)) {
				aiScope.runThreads();
			}
		}
		// warsmash-nx: unit spell casting and creep camps for computer players (NxUnitAI), and our own
		// campaign AI only where OpenWCIII's is absent
		com.etheller.warsmash.parsers.jass.NxAI.tick(this);

		this.runningPostUpdateCallbacks.clear();
		this.runningPostUpdateCallbacks.addAll(this.postUpdateCallbacks);
		this.postUpdateCallbacks.clear();
		for (final Runnable runnable : this.runningPostUpdateCallbacks) {
			runnable.run();
		}
	}

	private void verifyNoDuplicateTimers() {
		final Set<CTimer> timers = this.timerSetPool.acquire();
		timers.clear();
		try {
			for (final CTimer timer : this.activeTimers) {
				if (!timers.add(timer)) {
					throw new IllegalStateException("Duplicate timer add: " + timer);
				}
			}
		}
		finally {
			timers.clear();
			this.timerSetPool.release(timers);
		}
	}

	private void evaluateOnTickTrigger(final Trigger trigger) {
		final TriggerExecutionScope triggerScope = trigger.getTriggerExecutionScope();
		try {
			if (trigger.evaluate(this.globalScope, triggerScope)) {
				trigger.execute(this.globalScope, triggerScope);
			}
		}
		catch (final Exception exc) {
			System.err.println("CSimulation: on-tick trigger error (" + exc.getClass().getSimpleName()
					+ ": " + exc.getMessage() + ") — continuing");
		}
	}

	public void removeUnit(final CUnit unit) {
		unit.accountHeroRemoval(this);
		unit.detachFromTransport(this);
		unit.setHidden(true);
		// its food stays counted, and GroupEnumUnitsOfPlayer still finds it, until the tick ends (parity suite
		// unit_removal; campaign human01 removes three units in its initialization and counts them at 0 s)
		if (!this.removedUnits.contains(unit)) {
			this.removedUnits.add(unit);
		}
	}

	/** GroupEnumUnitsOfPlayer: also the units RemoveUnit took out during this tick (see removeUnit). */
	public List<CUnit> getUnitsForPlayerEnumeration() {
		final List<CUnit> snapshot = new ArrayList<>(this.units);
		snapshot.addAll(this.newUnits);
		return snapshot;
	}

	private final List<Runnable> nextTickActions = new ArrayList<>();

	/** Something Warcraft III does at the start of the next game tick. */
	public void runNextTick(final Runnable action) {
		this.nextTickActions.add(action);
	}

	/** Units RemoveUnit took out during this tick; they leave the game when the tick ends. */
	public List<CUnit> getUnitsPendingRemoval() {
		return this.removedUnits;
	}

	/** The unit's handle is still live: in the game, or taken out by RemoveUnit during this tick. */
	public boolean isUnitHandleLive(final CUnit unit) {
		return (unit != null) && (this.handleIdToUnit.get(unit.getHandleId()) == unit);
	}

	public boolean containsUnit(final CUnit unit) {
		return unit != null && this.handleIdToUnit.get(unit.getHandleId()) == unit && !this.removedUnits.contains(unit);
	}

	private void finishAddingNewUnits() {
		this.units.addAll(this.newUnits);
		this.newUnits.clear();
		for (final CUnit unit : this.removedUnits) {
			final CPlayer player = this.getPlayer(unit.getPlayerIndex());
			if (unit.getFoodMade() != 0) {
				player.setUnitFoodMade(unit, 0);
			}
			if (unit.getFoodUsed() != 0) {
				player.setUnitFoodUsed(unit, 0);
			}
			this.units.remove(unit);
			this.newUnits.remove(unit);
			for (final CAbility ability : unit.getAbilities()) {
				this.handleIdToAbility.remove(ability.getHandleId());
			}
			this.handleIdToUnit.remove(unit.getHandleId());
			this.simulationRenderController.removeUnit(unit);
			getPlayerHeroes(unit.getPlayerIndex()).remove(unit);
			unit.onRemove(this);
			unit.markJassHandleRemoved();
		}
		this.removedUnits.clear();
	}

	public float getGameTimeOfDay() {
		if ((this.falseTimeOfDay != null) && this.falseTimeOfDay.isInitialized()) {
			return this.falseTimeOfDay.getTimeOfDay();
		}
		return (this.currentGameDayTimeElapsed / this.gameplayConstants.getGameDayLength())
				* this.gameplayConstants.getGameDayHours();
	}

	/**
	 * SetFloatGameState(GAME_STATE_TIME_OF_DAY): Warcraft III changes the time at once, so GetTimeOfDay reads the
	 * new value in the same call (parity campaign human01: 8.00 at 0 s, set by the map's initialization).
	 */
	public void setGameTimeOfDay(final float requested) {
		setGameTimeOfDay(requested, false);
	}

	/**
	 * @param duringMapInit true while the map's main function (its initialization triggers) is still running
	 */
	public void setGameTimeOfDay(final float requested, final boolean duringMapInit) {
		// Once the game runs, a time outside [0, 24) is set as 0, not wrapped: 24, 25.5, 48 and -1 all read back
		// 0.000 (parity suite campaign_natives; campaign orc02interlude calls SetTimeOfDay(24.00) after 0.6 s).
		// During map initialization the value is kept: nine campaign maps call SetTimeOfDay(24.00) and
		// UseTimeOfDayBJ(false) from their initialization triggers and read 24.000 for the whole trace
		// (human06interlude, humanx03, orcx01_02, ...). A running clock then wraps it on its next tick. A
		// negative value during initialization is untested and still set as 0.
		final boolean outOfRange = duringMapInit ? requested < 0
				: ((requested < 0) || (requested >= this.gameplayConstants.getGameDayHours()));
		final float value = outOfRange ? 0f : requested;
		final float timeOfDayBefore = getGameTimeOfDay();
		if (this.falseTimeOfDay != null) {
			this.falseTimeOfDay.setTimeOfDay(value);
		}
		else {
			this.currentGameDayTimeElapsed = (value / this.gameplayConstants.getGameDayHours())
					* this.gameplayConstants.getGameDayLength();
		}
		final float timeOfDayAfter = getGameTimeOfDay();
		this.daytime = (timeOfDayAfter >= this.gameplayConstants.getDawnTimeGameHours())
				&& (timeOfDayAfter < this.gameplayConstants.getDuskTimeGameHours());
		checkTimeOfDayEvents(timeOfDayBefore, timeOfDayAfter);
	}

	private void checkTimeOfDayEvents(final float timeOfDayBefore, final float timeOfDayAfter) {
		for (final TimeOfDayEvent timeOfDayEvent : this.timeOfDayVariableEvents) {
			if (!timeOfDayEvent.isMatching(timeOfDayBefore) && timeOfDayEvent.isMatching(timeOfDayAfter)) {
				timeOfDayEvent.fire();
			}
		}
	}

	public void addFalseTimeOfDay(final int hour, final int minute, final float duration) {
		final float timeOfDayBefore = getGameTimeOfDay();
		this.falseTimeOfDay = new FalseTimeOfDay(hour, minute,
				(int) (duration / WarsmashConstants.SIMULATION_STEP_TIME));
		checkTimeOfDayEvents(timeOfDayBefore, getGameTimeOfDay());
	}

	public boolean isFalseTimeOfDay() {
		return ((this.falseTimeOfDay != null) && this.falseTimeOfDay.isInitialized());
	}

	/** Warcraft III wakes TriggerSleepAction waits on a 0.1 game-second grid. */
	public static final float SCRIPT_WAIT_GRID_SECONDS = 0.1f;

	/**
	 * The timeout that makes a TriggerSleepAction of {@code seconds} end when it does in Warcraft III 1.31 (parity
	 * suite sleep_timing). A wait joins the waiting threads at the next tick of a 0.1 s grid (the first tick is at
	 * 0.1 s; a thread woken by the grid joins at once). Every tick after that adds 0.1 s, and the thread wakes at
	 * the first tick where that is more than {@code seconds}: a wait of 0 or 0.01 lasts one tick, 0.1 or 0.15 two,
	 * 0.3 four, and a wait from a timer at 0.05 s ends at 0.2 s.
	 */
	public float getScriptWaitTimeout(final float seconds) {
		final int stepsPerTick = Math.max(1,
				Math.round(SCRIPT_WAIT_GRID_SECONDS / WarsmashConstants.SIMULATION_STEP_TIME));
		// game time 0 is the step that runs the map's main (the first one), where its timers start
		final int now = this.gameTurnTick - 1;
		final int join = (now <= 0) ? stepsPerTick : (((now + stepsPerTick) - 1) / stepsPerTick) * stepsPerTick;
		final double requested = Math.max(0.0, seconds);
		final int ticks = (int) Math.floor((requested / SCRIPT_WAIT_GRID_SECONDS) + 1e-4) + 1;
		final int wake = join + (ticks * stepsPerTick);
		// half a step more: CTimer truncates the timeout to whole steps
		return ((wake - now) + 0.5f) * WarsmashConstants.SIMULATION_STEP_TIME;
	}

	public int getGameTurnTick() {
		return this.gameTurnTick;
	}

	public CWorldCollision getWorldCollision() {
		return this.worldCollision;
	}

	public void enumUsableCorpsesInRect(final CUnit caster, final Rectangle area, final CUnitEnumFunction callback) {
		final boolean[] finished = { false };
		this.worldCollision.enumCorpsesInRect(area, unit -> {
			finished[0] = callback.call(unit);
			return finished[0];
		});
		if (finished[0]) return;
		this.worldCollision.enumUnitsInRect(area, wagon -> {
			if (wagon.getCargoData() instanceof CAbilityMeatWagonCargo cargo) {
				for (int index = 0; index < cargo.getCargoCount(); index++) {
					final CUnit corpse = cargo.getUnit(index);
					if (CAbilityMeatWagonCargo.canUseStoredCorpse(this, caster, corpse) && callback.call(corpse)) return true;
				}
			}
			return false;
		});
	}

	public CRegionManager getRegionManager() {
		return this.regionManager;
	}

	public CGameplayConstants getGameplayConstants() {
		return this.gameplayConstants;
	}

	public Random getSeededRandom() {
		return this.seededRandom;
	}

	/**
	 * Draws each structure's Neutral Hostile alert phase in creation order, apart from the seeded random so
	 * other draws keep their sequence (parity suite hostile_zero_damage).
	 */
	public Random getStructureAlertRandom() {
		if (this.structureAlertRandom == null) {
			this.structureAlertRandom = new Random(0x4E48L);
		}
		return this.structureAlertRandom;
	}

	public void unitDamageEvent(final CUnit damagedUnit, final String weaponSound, final String armorType) {
		this.simulationRenderController.spawnDamageSound(damagedUnit, weaponSound, armorType);
	}

	public void destructableDamageEvent(final CDestructable damagedDestructable, final String weaponSound,
			final String armorType) {
		this.simulationRenderController.spawnDamageSound(damagedDestructable, weaponSound, armorType);
	}

	public void itemDamageEvent(final CItem damageItem, final String weaponSound, final String armorType) {
		this.simulationRenderController.spawnDamageSound(damageItem, weaponSound, armorType);
	}

	public void unitConstructedEvent(final CUnit constructingUnit, final CUnit constructedStructure) {
		this.simulationRenderController.spawnUnitConstructionSound(constructingUnit, constructedStructure);
	}

	public void unitUpgradingEvent(final CUnit cUnit, final War3ID upgradeIdType) {
		this.simulationRenderController.unitUpgradingEvent(cUnit, upgradeIdType);
		final var effect = cUnit.getFirstAbilityOfType(CAbilityTreeOfLifeUpgradeEffects.class);
		if (effect != null) effect.beginUpgrade(this, cUnit);
	}

	public void unitCancelUpgradingEvent(final CUnit cUnit, final War3ID upgradeIdType) {
		endUpgradeEffects(cUnit);
		this.simulationRenderController.unitCancelUpgradingEvent(cUnit, upgradeIdType);
	}

	@Override
	public CPlayer getPlayer(final int index) {
		if ((index >= 0) && (index < this.players.size())) {
			return this.players.get(index);
		}
		if ((WarsmashConstants.MAX_PLAYERS == 16) && (index >= 16) && (index < 24)) {
			return getLegacyUnusedPlayer(index);
		}
		return null;
	}

	private final Map<Integer, CPlayer> legacyUnusedPlayers = new HashMap<>();

	/**
	 * In a map of the old 12-player format Warcraft III still has players 16 to 23: empty, uncontrolled slots
	 * (parity suite player_slots). They take no part in the game; scripts can only look at them.
	 */
	private CPlayer getLegacyUnusedPlayer(final int index) {
		CPlayer player = this.legacyUnusedPlayers.get(index);
		if (player == null) {
			final com.etheller.warsmash.viewer5.handlers.w3x.simulation.config.War3MapConfigPlayer config =
					new com.etheller.warsmash.viewer5.handlers.w3x.simulation.config.War3MapConfigPlayer(index);
			config.setController(CMapControl.NONE);
			config.setSlotState(com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.enumtypes.CPlayerSlotState.EMPTY);
			player = new CPlayer(this.players.get(0).getRace(), new float[] { 0, 0 }, config,
					new CPlayerFogOfWar(this.pathingGrid));
			player.setSimulation(this);
			this.legacyUnusedPlayers.put(index, player);
		}
		return player;
	}

	public CPlayer getWinningPlayer() {
		return this.winningPlayer;
	}

	public void setWinningPlayer(final CPlayer player) {
		this.winningPlayer = player;
	}

	public CPlayerUnitOrderExecutor getDefaultPlayerUnitOrderExecutor(final int index) {
		return this.defaultPlayerUnitOrderExecutors.get(index);
	}

	public CommandErrorListener getCommandErrorListener() {
		return this.commandErrorListener;
	}

	public void unitConstructFinishEvent(final CUnit constructedStructure) {
		getPlayer(constructedStructure.getPlayerIndex()).recordMissionScore(CPlayerScore.STRUCT_BUILT, 1);
		this.simulationRenderController.spawnUnitConstructionFinishSound(constructedStructure);
	}

	public void unitUpgradeFinishEvent(final CUnit constructedStructure) {
		endUpgradeEffects(constructedStructure);
		this.simulationRenderController.spawnUnitUpgradeFinishSound(constructedStructure);
	}

	private void endUpgradeEffects(final CUnit unit) {
		final var effect = unit.getFirstAbilityOfType(CAbilityTreeOfLifeUpgradeEffects.class);
		if (effect != null) effect.endUpgrade();
	}

	public void createDeathExplodeEffect(final CUnit cUnit, final War3ID explodesOnDeathBuffId) {
		this.simulationRenderController.spawnDeathExplodeEffect(cUnit, explodesOnDeathBuffId);
	}

	public HandleIdAllocator getHandleIdAllocator() {
		return this.handleIdAllocator;
	}

	public void unitTrainedEvent(final CUnit trainingUnit, final CUnit trainedUnit) {
		this.simulationRenderController.spawnUnitReadySound(trainedUnit);
	}

	public void researchFinishEvent(final CUnit cUnit, final War3ID queuedRawcode, final int level) {
		getCommandErrorListener().showUpgradeCompleteAlert(cUnit.getPlayerIndex(), queuedRawcode, level);
	}

	public void heroReviveEvent(final CUnit trainingUnit, final CUnit trainedUnit) {
		this.simulationRenderController.heroRevived(trainedUnit);
		this.simulationRenderController.spawnUnitReadySound(trainedUnit);
	}

	public void unitRepositioned(final CUnit cUnit) {
		this.simulationRenderController.unitRepositioned(cUnit);
	}

	public void unitGainResourceEvent(final CUnit unit, final int playerIndex, final ResourceType resourceType,
			final int amount) {
		switch (resourceType) {
		case GOLD: {
			spawnTextTag(unit, playerIndex, TextTagConfigType.GOLD, amount);
			break;
		}
		case LUMBER: {
			spawnTextTag(unit, playerIndex, TextTagConfigType.LUMBER, amount);
			break;
		}
		}
	}

	public TextTag spawnTextTag(final CUnit unit, final int playerIndex, final TextTagConfigType type,
			final int amount) {
		return this.simulationRenderController.spawnTextTag(unit, type, amount);
	}

	public TextTag spawnTextTag(final CUnit unit, final int playerIndex, final TextTagConfigType type,
			final String message) {
		return this.simulationRenderController.spawnTextTag(unit, type, message);
	}

	public TextTag createTextTag() {
		return this.simulationRenderController.createTextTag();
	}

	public void destroyTextTag(final TextTag textTag) {
		this.simulationRenderController.destroyTextTag(textTag);
	}

	public void unitGainLevelEvent(final CUnit unit, boolean showEffect) {
		final CAbilityHero original = unit.getHeroData();
		if (original != null) {
			for (final CUnit image : getUnitsIncludingPending()) {
				if (!image.isDead() && image.isIllusionOf(unit) && image.getHeroData() != null) {
					image.getHeroData().copyIllusionIdentity(this, image, original);
					if (showEffect) this.simulationRenderController.spawnGainLevelEffect(image);
				}
			}
		}
		this.players.get(unit.getPlayerIndex()).fireHeroLevelEvents(unit);
		if (showEffect) {
			this.simulationRenderController.spawnGainLevelEffect(unit);
		}
	}

	public void unitSkillLearnedEvent(final CUnit hero, final int skillId, final int skillLevel) {
		this.players.get(hero.getPlayerIndex()).fireHeroSkillEvents(hero, skillId, skillLevel);
	}

	public void heroCreateEvent(final CUnit hero) {
		getPlayerHeroes(hero.getPlayerIndex()).add(hero);
		getPlayer(hero.getPlayerIndex()).addToHeroRoster(hero);
	}

	public void unitPickUpItemEvent(final CUnit cUnit, final CItem item) {
		this.simulationRenderController.spawnUIUnitGetItemSound(cUnit, item);
	}

	public void unitDropItemEvent(final CUnit cUnit, final CItem item) {
		this.simulationRenderController.spawnUIUnitDropItemSound(cUnit, item);
	}

	public List<CUnit> getPlayerHeroes(final int playerIndex) {
		return this.players.get(playerIndex).getHeroes();
	}

	public void unitsLoaded() {
		// called on startup after the system loads the map's units layer, but not any
		// custom scripts yet
		finishAddingNewUnits();
		for (final CUnit unit : this.units) {
			final CPlayer player = this.players.get(unit.getPlayerIndex());
			player.setUnitFoodUsed(unit, unit.getUnitType().getFoodUsed());
			player.setUnitFoodMade(unit, unit.getUnitType().getFoodMade());
			player.addTechtreeUnlocked(this, unit.getTypeId());
		}
	}

	public CWidget getWidget(final int handleId) {
		final CUnit unit = this.handleIdToUnit.get(handleId);
		if (unit != null) {
			return unit;
		}
		final CDestructable destructable = this.handleIdToDestructable.get(handleId);
		if (destructable != null) {
			return destructable;
		}
		final CItem item = this.handleIdToItem.get(handleId);
		if (item != null) {
			return item;
		}
		return null;
	}

	public void createEffectOnUnit(final CUnit unit, final String effectPath) {
		this.simulationRenderController.spawnEffectOnUnit(unit, effectPath);
	}

	public SimulationRenderComponent createPersistentEffectOnUnit(final CUnit unit, final String effectPath) {
		return this.simulationRenderController.spawnPersistentEffectOnUnit(unit, effectPath);
	}

	public void createTemporarySpellEffectOnUnit(final CUnit unit, final War3ID alias, final CEffectType effectType) {
		this.simulationRenderController.spawnTemporarySpellEffectOnUnit(unit, alias, effectType);
	}

	public SimulationRenderComponentModel createPersistentSpellEffectOnUnit(final CUnit unit, final War3ID alias,
			final CEffectType effectType) {
		return this.simulationRenderController.spawnPersistentSpellEffectOnUnit(unit, alias, effectType);
	}

	public SimulationRenderComponentModel createPersistentSpellEffectOnUnit(final CUnit unit, final War3ID alias,
			final CEffectType effectType, final int index) {
		return this.simulationRenderController.spawnPersistentSpellEffectOnUnit(unit, alias, effectType, index);
	}

	public SimulationRenderComponent unitSoundEffectEvent(final CUnit caster, final War3ID alias) {
		return this.simulationRenderController.spawnAbilitySoundEffect(caster, alias);
	}

	public SimulationRenderComponent unitLoopSoundEffectEvent(final CUnit caster, final War3ID alias) {
		return this.simulationRenderController.loopAbilitySoundEffect(caster, alias);
	}

	public void unitStopSoundEffectEvent(final CUnit caster, final War3ID alias) {
		this.simulationRenderController.stopAbilitySoundEffect(caster, alias);
	}

	public void unitPreferredSelectionReplacement(final CUnit unit, final CUnit newUnit) {
		this.simulationRenderController.unitPreferredSelectionReplacement(unit, newUnit);
	}

	public void registerTimeOfDayEvent(final TimeOfDayEvent timeOfDayEvent) {
		this.timeOfDayVariableEvents.add(timeOfDayEvent);
	}

	public boolean isTimeOfDayEventRegistered(final TimeOfDayEvent timeOfDayEvent) {
		return this.timeOfDayVariableEvents.contains(timeOfDayEvent);
	}

	public void unregisterTimeOfDayEvent(final TimeOfDayEvent timeOfDayEvent) {
		this.timeOfDayVariableEvents.remove(timeOfDayEvent);
	}

	public void registerOnTickEvent(final Trigger trigger) {
		this.addedOnTickTriggers.add(trigger);
	}

	public void unregisterOnTickEvent(final Trigger trigger) {
		this.removedOnTickTriggers.add(trigger);
	}

	public RemovableTriggerEvent registerTimeOfDayEvent(final GlobalScope globalScope, final Trigger trigger,
			final CLimitOp opcode, final double doubleValue) {
		final TimeOfDayVariableEvent timeOfDayVariableEvent = new TimeOfDayVariableEvent(trigger, opcode, doubleValue,
				globalScope);
		this.timeOfDayVariableEvents.add(timeOfDayVariableEvent);
		return new RemovableTriggerEvent(trigger) {
			@Override
			public void remove() {
				CSimulation.this.timeOfDayVariableEvents.remove(timeOfDayVariableEvent);
			}
		};
	}

	/**
	 * Registers a TriggerRegisterUnitInRange watch. The circle is re-checked every
	 * simulation tick, so the trigger fires as a unit crosses into it.
	 */
	public RemovableTriggerEvent registerUnitInRangeEvent(final GlobalScope globalScope, final Trigger trigger,
			final CUnit whichUnit, final float range, final TriggerBooleanExpression filter) {
		final CUnitInRangeEvent unitInRangeEvent = new CUnitInRangeEvent(globalScope, trigger, whichUnit, range,
				filter);
		this.unitInRangeEvents.add(unitInRangeEvent);
		return new RemovableTriggerEvent(trigger) {
			@Override
			public void remove() {
				CSimulation.this.unitInRangeEvents.remove(unitInRangeEvent);
			}
		};
	}

	/**
	 * Registers a TriggerRegisterPlayerStateEvent watch. Player states are
	 * re-checked every simulation tick, so the trigger fires when the state's
	 * value starts satisfying the limit comparison.
	 */
	/** Runs the player's state-event registrations, in registration order, against its current state. */
	public void checkPlayerStateEvents(final CPlayer player) {
		for (final CPlayerStateEvent event : new ArrayList<>(this.playerStateEvents)) {
			if ((event.getPlayer() == player) && this.playerStateEvents.contains(event)) {
				event.update(this);
			}
		}
	}

	public RemovableTriggerEvent registerPlayerStateEvent(final GlobalScope globalScope, final Trigger trigger,
			final CPlayer player, final CPlayerState state, final CLimitOp opcode, final double limitval) {
		final CPlayerStateEvent playerStateEvent = new CPlayerStateEvent(globalScope, trigger, player, state, opcode,
				limitval);
		playerStateEvent.captureInitial(this);
		this.playerStateEvents.add(playerStateEvent);
		if ((player != null) && this.playerStateWatchedPlayers.add(player)) {
			// retail checks these when the state changes, in the same call: SetPlayerState(gold, 600) runs the
			// handler before SetPlayerState returns, and 600 then 700 fires twice (parity suite campaign_natives).
			// The tick poll in updateStep stays for states the notifier does not report.
			player.addStateListener(new CPlayerStateListener() {
				@Override
				public void goldChanged() {
					checkPlayerStateEvents(player);
				}

				@Override
				public void lumberChanged() {
					checkPlayerStateEvents(player);
				}

				@Override
				public void foodChanged() {
					checkPlayerStateEvents(player);
				}

				@Override
				public void upkeepChanged() {
					checkPlayerStateEvents(player);
				}

				@Override
				public void heroDeath() {
				}

				@Override
				public void heroTokensChanged() {
					checkPlayerStateEvents(player);
				}
			});
		}
		return new RemovableTriggerEvent(trigger) {
			@Override
			public void remove() {
				CSimulation.this.playerStateEvents.remove(playerStateEvent);
			}
		};
	}

	public RemovableTriggerEvent registerGameEvent(final GlobalScope globalScope, final Trigger trigger,
			final JassGameEventsWar3 gameEvent) {
		switch (gameEvent) {
		case EVENT_GAME_VICTORY:
		case EVENT_GAME_END_LEVEL:
		case EVENT_GAME_SAVE:
		case EVENT_GAME_LOADED: {
			final CGlobalGameEvent event = new CGlobalGameEvent(this, globalScope, trigger, gameEvent, null);
			addGlobalEvent(event);
			return event;
		}
		default:
			System.err.println("Game event not yet implemented: " + gameEvent);
			return new RemovableTriggerEvent(trigger) {
				@Override
				public void remove() {
				}
			};
		}
	}

	/**
	 * Fires all triggers registered for the given game-level event.
	 */
	public void fireGameEvent(final JassGameEventsWar3 eventType) {
		fireGameEvent(eventType, null);
	}

	public void fireGameEvent(final JassGameEventsWar3 eventType, final String saveBasicFilename) {
		final List<CGlobalEvent> eventList = getEventList(eventType);
		if (eventList != null) {
			for (final CGlobalEvent event : new ArrayList<>(eventList)) {
				if (event instanceof CGlobalGameEvent gameEvent) gameEvent.fireGameEvent(saveBasicFilename);
				else event.fire(null, null);
			}
		}
	}

	private List<CGlobalEvent> getOrCreateEventList(final JassGameEventsWar3 eventType) {
		List<CGlobalEvent> eventList = this.eventTypeToEvents.get(eventType);
		if (eventList == null) {
			eventList = new com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.EventRegistrationList<>();
			this.eventTypeToEvents.put(eventType, eventList);
		}
		return eventList;
	}

	protected List<CGlobalEvent> getEventList(final JassGameEventsWar3 eventType) {
		return this.eventTypeToEvents.get(eventType);
	}

	public RemovableTriggerEvent registerGlobalUnitEvent(final Trigger whichTrigger, final JassGameEventsWar3 eventType,
			final TriggerBooleanExpression filter) {
		final CGlobalEvent newEvent = new CGlobalWidgetEvent(this, this.globalScope, whichTrigger, eventType, filter);
		getOrCreateEventList(eventType).add(newEvent);
		return newEvent;
	}

	public void addGlobalEvent(final CGlobalEvent newEvent) {
		getOrCreateEventList(newEvent.getEventType()).add(newEvent);
	}

	public void removeGlobalEvent(final CGlobalEvent globalEvent) {
		final List<CGlobalEvent> eventList = getEventList(globalEvent.getEventType());
		if (eventList != null) {
			eventList.remove(globalEvent);
		}
	}

	public void fireSpellEventsNoTarget(final JassGameEventsWar3 eventId, final CAbility spellAbility,
			final CUnit spellAbilityUnit) {
		fireSpellEventsNoTarget(eventId, spellAbility, spellAbilityUnit, true);
	}

	public void fireSpellEventsNoTarget(final JassGameEventsWar3 eventId, final CAbility spellAbility,
			final CUnit spellAbilityUnit, final boolean casterIsTarget) {
		final List<CGlobalEvent> eventList = getEventList(eventId);
		if (eventList != null) {
			for (final CGlobalEvent event : eventList) {
				event.fire(spellAbilityUnit, CommonTriggerExecutionScope.unitSpellNoTargetScope(eventId,
						event.getTrigger(), spellAbility, spellAbilityUnit, spellAbility.getAlias(), casterIsTarget));
			}
		}
	}

	public void fireSpellEventsPointTarget(final JassGameEventsWar3 eventId, final CAbility spellAbility,
			final CUnit spellAbilityUnit, final AbilityPointTarget abilityPointTarget) {
		final List<CGlobalEvent> eventList = getEventList(eventId);
		if (eventList != null) {
			for (final CGlobalEvent event : eventList) {
				event.fire(spellAbilityUnit,
						CommonTriggerExecutionScope.unitSpellPointScope(eventId, event.getTrigger(), spellAbility,
								spellAbilityUnit, abilityPointTarget, spellAbility.getAlias()));
			}
		}
	}

	public void fireSpellEventsUnitTarget(final JassGameEventsWar3 eventId, final CAbility spellAbility,
			final CUnit spellAbilityUnit, final CUnit unitTarget) {
		final List<CGlobalEvent> eventList = getEventList(eventId);
		if (eventList != null) {
			for (final CGlobalEvent event : eventList) {
				event.fire(spellAbilityUnit, CommonTriggerExecutionScope.unitSpellTargetUnitScope(eventId,
						event.getTrigger(), spellAbility, spellAbilityUnit, unitTarget, spellAbility.getAlias()));
			}
		}
	}

	public void fireSpellEventsItemTarget(final JassGameEventsWar3 eventId, final CAbility spellAbility,
			final CUnit spellAbilityUnit, final CItem itemTarget) {
		final List<CGlobalEvent> eventList = getEventList(eventId);
		if (eventList != null) {
			for (final CGlobalEvent event : eventList) {
				event.fire(spellAbilityUnit, CommonTriggerExecutionScope.unitSpellTargetItemScope(eventId,
						event.getTrigger(), spellAbility, spellAbilityUnit, itemTarget, spellAbility.getAlias()));
			}
		}
	}

	public void fireSpellEventsDestructableTarget(final JassGameEventsWar3 eventId, final CAbility spellAbility,
			final CUnit spellAbilityUnit, final CDestructable destTarget) {
		final List<CGlobalEvent> eventList = getEventList(eventId);
		if (eventList != null) {
			for (final CGlobalEvent event : eventList) {
				event.fire(spellAbilityUnit, CommonTriggerExecutionScope.unitSpellTargetDestructableScope(eventId,
						event.getTrigger(), spellAbility, spellAbilityUnit, destTarget, spellAbility.getAlias()));
			}
		}
	}

	public void heroDeathEvent(final CUnit cUnit) {
		this.simulationRenderController.heroDeathEvent(cUnit);
	}

	public void heroDissipateEvent(final CUnit cUnit) {
		getPlayer(cUnit.getPlayerIndex()).onHeroDeath(cUnit);
	}

	public void removeItem(final CItem cItem) {
		cItem.forceDropIfHeld(this);
		this.worldCollision.removeItem(cItem);
		this.handleIdToItem.remove(cItem.getHandleId());
		this.items.remove(cItem);
		cItem.setHidden(true);
		cItem.setLife(this, 0);
	}

	public void removeDestructable(CDestructable dest) {
		if (dest == null || this.handleIdToDestructable.get(dest.getHandleId()) != dest
				|| this.removedDestructables.contains(dest)) return;
		// Mark before death callbacks, which may request removal again.
		this.removedDestructables.add(dest);
		dest.setLife(this, 0);
	}

	public SimulationRenderComponentModel createSpellEffectOverDestructable(final CUnit source,
			final CDestructable target, final War3ID alias, final float artAttachmentHeight) {
		return this.simulationRenderController.createSpellEffectOverDestructable(source, target, alias,
				artAttachmentHeight);
	}

	public SimulationRenderComponentModel spawnSpellEffectOnPoint(final float x, final float y, final float facing,
			final War3ID alias, final CEffectType effectType, final int index) {
		return this.simulationRenderController.spawnSpellEffectOnPoint(x, y, facing, alias, effectType, index);
	}

	public void spawnTemporarySpellEffectOnPoint(final float x, final float y, final float facing, final War3ID alias,
			final CEffectType effectType, final int index) {
		this.simulationRenderController.spawnTemporarySpellEffectOnPoint(x, y, facing, alias, effectType, index);
	}

	public void tagTreeOwned(final CDestructable target) {
		this.ownedTreeSet.add(target);
	}

	public void untagTreeOwned(final CDestructable target) {
		this.ownedTreeSet.remove(target);
	}

	public boolean isTreeOwned(final CDestructable tree) {
		return this.ownedTreeSet.contains(tree);
	}

	public static interface TimeOfDayEvent {
		public void fire();

		public boolean isMatching(double timeOfDayBefore);
	}

	private static final class TimeOfDayVariableEvent extends VariableEvent implements TimeOfDayEvent {
		private final GlobalScope globalScope;

		public TimeOfDayVariableEvent(final Trigger trigger, final CLimitOp limitOp, final double doubleValue,
				final GlobalScope globalScope) {
			super(trigger, limitOp, doubleValue);
			this.globalScope = globalScope;
		}

		@Override
		public void fire() {
			this.fire(this.globalScope);
		}
	}

	public RemovableTriggerEvent registerEventPlayerDefeat(final GlobalScope globalScope, final Trigger whichTrigger,
			final CPlayerJass whichPlayer) {
		return whichPlayer.addEvent(globalScope, whichTrigger, JassGameEventsWar3.EVENT_PLAYER_DEFEAT);
	}

	public RemovableTriggerEvent registerEventPlayerVictory(final GlobalScope globalScope, final Trigger whichTrigger,
			final CPlayerJass whichPlayer) {
		return whichPlayer.addEvent(globalScope, whichTrigger, JassGameEventsWar3.EVENT_PLAYER_VICTORY);
	}

	// warsmash-nx: the stock limits Blizzard.j's InitNeutralBuildings sets (11 each) for the marketplace's
	// random restock; -1 = no limit. Applied by AddItemToStock (CAbilitySellItems.addItemToStock).
	private int allItemTypeSlots = -1;
	// warsmash-nx: SetAltMinimapIcon - the icon units flagged by UnitSetUsesAltIcon show on the minimap
	private String altMinimapIconPath;

	public String getAltMinimapIconPath() {
		return this.altMinimapIconPath;
	}

	public void setAltMinimapIconPath(final String altMinimapIconPath) {
		this.altMinimapIconPath = altMinimapIconPath;
	}

	private int allUnitTypeSlots = -1;

	public void setAllItemTypeSlots(final int slots) {
		this.allItemTypeSlots = slots;
	}

	public int getAllItemTypeSlots() {
		return this.allItemTypeSlots;
	}

	public void setAllUnitTypeSlots(final int slots) {
		this.allUnitTypeSlots = slots;
	}

	public int getAllUnitTypeSlots() {
		return this.allUnitTypeSlots;
	}

	public void setTimeOfDaySuspended(final boolean flag) {
		this.timeOfDaySuspended = flag;

	}

	/** How fast the day/night cycle runs; 1.0 is the normal rate. */
	public float getTimeOfDayScale() {
		return this.timeOfDayScale;
	}

	public void setTimeOfDayScale(final float timeOfDayScale) {
		this.timeOfDayScale = timeOfDayScale;
	}

	public void setGamePaused(final boolean gamePaused) {
		if (this.gamePaused != gamePaused) recordMissionInput(11, 0, 0, 0, 0, 0, 0, 0, gamePaused, "");
		this.gamePaused = gamePaused;
	}

	public boolean isGamePaused() {
		return this.gamePaused;
	}

	public void addAiGlobalScope(final GlobalScope aiScope) {
		if ((aiScope != null) && !this.aiGlobalScopes.contains(aiScope)) {
			this.aiGlobalScopes.add(aiScope);
		}
	}

	public void addAiEnvironment(final com.etheller.warsmash.parsers.jass.JassAIEnvironment environment) {
		this.aiEnvironments.put(environment.getAiPlayerIndex(), environment);
		addAiGlobalScope(environment.getGlobalScope());
		refreshPausedAiScopes();
	}

	public com.etheller.warsmash.parsers.jass.JassAIEnvironment getAiEnvironment(final int player) { return this.aiEnvironments.get(player); }

	/** warsmash-nx: PauseCompAI. While paused, that player's AI script threads (and our NxAI brain) wait. */
	public void setAiPaused(final int player, final boolean paused) {
		if (paused) {
			this.pausedAiPlayers.add(player);
		}
		else {
			this.pausedAiPlayers.remove(player);
		}
		refreshPausedAiScopes();
	}

	public boolean isAiPaused(final int player) {
		return this.pausedAiPlayers.contains(player);
	}

	private void refreshPausedAiScopes() {
		this.pausedAiScopes.clear();
		for (final Integer player : this.pausedAiPlayers) {
			final com.etheller.warsmash.parsers.jass.JassAIEnvironment environment = this.aiEnvironments.get(player);
			if (environment != null) {
				this.pausedAiScopes.add(environment.getGlobalScope());
			}
		}
	}

	public void commandAi(final int player, final int command, final int data) {
		final var environment = getAiEnvironment(player);
		if (environment != null) {
			environment.pushCommand(command, data);
		}
	}

	public int getActiveProjectileCount() { return this.projectiles.size() + this.newProjectiles.size(); }

	public void removeAiGlobalScope(final GlobalScope aiScope) {
		com.etheller.warsmash.util.JavaCompat.removeIf(this.aiEnvironments.values(), environment -> environment.getGlobalScope() == aiScope);
		this.aiGlobalScopes.remove(aiScope);
	}

	public boolean isDay() {
		return this.daytime;
	}

	public boolean isNight() {
		return !this.daytime;
	}

	public void setBlight(final float x, final float y, final float radius, final boolean blighted) {
		this.simulationRenderController.setBlight(x, y, radius, blighted);
	}

	public void unitUpdatedType(final CUnit unit, final War3ID typeId) {
		this.simulationRenderController.unitUpdatedType(unit, typeId);
	}

	private void setupCreatedUnit(final CUnit unit) {
		final CUnitType unitTypeInstance = unit.getUnitType();
		final int manaInitial = unitTypeInstance.getManaInitial();
		final int speed = unitTypeInstance.getSpeed();
		this.unitData.addDefaultAbilitiesToUnit(this, this.handleIdAllocator, unitTypeInstance, true, manaInitial,
				speed, unit);
		this.unitData.applyPlayerUpgradesToUnit(this, unit.getPlayerIndex(), unitTypeInstance, unit);
		final PixelImage buildingPathingPixelMap = unitTypeInstance.getBuildingPathingPixelMap();
		if (buildingPathingPixelMap != null) {
			unit.regeneratePathingInstance(this, buildingPathingPixelMap);
		}
	}

	public void changeUnitColor(final CUnit unit, final int playerIndex) {
		this.simulationRenderController.changeUnitColor(unit, playerIndex);
	}

	public void changeUnitVertexColor(final CUnit unit, final Color color) {
		this.simulationRenderController.changeUnitVertexColor(unit, color);
	}

	public void changeUnitVertexColor(final CUnit unit, final float r, final float g, final float b) {
		this.simulationRenderController.changeUnitVertexColor(unit, r, g, b);
	}

	public void changeUnitVertexColor(final CUnit unit, final float r, final float g, final float b, final float a) {
		this.simulationRenderController.changeUnitVertexColor(unit, r, g, b, a);
	}

	public float[] getUnitVertexColor(final CUnit unit) {
		return this.simulationRenderController.getUnitVertexColor(unit);
	}

	public void setGlobalScope(final GlobalScope globalScope) {
		this.globalScope = globalScope;
	}

	public GlobalScope getGlobalScope() {
		return this.globalScope;
	}

	public int getTerrainHeight(final float x, final float y) {
		return this.simulationRenderController.getTerrainHeight(x, y);
	}

	public boolean isTerrainRomp(final float x, final float y) {
		return this.simulationRenderController.isTerrainRomp(x, y);
	}

	public boolean isTerrainWater(final float x, final float y) {
		return this.simulationRenderController.isTerrainWater(x, y);
	}

	public int getMapVersion() {
		return this.mapVersion;
	}

	public boolean isMapReignOfChaos() {
		return this.mapVersion <= 24;
	}

	public void setFogMaskEnabled(final boolean enable) {
		this.fogMaskEnabled = enable;
	}

	@Override
	public boolean isFogMaskEnabled() {
		return this.fogMaskEnabled;
	}

	public void setFogEnabled(final boolean fogEnabled) {
		this.fogEnabled = fogEnabled;
	}

	@Override
	public boolean isFogEnabled() {
		return this.fogEnabled;
	}

	@Override
	public byte getFogStateFromSettings(byte mask) {
		final CFogState state = CFogState.getByMask(mask);
		switch (state) {
		case MASKED:
			if (this.fogMaskEnabled) {
				return CFogState.MASKED.getMask();
			}
			else if (this.fogEnabled) {
				return CFogState.FOGGED.getMask();
			}
			else {
				return CFogState.VISIBLE.getMask();
			}
		case FOGGED:
			if (this.fogMaskEnabled) {
				if (this.fogEnabled) {
					return CFogState.FOGGED.getMask();
				}
				else {
					return CFogState.VISIBLE.getMask();
				}
			}
			else if (this.fogEnabled) {
				return CFogState.FOGGED.getMask();
			}
			else {
				return CFogState.VISIBLE.getMask();
			}
		case VISIBLE:
			return state.getMask();
		}
		return 0;
	}

	@Override
	public void setColor(CPlayerJass player, CPlayerColor color) {
		final int previousColor = player.getColor();
		final int newColor = color.ordinal();
		player.setColor(newColor);
		for (final CUnit unit : this.units) {
			if (unit.getPlayerIndex() == player.getId()) {
				this.simulationRenderController.changeUnitPlayerColor(unit, previousColor, newColor);
			}
		}
		for (final CUnit unit : this.newUnits) {
			if (unit.getPlayerIndex() == player.getId()) {
				this.simulationRenderController.changeUnitPlayerColor(unit, previousColor, newColor);
			}
		}
	}

	public void fireRequirementUpdateForAbilities(CPlayer player, boolean disable) {
		this.postUpdateCallbacks.add(new Runnable() {
			@Override
			public void run() {
				// including units made this tick (parity campaign undeadx07a: the intro makes Arthas unable to use
				// Unholy Aura in the tick it creates him)
				for (final CUnit unit : new ArrayList<>(getUnitsIncludingPending())) {
					if (unit.getPlayerIndex() == player.getId()) {
						unit.checkDisabledAbilities(CSimulation.this, disable);
					}
				}
			}
		});
	}

	public void addSpellManaListener(final ObjIntConsumer<CUnit> listener) {
		this.spellManaListeners.add(listener);
	}

	public void removeSpellManaListener(final ObjIntConsumer<CUnit> listener) {
		this.spellManaListeners.remove(listener);
	}

	void notifySpellManaSpent(final CUnit caster, final int mana) {
		if (mana <= 0 || this.spellManaListeners.isEmpty()) return;
		final var listeners = JavaCompat.listCopyOf(this.spellManaListeners);
		// Resolve retaliation after the cast has updated its behavior and applied its effect.
		this.postUpdateCallbacks.add(() -> {
			for (final var listener : listeners) {
				if (this.spellManaListeners.contains(listener)) listener.accept(caster, mana);
			}
		});
	}

}
