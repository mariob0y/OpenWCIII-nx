package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter;
import com.badlogic.gdx.utils.Align;
import com.etheller.warsmash.parsers.fdf.FontGeneratorHolder;

/**
 * warsmash-nx: draws a movie's current caption ({@link MovieCaptions}) centred near the bottom of the
 * picture, white with a drop shadow, in back-buffer pixels (the projection the movie itself is drawn
 * with). The font is the UI's MasterFont at a size set by the screen height; the generator caches one
 * font per size, so playing many movies does not add fonts.
 */
public final class MovieCaptionOverlay {
	private static final Color SHADOW = new Color(0, 0, 0, 0.85f);

	private final FontGeneratorHolder fonts;
	private final GlyphLayout shadowLayout = new GlyphLayout();
	private final GlyphLayout textLayout = new GlyphLayout();
	private BitmapFont font;
	private int fontPixels;
	private String laidOut;
	private float laidOutWidth;

	public MovieCaptionOverlay(final FontGeneratorHolder fonts) {
		this.fonts = fonts;
	}

	/**
	 * Draws {@code text} (null or empty draws nothing) over the picture at (x, y, width, height) on a
	 * screen {@code screenHeight} pixels tall. The batch is begun, with a pixel projection.
	 */
	public void draw(final SpriteBatch batch, final String text, final float x, final float y, final float width,
			final float height, final int screenHeight) {
		if ((text == null) || text.isEmpty() || (this.fonts == null)) {
			return;
		}
		final int pixels = Math.max(14, Math.round(screenHeight / 26f));
		if ((this.font == null) || (pixels != this.fontPixels)) {
			final FreeTypeFontParameter parameter = new FreeTypeFontParameter();
			parameter.size = pixels;
			this.font = this.fonts.generateFont(parameter);
			this.fontPixels = pixels;
			this.laidOut = null;
		}
		final float wrapWidth = width * 0.84f;
		if (!text.equals(this.laidOut) || (wrapWidth != this.laidOutWidth)) {
			this.shadowLayout.setText(this.font, text, SHADOW, wrapWidth, Align.center, true);
			this.textLayout.setText(this.font, text, Color.WHITE, wrapWidth, Align.center, true);
			this.laidOut = text;
			this.laidOutWidth = wrapWidth;
		}
		final float left = x + ((width - wrapWidth) / 2f);
		final float bottom = y + (height * 0.06f);
		final float top = bottom + this.textLayout.height;
		final float offset = Math.max(1f, pixels / 14f);
		this.font.draw(batch, this.shadowLayout, left + offset, top - offset);
		this.font.draw(batch, this.textLayout, left, top);
	}
}
