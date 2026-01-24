package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.TimeUtils;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

public class InvitationPopup implements InputProcessor {

    private static InvitationPopup instance;

    private final MainGame game;
    private final BitmapFont font;
    private final BitmapFont titleFont;
    private final GlyphLayout layout = new GlyphLayout();

    private boolean visible = false;
    private String opponentName = "";
    private String opponentToken = "";
    private String roomCode = "";

    // Anti-double-show (server can send the same invite more than once)
    private String lastInviteKey = "";
    private long lastInviteAtMillis = 0L;

    private SimpleButton acceptButton;
    private SimpleButton declineButton;

    private Texture backgroundTexture;
    private Texture buttonTexture;

    private float popupWidth = 400f;
    private float popupHeight = 300f;
    private float popupX, popupY;

    private InputProcessor previousInputProcessor;

    private InvitationPopup(MainGame game) {
        this.game = game;

        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        this.backgroundTexture = assets.getTexture(AssetManager.LIST_STATISTIC);
        this.buttonTexture = assets.getTexture(AssetManager.MENU_BUTTON_BG);

        createButtons();
    }

    public static InvitationPopup getInstance(MainGame game) {
        if (instance == null) {
            instance = new InvitationPopup(game);
        }
        return instance;
    }

    private void createButtons() {
        float buttonWidth = popupWidth * 0.35f;
        float buttonHeight = 60f;
        float spacing = 20f;

        float totalWidth = buttonWidth * 2 + spacing;
        float startX = (MainGame.VIRTUAL_WIDTH - totalWidth) / 2f;

        acceptButton = new SimpleButton(
            startX,
            100f,
            buttonWidth, buttonHeight,
            I18n.t("invitation.accept")
        );

        declineButton = new SimpleButton(
            startX + buttonWidth + spacing,
            100f,
            buttonWidth, buttonHeight,
            I18n.t("invitation.decline")
        );
    }

    public void showInvitation(String opponentName, String opponentToken, String roomCode) {
        String n = (opponentName == null) ? "" : opponentName;
        String t = (opponentToken == null) ? "" : opponentToken;
        String r = (roomCode == null) ? "" : roomCode;

        String key = t + "|" + r;
        long now = TimeUtils.millis();

        // Если окно уже показано — НЕ трогаем стек InputProcessor, иначе можно "зациклиться" на попапе
        if (visible) {
            // Игнорируем дубликаты. Если вдруг пришло другое приглашение — обновим текст, но останемся модальными.
            if (!key.equals(lastInviteKey)) {
                this.opponentName = n;
                this.opponentToken = t;
                this.roomCode = r;
                this.lastInviteKey = key;
                this.lastInviteAtMillis = now;
                updateLocalizedTexts();
            }
            return;
        }

        // Debounce одинаковых приглашений (часто сервер/сеть может продублировать пакет)
        if (key.equals(lastInviteKey) && (now - lastInviteAtMillis) < 800L) {
            return;
        }

        this.opponentName = n;
        this.opponentToken = t;
        this.roomCode = r;
        this.visible = true;
        this.lastInviteKey = key;
        this.lastInviteAtMillis = now;

        updateLocalizedTexts();

        // Обновляем позиции
        popupX = (MainGame.VIRTUAL_WIDTH - popupWidth) / 2f;
        popupY = (MainGame.VIRTUAL_HEIGHT - popupHeight) / 2f;

        // Позиции кнопок
        float buttonWidth = popupWidth * 0.35f;
        float buttonHeight = 60f;
        float spacing = 20f;
        float totalWidth = buttonWidth * 2 + spacing;
        float startX = (MainGame.VIRTUAL_WIDTH - totalWidth) / 2f;

        if (acceptButton != null) {
            acceptButton.x = startX;
            acceptButton.y = popupY + 80f;
            acceptButton.width = buttonWidth;
            acceptButton.height = buttonHeight;
            acceptButton.isPressed = false;
            acceptButton.isHovered = false;
        }
        if (declineButton != null) {
            declineButton.x = startX + buttonWidth + spacing;
            declineButton.y = popupY + 80f;
            declineButton.width = buttonWidth;
            declineButton.height = buttonHeight;
            declineButton.isPressed = false;
            declineButton.isHovered = false;
        }

        // Сохраняем предыдущий обработчик ввода только один раз
        InputProcessor current = Gdx.input.getInputProcessor();
        if (current != this) {
            previousInputProcessor = current;
        }

        // Делаем попап модальным
        Gdx.input.setInputProcessor(this);

        SoundManager.playButtonClick();
    }

    public void hide() {
        // Уже скрыто — но если InputProcessor по ошибке остался на попапе, восстановим.
        if (!visible) {
            if (Gdx.input.getInputProcessor() == this) {
                restoreInputProcessorSafely();
            }
            return;
        }

        this.visible = false;
        this.opponentName = "";
        this.opponentToken = "";
        this.roomCode = "";

        if (acceptButton != null) {
            acceptButton.isPressed = false;
            acceptButton.isHovered = false;
        }
        if (declineButton != null) {
            declineButton.isPressed = false;
            declineButton.isHovered = false;
        }

        restoreInputProcessorSafely();
    }

    private void restoreInputProcessorSafely() {
        InputProcessor restore = previousInputProcessor;
        previousInputProcessor = null;

        if (restore != null && restore != this) {
            Gdx.input.setInputProcessor(restore);
            return;
        }

        // Fallback: вернем управление текущему экрану, если он InputProcessor
        Screen currentScreen = game.getScreen();
        if (currentScreen instanceof InputProcessor) {
            Gdx.input.setInputProcessor((InputProcessor) currentScreen);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }

    public boolean isVisible() {
        return visible;
    }

    private void updateLocalizedTexts() {
        if (acceptButton != null) {
            acceptButton.text = I18n.t("invitation.accept");
        }
        if (declineButton != null) {
            declineButton.text = I18n.t("invitation.decline");
        }
    }

    public void update(float delta) {
        if (!visible) return;
        acceptButton.update(delta);
        declineButton.update(delta);
    }

    public void render(SpriteBatch batch) {
        if (!visible) return;

        // Темный фон
        batch.setColor(0f, 0f, 0f, 0.7f);
        batch.draw(buttonTexture, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        batch.setColor(Color.WHITE);

        // Фон окна (list_statistic.png)
        if (backgroundTexture != null) {
            batch.draw(backgroundTexture, popupX, popupY, popupWidth, popupHeight);
        }

        // Заголовок
        titleFont.setColor(Color.CYAN);
        String title = I18n.t("invitation.title");
        layout.setText(titleFont, title);
        titleFont.draw(batch, title,
            popupX + (popupWidth - layout.width) / 2f,
            popupY + popupHeight - 40f);

        // Текст приглашения
        font.getData().setScale(1.2f);
        String message = String.format(I18n.t("invitation.message"), opponentName);
        layout.setText(font, message);
        float textWidth = layout.width;

        if (textWidth > popupWidth - 40f) {
            float scale = (popupWidth - 40f) / textWidth;
            font.getData().setScale(1.2f * scale);
            layout.setText(font, message);
        }

        font.setColor(Color.WHITE);
        font.draw(batch, message,
            popupX + (popupWidth - layout.width) / 2f,
            popupY + popupHeight / 2f + 30f);

        font.getData().setScale(1.0f);

        // Кнопки
        drawButton(batch, acceptButton, new Color(0.2f, 0.6f, 0.2f, 1f));
        drawButton(batch, declineButton, new Color(0.6f, 0.2f, 0.2f, 1f));
    }

    private void drawButton(SpriteBatch batch, SimpleButton button, Color color) {
        if (button == null || buttonTexture == null) return;

        float x = button.x;
        float y = button.y;
        float w = button.width;
        float h = button.height;

        float alpha;
        if (button.isPressed) {
            alpha = 0.8f;
            color = color.cpy().mul(0.8f, 0.8f, 0.8f, 1f);
        } else if (button.isHovered) {
            alpha = 1.0f;
            color = color.cpy().mul(1.1f, 1.1f, 1.1f, 1f);
        } else {
            alpha = 0.95f;
        }

        batch.setColor(color.r, color.g, color.b, alpha);
        batch.draw(buttonTexture, x, y, w, h);
        batch.setColor(Color.WHITE);

        // Текст кнопки
        font.getData().setScale(1.2f);
        layout.setText(font, button.text);
        font.setColor(Color.WHITE);
        font.draw(batch, button.text,
            x + (w - layout.width) / 2f,
            y + (h + layout.height) / 2f);
        font.getData().setScale(1.0f);
    }

    private void acceptInvitation() {
        // Отправляем на сервер, что принимаем приглашение
        String command = String.format("ACCEPT_INVITATION|%s|%s|%s",
            opponentToken, roomCode, I18n.lang());
        MultiplayerScreen.sendCommand(command);

        // Переходим к расстановке кораблей
        hide();
        game.setScreenWithTransition(new MultiplayerShipPlacementScreen(
            game, roomCode, opponentName, 60));

        SoundManager.playButtonClick();
    }

    private void declineInvitation() {
        // Отправляем на сервер, что отклоняем приглашение
        String command = String.format("DECLINE_INVITATION|%s|%s",
            opponentToken, roomCode);
        MultiplayerScreen.sendCommand(command);

        hide();

        SoundManager.playButtonClick();
    }

    // InputProcessor методы
    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0 || !visible) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touch);

        if (acceptButton.contains(touch.x, touch.y)) {
            acceptButton.isPressed = true;
            return true;
        }

        if (declineButton.contains(touch.x, touch.y)) {
            declineButton.isPressed = true;
            return true;
        }

        return true;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0 || !visible) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touch);

        if (acceptButton.isPressed && acceptButton.contains(touch.x, touch.y)) {
            acceptButton.isPressed = false;
            acceptInvitation();
            return true;
        }

        if (declineButton.isPressed && declineButton.contains(touch.x, touch.y)) {
            declineButton.isPressed = false;
            declineInvitation();
            return true;
        }

        acceptButton.isPressed = false;
        declineButton.isPressed = false;
        return true;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (!visible) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touch);

        acceptButton.isHovered = acceptButton.contains(touch.x, touch.y);
        declineButton.isHovered = declineButton.contains(touch.x, touch.y);

        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        if (!visible) return false;

        Vector3 touch = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touch);

        acceptButton.isHovered = acceptButton.contains(touch.x, touch.y);
        declineButton.isHovered = declineButton.contains(touch.x, touch.y);

        return false;
    }

    @Override public boolean keyDown(int keycode) { return false; }
    @Override public boolean keyUp(int keycode) { return false; }
    @Override public boolean keyTyped(char character) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }
    @Override public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        acceptButton.isPressed = false;
        declineButton.isPressed = false;
        return true;
    }
}
 