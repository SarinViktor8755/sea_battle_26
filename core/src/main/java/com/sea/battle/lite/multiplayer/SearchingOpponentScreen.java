package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.PreferencesManager;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

public class SearchingOpponentScreen implements Screen, InputProcessor {

    private final MainGame game;
    private final SpriteBatch batch;
    private final Viewport viewport;

    private Texture backgroundTexture;
    private Texture buttonTexture;
    private BitmapFont titleFont;
    private BitmapFont normalFont;
    private final GlyphLayout glyph = new GlyphLayout();

    private SimpleButton cancelButton;

    private String title;
    private String playerName;
    private float searchTimer = 0f;

    public SearchingOpponentScreen(MainGame game) {
        this.game = game;
        this.batch = game.getBatch();
        this.viewport = game.getViewport();

        AssetManager assets = game.getAssetManager();
        this.backgroundTexture = assets.getTexture(AssetManager.BACKGROUND);
        this.buttonTexture = assets.getTexture(AssetManager.MENU_BUTTON_BG);
        this.titleFont = assets.getFont("title");
        this.normalFont = assets.getFont("normal");

        this.title = I18n.t("mp.searching_title");
        this.playerName = PreferencesManager.getPlayerName();
        if (this.playerName == null || this.playerName.trim().isEmpty()) {
            this.playerName = "Player";
        }

        // Создаем кнопку отмены
        float buttonWidth = 300f;
        float buttonHeight = 80f;
        this.cancelButton = new SimpleButton(
            (MainGame.VIRTUAL_WIDTH - buttonWidth) / 2f,
            120f,
            buttonWidth,
            buttonHeight,
            I18n.t("mp.btn.cancel_search")
        );

        // Сбрасываем таймер
        searchTimer = 0f;
    }

    private void updateLocalizedTexts() {
        this.title = I18n.t("mp.searching_title");
        if (cancelButton != null) {
            cancelButton.text = I18n.t("mp.btn.cancel_search");
        }
    }

    private String getConnectingDots() {
        int dotCount = ((int) (searchTimer * 2)) % 4;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dotCount; i++) sb.append('.');
        return sb.toString();
    }

    private void checkForFoundMatch() {
        MultiplayerScreen.PendingMatch match = MultiplayerScreen.consumePendingMatch();
        if (match != null) {
            // Переходим к экрану расстановки кораблей
            game.setScreenWithTransition(new MultiplayerShipPlacementScreen(
                game, match.matchId, match.opponentName, match.placeSeconds
            ));
        }
    }

    private void checkConnectionState() {
        MultiplayerScreen.ConnectionState state = MultiplayerScreen.getSharedConnectionState();
        if (state != MultiplayerScreen.ConnectionState.CONNECTED) {
            // Если соединение потеряно, возвращаемся на экран мультиплеера
            game.setScreenWithTransition(new MultiplayerScreen(game));
        }
    }

    private void drawConnectionIndicator(SpriteBatch batch) {
        MultiplayerScreen.ConnectionState state = MultiplayerScreen.getSharedConnectionState();
        String status;
        Color color;

        switch (state) {
            case CONNECTED:
                status = I18n.t("mp.conn.connected");
                color = Color.GREEN;
                break;
            case CONNECTING:
                status = I18n.t("mp.conn.connecting");
                color = Color.YELLOW;
                break;
            case RECONNECTING:
                status = I18n.t("mp.conn.reconnecting");
                color = Color.ORANGE;
                break;
            case ERROR:
                status = I18n.t("mp.conn.error");
                color = Color.RED;
                break;
            default:
                status = I18n.t("mp.conn.disconnected");
                color = Color.GRAY;
                break;
        }

        normalFont.setColor(color);
        glyph.setText(normalFont, status);
        normalFont.draw(batch, status,
            (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f,
            MainGame.VIRTUAL_HEIGHT - 300f);
        normalFont.setColor(Color.WHITE);
    }

    private void drawButton(SpriteBatch batch, SimpleButton button, Color baseColor) {
        if (button == null || buttonTexture == null) return;

        float x = button.x + button.getOffsetX();
        float y = button.y + button.getOffsetY();
        float w = button.getScaledWidth();
        float h = button.getScaledHeight();

        float alpha;
        Color color = baseColor.cpy();

        if (button.isPressed) {
            alpha = 0.8f;
            color.mul(0.8f, 0.8f, 0.8f, 1f);
        } else if (button.isHovered) {
            alpha = 1.0f;
            color.mul(1.1f, 1.1f, 1.1f, 1f);
        } else {
            alpha = 0.95f;
        }

        batch.setColor(color.r, color.g, color.b, alpha);
        batch.draw(buttonTexture, x, y, w, h);
        batch.setColor(Color.WHITE);

        // Текст кнопки
        float oldScaleX = normalFont.getData().scaleX;
        float oldScaleY = normalFont.getData().scaleY;
        normalFont.getData().setScale(1.2f);

        glyph.setText(normalFont, button.text);
        float maxWidth = w - 40f;
        if (glyph.width > maxWidth && glyph.width > 0.001f) {
            float scale = 1.2f * (maxWidth / glyph.width);
            normalFont.getData().setScale(scale);
            glyph.setText(normalFont, button.text);
        }

        float textX = x + (w - glyph.width) / 2f;
        float textY = y + (h + glyph.height) / 2f;

        normalFont.setColor(0f, 0f, 0f, 0.35f);
        normalFont.draw(batch, button.text, textX + 2f, textY - 2f);

        normalFont.setColor(Color.WHITE);
        normalFont.draw(batch, button.text, textX, textY);

        normalFont.getData().setScale(oldScaleX, oldScaleY);
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);

        // Сбрасываем таймер при каждом показе экрана
        searchTimer = 0f;

        // Обновляем локализованные тексты
        updateLocalizedTexts();

        // Если окно приглашения видимо, восстанавливаем его InputProcessor
        InvitationPopup popup = InvitationPopup.getInstance(game);
        if (popup.isVisible()) {
            Gdx.input.setInputProcessor(popup);
        }
    }

    @Override
    public void render(float delta) {
        // Обновляем окно приглашения
        InvitationPopup popup = InvitationPopup.getInstance(game);
        popup.update(delta);

        // Обновляем анимацию кнопки отмены
        cancelButton.update(delta);

        // Обновляем таймер поиска
        searchTimer += delta;

        // Проверяем, не пришло ли сообщение о найденном противнике
        checkForFoundMatch();

        // Проверяем состояние подключения
        checkConnectionState();

        Gdx.gl.glClearColor(0.05f, 0.05f, 0.10f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();

        // background
        if (backgroundTexture != null) {
            batch.draw(backgroundTexture, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // Title
        titleFont.setColor(Color.CYAN);
        titleFont.getData().setScale(1.4f);
        glyph.setText(titleFont, title);
        titleFont.draw(batch, title,
            (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f,
            MainGame.VIRTUAL_HEIGHT - 110f);
        titleFont.getData().setScale(1.0f);

        // Player name
        normalFont.setColor(Color.YELLOW);
        glyph.setText(normalFont, playerName);
        normalFont.draw(batch, playerName,
            (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f,
            MainGame.VIRTUAL_HEIGHT - 170f);

        // Searching text with dots
        String searchingText = I18n.t("mp.searching") + getConnectingDots();
        glyph.setText(normalFont, searchingText);
        normalFont.draw(batch, searchingText,
            (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f,
            MainGame.VIRTUAL_HEIGHT - 220f);

        // Время поиска
        String timeText = String.format(I18n.t("mp.search_time"), (int)searchTimer);
        normalFont.setColor(Color.LIGHT_GRAY);
        glyph.setText(normalFont, timeText);
        normalFont.draw(batch, timeText,
            (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f,
            MainGame.VIRTUAL_HEIGHT - 260f);

        // Индикатор соединения
        drawConnectionIndicator(batch);

        // Cancel button
        drawButton(batch, cancelButton, new Color(0.6f, 0.2f, 0.2f, 0.95f));

        // Рендерим окно приглашения поверх всего (если видимо)
        if (popup.isVisible()) {
            popup.render(batch);
        }

        batch.end();
    }

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void resize(int width, int height) {
        viewport.update(width, height, true);
    }

    @Override
    public void pause() {}

    @Override
    public void resume() {}

    @Override
    public void dispose() {
        // Текстуры управляются AssetManager, поэтому не нужно их освобождать здесь
    }

    // InputProcessor методы
    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        viewport.unproject(touch);

        // Проверяем, не нажали ли на кнопку отмены
        if (cancelButton.contains(touch.x, touch.y)) {
            cancelButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        viewport.unproject(touch);

        // Обработка нажатия кнопки отмены
        if (cancelButton.isPressed && cancelButton.contains(touch.x, touch.y)) {
            cancelButton.isPressed = false;

            // Отправляем команду отмены поиска на сервер
            MultiplayerScreen.sendCommand("CANCEL_SEARCH");

            // Возвращаемся на экран мультиплеера
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }

        cancelButton.isPressed = false;
        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer > 0) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        viewport.unproject(touch);

        // Обновляем состояние наведения для кнопки
        cancelButton.isHovered = cancelButton.contains(touch.x, touch.y);
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        Vector3 touch = new Vector3(screenX, screenY, 0);
        viewport.unproject(touch);

        // Обновляем состояние наведения для кнопки
        cancelButton.isHovered = cancelButton.contains(touch.x, touch.y);
        return false;
    }

    @Override
    public boolean keyDown(int keycode) {
        // Обработка кнопки "Назад" на Android
        if (keycode == com.badlogic.gdx.Input.Keys.BACK || keycode == com.badlogic.gdx.Input.Keys.ESCAPE) {
            // Отправляем команду отмены поиска на сервер
            MultiplayerScreen.sendCommand("CANCEL_SEARCH");

            // Возвращаемся на экран мультиплеера
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyUp(int keycode) {
        return false;
    }

    @Override
    public boolean keyTyped(char character) {
        return false;
    }

    @Override
    public boolean scrolled(float amountX, float amountY) {
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        cancelButton.isPressed = false;
        return false;
    }
}
