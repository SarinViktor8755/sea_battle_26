package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.Vector3;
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

    // Anti double-show
    private long lastShowAtMs = 0L;
    private String lastInviteKey = "";
    private SimpleButton acceptButton;
    private SimpleButton declineButton;

    private Texture backgroundTexture;
    private Texture buttonTexture;

    private float popupWidth = 400f;
    private float popupHeight = 300f;
    private float popupX, popupY;

    // Анимация появления
    private float animationTime = 0f;
    private static final float ANIMATION_DURATION = 0.150f; // 300 мс
    private float animationProgress = 0f; // 0..1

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
        // Если попап уже открыт — повторный 301 игнорируем
        String inviteKey = String.valueOf(opponentToken) + "|" + String.valueOf(roomCode);
        long now = System.currentTimeMillis();
        if (visible) {
            // Можно обновить текст (на случай другого ника), но input processor не трогаем
            this.opponentName = opponentName;
            this.opponentToken = opponentToken;
            this.roomCode = roomCode;
            updateLocalizedTexts();
            return;
        }
        // Доп. защита от дребезга одинакового инвайта
        if (inviteKey.equals(lastInviteKey) && (now - lastShowAtMs) < 1200L) {
            return;
        }
        lastInviteKey = inviteKey;
        lastShowAtMs = now;

        this.opponentName = opponentName;
        this.opponentToken = opponentToken;
        this.roomCode = roomCode;
        this.visible = true;

        // Сброс анимации
        animationTime = 0f;
        animationProgress = 0f;

        updateLocalizedTexts();

        // Позиция окна
        popupX = (MainGame.VIRTUAL_WIDTH - popupWidth) / 2f;
        float desiredY = 80f;
        popupY = desiredY;

        // Кнопки
        float buttonWidth = popupWidth * 0.35f;
        float buttonHeight = 60f;
        float spacing = 20f;
        float totalWidth = buttonWidth * 2 + spacing;
        float startX = (MainGame.VIRTUAL_WIDTH - totalWidth) / 2f;

        acceptButton.x = startX;
        acceptButton.y = popupY + 80f;
        acceptButton.width = buttonWidth;
        acceptButton.height = buttonHeight;

        declineButton.x = startX + buttonWidth + spacing;
        declineButton.y = popupY + 80f;
        declineButton.width = buttonWidth;
        declineButton.height = buttonHeight;

        // Сохраняем предыдущий обработчик ввода
        previousInputProcessor = Gdx.input.getInputProcessor();
        if (previousInputProcessor == this) {
            previousInputProcessor = null;
        }

        // Устанавливаем этот обработчик как активный
        Gdx.input.setInputProcessor(this);

        SoundManager.playButtonClick();
    }

    public void hide() {
        this.visible = false;
        this.opponentName = "";
        this.opponentToken = "";
        this.roomCode = "";

        // Сброс анимации
        animationTime = 0f;
        animationProgress = 0f;

        // Восстанавливаем предыдущий InputProcessor
        if (previousInputProcessor != null && previousInputProcessor != this) {
            Gdx.input.setInputProcessor(previousInputProcessor);
        }
        previousInputProcessor = null;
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

        // Обновление анимации
        if (animationTime < ANIMATION_DURATION) {
            animationTime += delta;
            float t = Math.min(1f, animationTime / ANIMATION_DURATION);
            // Используем smoothstep для плавной анимации
            animationProgress = Interpolation.smooth.apply(t);
        } else {
            animationProgress = 1f;
        }

        acceptButton.update(delta);
        declineButton.update(delta);
    }

    public void render(SpriteBatch batch) {
        if (!visible) return;

        // Темный фон с анимацией прозрачности
        float bgAlpha = 0.7f * animationProgress;
        batch.setColor(0f, 0f, 0f, bgAlpha);
        batch.draw(buttonTexture, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        batch.setColor(Color.WHITE);

        // Анимированная позиция окна (выезжает снизу)
        float currentY = popupY;
        if (animationProgress < 1f) {
            // Окно выезжает снизу
            float startY = -popupHeight;
            float endY = popupY;
            currentY = startY + (endY - startY) * animationProgress;
        }

        // Масштаб окна с анимацией
        float scale = 0.8f + 0.2f * animationProgress;
        float currentWidth = popupWidth * scale;
        float currentHeight = popupHeight * scale;
        float currentX = popupX + (popupWidth - currentWidth) / 2f;

        // Фон окна с анимацией альфа-канала
        if (backgroundTexture != null) {
            batch.setColor(1f, 1f, 1f, animationProgress);
            batch.draw(backgroundTexture, currentX, currentY, currentWidth, currentHeight);
            batch.setColor(Color.WHITE);
        }

        // Если анимация ещё не завершилась, не показываем содержимое в начале
        if (animationProgress < 0.5f) {
            return;
        }

        // Прозрачность содержимого тоже анимируется
        float contentAlpha = Math.min(1f, (animationProgress - 0.5f) * 2f);

        // Заголовок
        titleFont.setColor(1f, 1f, 1f, contentAlpha);
        String title = I18n.t("invitation.title");
        layout.setText(titleFont, title);
        float titleX = currentX + (currentWidth - layout.width) / 2f;
        float titleY = currentY + currentHeight - 40f;
        titleFont.draw(batch, title, titleX, titleY);

        // Текст приглашения
        font.getData().setScale(1.2f);
        String message = String.format(I18n.t("invitation.message"), opponentName);
        layout.setText(font, message);
        float textWidth = layout.width;

        if (textWidth > currentWidth - 40f) {
            float textScale = (currentWidth - 40f) / textWidth;
            font.getData().setScale(1.2f * textScale);
            layout.setText(font, message);
        }

        font.setColor(1f, 1f, 1f, contentAlpha);
        float messageX = currentX + (currentWidth - layout.width) / 2f;
        float messageY = currentY + currentHeight / 2f + 30f;
        font.draw(batch, message, messageX, messageY);

        font.getData().setScale(1.0f);

        // Кнопки с анимацией прозрачности
        drawButton(batch, acceptButton, new Color(0.2f, 0.6f, 0.2f, contentAlpha));
        drawButton(batch, declineButton, new Color(0.6f, 0.2f, 0.2f, contentAlpha));
    }

    private void drawButton(SpriteBatch batch, SimpleButton button, Color color) {
        if (button == null || buttonTexture == null) return;

        float x = button.x;
        float y = button.y;
        float w = button.width;
        float h = button.height;

        float alpha;
        if (button.isPressed) {
            alpha = 0.8f * color.a;
            color = color.cpy().mul(0.8f, 0.8f, 0.8f, 1f);
        } else if (button.isHovered) {
            alpha = 1.0f * color.a;
            color = color.cpy().mul(1.1f, 1.1f, 1.1f, 1f);
        } else {
            alpha = 0.95f * color.a;
        }

        batch.setColor(color.r, color.g, color.b, alpha);
        batch.draw(buttonTexture, x, y, w, h);
        batch.setColor(Color.WHITE);

        // Текст кнопки
        font.getData().setScale(1.2f);
        layout.setText(font, button.text);
        font.setColor(1f, 1f, 1f, color.a);
        float textX = x + (w - layout.width) / 2f;
        float textY = y + (h + layout.height) / 2f;
        font.draw(batch, button.text, textX, textY);
        font.getData().setScale(1.0f);
        font.setColor(Color.WHITE);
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

    // InputProcessor методы (остаются без изменений)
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

        return false;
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
        return false;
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
        return false;
    }
}
