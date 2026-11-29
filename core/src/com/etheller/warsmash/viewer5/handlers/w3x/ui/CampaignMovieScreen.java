package com.etheller.warsmash.viewer5.handlers.w3x.ui;

import java.io.IOException;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Matrix4;
import com.etheller.warsmash.WarsmashGdxMultiScreenGame;
import com.etheller.warsmash.datasources.DataSource;
import com.etheller.warsmash.parsers.fdf.FontGeneratorHolder;

/** A menu movie owns its decoder and returns to the same campaign menu on exit. */
public final class CampaignMovieScreen extends ScreenAdapter {
    private final WarsmashGdxMultiScreenGame game;
    private final Screen returnScreen;
    private final MovieBackend.Video session;
    private final MovieBackend.Audio audio;
    private final MovieCaptions captions;
    private final MovieCaptionOverlay captionOverlay;
    private final Matrix4 projection = new Matrix4();
    private SpriteBatch batch;
    private Pixmap pixels;
    private Texture texture;
    private float elapsed;
    private final MovieClock clock = new MovieClock();
    private double nextFrame;
    private boolean hasFrame;
    private boolean closed;

    /** {@code fonts} draws the captions (the menu's MasterFont); null shows none. */
    public static CampaignMovieScreen open(WarsmashGdxMultiScreenGame game, DataSource source, String path,
            FontGeneratorHolder fonts) throws IOException {
        // warsmash-nx: the decoder is the platform's (MovieBackend); 1.30+ soundtracks and captions are found
        // beside the movie
        final MovieBackend.Movie movie = MovieBackend.open(source, path);
        final boolean showCaptions = (fonts != null) && OptionsSettingsStore.get().isSubtitles();
        return new CampaignMovieScreen(game, movie.video, movie.audio, showCaptions ? movie.captions : null, fonts);
    }

    private CampaignMovieScreen(WarsmashGdxMultiScreenGame game, MovieBackend.Video session, MovieBackend.Audio audio,
            MovieCaptions captions, FontGeneratorHolder fonts) {
        this.game = game;
        this.returnScreen = game.getScreen();
        this.session = session;
        this.audio = audio;
        this.captions = captions;
        this.captionOverlay = captions == null ? null : new MovieCaptionOverlay(fonts);
    }

    @Override public void show() {
        this.batch = new SpriteBatch();
        this.pixels = new Pixmap(session.getWidth(), session.getHeight(), Pixmap.Format.RGB888);
        this.texture = new Texture(pixels);
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override public boolean keyDown(int key) {
                // warsmash-nx: a game pad's B and + skip too (the console has no Escape key)
                if (key == Input.Keys.ESCAPE || key == Input.Keys.BUTTON_B || key == Input.Keys.BUTTON_START) finish();
                return true;
            }
        });
    }

    @Override public void render(float delta) {
        final int width = Gdx.graphics.getBackBufferWidth();
        final int height = Gdx.graphics.getBackBufferHeight();
        Gdx.gl.glViewport(0, 0, width, height);
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (hasFrame) {
            // warsmash-nx: the clock follows the soundtrack while it plays (MovieClock)
            clock.advance(delta, this.audio);
            elapsed = clock.getSeconds();
        }
        byte[] frame;
        int uploaded = 0;
        while (elapsed >= nextFrame && uploaded++ < 8 && (frame = session.pollFrame()) != null) {
            pixels.getPixels().clear();
            pixels.getPixels().put(frame).flip();
            texture.draw(pixels, 0, 0);
            if (!hasFrame && this.audio != null) this.audio.start();
            hasFrame = true;
            nextFrame += 1.0 / session.getFps();
        }
        if (elapsed >= session.getDurationSeconds() || (session.isFinished() && elapsed >= nextFrame)) {
            finish();
            return;
        }
        if (hasFrame) {
            final float scale = Math.min((float) width / session.getWidth(), (float) height / session.getHeight());
            final float w = session.getWidth() * scale, h = session.getHeight() * scale;
            batch.setProjectionMatrix(this.projection.setToOrtho2D(0, 0, width, height));
            batch.begin();
            // Decoder rows start at the top; the lower screen edge samples v=1.
            batch.draw(texture, (width - w) / 2, (height - h) / 2, w, h, 0, 1, 1, 0);
            if (captions != null) {
                // warsmash-nx: on the movie clock; the soundtrack starts with the first frame
                captionOverlay.draw(batch, captions.textAt(elapsed), (width - w) / 2, (height - h) / 2, w, h, height);
            }
            batch.end();
        }
    }

    private void finish() {
        if (!closed) {
            dispose();
            game.setScreen(returnScreen);
        }
    }

    @Override public void hide() { dispose(); }

    @Override public void dispose() {
        if (closed) return;
        closed = true;
        if (this.audio != null) this.audio.stop();
        session.stop();
        if (texture != null) texture.dispose();
        if (pixels != null) pixels.dispose();
        if (batch != null) batch.dispose();
    }
}
