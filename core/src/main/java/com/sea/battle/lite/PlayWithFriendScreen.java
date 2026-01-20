package com.sea.battle.lite;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Base64Coder;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.multiplayer.MultiplayerScreen;
import com.sea.battle.lite.multiplayer.MultiplayerShipPlacementScreen;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SimpleButton;

public class PlayWithFriendScreen implements Screen, InputProcessor {

    private static final int CODE_LEN = 6;

    private final MainGame game;
    private final Viewport viewport;

    private final AssetManager assets;
    private final BitmapFont titleFont;
    private final BitmapFont font;
    private final GlyphLayout glyph = new GlyphLayout();

    private final ShapeRenderer shapes = new ShapeRenderer();
    private final Vector3 touch = new Vector3();

    private final Texture bgTex;
    private final Texture buttonTex;

    // Bottom buttons
    private SimpleButton connectBtn;
    private SimpleButton backBtn;

    // Input boxes (friend code)
    private final char[] digits = new char[CODE_LEN];
    private int cursor = 0;

    // Your room code from server (share to friend)
    private String myRoomCode = "";
    private String statusLine = "";
    private String lastLang = "";

    // Layout
    private float boxW = 62f;
    private float boxH = 78f;
    private float boxGap = 14f;
    private float boxStartX;
    private float boxY;

    public PlayWithFriendScreen(MainGame game) {
        this.game = game;
        this.viewport = game.getViewport();

        this.assets = game.getAssetManager();
        this.titleFont = assets.getFont("title");
        this.font = assets.getFont("normal");

        this.bgTex = assets.getTexture(AssetManager.BACKGROUND);
        this.buttonTex = assets.getTexture(AssetManager.MENU_BUTTON_BG);

        buildLayout();
        updateLocalizedTexts();

        // Create room on server -> server returns "104|XXXXXX"
        MultiplayerScreen.sendCommand("12");
        statusLine = tr("mp.friend.creating_room", isRu() ? "Создаю комнату..." : "Creating room...");
    }

    private void buildLayout() {
        float btnW = Math.min(380f, MainGame.VIRTUAL_WIDTH * 0.86f);
        float btnH = 90f;
        float gap = 18f;
        float bottom = 55f;

        float x = MainGame.VIRTUAL_WIDTH / 2f - btnW / 2f;

        backBtn = new SimpleButton(x, bottom, btnW, btnH, "BACK");
        connectBtn = new SimpleButton(x, bottom + btnH + gap, btnW, btnH, "CONNECT");

        float total = CODE_LEN * boxW + (CODE_LEN - 1) * boxGap;
        boxStartX = MainGame.VIRTUAL_WIDTH / 2f - total / 2f;

        boxY = connectBtn.y + connectBtn.height + 140f;
    }

    private boolean isRu() {
        String lang = I18n.lang();
        return lang != null && lang.toLowerCase().startsWith("ru");
    }

    private String tr(String key, String fallback) {
        String v = I18n.t(key);
        if (v == null) return fallback;
        v = v.trim();
        if (v.isEmpty() || v.equals(key)) return fallback;
        return v;
    }

    private void updateLocalizedTexts() {
        connectBtn.text = tr("mp.friend.connect", isRu() ? "ПОДКЛЮЧИТЬСЯ" : "CONNECT");

        String backText = I18n.t("common.back_to_menu");
        if (backText == null || backText.trim().isEmpty() || backText.trim().equals("common.back_to_menu")) {
            backText = I18n.t("common.back");
        }
        if (backText == null || backText.trim().isEmpty() || backText.trim().equals("common.back")) {
            backText = isRu() ? "В МЕНЮ" : "BACK TO MENU";
        }
        backBtn.text = backText;
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        MultiplayerScreen.setSharedStatusMessage("");

        lastLang = I18n.lang();
        updateLocalizedTexts();

        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(true);
        }
    }

    @Override
    public void render(float delta) {
        pollNetwork();

        if (!I18n.lang().equals(lastLang)) {
            lastLang = I18n.lang();
            updateLocalizedTexts();
        }

        connectBtn.update(delta);
        backBtn.update(delta);

        Gdx.gl.glClearColor(0.05f, 0.05f, 0.10f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();
        game.getBatch().setProjectionMatrix(game.getCamera().combined);
        shapes.setProjectionMatrix(game.getCamera().combined);

        game.getBatch().begin();

        // background only (без синей панели)
        if (bgTex != null) {
            game.getBatch().draw(bgTex, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // Title
        drawCentered(titleFont,
            tr("mp.friend.title", isRu() ? "С ДРУГОМ" : "WITH FRIEND"),
            MainGame.VIRTUAL_HEIGHT - 60f,
            1.10f);

        // Your code from server
        String yourLabel = tr("mp.friend.your_room_label", isRu() ? "Ваш номер комнаты:" : "Your room code:");
        String yourLine = yourLabel + " " + (myRoomCode.isEmpty()
            ? tr("mp.friend.your_room_wait", "...")
            : myRoomCode);
        drawCentered(font, yourLine, MainGame.VIRTUAL_HEIGHT - 125f, 1.0f);

        // Label above boxes
        drawCentered(font,
            tr("mp.friend.room_label", isRu() ? "НОМЕР КОМНАТЫ" : "ROOM NUMBER"),
            boxY + boxH + 90f,
            1.10f);

        // Center instruction text
        String help = tr("mp.friend.help_text",
            isRu()
                ? "Вы должны ввести номер комнаты.\n"
                + "Можно: (1) ввести 6-значный номер комнаты друга и подключиться к нему, "
                + "или (2) отправить другу ваш номер комнаты выше — он подключится к вам."
                : "Enter a 6-digit room code.\n"
                + "You can: (1) enter your friend's room code to join them, "
                + "or (2) share your room code above so your friend can join you.");
        drawWrappedCentered(font, help,
            MainGame.VIRTUAL_WIDTH / 2f,
            boxY + boxH + 155f,
            MainGame.VIRTUAL_WIDTH * 0.84f,
            1.02f);

        if (statusLine != null && !statusLine.isEmpty()) {
            drawCentered(font, statusLine, boxY + boxH + 55f, 1.0f);
        }

        game.getBatch().end();

        // Boxes outline + active highlight
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0f, 0f, 0f, 0.25f);
        float ax = boxStartX + cursor * (boxW + boxGap);
        shapes.rect(ax, boxY, boxW, boxH);
        shapes.end();

        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(0.95f, 0.95f, 0.98f, 0.95f);
        for (int i = 0; i < CODE_LEN; i++) {
            float x = boxStartX + i * (boxW + boxGap);
            shapes.rect(x, boxY, boxW, boxH);
        }
        shapes.end();

        // Digits + bottom buttons
        game.getBatch().begin();

        drawDigits();

        drawTexturedButton(connectBtn);
        drawTexturedButton(backBtn);

        drawButtonText(connectBtn, 1.35f);
        drawButtonText(backBtn, 1.35f);

        game.getBatch().end();
    }

    private void drawDigits() {
        float oldX = titleFont.getData().scaleX;
        float oldY = titleFont.getData().scaleY;
        titleFont.getData().setScale(1.10f);

        for (int i = 0; i < CODE_LEN; i++) {
            char c = digits[i];
            String s = (c == '\0') ? "" : String.valueOf(c);
            glyph.setText(titleFont, s);

            float x = boxStartX + i * (boxW + boxGap) + (boxW - glyph.width) / 2f;
            float y = boxY + (boxH + glyph.height) / 2f;

            titleFont.setColor(0f, 0f, 0f, 0.65f);
            titleFont.draw(game.getBatch(), glyph, x + 2f, y - 2f);
            titleFont.setColor(Color.WHITE);
            titleFont.draw(game.getBatch(), glyph, x, y);
        }

        titleFont.getData().setScale(oldX, oldY);
        titleFont.setColor(Color.WHITE);
    }

    private void drawCentered(BitmapFont f, String text, float y, float scale) {
        if (text == null) text = "";
        float oldX = f.getData().scaleX;
        float oldY = f.getData().scaleY;
        f.getData().setScale(scale);

        glyph.setText(f, text);
        float x = (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f;

        f.setColor(0f, 0f, 0f, 0.65f);
        f.draw(game.getBatch(), glyph, x + 2f, y - 2f);
        f.setColor(Color.WHITE);
        f.draw(game.getBatch(), glyph, x, y);

        f.getData().setScale(oldX, oldY);
        f.setColor(Color.WHITE);
    }

    private void drawWrappedCentered(BitmapFont f, String text, float centerX, float topY, float width, float scale) {
        if (text == null) text = "";
        float oldX = f.getData().scaleX;
        float oldY = f.getData().scaleY;
        f.getData().setScale(scale);

        glyph.setText(f, text, Color.WHITE, width, Align.center, true);
        float x = centerX - width / 2f;

        f.setColor(0f, 0f, 0f, 0.65f);
        f.draw(game.getBatch(), glyph, x + 2f, topY - 2f);
        f.setColor(Color.WHITE);
        f.draw(game.getBatch(), glyph, x, topY);

        f.getData().setScale(oldX, oldY);
        f.setColor(Color.WHITE);
    }

    private void drawTexturedButton(SimpleButton b) {
        if (b == null || buttonTex == null) return;

        float x = b.x + b.getOffsetX();
        float y = b.y + b.getOffsetY();
        float w = b.getScaledWidth();
        float h = b.getScaledHeight();

        float alpha = b.isPressed ? 0.80f : (b.isHovered ? 1.00f : 0.95f);
        game.getBatch().setColor(1f, 1f, 1f, alpha);
        game.getBatch().draw(buttonTex, x, y, w, h);
        game.getBatch().setColor(Color.WHITE);
    }

    private void drawButtonText(SimpleButton b, float targetScale) {
        if (b == null) return;
        String text = (b.text == null) ? "" : b.text;

        float oldX = font.getData().scaleX;
        float oldY = font.getData().scaleY;

        float x = b.x + b.getOffsetX();
        float y = b.y + b.getOffsetY();
        float w = b.getScaledWidth();
        float h = b.getScaledHeight();

        float maxW = Math.max(10f, w - 44f);

        font.getData().setScale(targetScale);
        glyph.setText(font, text);
        if (glyph.width > maxW && glyph.width > 0.001f) {
            float k = maxW / glyph.width;
            font.getData().setScale(targetScale * k);
            glyph.setText(font, text);
        }

        float tx = x + (w - glyph.width) / 2f;
        float ty = y + (h + glyph.height) / 2f;

        font.setColor(0f, 0f, 0f, 0.65f);
        font.draw(game.getBatch(), text, tx + 2f, ty - 2f);
        font.setColor(Color.WHITE);
        font.draw(game.getBatch(), text, tx, ty);

        font.getData().setScale(oldX, oldY);
        font.setColor(Color.WHITE);
    }

    private void pollNetwork() {
        String line = MultiplayerScreen.getSharedStatusMessage();
        if (line == null) return;
        line = line.trim();
        if (line.isEmpty()) return;

        // 104|ROOMCODE -> your room code
        if (line.startsWith("104|")) {
            String[] p = line.split("\\|");
            if (p.length >= 2) {
                myRoomCode = p[1].trim();
                statusLine = tr("mp.friend.wait_partner",
                    isRu() ? "Ожидание второго игрока..." : "Waiting for partner...");
                MultiplayerScreen.setSharedStatusMessage("");
            }
            return;
        }

        // 106|b64Name|ROOMCODE -> paired => go placement
        if (line.startsWith("106|")) {
            String[] p = line.split("\\|");
            if (p.length >= 3) {
                String oppNameB64 = p[1].trim();
                String room = p[2].trim();

                String opponentName;
                try {
                    opponentName = Base64Coder.decodeString(oppNameB64);
                } catch (Exception e) {
                    opponentName = "Opponent";
                }

                statusLine = tr("mp.friend.paired", isRu() ? "Вы играете с" : "Playing with") + " " + opponentName;
                MultiplayerScreen.setSharedStatusMessage("");

                if (Gdx.app.getType() == Application.ApplicationType.Android) {
                    Gdx.input.setOnscreenKeyboardVisible(false);
                }

                game.setScreenWithTransition(new MultiplayerShipPlacementScreen(game, room, opponentName, 60));
            }
        }
    }

    private boolean isComplete() {
        for (int i = 0; i < CODE_LEN; i++) if (digits[i] == '\0') return false;
        return true;
    }

    private String getEnteredCode() {
        StringBuilder sb = new StringBuilder(CODE_LEN);
        for (int i = 0; i < CODE_LEN; i++) sb.append(digits[i]);
        return sb.toString();
    }

    private void connectByCode() {
        if (!isComplete()) {
            statusLine = tr("mp.friend.invalid_code", isRu() ? "Введите 6 цифр" : "Enter 6 digits");
            return;
        }
        String room = getEnteredCode();
        statusLine = tr("mp.friend.joining",
            isRu() ? "Подключение к комнате" : "Joining room") + " " + room;

        MultiplayerScreen.sendCommand("JOIN|" + room);

        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(false);
        }
    }

    private void inputDigit(char d) {
        if (d < '0' || d > '9') return;
        digits[cursor] = d;
        cursor = Math.min(cursor + 1, CODE_LEN - 1);
        int i = cursor;
        while (i < CODE_LEN && digits[i] != '\0') i++;
        if (i < CODE_LEN) cursor = i;
    }

    private void backspace() {
        if (digits[cursor] == '\0') {
            int i = cursor - 1;
            while (i >= 0 && digits[i] == '\0') i--;
            if (i >= 0) cursor = i;
        }
        digits[cursor] = '\0';
    }

    private boolean hitBoxes(float x, float y) {
        float totalW = CODE_LEN * boxW + (CODE_LEN - 1) * boxGap;
        return x >= boxStartX && x <= boxStartX + totalW && y >= boxY && y <= boxY + boxH;
    }

    private void setCursorByTouch(float x) {
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < CODE_LEN; i++) {
            float bx = boxStartX + i * (boxW + boxGap);
            float cx = bx + boxW / 2f;
            float dist = Math.abs(x - cx);
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        cursor = best;
    }

    @Override
    public boolean keyDown(int keycode) {
        if (keycode == Input.Keys.BACKSPACE || keycode == Input.Keys.DEL) {
            backspace();
            return true;
        }
        if (keycode == Input.Keys.ENTER) {
            connectByCode();
            return true;
        }
        if (keycode == Input.Keys.ESCAPE || keycode == Input.Keys.BACK) {
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }
        return false;
    }

    @Override public boolean keyUp(int keycode) { return false; }

    @Override
    public boolean keyTyped(char character) {
        if (character >= '0' && character <= '9') {
            inputDigit(character);
            return true;
        }
        if (character == '\b') {
            backspace();
            return true;
        }
        return false;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        touch.set(screenX, screenY, 0);
        viewport.unproject(touch);

        if (connectBtn.contains(touch.x, touch.y)) { connectBtn.isPressed = true; return true; }
        if (backBtn.contains(touch.x, touch.y)) { backBtn.isPressed = true; return true; }

        if (hitBoxes(touch.x, touch.y)) {
            setCursorByTouch(touch.x);
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(true);
            }
            return true;
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        touch.set(screenX, screenY, 0);
        viewport.unproject(touch);

        if (connectBtn.isPressed && connectBtn.contains(touch.x, touch.y)) {
            connectBtn.isPressed = false;
            connectByCode();
            return true;
        }

        if (backBtn.isPressed && backBtn.contains(touch.x, touch.y)) {
            backBtn.isPressed = false;
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }

        connectBtn.isPressed = false;
        backBtn.isPressed = false;
        return false;
    }

    @Override public boolean touchDragged(int screenX, int screenY, int pointer) { return false; }
    @Override public boolean mouseMoved(int screenX, int screenY) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        connectBtn.isPressed = false;
        backBtn.isPressed = false;
        return false;
    }

    @Override public void resize(int width, int height) { viewport.update(width, height, true); }
    @Override public void pause() {}
    @Override public void resume() {}

    @Override
    public void hide() {
        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(false);
        }
    }

    @Override
    public void dispose() {
        shapes.dispose();
    }
}
