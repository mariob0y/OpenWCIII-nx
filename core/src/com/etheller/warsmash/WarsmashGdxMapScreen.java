package com.etheller.warsmash;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.etheller.interpreter.ast.scope.GlobalScope;
import com.etheller.warsmash.datasources.CascDataSourceDescriptor;
import com.etheller.warsmash.datasources.CompoundDataSource;
import com.etheller.warsmash.datasources.CompoundDataSourceDescriptor;
import com.etheller.warsmash.datasources.DataSource;
import com.etheller.warsmash.datasources.DataSourceDescriptor;
import com.etheller.warsmash.datasources.FolderDataSourceDescriptor;
import com.etheller.warsmash.datasources.MpqDataSourceDescriptor;
import com.etheller.warsmash.datasources.SubdirDataSource;
import com.etheller.warsmash.parsers.fdf.GameUI;
import com.etheller.warsmash.parsers.jass.Jass2;
import com.etheller.warsmash.parsers.jass.Jass2.CommonEnvironment;
import com.etheller.warsmash.parsers.jass.Jass2.RootFrameListener;
import com.etheller.warsmash.units.DataTable;
import com.etheller.warsmash.units.Element;
import com.etheller.warsmash.util.ImageUtils;
import com.etheller.warsmash.util.LoadingStatus;
import com.etheller.warsmash.util.WarsmashConstants;
import com.etheller.warsmash.util.WarsmashUtils;
import com.etheller.warsmash.viewer5.Model;
import com.etheller.warsmash.viewer5.ModelInstance;
import com.etheller.warsmash.viewer5.ModelViewer;
import com.etheller.warsmash.viewer5.PathSolver;
import com.etheller.warsmash.viewer5.RenderBatch;
import com.etheller.warsmash.viewer5.Scene;
import com.etheller.warsmash.viewer5.TextureMapper;
import com.etheller.warsmash.viewer5.handlers.ModelHandler;
import com.etheller.warsmash.viewer5.handlers.mdx.MdxModel;
import com.etheller.warsmash.viewer5.handlers.w3x.War3MapViewer;
import com.etheller.warsmash.viewer5.handlers.w3x.camera.CameraPreset;
import com.etheller.warsmash.viewer5.handlers.w3x.camera.CameraRates;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerUnitOrderListener;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CGameSave;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.MeleeUI;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.OptionsSettingsStore;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.WarsmashUI;
import com.etheller.warsmash.viewer5.handlers.w3x.ui.toggle.MeleeToggleUI;

public class WarsmashGdxMapScreen implements InputProcessor, Screen {
	public static final boolean ENABLE_AUDIO = true;
	private final War3MapViewer viewer;
	private final Rectangle tempRect = new Rectangle();

	// libGDX stuff
	private OrthographicCamera uiCamera;
	private SpriteBatch batch;
	private ExtendViewport uiViewport;
	private GlyphLayout glyphLayout;

	private Texture solidGreenTexture;

	private ShapeRenderer shapeRenderer;

	private MdxModel timeIndicator;

	private Scene uiScene;
	private WarsmashUI meleeUI;
	private MeleeUI baseMeleeUI;

	private Music currentMusic;
	private final WarsmashGdxMultiScreenGame screenManager;
	private final WarsmashGdxMenuScreen menuScreen;
	private final CPlayerUnitOrderListener uiOrderListener;
	private CommonEnvironment commonEnv;
	private boolean loadFailed;
    private File pendingSaveFile;
    private CGameSave pendingSave;
    private com.etheller.warsmash.viewer5.handlers.w3x.simulation.save.MissionCheckpoint checkpoint;
	private final int startupProbeSeconds = Integer.getInteger("warsmash.startupProbeSeconds", 0);
	private long startupProbeStartedAt;
	private int startupProbeReport;

	public WarsmashGdxMapScreen(final War3MapViewer mapViewer, final WarsmashGdxMultiScreenGame screenManager,
			final WarsmashGdxMenuScreen menuScreen, final CPlayerUnitOrderListener uiOrderListener) {
		this.viewer = mapViewer;
		this.screenManager = screenManager;
		this.menuScreen = menuScreen;
		this.uiOrderListener = uiOrderListener;
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see com.badlogic.gdx.ApplicationAdapter#create()
	 */
	@Override
	public void show() {
		LoadingStatus.report("Game screen: setup"); // warsmash-nx: each step timed in the console log

		final ByteBuffer tempByteBuffer = ByteBuffer.allocateDirect(4);
		tempByteBuffer.order(ByteOrder.LITTLE_ENDIAN);
		final IntBuffer temp = tempByteBuffer.asIntBuffer();

		Gdx.gl30.glGenVertexArrays(1, temp);
		WarsmashGdxGame.VAO = temp.get(0);

		Gdx.gl30.glBindVertexArray(WarsmashGdxGame.VAO);

		final String renderer = Gdx.gl.glGetString(GL20.GL_RENDERER);
		System.err.println("Renderer: " + renderer);

		final Element cameraData = this.viewer.miscData.get("Camera");
		Element cameraListenerData = this.viewer.miscData.get("Listener");
		if (cameraListenerData == null) {
			cameraListenerData = new Element("Listener", new DataTable(null));
		}
		final CameraPreset[] cameraPresets = new CameraPreset[6];
		for (int i = 0; i < cameraPresets.length; i++) {
			cameraPresets[i] = new CameraPreset(cameraData.getFieldFloatValue("AOA", i),
					cameraData.getFieldFloatValue("FOV", i), cameraData.getFieldFloatValue("Rotation", i),
					cameraData.getFieldFloatValue("Rotation", i + cameraPresets.length),
					cameraData.getFieldFloatValue("Rotation", i + (cameraPresets.length * 2)),
					cameraData.getFieldFloatValue("Distance", i), cameraData.getFieldFloatValue("FarZ", i),
					cameraData.getFieldFloatValue("NearZ", i), cameraData.getFieldFloatValue("Height", i),
					cameraListenerData.getFieldFloatValue("ListenerDistance", i),
					cameraListenerData.getFieldFloatValue("ListenerAOA", i));
		}

		System.out.println("Loaded");
		Gdx.gl30.glClearColor(0.0f, 0.0f, 0.0f, 1); // TODO remove white background
		Gdx.gl30.glEnable(GL30.GL_SCISSOR_TEST);

		final Scene portraitScene = this.viewer.addSimpleScene();
		this.uiScene = this.viewer.addSimpleScene();
		this.uiScene.alpha = true;
		if (ENABLE_AUDIO) {
			this.uiScene.enableAudio();
		}

//		this.mainModel = (MdxModel) this.viewer.load("UI\\Glues\\MainMenu\\MainMenu3D_exp\\MainMenu3D_exp.mdx",

		// libGDX stuff
		final int width = Gdx.graphics.getWidth();
		final int height = Gdx.graphics.getHeight();

		this.glyphLayout = new GlyphLayout();

		// Constructs a new OrthographicCamera, using the given viewport width and
		// height
		// Height is multiplied by aspect ratio.
		this.uiCamera = new OrthographicCamera();
		int aspect3By4Width;
		int aspect3By4Height;
		if (width < ((height * 4) / 3)) {
			aspect3By4Width = width;
			aspect3By4Height = (width * 3) / 4;
		}
		else {
			aspect3By4Width = (height * 4) / 3;
			aspect3By4Height = height;
		}
		this.uiViewport = new ExtendViewport(aspect3By4Width, aspect3By4Height, this.uiCamera);
		this.uiViewport.update(width, height);

		this.uiCamera.position.set(this.uiViewport.getMinWorldWidth() / 2, this.uiViewport.getMinWorldHeight() / 2, 0);
		this.uiCamera.update();

		this.batch = new SpriteBatch();

//		this.consoleUITexture = new Texture(new DataSourceFileHandle(this.viewer.dataSource, "AlphaUi.png"));

		this.solidGreenTexture = ImageUtils.getAnyExtensionTexture(this.viewer.dataSource,
				"ReplaceableTextures\\TeamColor\\TeamColor06.blp");

		Gdx.input.setInputProcessor(this);

		this.shapeRenderer = new ShapeRenderer();

		final Element cameraRatesElement = this.viewer.miscData.get("CameraRates");
		final CameraRates cameraRates = new CameraRates(cameraRatesElement.getFieldFloatValue("AOA"),
				cameraRatesElement.getFieldFloatValue("FOV"), cameraRatesElement.getFieldFloatValue("Rotation"),
				cameraRatesElement.getFieldFloatValue("Distance"), cameraRatesElement.getFieldFloatValue("Forward"),
				cameraRatesElement.getFieldFloatValue("Strafe"));
		LoadingStatus.report("Game screen: interface data (MeleeUI)");
		final MeleeUI baseMeleeUI = new MeleeUI(this.viewer.mapMpq, this.uiViewport, this.uiScene, portraitScene,
				cameraPresets, cameraRates, this.viewer, new RootFrameListener() {
					@Override
					public void onCreate(final GameUI rootFrame) {
						WarsmashGdxMapScreen.this.viewer.setGameUI(rootFrame);
					}
				}, this.uiOrderListener, new Runnable() {
					@Override
					public void run() {
						WarsmashGdxMapScreen.this.menuScreen.onReturnFromGame();
						WarsmashGdxMapScreen.this.screenManager.setScreen(WarsmashGdxMapScreen.this.menuScreen);
					}
				});
		baseMeleeUI.setChangeLevelHandler((newLevel, doScoreScreen) -> {
			// Score screen (when requested) is handled inside MeleeUI before this runs.
			WarsmashGdxMapScreen.this.menuScreen.setPendingChangeLevel(newLevel, this.viewer.getMapConfig());
			WarsmashGdxMapScreen.this.menuScreen.onReturnFromGame();
			WarsmashGdxMapScreen.this.screenManager.setScreen(WarsmashGdxMapScreen.this.menuScreen);
		});
		final MeleeToggleUI toggleUI = new MeleeToggleUI(baseMeleeUI, Arrays.asList(baseMeleeUI));
		this.baseMeleeUI = baseMeleeUI;
		this.meleeUI = toggleUI;
		LoadingStatus.report("Game screen: options");
		final OptionsSettingsStore options = OptionsSettingsStore.get();
		options.load(OptionsSettingsStore.optionsFile());
		baseMeleeUI.setMusicVolume((options.getEffectiveMusicVolume() * 127) / 100);
		baseMeleeUI.setCinematicSubtitlesEnabled(options.isSubtitles());
		this.viewer.getCommandErrorListener().setDelegate(this.meleeUI);
		final ModelInstance libgdxContentInstance = new LibGDXContentLayerModel(null, this.viewer, "",
				this.viewer.mapPathSolver, "").addInstance();
		libgdxContentInstance.setLocation(0f, 0f, -0.5f);
		libgdxContentInstance.setScene(this.uiScene);
		LoadingStatus.report("Game screen: interface (MeleeUI.main)");
		this.meleeUI.main();
		LoadingStatus.report("Game screen: after MeleeUI.main");
		toggleUI.setCurrentUI(0);

		updateUIScene();

		resize(width, height);

		LoadingStatus.report("Game screen: loadAfterUI (triggers, map script)");
		try {
			this.viewer.loadAfterUI();
		}
		catch (final IOException e) {
			throw new RuntimeException(e);
		}
        LoadingStatus.finished();
        final com.etheller.warsmash.viewer5.handlers.w3x.ui.MenuUI.PendingSave pendingLoad = this.menuScreen == null
                || this.menuScreen.getMenuUI() == null ? null : this.menuScreen.getMenuUI().consumePendingSave();
        this.pendingSaveFile = pendingLoad == null ? null : pendingLoad.file();
        this.pendingSave = this.pendingSaveFile == null ? null : CGameSave.tryLoad(this.pendingSaveFile);
        if (this.pendingSaveFile != null && (this.pendingSave == null || this.pendingSave.checkpoint == null)) {
            failSaveLoad("No complete mission checkpoint in " + this.pendingSaveFile);
            return;
        }
        this.checkpoint = new com.etheller.warsmash.viewer5.handlers.w3x.simulation.save.MissionCheckpoint(
            this.viewer.simulation, this.pendingSave == null ? null : this.pendingSave.checkpoint);
        this.checkpoint.bind(this.viewer, baseMeleeUI);
        this.checkpoint.setLastSaveFile(this.pendingSaveFile);
        this.checkpoint.setScriptedReload(pendingLoad != null && pendingLoad.scriptedReload());
        this.checkpoint.setSinglePlayer(this.uiOrderListener instanceof com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerUnitOrderListenerDelaying);
        this.checkpoint.setBeforeSave(() -> {
            if (this.uiOrderListener instanceof com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerUnitOrderListenerDelaying)
                ((com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayerUnitOrderListenerDelaying) this.uiOrderListener).publishDelayedActions();
        });
        if (!this.checkpoint.isLoading()) {
            this.checkpoint.getLog().localPlayer = this.viewer.getLocalPlayerIndex();
            this.checkpoint.getLog().difficulty = this.viewer.getMapConfig().getGameDifficulty().ordinal();
            this.checkpoint.getLog().defaultDifficulty = this.viewer.getMapConfig().getDefaultGameDifficulty().ordinal();
        }
        this.checkpoint.setLoadHandler((file, scriptedReload) -> Gdx.app.postRunnable(() -> {
            this.menuScreen.onReturnFromGame();
            this.screenManager.setScreen(this.menuScreen);
            this.menuScreen.getMenuUI().requestLoadSave(file, scriptedReload);
        }));
        try {
            this.checkpoint.verifyScripts(this.viewer.mapMpq, WarsmashConstants.JASS_FILE_LIST);
            this.commonEnv = Jass2.loadCommon(this.viewer.mapMpq, this.uiViewport, this.uiScene, this.viewer, this.meleeUI,
                    WarsmashConstants.JASS_FILE_LIST);
            this.commonEnv.main();
        }
        catch (final Exception error) {
            this.checkpoint.releaseProgress();
            if (this.pendingSave == null) throw new IllegalStateException("Cannot start mission", error);
            failSaveLoad(error.getMessage());
        }
    }

    private void failSaveLoad(final String error) {
        if (this.loadFailed) return;
        this.loadFailed = true;
        if (this.checkpoint != null) this.checkpoint.releaseProgress();
        System.err.println("LoadSaved: " + error);
        com.etheller.warsmash.viewer5.handlers.w3x.ui.MissionResumeProbe.afterLoadFailure(error);
        Gdx.app.postRunnable(() -> {
            this.menuScreen.onReturnFromGame();
            this.screenManager.setScreen(this.menuScreen);
            this.menuScreen.getMenuUI().reportSaveLoadError(error);
        });
    }

    private void applyPendingSave() {
        if (this.pendingSave == null || this.checkpoint.isRestoring()) return;
        if (this.pendingSave.checkpoint.presentation.length == 0) {
            this.baseMeleeUI.getCameraManager().target.x = this.pendingSave.cameraX;
            this.baseMeleeUI.getCameraManager().target.y = this.pendingSave.cameraY;
        }
        this.baseMeleeUI.showGameMessage("Game loaded: " + this.pendingSaveFile.getName(), 3f);
        this.pendingSave = null;
        this.pendingSaveFile = null;
    }

	public static DataSource parseDataSources(final DataTable warsmashIni) {
		final Element dataSourcesConfig = warsmashIni.get("DataSources");
		final List<DataSourceDescriptor> dataSourcesList = new ArrayList<>();
		final List<String> allCascPrefixes = new ArrayList<>();
		for (int i = 0; i < dataSourcesConfig.size(); i++) {
			final String type = dataSourcesConfig.getField("Type" + (i < 10 ? "0" : "") + i);
			final String path = dataSourcesConfig.getField("Path" + (i < 10 ? "0" : "") + i);
			switch (type) {
			case "Folder": {
				dataSourcesList.add(new FolderDataSourceDescriptor(path));
				break;
			}
			case "MPQ": {
				dataSourcesList.add(new MpqDataSourceDescriptor(path));
				break;
			}
			case "CASC": {
				final String prefixes = dataSourcesConfig.getField("Prefixes" + (i < 10 ? "0" : "") + i);
				final List<String> parsedPrefixes = Arrays.asList(prefixes.split(","));
				allCascPrefixes.addAll(parsedPrefixes);
				dataSourcesList.add(new CascDataSourceDescriptor(path, parsedPrefixes));
				break;
			}
			case "":
				continue;
			default:
				throw new RuntimeException("Unknown data source type: " + type);
			}
		}
		final DataSource baseCompoundDataSource = new CompoundDataSourceDescriptor(dataSourcesList).createDataSource();

		final List<DataSource> subdirDataSourcesList = new ArrayList<>();
//		Collections.reverse(allCascPrefixes);
		for (final String prefix : allCascPrefixes) {
			subdirDataSourcesList.add(new SubdirDataSource(baseCompoundDataSource, prefix + "\\"));
		}
		subdirDataSourcesList.add(baseCompoundDataSource);
		return new CompoundDataSource(subdirDataSourcesList);
	}

	private void updateUIScene() {
		this.tempRect.x = this.uiViewport.getScreenX();
		this.tempRect.y = this.uiViewport.getScreenY();
		this.tempRect.width = this.uiViewport.getScreenWidth();
		this.tempRect.height = this.uiViewport.getScreenHeight();
		this.uiScene.camera.viewport(this.tempRect);
		final float worldWidth = this.uiViewport.getWorldWidth();
		final float worldHeight = this.uiViewport.getWorldHeight();
		final float xScale = worldWidth / this.uiViewport.getMinWorldWidth();
		final float yScale = worldHeight / this.uiViewport.getMinWorldHeight();
		final float uiSceneWidth = 0.8f * xScale;
		final float uiSceneHeight = 0.6f * yScale;
		final float uiSceneX = ((0.8f - uiSceneWidth) / 2);
		final float uiSceneY = ((0.6f - uiSceneHeight) / 2);
		this.uiScene.camera.ortho(uiSceneX, uiSceneWidth + uiSceneX, uiSceneY, uiSceneHeight + uiSceneY, -1024f, 1024);
	}

	@Override
	public void render(final float delta) {
        if (this.loadFailed) return;
		// warsmash-nx: ChangeLevel / EndGame / RestartGame from the map script
		final String nextLevel = com.etheller.warsmash.parsers.jass.NxCampaignNatives.takePendingLevel();
		if (nextLevel != null) {
			this.menuScreen.onReturnFromGame();
			this.screenManager.setScreen(this.menuScreen);
			if (!nextLevel.isEmpty()) {
				this.menuScreen.startMap(nextLevel);
			}
			return;
		}
		com.etheller.warsmash.parsers.jass.NxCampaignNatives.debugTick(this.viewer.simulation);
		com.etheller.warsmash.parsers.jass.NxPlayBot.tick(this.viewer.simulation, this.uiOrderListener,
				com.etheller.warsmash.parsers.jass.NxCampaignNatives.currentMap);
		this.uiCamera.update();
		Gdx.gl30.glEnable(GL30.GL_SCISSOR_TEST);
		final float deltaTime = Gdx.graphics.getDeltaTime();
		Gdx.gl30.glBindVertexArray(WarsmashGdxGame.VAO);
		this.meleeUI.update(deltaTime);
		this.viewer.updateAndRender();
		this.commonEnv.updateMapSounds();
		applyPendingSave();
        com.etheller.warsmash.viewer5.handlers.w3x.ui.MissionResumeProbe.afterMapRender(this.viewer, this.baseMeleeUI, this.commonEnv);
        if (this.checkpoint.getFailure() != null) { failSaveLoad(this.checkpoint.getFailure()); return; }
		com.etheller.warsmash.viewer5.handlers.w3x.ui.CampaignFlowProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.CampaignPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.Human02PlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.HumanCampaignPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.UndeadOpeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.NightElfEscapePlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.NightElfAwakeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.NightElfBarrowOpeningProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.NightElfOpeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcOpeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcMarchPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcSettlementPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcLumberPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcWyvernPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcOraclePlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OrcFinalePlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.FrozenThroneOpeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.HumanExpansionOpeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.RexxarOpeningPlaythroughProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OutcomeMenuProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		com.etheller.warsmash.viewer5.handlers.w3x.ui.CampaignPersistenceProbe.afterMapRender(
				this.viewer, this.baseMeleeUI, this.commonEnv.isInitializationComplete());
		if (this.startupProbeSeconds > 0) {
			final long now = System.nanoTime();
			if (this.startupProbeStartedAt == 0) {
				this.startupProbeStartedAt = now;
			}
			final double elapsedSeconds = (now - this.startupProbeStartedAt) / 1_000_000_000.0;
			if (elapsedSeconds >= this.startupProbeReport) {
				this.startupProbeReport += 5;
				if (com.etheller.warsmash.util.JavaCompat.getBoolean("warsmash.graphicsProbe")) {
					final com.etheller.warsmash.viewer5.handlers.w3x.ui.OptionsSettingsStore graphics =
							com.etheller.warsmash.viewer5.handlers.w3x.ui.OptionsSettingsStore.get();
					final int quality = this.startupProbeReport == 5 ? graphics.getTextureQuality() : 2;
					graphics.setTextureQuality(quality);
					graphics.setModelDetail(quality);
					graphics.setAnimationQuality(quality);
					graphics.setParticleQuality(quality);
					graphics.setShadows(quality != 0);
					graphics.setLocalLights(quality != 0);
					graphics.setOcclusion(this.startupProbeReport == 5);
					System.out.println("[GraphicsProbe] quality=" + quality + " shadows=" + graphics.isShadows()
							+ " occlusion=" + graphics.isOcclusion());
				}
				final com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation simulation = this.viewer.simulation;
				System.out.println("[StartupProbe] tick=" + simulation.getGameTurnTick()
						+ " initialized=" + this.commonEnv.isInitializationComplete()
						+ " localPlayer=" + this.viewer.getLocalPlayerIndex()
						+ " fog=" + simulation.isFogEnabled() + " mask=" + simulation.isFogMaskEnabled()
						+ " filter=" + this.meleeUI.isCineFilterDisplayed()
						+ " camera=" + this.viewer.worldScene.camera.location
						+ " target=" + this.meleeUI.getCameraManager().target
						+ " targetFog=" + this.viewer.getFogOfWar().getFogState(simulation, simulation.getPathingGrid(),
								this.meleeUI.getCameraManager().target.x, this.meleeUI.getCameraManager().target.y)
						+ " terrainFog=" + this.viewer.worldScene.fogSettings);
				if (this.viewer.dncTerrain != null && !this.viewer.dncTerrain.lights.isEmpty()) {
					final java.nio.FloatBuffer light = com.badlogic.gdx.utils.BufferUtils.newFloatBuffer(16);
					this.viewer.dncTerrain.lights.get(0).bind(0, light);
					System.out.println("[StartupProbe] terrainLight=" + light.get(8) + "," + light.get(9) + ","
							+ light.get(10) + " intensity=" + light.get(11) + " ambient=" + light.get(15));
				}
				for (final com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit unit : simulation.getUnits()) {
					if (unit.getPlayerIndex() == this.viewer.getLocalPlayerIndex()) {
						System.out.println("[StartupProbe] owned=" + unit.getTypeId() + " at="
								+ unit.getX() + "," + unit.getY() + " hidden=" + unit.isHidden());
					}
				}
			}
			if (elapsedSeconds >= this.startupProbeSeconds) {
				System.out.println("[StartupProbe] complete");
				Gdx.app.exit();
			}
		}

		Gdx.gl30.glDisable(GL30.GL_SCISSOR_TEST);

		Gdx.gl30.glDisable(GL30.GL_CULL_FACE);

		this.viewer.webGL.useShaderProgram(null);

		Gdx.gl30.glActiveTexture(GL30.GL_TEXTURE0);
		// warsmash-nx: NX_DEBUG "shot" step (PC tests): this frame, from the game's own framebuffer
		final String shot = com.etheller.warsmash.parsers.jass.NxCampaignNatives.takePendingShot();
		if (shot != null) {
			final com.badlogic.gdx.graphics.Pixmap pixmap = com.badlogic.gdx.utils.ScreenUtils.getFrameBufferPixmap(0, 0,
					Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
			com.etheller.warsmash.parsers.jass.NxCampaignNatives.flipRows(pixmap);
			com.badlogic.gdx.graphics.PixmapIO.writePNG(Gdx.files.local(shot), pixmap);
			pixmap.dispose();
			System.err.println("NXDEBUG saved " + shot);
		}
		if (NX_LUMA) {
			logFrameLuma();
		}
	}

	/** warsmash-nx: PC test tool (env NX_LUMA): each frame's mean brightness, to catch one-frame flicker. */
	private static final boolean NX_LUMA = !String.valueOf(System.getenv("NX_LUMA")).matches("|null");
	private java.nio.ByteBuffer lumaPixels;
	private int lumaFrame;

	private void logFrameLuma() {
		final int w = Gdx.graphics.getBackBufferWidth();
		final int h = Gdx.graphics.getBackBufferHeight();
		// The middle of the screen, above the cinematic panel and under the top bar.
		final int x0 = w / 8, y0 = h / 3, rw = (w * 3) / 4, rh = h / 2;
		if ((this.lumaPixels == null) || (this.lumaPixels.capacity() < (rw * rh * 4))) {
			this.lumaPixels = java.nio.ByteBuffer.allocateDirect(rw * rh * 4);
		}
		this.lumaPixels.clear();
		Gdx.gl.glPixelStorei(GL20.GL_PACK_ALIGNMENT, 1);
		Gdx.gl.glReadPixels(x0, y0, rw, rh, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE, this.lumaPixels);
		long sum = 0;
		for (int i = 0, n = rw * rh * 4; i < n; i += 16) {
			sum += (this.lumaPixels.get(i) & 0xFF) + (this.lumaPixels.get(i + 1) & 0xFF) + (this.lumaPixels.get(i + 2) & 0xFF);
		}
		final float seconds = (this.viewer.simulation == null) ? 0
				: this.viewer.simulation.getGameTurnTick() * WarsmashConstants.SIMULATION_STEP_TIME;
		final float luma = sum / (3f * ((rw * rh) / 4));
		System.err.println("NXLUMA " + (this.lumaFrame++) + " t=" + seconds + " luma=" + luma);
		// NX_LUMA=<seconds>: from then on, save a few frames whose brightness jumps, and the frame after
		final float shotsFrom = parseLumaShotsFrom();
		if ((seconds >= shotsFrom) && (this.lumaShots < 8)
				&& ((Math.abs(luma - this.lastLuma) > 4) || this.lumaShotNext)) {
			this.lumaShotNext = !this.lumaShotNext;
			final com.badlogic.gdx.graphics.Pixmap pixmap = com.badlogic.gdx.utils.ScreenUtils.getFrameBufferPixmap(0, 0, w, h);
			com.badlogic.gdx.graphics.PixmapIO.writePNG(Gdx.files.local("nxshots/luma_" + this.lumaFrame + ".png"), pixmap);
			pixmap.dispose();
			this.lumaShots++;
		}
		this.lastLuma = luma;
	}

	private float lastLuma;
	private int lumaShots;
	private boolean lumaShotNext;

	private static float parseLumaShotsFrom() {
		try {
			return Float.parseFloat(System.getenv("NX_LUMA"));
		}
		catch (final NumberFormatException e) {
			return Float.MAX_VALUE;
		}
	}

	private void renderLibGDXContent() {

		Gdx.gl30.glClear(GL30.GL_DEPTH_BUFFER_BIT);
		Gdx.gl30.glDisable(GL30.GL_SCISSOR_TEST);

		Gdx.gl30.glDisable(GL30.GL_CULL_FACE);

		this.viewer.webGL.useShaderProgram(null);

		Gdx.gl30.glActiveTexture(GL30.GL_TEXTURE0);

		this.uiViewport.apply();
		this.batch.setColor(1, 1, 1, 1);
		this.batch.setProjectionMatrix(this.uiCamera.combined);
		this.batch.begin();
		this.meleeUI.render(this.batch, this.glyphLayout);
		this.batch.end();
		com.etheller.warsmash.viewer5.handlers.w3x.ui.OutcomeMenuProbe.afterUIRender();
		com.etheller.warsmash.viewer5.handlers.w3x.ui.Human02PlaythroughProbe.afterUIRender();
		com.etheller.warsmash.viewer5.handlers.w3x.ui.HumanCampaignPlaythroughProbe.afterUIRender();
		com.etheller.warsmash.viewer5.handlers.w3x.ui.MissionResumeProbe.afterUIRender();

		Gdx.gl30.glEnable(GL30.GL_SCISSOR_TEST);
		Gdx.gl30.glBindVertexArray(WarsmashGdxGame.VAO);
	}

	@Override
	public void dispose() {
		if (this.commonEnv != null) {
			this.commonEnv.stopMapSounds();
		}
		this.meleeUI.dispose();
		this.batch.dispose();
		this.viewer.getGameUI().dispose();
	}

	@Override
	public void resize(final int width, final int height) {
//		super.resize(width, height);

		this.uiViewport.update(width, height);
		this.uiCamera.position.set(this.uiViewport.getMinWorldWidth() / 2, this.uiViewport.getMinWorldHeight() / 2, 0);

		this.meleeUI.resize(width, height);
		updateUIScene();

	}

	@Override
	public boolean keyDown(final int keycode) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		if ((keycode == Input.Keys.B) && Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)) {
			Gdx.input.setCursorCatched(!Gdx.input.isCursorCatched());
		}
		if (keycode == Input.Keys.ENTER) {
			if (Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT)) {
				WarsmashUtils.toggleFullScreen();
				return true;
			}
		}
		this.meleeUI.keyDown(keycode);
		return true;
	}

	@Override
	public boolean keyUp(final int keycode) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		this.meleeUI.keyUp(keycode);
		return true;
	}

	@Override
	public boolean keyTyped(final char character) {
		if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		return this.meleeUI.keyTyped(character);
	}

	@Override
	public boolean touchDown(final int screenX, final int screenY, final int pointer, final int button) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		final float worldScreenY = this.viewer.canvas.getHeight() - screenY;

		if (this.meleeUI.touchDown(screenX, screenY, worldScreenY, button)) {
			return false;
		}
		return false;
	}

	@Override
	public boolean touchUp(final int screenX, final int screenY, final int pointer, final int button) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		final float worldScreenY = this.viewer.canvas.getHeight() - screenY;

		if (this.meleeUI.touchUp(screenX, screenY, worldScreenY, button)) {
			return false;
		}
		return false;
	}

	@Override
	public boolean touchDragged(final int screenX, final int screenY, final int pointer) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		final float worldScreenY = this.viewer.canvas.getHeight() - screenY;
		if (this.meleeUI.touchDragged(screenX, screenY, worldScreenY, pointer)) {
			return false;
		}
		return false;
	}

	@Override
	public boolean mouseMoved(final int screenX, final int screenY) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		final float worldScreenY = this.viewer.canvas.getHeight() - screenY;
		if (this.meleeUI.mouseMoved(screenX, screenY, worldScreenY)) {
			return false;
		}
		return false;
	}

	@Override
	public boolean scrolled(final float amountX, final float amountY) {
        if (this.checkpoint != null && this.checkpoint.isRestoring()) return true;
		this.meleeUI.scrolled(amountX, amountY);
		return false;
	}

	@Override
	public boolean touchCancelled(final int screenX, final int screenY, final int pointer, final int button) {
		return false;
	}

	private static class Message {
		private final float time;
		private final String text;

		public Message(final float time, final String text) {
			this.time = time;
			this.text = text;
		}
	}

	private class LibGDXContentLayerModelInstance extends ModelInstance {

		public LibGDXContentLayerModelInstance(final Model<?> model) {
			super(model);
		}

		@Override
		public void updateAnimations(final float dt) {

		}

		@Override
		public void clearEmittedObjects() {

		}

		@Override
		protected void updateLights(final Scene scene2) {

		}

		@Override
		public void renderOpaque(final Matrix4 mvp) {

		}

		@Override
		public void renderTranslucent() {
			renderLibGDXContent();
		}

		@Override
		public void load() {
		}

		@Override
		protected RenderBatch getBatch(final TextureMapper textureMapper2) {
			throw new UnsupportedOperationException("NOT API");
		}

		@Override
		public void setReplaceableTexture(final int replaceableTextureId, final String replaceableTextureFile) {

		}

		@Override
		public boolean isBatched() {
			return super.isBatched();
		}

		@Override
		protected void removeLights(final Scene scene2) {
			// TODO Auto-generated method stub

		}

		@Override
		public void setReplaceableTextureHD(final int replaceableTextureId, final String replaceableTextureFile) {
			// TODO Auto-generated method stub

		}

	}

	private class LibGDXContentLayerModel extends Model<ModelHandler> {

		public LibGDXContentLayerModel(final ModelHandler handler, final ModelViewer viewer, final String extension,
				final PathSolver pathSolver, final String fetchUrl) {
			super(handler, viewer, extension, pathSolver, fetchUrl);
			this.ok = true;
		}

		@Override
		protected ModelInstance createInstance(final int type) {
			return new LibGDXContentLayerModelInstance(this);
		}

		@Override
		protected void lateLoad() {
		}

		@Override
		protected void load(final InputStream src, final Object options) {
		}

		@Override
		protected void error(final Exception e) {
		}

	}

	@Override
	public void pause() {
	}

	@Override
	public void resume() {
	}

	@Override
	public void hide() {
		if (this.commonEnv != null) {
			this.commonEnv.stopMapSounds();
		}
		this.meleeUI.gameClosed();
	}
}
