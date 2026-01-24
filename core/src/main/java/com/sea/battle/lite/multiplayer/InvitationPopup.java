package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.Vector3;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

public class InvitationPopup implements InputProcessor {

    private static InvitationPopup instance;

    // Флаг блокировки для предотвращения двойного открытия
    private static boolean isPopupVisible = false;

    private final MainGame game;
    private final BitmapFont font;
    private final BitmapFont titleFont;
    private final GlyphLayout layout = new GlyphLayout();

    private boolean visible = false;
    private String opponentName = "";
    private String opponentToken = "";
    private String roomCode = "";

    private SimpleButton acceptButton;
    private SimpleButton declineButton;

    private Texture backgroundTexture;
    private Texture buttonTexture;

    private float popupWidth = 400f;
    private float popupHeight = 300f;
    private float popupX, popupY;

    private InputProcessor previousInputProcessor;

    // Добавляем флаг для отслеживания, был ли InputProcessor уже перехвачен
    private boolean hasTakenInputProcessor = false;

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
        // Блокируем двойное открытие
        if (isPopupVisible) {
            System.out.println("InvitationPopup: Popup already visible, ignoring duplicate invitation");
            return;
        }

        // Проверяем, не отображается ли уже попап
        if (visible) {
            System.out.println("InvitationPopup: Already showing another invitation");
            return;
        }

        this.opponentName = opponentName;
        this.opponentToken = opponentToken;
        this.roomCode = roomCode;
        this.visible = true;
        this.hasTakenInputProcessor = false;
        isPopupVisible = true;

        updateLocalizedTexts();

        // Обновляем позиции
        popupX = (MainGame.VIRTUAL_WIDTH - popupWidth) / 2f;
        popupY = (MainGame.VIRTUAL_HEIGHT - popupHeight) / 2f;

        // Пересоздаем кнопки с правильными позициями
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

        // Устанавливаем этот обработчик как активный
        Gdx.input.setInputProcessor(this);
        hasTakenInputProcessor = true;

        SoundManager.playButtonClick();

        System.out.println("InvitationPopup: Showing invitation from " + opponentName);
    }

    public void hide() {
        if (!visible) return;

        this.visible = false;
        this.opponentName = "";
        this.opponentToken = "";
        this.roomCode = "";
        isPopupVisible = false;
        hasTakenInputProcessor = false;

        // Восстанавливаем предыдущий InputProcessor
        if (previousInputProcessor != null) {
            Gdx.input.setInputProcessor(previousInputProcessor);
        }
        previousInputProcessor = null;

        System.out.println("InvitationPopup: Hidden");
    }

    public boolean isVisible() {
        return visible && isPopupVisible;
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

        // Темный фон, который ПЕРЕКРЫВАЕТ ВСЁ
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

        // Если клик вне попапа - скрываем его
        if (!isTouchInPopup(touch.x, touch.y)) {
            declineInvitation();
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

    @Override public boolean keyDown(int keycode) {
        // Блокируем все клавиши, кроме ESC/BACK для закрытия
        if (keycode == com.badlogic.gdx.Input.Keys.ESCAPE || keycode == com.badlogic.gdx.Input.Keys.BACK) {
            declineInvitation();
            return true;
        }
        return false;
    }

    @Override public boolean keyUp(int keycode) { return false; }
    @Override public boolean keyTyped(char character) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        acceptButton.isPressed = false;
        declineButton.isPressed = false;
        return false;
    }

    private boolean isTouchInPopup(float x, float y) {
        return x >= popupX && x <= popupX + popupWidth &&
            y >= popupY && y <= popupY + popupHeight;
    }

    // Статический метод для принудительного скрытия попапа (на случай сбоев)
    public static void forceHide() {
        if (instance != null) {
            instance.hide();
        }
        isPopupVisible = false;
    }

    // Проверка, активно ли сейчас окно приглашения
    public static boolean isPopupCurrentlyVisible() {
        return isPopupVisible;
    }
}
