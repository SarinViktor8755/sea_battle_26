package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.SoundManager;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.PreferencesManager;
import com.sea.battle.lite.service.NetworkManager;

public class MultiplayerScreen implements Screen, InputProcessor {
    private final MainGame game;
    private SpriteBatch batch;
    private ShapeRenderer shapeRenderer;
    private BitmapFont font;
    private BitmapFont titleFont;

    // Кнопки
    private SimpleButton backButton;
    private SimpleButton networkIndicator;
    private SimpleButton findGameButton;
    private SimpleButton attackButton;

    // Иконки
    private Texture connectedIcon;
    private Texture connectingIcon;
    private Texture disconnectedIcon;

    // Локальные копии для рендеринга
    private ConnectionState connectionState = ConnectionState.DISCONNECTED;
    private String statusMessage = "";
    private String serverResponse = "";

    // Координаты для атаки
    private int attackX = 1;
    private int attackY = 10;

    // Таймер анимации
    private float connectionTimer = 0;
    private static final float CONNECTION_ANIMATION_SPEED = 2f;

    // Callback для сетевых операций
    private final NetworkManager.NetworkCallback networkCallback = new NetworkManager.NetworkCallback() {
        @Override
        public void onSuccess(String response) {
            System.out.println("Network operation successful: " + response);
        }

        @Override
        public void onError(String error) {
            System.err.println("Network operation failed: " + error);
        }

        @Override
        public void onStatusUpdate(String status) {
            System.out.println("Status update: " + status);
        }
    };

    public MultiplayerScreen(MainGame game) {
        this.game = game;
        this.batch = game.getBatch();
        this.shapeRenderer = new ShapeRenderer();

        // Получаем ресурсы
        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        // Иконки
        this.connectedIcon = assets.getTexture(AssetManager.CONNECT);
        this.disconnectedIcon = assets.getTexture(AssetManager.MUTE);
        this.connectingIcon = assets.getTexture(AssetManager.WATER);

        // Инициализируем NetworkManager
        String playerName = PreferencesManager.getPlayerName();
        NetworkManager.initialize(playerName);

        // Создаем кнопки
        createButtons();

        // Синхронизируем состояние
        syncState();

        System.out.println("MultiplayerScreen created. Player: " + playerName);
    }

    private void createButtons() {
        float buttonWidth = MainGame.VIRTUAL_WIDTH * 0.8f;
        float buttonHeight = 50;
        float buttonSpacing = 20;

        // Индикатор сети
        float indicatorSize = 60;
        float margin = 50;
        networkIndicator = new SimpleButton(
            MainGame.VIRTUAL_WIDTH - indicatorSize - margin,
            MainGame.VIRTUAL_HEIGHT - indicatorSize - margin,
            indicatorSize, indicatorSize, ""
        );

        // Кнопка "FIND GAME" в центре экрана
        float centerX = MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2;
        float centerY = MainGame.VIRTUAL_HEIGHT / 2;
        findGameButton = new SimpleButton(
            centerX,
            centerY,
            buttonWidth, buttonHeight, "FIND GAME"
        );

        // Кнопка "ATTACK (X:1 Y:10)" под FIND GAME
        attackButton = new SimpleButton(
            centerX,
            centerY - buttonHeight - buttonSpacing,
            buttonWidth, buttonHeight, "ATTACK (X:" + attackX + " Y:" + attackY + ")"
        );

        // Кнопка "BACK TO MENU"
        backButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2,
            50,
            buttonWidth, buttonHeight, "BACK TO MENU"
        );
    }

    private void syncState() {
        connectionState = getStaticConnectionState();
        statusMessage = getStaticStatusMessage();
        serverResponse = getStaticServerResponse();
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        SoundManager.playBackgroundMusic();

        // Запускаем подключение если не подключены
        if (getStaticConnectionState() == ConnectionState.DISCONNECTED ||
            getStaticConnectionState() == ConnectionState.ERROR) {
            NetworkManager.connect(networkCallback);
        }
    }

    // Обновленные сетевые методы
    private void findGame() {
        NetworkManager.findGame(10, networkCallback);
    }

    private void sendAttack() {
        NetworkManager.sendAttack(attackX, attackY, networkCallback);
    }

    private void reconnect() {
        NetworkManager.reconnect(networkCallback);
    }

    private void disconnect() {
        NetworkManager.disconnect();
    }

    @Override
    public void render(float delta) {
        // Синхронизируем состояние
        syncState();

        // Обновляем таймер анимации
        connectionTimer += delta * CONNECTION_ANIMATION_SPEED;

        // Очистка экрана
        Gdx.gl.glClearColor(0.05f, 0.05f, 0.1f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        game.getViewport().apply();
        batch.setProjectionMatrix(game.getCamera().combined);
        batch.begin();

        // Фон
        Texture background = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        if (background != null) {
            batch.draw(background, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // Частицы
        AshParticleSystem.render(batch);

        // Заголовок
        titleFont.setColor(Color.CYAN);
        titleFont.draw(batch, "MULTIPLAYER",
            MainGame.VIRTUAL_WIDTH / 2 - 150,
            MainGame.VIRTUAL_HEIGHT - 100);

        // Имя игрока
        font.setColor(Color.YELLOW);
        font.getData().setScale(1.2f);
        font.draw(batch, "Player: " + PreferencesManager.getPlayerName(),
            MainGame.VIRTUAL_WIDTH / 2 - 100,
            MainGame.VIRTUAL_HEIGHT - 150);
        font.getData().setScale(1.0f);

        // Статус подключения
        drawConnectionStatus(batch);

        // Техническая информация
        drawDebugInfo(batch);

        // Координаты атаки
        drawAttackCoordinates(batch);

        batch.end();

        // Кнопки и индикатор
        drawButtons();
        drawNetworkIndicator();

        // Частицы
        AshParticleSystem.update(delta);
    }

    private void drawConnectionStatus(SpriteBatch batch) {
        float centerX = MainGame.VIRTUAL_WIDTH / 2 - 100;
        float centerY = MainGame.VIRTUAL_HEIGHT / 2 + 100;

        // Цвет и текст статуса
        Color statusColor;
        String statusText;
        String detailText = "";

        switch (connectionState) {
            case CONNECTING:
                statusColor = Color.YELLOW;
                statusText = "Connecting" + getConnectingDots();
                detailText = "Checking server availability...";
                break;
            case RECONNECTING:
                statusColor = Color.ORANGE;
                statusText = "Reconnecting" + getConnectingDots();
                detailText = "Waiting before retry...";
                break;
            case CONNECTED:
                statusColor = Color.GREEN;
                statusText = "Connected ✓";
                detailText = "Ready to play";
                break;
            case ERROR:
                statusColor = Color.RED;
                statusText = "Error!";
                detailText = statusMessage;
                break;
            case DISCONNECTED:
            default:
                statusColor = Color.GRAY;
                statusText = "Disconnected";
                detailText = "Click network indicator to connect";
        }

        // Основной статус
        font.setColor(statusColor);
        font.getData().setScale(1.8f);
        font.draw(batch, statusText, centerX, centerY);
        font.getData().setScale(1.0f);

        // Детальное сообщение
        if (!detailText.isEmpty()) {
            font.setColor(Color.LIGHT_GRAY);
            font.draw(batch, detailText, centerX, centerY - 35);
        }

        // Ответ сервера
        if (!serverResponse.isEmpty() && connectionState == ConnectionState.CONNECTED) {
            font.setColor(Color.LIGHT_GRAY);
            font.getData().setScale(0.8f);

            String displayResponse = serverResponse.length() > 40 ?
                serverResponse.substring(0, 40) + "..." : serverResponse;

            font.draw(batch, "Server: " + displayResponse, 50, 120);
            font.getData().setScale(1.0f);
        }
    }

    private void drawAttackCoordinates(SpriteBatch batch) {
        font.setColor(Color.ORANGE);
        font.getData().setScale(1.0f);

        float x = MainGame.VIRTUAL_WIDTH - 200;
        float y = 100;

        font.draw(batch, "Attack Coordinates:", x, y);
        font.draw(batch, "X: " + attackX, x + 20, y - 25);
        font.draw(batch, "Y: " + attackY, x + 20, y - 50);

        font.getData().setScale(1.0f);
    }

    private void drawDebugInfo(SpriteBatch batch) {
        font.setColor(Color.LIGHT_GRAY);
        font.getData().setScale(0.6f);

        String debugInfo = "Network Manager Active";
        font.draw(batch, debugInfo, 20, 40);

        font.getData().setScale(1.0f);
    }

    private String getConnectingDots() {
        int dotCount = ((int)connectionTimer % 4);
        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < dotCount; i++) {
            dots.append(".");
        }
        return dots.toString();
    }

    private void drawButtons() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);

        // Кнопка FIND GAME
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        Color findGameColor = findGameButton.isPressed ?
            new Color(0.1f, 0.3f, 0.1f, 0.95f) :
            new Color(0.2f, 0.5f, 0.2f, 0.95f);

        if (connectionState != ConnectionState.CONNECTED) {
            findGameColor = findGameButton.isPressed ?
                new Color(0.3f, 0.3f, 0.3f, 0.95f) :
                new Color(0.4f, 0.4f, 0.4f, 0.95f);
        }

        shapeRenderer.setColor(findGameColor);
        shapeRenderer.rect(findGameButton.x, findGameButton.y,
            findGameButton.width, findGameButton.height);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        Color findGameBorderColor = findGameButton.isPressed ?
            Color.LIME : Color.GREEN;

        if (connectionState != ConnectionState.CONNECTED) {
            findGameBorderColor = findGameButton.isPressed ?
                Color.GRAY : Color.DARK_GRAY;
        }

        shapeRenderer.setColor(findGameBorderColor);
        shapeRenderer.rect(findGameButton.x, findGameButton.y,
            findGameButton.width, findGameButton.height);
        shapeRenderer.end();

        // Кнопка ATTACK
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        Color attackColor = attackButton.isPressed ?
            new Color(0.3f, 0.1f, 0.1f, 0.95f) :
            new Color(0.6f, 0.2f, 0.2f, 0.95f);

        if (connectionState != ConnectionState.CONNECTED) {
            attackColor = attackButton.isPressed ?
                new Color(0.3f, 0.3f, 0.3f, 0.95f) :
                new Color(0.4f, 0.4f, 0.4f, 0.95f);
        }

        shapeRenderer.setColor(attackColor);
        shapeRenderer.rect(attackButton.x, attackButton.y,
            attackButton.width, attackButton.height);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        Color attackBorderColor = attackButton.isPressed ?
            Color.RED : Color.ORANGE;

        if (connectionState != ConnectionState.CONNECTED) {
            attackBorderColor = attackButton.isPressed ?
                Color.GRAY : Color.DARK_GRAY;
        }

        shapeRenderer.setColor(attackBorderColor);
        shapeRenderer.rect(attackButton.x, attackButton.y,
            attackButton.width, attackButton.height);
        shapeRenderer.end();

        // Кнопка BACK
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(backButton.isPressed ?
            new Color(0.3f, 0.1f, 0.1f, 0.95f) :
            new Color(0.5f, 0.2f, 0.2f, 0.95f));
        shapeRenderer.rect(backButton.x, backButton.y,
            backButton.width, backButton.height);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(backButton.isPressed ? Color.RED : Color.ORANGE);
        shapeRenderer.rect(backButton.x, backButton.y,
            backButton.width, backButton.height);
        shapeRenderer.end();

        // Текст кнопок
        batch.begin();

        // Текст кнопки FIND GAME
        Color findGameTextColor = connectionState == ConnectionState.CONNECTED ?
            Color.WHITE : Color.GRAY;
        font.setColor(findGameTextColor);
        font.draw(batch, findGameButton.text,
            findGameButton.x + (findGameButton.width - 100) / 2,
            findGameButton.y + findGameButton.height / 2 + 5);

        // Текст кнопки ATTACK
        Color attackTextColor = connectionState == ConnectionState.CONNECTED ?
            Color.WHITE : Color.GRAY;
        font.setColor(attackTextColor);
        font.draw(batch, attackButton.text,
            attackButton.x + (attackButton.width - 180) / 2,
            attackButton.y + attackButton.height / 2 + 5);

        // Текст кнопки BACK
        font.setColor(Color.WHITE);
        font.draw(batch, backButton.text,
            backButton.x + (backButton.width - 120) / 2,
            backButton.y + backButton.height / 2 + 5);
        batch.end();
    }

    private void drawNetworkIndicator() {
        float actualX = networkIndicator.x + networkIndicator.getOffsetX();
        float actualY = networkIndicator.y + networkIndicator.getOffsetY();
        float actualWidth = networkIndicator.getScaledWidth();
        float actualHeight = networkIndicator.getScaledHeight();
        float radius = actualWidth / 2;
        float centerX = actualX + radius;
        float centerY = actualY + radius;

        // Фон индикатора
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        Color indicatorColor = getIndicatorColor();
        if (networkIndicator.isPressed) {
            indicatorColor = indicatorColor.cpy().mul(0.7f, 0.7f, 0.7f, 1f);
        }

        shapeRenderer.setColor(indicatorColor);
        shapeRenderer.circle(centerX, centerY, radius);
        shapeRenderer.end();

        // Обводка
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(Color.WHITE);
        Gdx.gl.glLineWidth(3);
        shapeRenderer.circle(centerX, centerY, radius);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1);

        // Анимация для состояний подключения/реконнекта
        if (connectionState == ConnectionState.CONNECTING ||
            connectionState == ConnectionState.RECONNECTING) {

            float pulse = 0.7f + 0.3f * (float)Math.sin(connectionTimer * 4);
            float pulseRadius = radius * pulse;

            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            shapeRenderer.setColor(1, 1, 1, 0.3f);
            shapeRenderer.circle(centerX, centerY, pulseRadius);
            shapeRenderer.end();
        }

        // Иконка
        batch.begin();
        Texture icon = getIndicatorIcon();
        if (icon != null) {
            float iconSize = actualWidth * 0.6f;
            float iconX = centerX - iconSize / 2;
            float iconY = centerY - iconSize / 2;

            // Тень
            batch.setColor(0, 0, 0, 0.3f);
            batch.draw(icon, iconX + 2, iconY - 2, iconSize, iconSize);

            // Сама иконка
            batch.setColor(Color.WHITE);
            batch.draw(icon, iconX, iconY, iconSize, iconSize);
        }

        // Мигание при ошибке
        if (connectionState == ConnectionState.ERROR) {
            float errorAlpha = 0.5f + 0.5f * (float)Math.sin(connectionTimer * 8);
            batch.setColor(1, 0, 0, errorAlpha);
            float errorSize = actualWidth * 0.4f;
            float errorX = centerX - errorSize / 2;
            float errorY = centerY - errorSize / 2;

            batch.draw(disconnectedIcon, errorX, errorY, errorSize, errorSize);
        }

        batch.setColor(Color.WHITE);
        batch.end();
    }

    private Color getIndicatorColor() {
        switch (connectionState) {
            case CONNECTING:
                return new Color(1f, 0.8f, 0f, 0.9f);
            case RECONNECTING:
                return new Color(1f, 0.5f, 0f, 0.9f);
            case CONNECTED:
                return new Color(0f, 0.8f, 0f, 0.9f);
            case ERROR:
                return new Color(0.8f, 0f, 0f, 0.9f);
            default:
                return new Color(0.5f, 0.5f, 0.5f, 0.9f);
        }
    }

    private Texture getIndicatorIcon() {
        switch (connectionState) {
            case CONNECTING:
            case RECONNECTING:
                return connectingIcon;
            case CONNECTED:
                return connectedIcon;
            default:
                return disconnectedIcon;
        }
    }

    // Методы для работы с состоянием
    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR,
        RECONNECTING
    }

    private static volatile ConnectionState staticConnectionState = ConnectionState.DISCONNECTED;
    private static volatile String staticStatusMessage = "";
    private static volatile String staticServerResponse = "";

    public static ConnectionState getStaticConnectionState() {
        return staticConnectionState;
    }

    public static void setStaticConnectionState(ConnectionState state) {
        staticConnectionState = state;
    }

    public static String getStaticStatusMessage() {
        return staticStatusMessage;
    }

    public static void setStaticStatusMessage(String message) {
        staticStatusMessage = message;
    }

    public static String getStaticServerResponse() {
        return staticServerResponse;
    }

    public static void setStaticServerResponse(String response) {
        staticServerResponse = response;
    }

    @Override
    public boolean keyDown(int keycode) { return false; }

    @Override
    public boolean keyUp(int keycode) { return false; }

    @Override
    public boolean keyTyped(char character) { return false; }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touchPos);

        if (networkIndicator.contains(touchPos.x, touchPos.y)) {
            networkIndicator.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        if (findGameButton.contains(touchPos.x, touchPos.y) &&
            connectionState == ConnectionState.CONNECTED) {
            findGameButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        if (attackButton.contains(touchPos.x, touchPos.y) &&
            connectionState == ConnectionState.CONNECTED) {
            attackButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        if (backButton.contains(touchPos.x, touchPos.y)) {
            backButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touchPos);

        if (networkIndicator.isPressed) {
            networkIndicator.isPressed = false;
            if (networkIndicator.contains(touchPos.x, touchPos.y)) {
                reconnect();
            }
            return true;
        }

        if (findGameButton.isPressed) {
            findGameButton.isPressed = false;
            if (findGameButton.contains(touchPos.x, touchPos.y) &&
                connectionState == ConnectionState.CONNECTED) {
                findGame();
            }
            return true;
        }

        if (attackButton.isPressed) {
            attackButton.isPressed = false;
            if (attackButton.contains(touchPos.x, touchPos.y) &&
                connectionState == ConnectionState.CONNECTED) {
                sendAttack();
            }
            return true;
        }

        if (backButton.isPressed) {
            backButton.isPressed = false;
            if (backButton.contains(touchPos.x, touchPos.y)) {
                game.setScreenWithTransition(new MainMenuScreen(game));
            }
            return true;
        }

        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer == 0) {
            Vector3 touchPos = new Vector3(screenX, screenY, 0);
            game.getViewport().unproject(touchPos);

            networkIndicator.isHovered = networkIndicator.contains(touchPos.x, touchPos.y);
            findGameButton.isHovered = findGameButton.contains(touchPos.x, touchPos.y);
            attackButton.isHovered = attackButton.contains(touchPos.x, touchPos.y);
            backButton.isHovered = backButton.contains(touchPos.x, touchPos.y);
        }
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        return false;
    }

    @Override
    public boolean scrolled(float amountX, float amountY) {
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        networkIndicator.isPressed = false;
        findGameButton.isPressed = false;
        attackButton.isPressed = false;
        backButton.isPressed = false;
        return false;
    }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height, true);
    }

    @Override
    public void pause() {}

    @Override
    public void resume() {
        Gdx.input.setInputProcessor(this);
    }

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        NetworkManager.shutdown();
    }
}
