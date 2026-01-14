package com.sea.battle.lite;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.sea.battle.lite.service.I18n;

/**
 * Multiplayer placement screen overlay:
 * - shows opponent nickname
 * - shows placement timer
 *
 * Extends ShipPlacementScreen and draws UI overlay on top.
 */
public class MultiplayerShipPlacementScreen extends ShipPlacementScreen {

    private final MainGame gameRef;          // <-- IMPORTANT: store game here (not from parent)
    private final SpriteBatch batch;
    private final BitmapFont font;
    private final GlyphLayout glyph = new GlyphLayout();

    private final String matchId;
    private final String opponentName;
    private int remainingSeconds;

    private float secAcc = 0f;

    public MultiplayerShipPlacementScreen(MainGame game, String matchId, String opponentName, int placeSeconds) {
        super(game);

        this.gameRef = game; // <-- use own reference
        this.batch = game.getBatch();
        this.font = game.getAssetManager().getFont("normal");

        this.matchId = (matchId == null) ? "" : matchId;
        this.opponentName = (opponentName == null) ? "" : opponentName;
        this.remainingSeconds = Math.max(1, placeSeconds);
    }

    @Override
    public void render(float delta) {
        super.render(delta);

        // Timer countdown
        secAcc += delta;
        if (secAcc >= 1f) {
            int ticks = (int) secAcc;
            secAcc -= ticks;
            remainingSeconds = Math.max(0, remainingSeconds - ticks);
        }

        // Overlay draw
        batch.setProjectionMatrix(gameRef.getCamera().combined);
        batch.begin();

        font.getData().setScale(1.2f);
        font.setColor(Color.WHITE);

        String line1 = I18n.t("mp.place.opponent_prefix") + " " + opponentName;
        String line2 = I18n.t("mp.place.timer_prefix") + " " + remainingSeconds + "s";

        glyph.setText(font, line1);
        font.draw(batch, line1, 40, MainGame.VIRTUAL_HEIGHT - 40);

        glyph.setText(font, line2);
        font.draw(batch, line2, 40, MainGame.VIRTUAL_HEIGHT - 80);

        // при желании можно вывести matchId для отладки:
        // font.draw(batch, "Match: " + matchId, 40, MainGame.VIRTUAL_HEIGHT - 120);

        font.getData().setScale(1.0f);
        batch.end();
    }
}
