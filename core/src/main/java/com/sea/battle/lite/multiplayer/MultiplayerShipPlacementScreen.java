package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.service.I18n;

/**
 * Multiplayer placement screen overlay:
 * - shows opponent nickname
 * - shows placement timer
 * - auto-starts battle when timer ends
 *
 * Extends ShipPlacementScreen and draws UI overlay on top.
 */
public class MultiplayerShipPlacementScreen extends ShipPlacementScreen {

    private final MainGame gameRef;
    private final SpriteBatch batch;
    private final BitmapFont font;
    private final GlyphLayout glyph = new GlyphLayout();

    private final String matchId;
    private final String opponentName;

    private int remainingSeconds;
    private float secAcc = 0f;

    private boolean battleStarted = false;

    // Если у вас есть информация от сервера "кто ходит первым" — лучше передавать сюда.
    private final boolean iStartFirst = true;

    public MultiplayerShipPlacementScreen(MainGame game, String matchId, String opponentName, int placeSeconds) {
        super(game);

        this.gameRef = game;
        this.batch = game.getBatch();
        this.font = game.getAssetManager().getFont("normal");

        this.matchId = (matchId == null) ? "" : matchId;
        this.opponentName = (opponentName == null) ? "" : opponentName;

        this.remainingSeconds = Math.max(1, placeSeconds);
    }

    /**
     * ВАЖНО:
     * Этот метод будет вызван из ShipPlacementScreen.startBattle() если вы сделали правку:
     * startBattle() -> game.setScreenWithTransition(createBattleScreen());
     */
    @Override
    protected Screen createBattleScreen() {
        return new MultiplayerShipBattleScreen(gameRef, matchId, opponentName, iStartFirst);
    }

    @Override
    public void render(float delta) {
        super.render(delta);

        // Timer countdown
        if (!battleStarted && remainingSeconds > 0) {
            secAcc += delta;
            if (secAcc >= 1f) {
                int ticks = (int) secAcc;
                secAcc -= ticks;
                remainingSeconds = Math.max(0, remainingSeconds - ticks);
            }
        }

        // Авто-старт боя по таймеру (1 раз)
        if (!battleStarted && remainingSeconds <= 0) {
            battleStarted = true;

            // mpForceStartBattle() есть в ShipPlacementScreen и запускает ту же логику,
            // что и кнопка START BATTLE (проверка/сохранение/переход).
            mpForceStartBattle();
            return;
        }

        // Overlay draw
        batch.setProjectionMatrix(gameRef.getCamera().combined);
        batch.begin();

        font.getData().setScale(1.2f);
        font.setColor(Color.WHITE);

        // Если ключей нет — I18n.t вернёт key; это нормально (видно, что не хватает перевода).
        String line1 = I18n.t("mp.place.opponent_prefix") + " " + opponentName;
        String line2 = I18n.t("mp.place.timer_prefix") + " " + remainingSeconds + "s";

        glyph.setText(font, line1);
        font.draw(batch, line1, 40, MainGame.VIRTUAL_HEIGHT - 40);

        glyph.setText(font, line2);
        font.draw(batch, line2, 40, MainGame.VIRTUAL_HEIGHT - 80);

        // debug при необходимости:
        // font.draw(batch, "Match: " + matchId, 40, MainGame.VIRTUAL_HEIGHT - 120);

        font.getData().setScale(1.0f);
        font.setColor(Color.WHITE);

        batch.end();
    }
}
