package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.sea.battle.lite.multiplayer.MultiplayerScreen;
import com.sea.battle.lite.multiplayer.MultiplayerShipPlacementScreen;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

public class PlayWithFriendScreen implements Screen, InputProcessor {

    private final MainGame game;

    private final SpriteBatch batch;
    private final ShapeRenderer shapeRenderer;
    private final BitmapFont font;
    private final BitmapFont titleFont;

    private SimpleButton backButton;
    private SimpleButton networkIndicator;

    private Texture connectedIcon;
    private Texture connectingIcon;
    private Texture disconnectedIcon;

    private final GlyphLayout glyphLayout = new GlyphLayout();
    private float connectionTimer = 0f;
    private String lastLang = "";

    private String roomId = "";

    public PlayWithFriendScreen(MainGame game) {
        this.game = game;

        this.batch = game.getBatch();
        this.shapeRenderer = new ShapeRenderer();

        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        this.connectedIcon = assets.getTexture(AssetManager.CONNECT);
        this.disconnectedIcon = assets.getTexture(AssetManager.MUTE);
        this.connectingIcon = assets.getTexture(AssetManager.WATER);

        createButtons();
    }

    private void createButtons() {
        float buttonWidth = MainGame.VIRTUAL_WIDTH * 0.85f;
        float buttonHeight = 70;

        float indicatorSize = 80;
        float margin = 50;
        networkIndicator = new SimpleButton(
            MainGame.VIRTUAL_WIDTH - indicatorSize - margin,
            MainGame.VIRTUAL_HEIGHT - indicatorSize - margin,
            indicatorSize, indicatorSize, ""
        );

        backButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2f - buttonWidth / 2f,
            80,
            buttonWidth, buttonHeight,
            I18n.t("mp.btn.back_to_mp")
        );
    }

    private void updateLocalizedTexts() {
        if (backButton != null) backButton.text = I18n.t("mp.btn.back_to_mp");
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        SoundManager.playBackgroundMusic();

        lastLang = I18n.lang();
        updateLocalizedTexts();

        // Consume roomId if already arrived
        String rid = MultiplayerScreen.consumePendingRoomId();
        if (rid != null && !rid.isEmpty()) roomId = rid;
    }

    @Override
    public void render(float delta) {
        // If match found - go to placement
        MultiplayerScreen.PendingMatch match = MultiplayerScreen.consumePendingMatch();
        if (match != null) {
            game.setScreen(new MultiplayerShipPlacementScreen(game, match.matchId, match.opponentName, match.placeSeconds));
            return;
        }

        // Room id can arrive later
        String rid = MultiplayerScreen.consumePendingRoomId();
        if (rid != null && !rid.isEmpty()) roomId = rid;

        if (!I18n.lang().equals(lastLang)) {
            lastLang = I18n.lang();
            updateLocalizedTexts();
        }

        connectionTimer += delta;

        batch.setProjectionMatrix(game.getCamera().combined);
        batch.begin();

        Texture background = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        if (background != null) {
            batch.draw(background, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        AshParticleSystem.render(batch);

        drawTextWithShadow(titleFont, I18n.t("mp.friend.title"),
            MainGame.VIRTUAL_WIDTH / 2f - 260,
            MainGame.VIRTUAL_HEIGHT - 140,
            Color.CYAN, 4);

        drawTextWithShadow(font, I18n.t("mp.friend.text"),
            MainGame.VIRTUAL_WIDTH / 2f - 330,
            MainGame.VIRTUAL_HEIGHT - 210,
            new Color(0.9f, 0.9f, 0.9f, 1f), 3);

        if (roomId != null && !roomId.isEmpty()) {
            drawTextWithShadow(font, "ID: " + roomId,
                MainGame.VIRTUAL_WIDTH / 2f - 120,
                MainGame.VIRTUAL_HEIGHT - 260,
                Color.YELLOW, 3);
        }

        drawConnectionStatus();
        batch.end();

        drawButtons();
        AshParticleSystem.update(delta);
    }

    private void drawButtons() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);

        drawEnhancedButton(backButton,
            new Color(0.5f, 0.2f, 0.2f, 0.95f),
            true);

        batch.begin();
        drawButtonTextCentered(backButton, Color.WHITE, 1.4f);
        batch.end();

        drawNetworkIndicator();
    }

    private void drawConnectionStatus() {
        MultiplayerScreen.ConnectionState state = MultiplayerScreen.getSharedConnectionState();
        String statusMessage = MultiplayerScreen.getSharedStatusMessage();

        float x = MainGame.VIRTUAL_WIDTH / 2f - 140;
        float y = MainGame.VIRTUAL_HEIGHT / 2f + 40;

        Color c;
        String statusText;
        String detail = "";

        switch (state) {
            case CONNECTING:
                c = Color.YELLOW;
                statusText = I18n.t("mp.conn.connecting") + getConnectingDots();
                detail = I18n.t("mp.detail.checking_server");
                break;
            case RECONNECTING:
                c = Color.ORANGE;
                statusText = I18n.t("mp.conn.reconnecting") + getConnectingDots();
                detail = I18n.t("mp.detail.wait_before_retry");
                break;
            case CONNECTED:
                c = Color.GREEN;
                statusText = I18n.t("mp.conn.connected");
                detail = ""; // removed "Active"
                break;
            case ERROR:
                c = Color.RED;
                statusText = I18n.t("mp.conn.error");
                detail = statusMessage;
                break;
            case DISCONNECTED:
            default:
                c = Color.GRAY;
                statusText = I18n.t("mp.conn.disconnected");
                detail = I18n.t("mp.detail.click_indicator");
        }

        font.getData().setScale(1.3f);
        drawTextWithShadow(font, statusText, x, y, c, 3);

        if (detail != null && !detail.isEmpty()) {
            font.getData().setScale(1.1f);
            drawTextWithShadow(font, detail, x, y - 50, Color.LIGHT_GRAY, 2);
        }

        font.getData().setScale(1.0f);
    }

    private void drawTextWithShadow(BitmapFont f, String text, float x, float y, Color color, int shadowOffset) {
        f.setColor(new Color(0f, 0f, 0f, 0.5f));
        f.draw(batch, text, x + shadowOffset, y - shadowOffset);

        f.setColor(color);
        f.draw(batch, text, x, y);

        f.setColor(Color.WHITE);
    }

    private String getConnectingDots() {
        int dotCount = ((int)(connectionTimer * 2)) % 4;
        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < dotCount; i++) dots.append('.');
        return dots.toString();
    }

    private void drawEnhancedButton(SimpleButton button, Color baseColor, boolean enabled) {
        float x = button.x;
        float y = button.y;
        float w = button.width;
        float h = button.height;

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        Color color = button.isPressed ? baseColor.cpy().mul(0.7f, 0.7f, 0.7f, 1f)
            : (button.isHovered && enabled ? baseColor.cpy().mul(1.1f, 1.1f, 1.1f, 1f) : baseColor);
        shapeRenderer.setColor(color);

        float r = 20f;
        shapeRenderer.rect(x + r, y, w - 2*r, h);
        shapeRenderer.rect(x, y + r, w, h - 2*r);
        shapeRenderer.circle(x + r, y + r, r);
        shapeRenderer.circle(x + w - r, y + r, r);
        shapeRenderer.circle(x + r, y + h - r, r);
        shapeRenderer.circle(x + w - r, y + h - r, r);

        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        Gdx.gl.glLineWidth(4);
        shapeRenderer.setColor(new Color(0.9f, 0.9f, 0.9f, 0.7f));
        shapeRenderer.rect(x, y, w, h);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1);
    }

    private void drawButtonTextCentered(SimpleButton button, Color textColor, float desiredScale) {
        String text = (button.text == null) ? "" : button.text;

        final Color oldColor = font.getColor().cpy();
        final float oldScaleX = font.getData().scaleX;
        final float oldScaleY = font.getData().scaleY;

        final float padding = 22f;
        final float maxWidth = Math.max(10f, button.width - padding * 2f);

        float scale = desiredScale;
        font.getData().setScale(scale);
        glyphLayout.setText(font, text);

        if (glyphLayout.width > maxWidth && glyphLayout.width > 0.0001f) {
            scale = scale * (maxWidth / glyphLayout.width);
            font.getData().setScale(scale);
            glyphLayout.setText(font, text);
        }

        float x = button.x + (button.width - glyphLayout.width) / 2f;
        float y = button.y + (button.height + glyphLayout.height) / 2f;

        font.setColor(textColor);
        font.draw(batch, text, x, y);

        font.getData().setScale(oldScaleX, oldScaleY);
        font.setColor(oldColor);
    }

    private void drawNetworkIndicator() {
        MultiplayerScreen.ConnectionState state = MultiplayerScreen.getSharedConnectionState();

        float x = networkIndicator.x + networkIndicator.getOffsetX();
        float y = networkIndicator.y + networkIndicator.getOffsetY();
        float w = networkIndicator.getScaledWidth();
        float r = w / 2f;
        float cx = x + r;
        float cy = y + r;

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(new Color(0, 0, 0, 0.4f));
        shapeRenderer.circle(cx + 4, cy - 4, r);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(getIndicatorColor(state));
        shapeRenderer.circle(cx, cy, r);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(Color.WHITE);
        Gdx.gl.glLineWidth(5);
        shapeRenderer.circle(cx, cy, r);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1);

        if (state == MultiplayerScreen.ConnectionState.CONNECTING ||
            state == MultiplayerScreen.ConnectionState.RECONNECTING) {

            float pulse = 0.7f + 0.3f * (float)Math.sin(connectionTimer * 8);
            float pr = r * pulse;
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            shapeRenderer.setColor(1, 1, 1, 0.3f);
            shapeRenderer.circle(cx, cy, pr);
            shapeRenderer.end();
        }

        batch.begin();
        Texture icon = getIndicatorIcon(state);
        if (icon != null) {
            float iconSize = w * 0.65f;
            float ix = cx - iconSize / 2f;
            float iy = cy - iconSize / 2f;

            batch.setColor(0, 0, 0, 0.5f);
            batch.draw(icon, ix + 3, iy - 3, iconSize, iconSize);

            batch.setColor(Color.WHITE);
            batch.draw(icon, ix, iy, iconSize, iconSize);
        }
        batch.setColor(Color.WHITE);
        batch.end();
    }

    private Color getIndicatorColor(MultiplayerScreen.ConnectionState s) {
        switch (s) {
            case CONNECTING: return new Color(1f, 0.8f, 0f, 0.9f);
            case RECONNECTING: return new Color(1f, 0.5f, 0f, 0.9f);
            case CONNECTED: return new Color(0f, 0.8f, 0f, 0.9f);
            case ERROR: return new Color(0.8f, 0f, 0f, 0.9f);
            default: return new Color(0.5f, 0.5f, 0.5f, 0.9f);
        }
    }

    private Texture getIndicatorIcon(MultiplayerScreen.ConnectionState s) {
        switch (s) {
            case CONNECTING:
            case RECONNECTING:
                return connectingIcon;
            case CONNECTED:
                return connectedIcon;
            default:
                return disconnectedIcon;
        }
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 pos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(pos);

        if (backButton.contains(pos.x, pos.y)) {
            backButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }
        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 pos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(pos);

        if (backButton.isPressed) {
            backButton.isPressed = false;
            if (backButton.contains(pos.x, pos.y)) {
                game.setScreen(new MultiplayerScreen(game));
            }
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        Vector3 pos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(pos);
        backButton.isHovered = backButton.contains(pos.x, pos.y);
        return false;
    }

    @Override public boolean touchDragged(int screenX, int screenY, int pointer) { return false; }
    @Override public boolean keyDown(int keycode) { return false; }
    @Override public boolean keyUp(int keycode) { return false; }
    @Override public boolean keyTyped(char character) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }
    @Override public boolean touchCancelled(int screenX, int screenY, int pointer, int button) { backButton.isPressed = false; return false; }

    @Override public void resize(int width, int height) { game.getViewport().update(width, height, true); }
    @Override public void pause() {}
    @Override public void resume() { Gdx.input.setInputProcessor(this); }
    @Override public void hide() { Gdx.input.setInputProcessor(null); }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
    }
}
