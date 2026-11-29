package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.etheller.warsmash.viewer5.handlers.w3x.environment.PathingGrid;
import com.etheller.warsmash.viewer5.handlers.w3x.rendersim.RenderUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CSimulation;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.CUnit;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.mine.CAbilityEntangledMine;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.abilities.mine.CAbilityOverlayedMine;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CAllianceType;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.CPlayer;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.players.vision.CPlayerFogOfWar;
import com.etheller.warsmash.viewer5.handlers.w3x.simulation.trigger.enumtypes.CFogState;

public class MeleeUIMinimap {
	private static final float HERO_STEP = 0.01f;
	private final Rectangle minimap;
	private final Rectangle minimapFilledArea;
	private final Texture minimapTexture;
	private final Rectangle playableMapArea;
	private final Texture[] teamColors;
	private final Color[] teamColorValues;
	private final Texture whitePixelTexture;
	private final Texture[] specialIcons;
	private final List<RenderUnit> specialUnitsScratch = new ArrayList<>();
	// warsmash-nx: SetAltMinimapIcon's texture, loaded on first use (UnitSetUsesAltIcon units)
	private com.etheller.warsmash.datasources.DataSource iconSource;
	private String altIconPath;
	private Texture altIconTexture;

	public void setIconSource(final com.etheller.warsmash.datasources.DataSource iconSource) {
		this.iconSource = iconSource;
	}

	/** The map's alternate minimap icon (SetAltMinimapIcon), or null when none is set or it is missing. */
	private Texture altIcon(final CSimulation game) {
		final String path = game.getAltMinimapIconPath();
		if ((path == null) || path.isEmpty() || (this.iconSource == null)) {
			return null;
		}
		if (!path.equals(this.altIconPath)) {
			this.altIconPath = path;
			Texture texture = null;
			try {
				texture = com.etheller.warsmash.util.ImageUtils.getAnyExtensionTexture(this.iconSource,
						path.toLowerCase(java.util.Locale.US).endsWith(".blp") ? path : path + ".blp");
			}
			catch (final RuntimeException missing) {
				System.err.println("Alternate minimap icon missing: " + path);
			}
			this.altIconTexture = texture;
		}
		return this.altIconTexture;
	}
	private float heroAlpha = 0.90f;
	private byte polarity = -1;
	private boolean visible = true;
	/** warsmash-nx: the fog over the minimap as one texture (one texel per fog cell). */
	private Pixmap fogPixmap;
	private Texture fogTexture;
	/** warsmash-nx: the fog's uploads go through a buffer (PboTextureUpload: no wait on the console). */
	private final com.etheller.warsmash.viewer5.gl.PboTextureUpload fogUpload = new com.etheller.warsmash.viewer5.gl.PboTextureUpload();
	private byte[] fogBytes;
	private byte[] fogRawScratch = new byte[0];
	private final byte[] fogAlphaLut = new byte[256];
	private long fogUpdatedNs;
	private static final long FOG_REFRESH_NS = 200_000_000L;
	private final List<MinimapPing> pings = new ArrayList<>();

	public MeleeUIMinimap(final Rectangle displayArea, final Rectangle playableMapArea, final Texture minimapTexture,
			final Texture[] teamColors, final Color[] teamColorValues, final Texture[] specialIcons) {
		this.playableMapArea = playableMapArea;
		this.minimapTexture = minimapTexture;
		this.teamColors = teamColors;
		this.teamColorValues = teamColorValues;
		final Pixmap white = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
		white.setColor(1f, 1f, 1f, 1f);
		white.fill();
		this.whitePixelTexture = new Texture(white);
		this.whitePixelTexture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
		white.dispose();
		this.minimap = displayArea;
		this.specialIcons = specialIcons;
		final float worldWidth = playableMapArea.getWidth();
		final float worldHeight = playableMapArea.getHeight();
		final float worldSize = Math.max(worldWidth, worldHeight);
		final float minimapFilledWidth = (worldWidth / worldSize) * this.minimap.width;
		final float minimapFilledHeight = (worldHeight / worldSize) * this.minimap.height;

		this.minimapFilledArea = new Rectangle(this.minimap.x + ((this.minimap.width - minimapFilledWidth) / 2),
				this.minimap.y + ((this.minimap.height - minimapFilledHeight) / 2), minimapFilledWidth,
				minimapFilledHeight);
	}

	public void ping(final float worldX, final float worldY, final float durationSeconds, final float r, final float g,
			final float b) {
		final float durationMs = Math.max(0.25f, durationSeconds) * 1000f;
		this.pings.add(new MinimapPing(worldX, worldY, durationMs, r, g, b));
	}

	public void update(final float dtSeconds) {
		final float dtMs = dtSeconds * 1000f;
		final Iterator<MinimapPing> it = this.pings.iterator();
		while (it.hasNext()) {
			final MinimapPing ping = it.next();
			ping.remainingMs -= dtMs;
			if (ping.remainingMs <= 0f) {
				it.remove();
			}
		}
	}

	public void render(final CSimulation game, final SpriteBatch batch, final Iterable<RenderUnit> units,
			final PathingGrid pathingGrid, final CPlayerFogOfWar fogOfWar, final CPlayer player) {
		if (!this.visible) {
			return;
		}
		batch.draw(this.minimapTexture, this.minimap.x, this.minimap.y, this.minimap.width, this.minimap.height);
		final Color og = batch.getColor();

		final int minX = pathingGrid.getFogOfWarIndexX(this.playableMapArea.getX());
		final int minY = pathingGrid.getFogOfWarIndexY(this.playableMapArea.getY());
		final int maxX = pathingGrid.getFogOfWarIndexX(this.playableMapArea.getX() + this.playableMapArea.getWidth());
		final int maxY = pathingGrid.getFogOfWarIndexY(this.playableMapArea.getY() + this.playableMapArea.getHeight());
		final float mapXMod = this.minimapFilledArea.width / (maxX - minX);
		final float mapYMod = this.minimapFilledArea.height / (maxY - minY);

		// warsmash-nx: cells are texels of one black texture, refreshed at most 5 times a second from
		// the raw fog buffer through a 256-byte LUT (no per-cell getFogState/CFogState calls).
		final int fogWidth = maxX - minX;
		final int fogHeight = maxY - minY;
		if ((fogWidth > 0) && (fogHeight > 0)) {
			final long now = System.nanoTime();
			if ((this.fogPixmap == null) || (this.fogPixmap.getWidth() != fogWidth)
					|| (this.fogPixmap.getHeight() != fogHeight)) {
				if (this.fogTexture != null) {
					this.fogTexture.dispose();
					this.fogPixmap.dispose();
				}
				this.fogPixmap = new Pixmap(fogWidth, fogHeight, Pixmap.Format.RGBA8888);
				this.fogTexture = new Texture(this.fogPixmap);
				this.fogTexture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
				this.fogBytes = new byte[fogWidth * fogHeight * 4];
				this.fogUpdatedNs = now - FOG_REFRESH_NS;
			}
			if ((now - this.fogUpdatedNs) >= FOG_REFRESH_NS) {
				this.fogUpdatedNs = now;
				final byte[] alphaLut = this.fogAlphaLut;
				// The same mapping as CFogState.getByMask(getFogStateFromSettings(raw)): positive is
				// fogged, negative is masked (MASKED's mask is -1, so no & 0xFF here).
				for (int b = 0; b < 256; b++) {
					final byte state = game.getFogStateFromSettings((byte) b);
					alphaLut[b] = (state > 0) ? (byte) 128 : (state < 0) ? (byte) 255 : 0;
				}
				final java.nio.ByteBuffer rawBuf = fogOfWar.getFogOfWarBuffer().duplicate();
				final int rawCap = rawBuf.capacity();
				if (this.fogRawScratch.length < rawCap) {
					this.fogRawScratch = new byte[rawCap];
				}
				rawBuf.clear();
				rawBuf.get(this.fogRawScratch, 0, rawCap);
				final byte[] raw = this.fogRawScratch;
				final int gridW = fogOfWar.getWidth();
				final byte[] bytes = this.fogBytes;
				for (int y = 0; y < fogHeight; y++) {
					final int rowBase = ((y + minY) * gridW) + minX;
					int j = (((fogHeight - 1 - y) * fogWidth) * 4) + 3;
					for (int x = 0; x < fogWidth; x++, j += 4) {
						final int idx = rowBase + x;
						bytes[j] = ((idx >= 0) && (idx < rawCap)) ? alphaLut[raw[idx] & 0xFF] : 0;
					}
				}
				final java.nio.ByteBuffer pixels = this.fogPixmap.getPixels();
				pixels.position(0);
				pixels.put(bytes);
				pixels.position(0);
				this.fogTexture.bind();
				this.fogUpload.upload(com.badlogic.gdx.Gdx.gl30, fogWidth, fogHeight,
						com.badlogic.gdx.graphics.GL20.GL_RGBA, com.badlogic.gdx.graphics.GL20.GL_UNSIGNED_BYTE, pixels,
						fogWidth * fogHeight * 4);
			}
			batch.setColor(1f, 1f, 1f, 1f);
			batch.draw(this.fogTexture, this.minimapFilledArea.x, this.minimapFilledArea.y,
					fogWidth * mapXMod, fogHeight * mapYMod);
		}

		this.heroAlpha += HERO_STEP * this.polarity;
		if ((this.heroAlpha <= 0.5) || (this.heroAlpha >= 0.95)) {
			this.polarity *= -1;
		}

		final float playX = this.playableMapArea.x;
		final float playY = this.playableMapArea.y;
		final float scaleX = this.minimapFilledArea.width / this.playableMapArea.width;
		final float scaleY = this.minimapFilledArea.height / this.playableMapArea.height;
		final float fillX = this.minimapFilledArea.x;
		final float fillY = this.minimapFilledArea.y;
		final int localPlayerId = player.getId();
		final List<RenderUnit> specialUnits = this.specialUnitsScratch;
		specialUnits.clear();

		// warsmash-nx: pass 1 draws every regular unit/building with one 1x1 white texture tinted by
		// player color (1 SpriteBatch draw call instead of dozens of per-player texture flushes).
		for (final RenderUnit unit : units) {
			final CUnit simUnit = unit.getSimulationUnit();
			if (!simUnit.isHidden() && !simUnit.isNxLocust() && !simUnit.isDead() && simUnit.isVisible(game, localPlayerId)) {
				if ((simUnit.getGoldMineData() != null) || (simUnit.getOverlayedGoldMineData() != null)
						|| simUnit.getUnitType().isNeutralBuildingShowMinimapIcon() || simUnit.isHero()
						|| (simUnit.isUsesAltMinimapIcon() && (altIcon(game) != null))) {
					specialUnits.add(unit);
					continue;
				}
				final int dimensions = simUnit.isBuilding() ? 10 : 4;
				final int offset = dimensions >> 1;
				final int pIdx = simUnit.getPlayerIndex();
				final Color c = (this.teamColorValues != null && pIdx >= 0 && pIdx < this.teamColorValues.length)
						? this.teamColorValues[pIdx]
						: Color.WHITE;
				batch.setColor(c.r, c.g, c.b, 1f);
				batch.draw(this.whitePixelTexture,
						(fillX + ((unit.location[0] - playX) * scaleX)) - offset,
						(fillY + ((unit.location[1] - playY) * scaleY)) - offset,
						dimensions, dimensions);
			}
		}

		// Pass 2: special icons (gold mines, neutral buildings, heroes)
		for (int i = 0, l = specialUnits.size(); i < l; i++) {
			final RenderUnit unit = specialUnits.get(i);
			final CUnit simUnit = unit.getSimulationUnit();
			batch.setColor(1, 1, 1, 1);
			final Texture minimapIcon;
			final int dimensions;
			if (simUnit.isUsesAltMinimapIcon() && (altIcon(game) != null)) {
				minimapIcon = altIcon(game);
				dimensions = 21;
			}
			else if (simUnit.getGoldMineData() != null) {
				minimapIcon = this.specialIcons[0];
				dimensions = 21;
			}
			else if (simUnit.getOverlayedGoldMineData() != null) {
				final CAbilityOverlayedMine overlayedGoldMineData = simUnit.getOverlayedGoldMineData();
				if (overlayedGoldMineData instanceof CAbilityEntangledMine) {
					minimapIcon = this.specialIcons[3];
				}
				else {
					minimapIcon = this.specialIcons[4];
				}
				dimensions = 21;
			}
			else if (simUnit.getUnitType().isNeutralBuildingShowMinimapIcon()) {
				minimapIcon = this.specialIcons[1];
				dimensions = 21;
			}
			else {
				if (player.hasAlliance(simUnit.getPlayerIndex(), CAllianceType.PASSIVE)) {
					batch.setColor(1f, 1f, 1f, this.heroAlpha);
				}
				else {
					batch.setColor(1f, 0.2f, 0.2f, this.heroAlpha);
				}
				minimapIcon = this.specialIcons[2];
				dimensions = 28;
			}
			final int offset = dimensions >> 1;
			batch.draw(minimapIcon,
					(fillX + ((unit.location[0] - playX) * scaleX)) - offset,
					(fillY + ((unit.location[1] - playY) * scaleY)) - offset,
					dimensions, dimensions);
		}
		specialUnits.clear();

		for (final MinimapPing ping : this.pings) {
			final float pulse = 0.55f + (0.45f * (float) Math.sin(ping.remainingMs * 0.02f));
			batch.setColor(ping.r, ping.g, ping.b, pulse);
			final float size = 12f + (6f * pulse);
			final float px = fillX + ((ping.worldX - playX) * scaleX) - (size * 0.5f);
			final float py = fillY + ((ping.worldY - playY) * scaleY) - (size * 0.5f);
			batch.draw(this.whitePixelTexture, px, py, size, size);
		}
		batch.setColor(og);
	}

	public Vector2 getWorldPointFromScreen(final float screenX, final float screenY) {
		final Rectangle filledArea = this.minimapFilledArea;
		final float clickX = (screenX - filledArea.x) / filledArea.width;
		final float clickY = (screenY - filledArea.y) / filledArea.height;
		final float worldX = (clickX * this.playableMapArea.width) + this.playableMapArea.x;
		final float worldY = (clickY * this.playableMapArea.height) + this.playableMapArea.y;
		return new Vector2(worldX, worldY);

	}

	public boolean containsMouse(final float x, final float y) {
		return this.minimapFilledArea.contains(x, y);
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
	}

	private static final class MinimapPing {
		private final float worldX;
		private final float worldY;
		private float remainingMs;
		private final float r;
		private final float g;
		private final float b;

		private MinimapPing(final float worldX, final float worldY, final float remainingMs, final float r,
				final float g, final float b) {
			this.worldX = worldX;
			this.worldY = worldY;
			this.remainingMs = remainingMs;
			this.r = r;
			this.g = g;
			this.b = b;
		}
	}
}
