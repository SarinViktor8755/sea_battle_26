package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Base64Coder;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.Align;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.SoundManager;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.PreferencesManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class MultiplayerScreen implements Screen, InputProcessor {
    private final MainGame game;
    private SpriteBatch batch;
    private ShapeRenderer shapeRenderer;
    private BitmapFont font;
    private BitmapFont titleFont;

    // Убрал создание дополнительных шрифтов через FreeTypeFontGenerator
    // Используем только существующие шрифты из AssetManager

    // Кнопки
    private SimpleButton backButton;
    private SimpleButton networkIndicator;
    private SimpleButton findGameButton;
    private SimpleButton attackButton;

    // Иконки
    private Texture connectedIcon;
    private Texture connectingIcon;
    private Texture disconnectedIcon;

    // Поле ввода ника
    private TextField nameInputField;
    private String currentPlayerName;
    private boolean nameSentToServer = false;

    // UI Stage
    private Stage uiStage;
    private Skin uiSkin;

    // Текстуры для UI элементов
    private Texture textFieldBackground;
    private Texture textFieldBackgroundFocused;

    // Статус подключения
    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR,
        RECONNECTING
    }

    // Статические поля для управления подключением
    private static volatile ConnectionState staticConnectionState = ConnectionState.DISCONNECTED;
    private static volatile String staticStatusMessage = "";
    private static volatile String staticServerResponse = "";

    // Сетевое подключение
    private static Socket socket;
    private static PrintWriter out;
    private static BufferedReader in;
    private static final ExecutorService connectionExecutor = Executors.newSingleThreadExecutor();
    private static final ExecutorService monitorExecutor = Executors.newSingleThreadExecutor();
    private static Future<?> connectionTask;
    private static Future<?> monitorTask;
    private static final AtomicBoolean isConnecting = new AtomicBoolean(false);
    private static final AtomicBoolean isMonitoring = new AtomicBoolean(false);
    private static final Object connectionLock = new Object();
    private static final AtomicInteger connectionId = new AtomicInteger(0);

    // Локальные копии для рендеринга
    private ConnectionState connectionState = ConnectionState.DISCONNECTED;
    private String statusMessage = "";
    private String serverResponse = "";

    // Данные игрока
    private String playerToken;

    // Координаты для атаки
    private int attackX = 1;
    private int attackY = 10;

    // Конфигурация сервера
    private static final String SERVER_HOST = "127.0.0.1";
    private static final int SERVER_PORT = 442;

    // Таймеры и таймауты
    private float connectionTimer = 0;
    private static final float CONNECTION_ANIMATION_SPEED = 2f;
    private static final int CONNECTION_TIMEOUT = 2000;
    private static final int SOCKET_TIMEOUT = 3000;
    private static final int HEARTBEAT_INTERVAL = 5000;
    private static final int HEARTBEAT_TIMEOUT = 10000;
    private static long lastHeartbeatTime = 0;
    private static long lastActivityTime = 0;
    private static long lastReconnectTime = 0;

    // Константы для UI
    private static final Color INPUT_FIELD_COLOR = new Color(0.15f, 0.15f, 0.25f, 0.95f);
    private static final Color INPUT_FIELD_FOCUSED_COLOR = new Color(0.2f, 0.2f, 0.35f, 0.95f);
    private static final Color INPUT_FIELD_BORDER_COLOR = new Color(0.4f, 0.6f, 1f, 0.8f);
    private static final Color INPUT_FIELD_SHADOW_COLOR = new Color(0f, 0f, 0f, 0.4f);
    private static final Color LABEL_SHADOW_COLOR = new Color(0f, 0f, 0f, 0.5f);

    public MultiplayerScreen(MainGame game) {
        this.game = game;
        this.batch = game.getBatch();
        this.shapeRenderer = new ShapeRenderer();

        // Получаем ресурсы
        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        // Увеличиваем размер шрифтов
//        if (font != null) {
//            font.getData().setScale(1.3f); // Увеличиваем на 30%
//        }
//        if (titleFont != null) {
//            titleFont.getData().setScale(2.2f); // Увеличиваем более чем в 2 раза
//        }

        // Создаем текстуры для поля ввода
        createTextFieldTextures();

        // Иконки
        this.connectedIcon = assets.getTexture(AssetManager.CONNECT);
        this.disconnectedIcon = assets.getTexture(AssetManager.MUTE);
        this.connectingIcon = assets.getTexture(AssetManager.WATER);

        // Инициализация UI
        initUI();

        // Данные игрока
        this.currentPlayerName = PreferencesManager.getPlayerName();
        if (this.currentPlayerName == null || this.currentPlayerName.isEmpty()) {
            this.currentPlayerName = "Player" + (int)(Math.random() * 1000);
            PreferencesManager.savePlayerName(this.currentPlayerName);
        }
        this.playerToken = generatePlayerToken();

        // Создаем кнопки
        createButtons();

        // Синхронизируем состояние
        syncState();

        System.out.println("MultiplayerScreen created. Player: " + currentPlayerName);
    }

    private void createTextFieldTextures() {
        int width = 400;
        int height = 70; // Увеличили высоту

        // Текстура для обычного состояния
        Pixmap pixmap = new Pixmap(width, height, Pixmap.Format.RGBA8888);

        // Рисуем фон с закругленными углами
        pixmap.setColor(INPUT_FIELD_COLOR);
        pixmap.fillRectangle(8, 0, width - 16, height);
        pixmap.fillRectangle(0, 8, width, height - 16);
        pixmap.fillCircle(8, 8, 8);
        pixmap.fillCircle(width - 8, 8, 8);
        pixmap.fillCircle(8, height - 8, 8);
        pixmap.fillCircle(width - 8, height - 8, 8);

        // Обводка
        pixmap.setColor(INPUT_FIELD_BORDER_COLOR);
        for (int i = 0; i < 3; i++) {
            pixmap.drawRectangle(i, i, width - 2*i, height - 2*i);
        }

        textFieldBackground = new Texture(pixmap);

        // Текстура для состояния фокуса
        pixmap.setColor(INPUT_FIELD_FOCUSED_COLOR);
        pixmap.fillRectangle(8, 0, width - 16, height);
        pixmap.fillRectangle(0, 8, width, height - 16);
        pixmap.fillCircle(8, 8, 8);
        pixmap.fillCircle(width - 8, 8, 8);
        pixmap.fillCircle(8, height - 8, 8);
        pixmap.fillCircle(width - 8, height - 8, 8);

        // Яркая обводка для фокуса
        pixmap.setColor(new Color(0.6f, 0.8f, 1f, 1f));
        for (int i = 0; i < 4; i++) {
            pixmap.drawRectangle(i, i, width - 2*i, height - 2*i);
        }

        textFieldBackgroundFocused = new Texture(pixmap);
        pixmap.dispose();
    }

    private void initUI() {
        uiStage = new Stage();
        uiSkin = new Skin();

        // Создаем стиль для TextField - используем увеличенный шрифт
        TextField.TextFieldStyle textFieldStyle = new TextField.TextFieldStyle();
        textFieldStyle.font = font; // Используем увеличенный шрифт
        textFieldStyle.fontColor = Color.WHITE;
        textFieldStyle.cursor = createCursor();
        textFieldStyle.selection = createSelection();
        textFieldStyle.background = new com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable(
            new NinePatch(textFieldBackground, 12, 12, 12, 12)
        );
        textFieldStyle.focusedBackground = new com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable(
            new NinePatch(textFieldBackgroundFocused, 12, 12, 12, 12)
        );

        uiSkin.add("default", textFieldStyle);
    }

    private com.badlogic.gdx.scenes.scene2d.utils.Drawable createCursor() {
        Pixmap cursorPixmap = new Pixmap(4, (int)(font.getLineHeight() * 1.2f), Pixmap.Format.RGBA8888);
        cursorPixmap.setColor(new Color(1f, 1f, 1f, 0.8f));
        cursorPixmap.fill();
        com.badlogic.gdx.scenes.scene2d.utils.Drawable cursor =
            new com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable(
                new com.badlogic.gdx.graphics.g2d.Sprite(new Texture(cursorPixmap)));
        cursorPixmap.dispose();
        return cursor;
    }

    private com.badlogic.gdx.scenes.scene2d.utils.Drawable createSelection() {
        Pixmap selectionPixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        selectionPixmap.setColor(new Color(0.3f, 0.5f, 0.8f, 0.5f));
        selectionPixmap.fill();
        com.badlogic.gdx.scenes.scene2d.utils.Drawable selection =
            new com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable(
                new com.badlogic.gdx.graphics.g2d.Sprite(new Texture(selectionPixmap)));
        selectionPixmap.dispose();
        return selection;
    }

    private void createButtons() {
        float buttonWidth = MainGame.VIRTUAL_WIDTH * 0.85f; // Немного шире
        float buttonHeight = 70; // Увеличили высоту кнопок
        float buttonSpacing = 30; // Увеличили отступы

        // Создаем поле ввода ника
        createNameInputField(buttonWidth, buttonHeight);

        // Индикатор сети
        float indicatorSize = 80; // Увеличили размер индикатора
        float margin = 50; // Увеличили отступы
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
            80, // Увеличили отступ снизу
            buttonWidth, buttonHeight, "BACK TO MENU"
        );
    }

    private void createNameInputField(float buttonWidth, float buttonHeight) {
        float centerX = MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2;
        float centerY = MainGame.VIRTUAL_HEIGHT / 2 + 150; // Подняли выше

        nameInputField = new TextField(currentPlayerName, uiSkin, "default");
        nameInputField.setPosition(centerX, centerY);
        nameInputField.setSize(buttonWidth, buttonHeight);
        nameInputField.setMaxLength(20);
        nameInputField.setMessageText("Enter your nickname...");
        nameInputField.setAlignment(Align.center);

        // Обработчик изменений
        nameInputField.setTextFieldListener(new TextField.TextFieldListener() {
            @Override
            public void keyTyped(TextField textField, char key) {
                // При нажатии Enter или при потере фокуса сохраняем имя
                if (key == '\n' || key == '\r') {
                    saveAndSendPlayerName();
                    Gdx.input.setOnscreenKeyboardVisible(false);
                }
            }
        });

        // Фильтр для символов
        nameInputField.setTextFieldFilter(new TextField.TextFieldFilter() {
            @Override
            public boolean acceptChar(TextField textField, char c) {
                // Разрешаем буквы, цифры и некоторые символы
                return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ' ' || c == '.';
            }
        });

        uiStage.addActor(nameInputField);
    }

    private void saveAndSendPlayerName() {
        String newName = nameInputField.getText().trim();
        if (newName.isEmpty()) {
            newName = "Player" + (int)(Math.random() * 1000);
            nameInputField.setText(newName);
        }

        if (!newName.equals(currentPlayerName)) {
            currentPlayerName = newName;
            PreferencesManager.savePlayerName(currentPlayerName);
            nameSentToServer = false;

            // Отправляем имя на сервер если подключены
            if (connectionState == ConnectionState.CONNECTED) {
                sendPlayerNameToServer();
            }

            System.out.println("Player name updated: " + currentPlayerName);
        }
    }

    private void sendPlayerNameToServer() {
        if (connectionState != ConnectionState.CONNECTED || nameSentToServer) {
            return;
        }

        System.out.println("Sending player name to server: " + currentPlayerName);

        connectionExecutor.submit(() -> {
            try {
                String encodedName = Base64Coder.encodeString(currentPlayerName);
                String encodedToken = Base64Coder.encodeString(playerToken);

                String message = String.format("UPDATE_NAME:%s|TOKEN:%s",
                    encodedName, encodedToken);

                System.out.println("Sending name update: " + message);

                if (out != null && !out.checkError()) {
                    out.println(message);
                    out.flush();

                    if (!out.checkError()) {
                        nameSentToServer = true;
                        System.out.println("✅ Player name sent to server successfully");

                        Gdx.app.postRunnable(() -> {
                            staticStatusMessage = "Name updated!";
                            staticServerResponse = "Welcome, " + currentPlayerName + "!";
                        });
                    } else {
                        throw new IOException("Failed to send name update");
                    }
                }
            } catch (Exception e) {
                System.err.println("Error sending player name: " + e.getMessage());
                nameSentToServer = false;
            }
        });
    }

    private String generatePlayerToken() {
        String savedToken = Gdx.app.getPreferences("sea_battle_prefs").getString("player_token", "");
        if (savedToken.isEmpty()) {
            savedToken = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            Gdx.app.getPreferences("sea_battle_prefs").putString("player_token", savedToken).flush();
        }
        return savedToken;
    }

    private void syncState() {
        connectionState = staticConnectionState;
        statusMessage = staticStatusMessage;
        serverResponse = staticServerResponse;
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        SoundManager.playBackgroundMusic();

        // Запускаем подключение если не подключены
        if (staticConnectionState == ConnectionState.DISCONNECTED ||
            staticConnectionState == ConnectionState.ERROR) {
            startConnection();
        }
    }

    private void startConnection() {
        synchronized (connectionLock) {
            if (isConnecting.get()) {
                System.out.println("Already connecting, skipping...");
                return;
            }

            System.out.println("=== Starting connection attempt ===");
            isConnecting.set(true);
            updateStaticState(ConnectionState.CONNECTING, "Connecting to server...");

            // Отменяем предыдущие задачи
            cancelConnectionTask();

            // Создаем новую задачу подключения
            connectionTask = connectionExecutor.submit(this::performConnection);
        }
    }

    private void performConnection() {
        int currentConnectionId = connectionId.incrementAndGet();
        System.out.println("Connection attempt #" + currentConnectionId);

        try {
            // 1. Проверяем доступность сервера (быстрая проверка)
            if (!isServerAvailable()) {
                throw new IOException("Server is not available");
            }

            // 2. Создаем и настраиваем сокет
            socket = new Socket();
            socket.setSoTimeout(SOCKET_TIMEOUT);

            // 3. Подключаемся с таймаутом
            InetSocketAddress address = new InetSocketAddress(SERVER_HOST, SERVER_PORT);
            socket.connect(address, CONNECTION_TIMEOUT);

            System.out.println("Socket connected, setting up streams...");

            // 4. Настраиваем потоки
            out = new PrintWriter(socket.getOutputStream(), true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            // 5. Отправляем информацию об игроке
            sendPlayerInfo();

            // 6. Читаем ответ с таймаутом
            String response = readWithTimeout(5000);

            if (response != null) {
                System.out.println("Server response: " + response);
                Gdx.app.postRunnable(() -> {
                    staticServerResponse = response;
                    updateStaticState(ConnectionState.CONNECTED, "Connected!");
                    lastActivityTime = System.currentTimeMillis();

                    // Отправляем имя игрока после подключения
                    nameSentToServer = false;
                    sendPlayerNameToServer();

                    // Запускаем мониторинг
                    startConnectionMonitor(currentConnectionId);
                });
            } else {
                throw new IOException("No response from server (timeout)");
            }

        } catch (IOException e) {
            System.err.println("Connection failed: " + e.getMessage());
            Gdx.app.postRunnable(() -> {
                updateStaticState(ConnectionState.ERROR, "Connection failed");
                scheduleReconnection();
            });
        } catch (Exception e) {
            System.err.println("Unexpected error: " + e.getMessage());
            Gdx.app.postRunnable(() -> {
                updateStaticState(ConnectionState.ERROR, "Unexpected error");
                scheduleReconnection();
            });
        } finally {
            isConnecting.set(false);
            System.out.println("Connection attempt #" + currentConnectionId + " finished");
        }
    }

    private boolean isServerAvailable() {
        Socket testSocket = null;
        try {
            testSocket = new Socket();
            InetSocketAddress address = new InetSocketAddress(SERVER_HOST, SERVER_PORT);
            testSocket.connect(address, 1000);
            return true;
        } catch (IOException e) {
            System.out.println("Server check failed: " + e.getMessage());
            return false;
        } finally {
            if (testSocket != null) {
                try {
                    testSocket.close();
                } catch (IOException e) {
                    // Игнорируем
                }
            }
        }
    }

    private String readWithTimeout(int timeoutMs) throws IOException {
        long startTime = System.currentTimeMillis();

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            if (in != null && in.ready()) {
                return in.readLine();
            }

            // Проверяем, не закрыт ли сокет
            if (socket == null || socket.isClosed() || !socket.isConnected()) {
                throw new IOException("Socket closed while reading");
            }

            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Read interrupted");
            }
        }

        return null;
    }

    private void sendPlayerInfo() throws IOException {
        if (out != null && socket != null && socket.isConnected() && !socket.isClosed()) {
            String encodedName = Base64Coder.encodeString(currentPlayerName);
            String encodedToken = Base64Coder.encodeString(playerToken);

            String message = String.format("NAME:%s|TOKEN:%s|VERSION:1.0",
                encodedName, encodedToken);

            System.out.println("Sending: " + message);
            out.println(message);

            // Проверяем, не было ли ошибки при отправке
            if (out.checkError()) {
                throw new IOException("Failed to send data");
            }
        } else {
            throw new IOException("Cannot send - connection not ready");
        }
    }

    private void startConnectionMonitor(int expectedConnectionId) {
        synchronized (connectionLock) {
            if (isMonitoring.get()) {
                System.out.println("Monitor already running, stopping...");
                cancelMonitorTask();
            }

            isMonitoring.set(true);
            monitorTask = monitorExecutor.submit(() -> {
                monitorConnection(expectedConnectionId);
            });

            System.out.println("Monitor started for connection #" + expectedConnectionId);
        }
    }

    private void monitorConnection(int expectedConnectionId) {
        System.out.println("=== Starting monitor for connection #" + expectedConnectionId + " ===");

        try {
            while (isMonitoring.get() &&
                expectedConnectionId == connectionId.get() &&
                staticConnectionState == ConnectionState.CONNECTED) {

                // 1. Проверяем базовую доступность соединения
                if (!isConnectionAlive()) {
                    System.out.println("Connection #" + expectedConnectionId + " is dead");
                    handleConnectionLost();
                    break;
                }

                // 2. Проверяем heartbeat таймаут
                long timeSinceActivity = System.currentTimeMillis() - lastActivityTime;
                if (timeSinceActivity > HEARTBEAT_TIMEOUT) {
                    System.out.println("Heartbeat timeout: " + timeSinceActivity + "ms");
                    handleConnectionLost();
                    break;
                }

                // 3. Отправляем heartbeat если нужно
                sendHeartbeatIfNeeded();

                // 4. Пытаемся прочитать данные
                readAvailableData();

                // 5. Короткая пауза
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            System.out.println("Monitor interrupted");
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            System.err.println("Monitor error: " + e.getMessage());
            handleConnectionLost();
        } finally {
            isMonitoring.set(false);
            System.out.println("=== Monitor for connection #" + expectedConnectionId + " stopped ===");
        }
    }

    private boolean isConnectionAlive() {
        if (socket == null || socket.isClosed() || !socket.isConnected()) {
            return false;
        }

        // Быстрая проверка через socket.isConnected()
        if (!socket.isConnected()) {
            return false;
        }

        // Дополнительная проверка через socket.getInputStream().available()
        try {
            socket.getInputStream().available();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void sendHeartbeatIfNeeded() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastHeartbeatTime > HEARTBEAT_INTERVAL) {
            if (out != null && !out.checkError()) {
                try {
                    out.println("ping");
                    out.flush();
                    lastHeartbeatTime = currentTime;

                    if (out.checkError()) {
                        System.out.println("Heartbeat send failed");
                        handleConnectionLost();
                    } else {
                        System.out.println("Heartbeat sent");
                    }
                } catch (Exception e) {
                    System.err.println("Failed to send heartbeat: " + e.getMessage());
                    handleConnectionLost();
                }
            }
        }
    }

    private void readAvailableData() {
        try {
            if (in != null && in.ready()) {
                String response = in.readLine();
                if (response != null) {
                    lastActivityTime = System.currentTimeMillis();

                    if (response.equals("pong")) {
                        System.out.println("Heartbeat received");
                    } else {
                        final String finalResponse = response;
                        Gdx.app.postRunnable(() -> {
                            staticServerResponse = finalResponse;
                            System.out.println("Server: " + finalResponse);
                        });
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Read error: " + e.getMessage());
            handleConnectionLost();
        }
    }

    private void handleConnectionLost() {
        System.out.println("=== Connection lost detected ===");

        Gdx.app.postRunnable(() -> {
            if (staticConnectionState == ConnectionState.CONNECTED) {
                updateStaticState(ConnectionState.ERROR, "Connection lost");
                scheduleReconnection();
            }
        });
    }

    private void scheduleReconnection() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastReconnectTime < 3000) {
            // Слишком быстро после предыдущей попытки
            System.out.println("Too soon for reconnection, waiting...");
            return;
        }

        lastReconnectTime = currentTime;

        System.out.println("Scheduling reconnection in 3 seconds...");
        updateStaticState(ConnectionState.RECONNECTING, "Reconnecting in 3s...");

        // Асинхронная задача для реконнекта
        connectionExecutor.submit(() -> {
            try {
                Thread.sleep(3000);

                Gdx.app.postRunnable(() -> {
                    if (staticConnectionState == ConnectionState.RECONNECTING ||
                        staticConnectionState == ConnectionState.ERROR) {
                        startConnection();
                    }
                });

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void cancelConnectionTask() {
        if (connectionTask != null && !connectionTask.isDone()) {
            connectionTask.cancel(true);
            System.out.println("Connection task cancelled");
        }
    }

    private void cancelMonitorTask() {
        if (monitorTask != null && !monitorTask.isDone()) {
            monitorTask.cancel(true);
            System.out.println("Monitor task cancelled");
        }
        isMonitoring.set(false);
    }

    private void closeConnection() {
        System.out.println("Closing connection...");

        try {
            if (out != null) {
                out.close();
                out = null;
            }
            if (in != null) {
                in.close();
                in = null;
            }
            if (socket != null) {
                socket.close();
                socket = null;
            }
        } catch (IOException e) {
            System.err.println("Error closing connection: " + e.getMessage());
        }
    }

    private void disconnect() {
        synchronized (connectionLock) {
            System.out.println("=== Manual disconnect ===");

            updateStaticState(ConnectionState.DISCONNECTED, "Disconnected");
            staticServerResponse = "";

            cancelConnectionTask();
            cancelMonitorTask();
            closeConnection();

            isConnecting.set(false);
        }
    }

    private void reconnect() {
        synchronized (connectionLock) {
            if (isConnecting.get()) {
                System.out.println("Already connecting, skipping manual reconnect");
                return;
            }

            System.out.println("=== Manual reconnection requested ===");
            disconnect();
            startConnection();
        }
    }

    private void findGame() {
        if (connectionState != ConnectionState.CONNECTED) {
            System.out.println("Cannot find game - not connected to server");

            // Обновляем статус
            Gdx.app.postRunnable(() -> {
                staticStatusMessage = "Connect to server first!";
                staticServerResponse = "Please establish connection first";
            });
            return;
        }

        System.out.println("=== Searching for game ===");
        Gdx.app.postRunnable(() -> {
            staticStatusMessage = "Searching for opponents...";
            staticServerResponse = "Looking for available players";
        });

        connectionExecutor.submit(() -> {
            try {
                if (out != null && !out.checkError()) {
                    out.println("FIND_GAME");
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send FIND_GAME request");
                    }

                    System.out.println("FIND_GAME request sent");

                    String response = readWithTimeout(10000);

                    Gdx.app.postRunnable(() -> {
                        if (response != null) {
                            staticServerResponse = "Game search: " + response;
                            System.out.println("Server response to FIND_GAME: " + response);

                            if (response.startsWith("MATCH_FOUND")) {
                                staticStatusMessage = "Game found! Starting...";
                            } else if (response.startsWith("WAITING")) {
                                staticStatusMessage = "Waiting for opponent...";
                            }
                        } else {
                            staticServerResponse = "No response to FIND_GAME request";
                            staticStatusMessage = "Search timed out";
                        }
                    });
                }
            } catch (Exception e) {
                System.err.println("Error finding game: " + e.getMessage());
                Gdx.app.postRunnable(() -> {
                    staticStatusMessage = "Search failed";
                    staticServerResponse = "Error: " + e.getMessage();
                });
            }
        });
    }

    private void sendAttack() {
        if (connectionState != ConnectionState.CONNECTED) {
            System.out.println("Cannot send attack - not connected to server");

            Gdx.app.postRunnable(() -> {
                staticStatusMessage = "Connect to server first!";
                staticServerResponse = "Please establish connection first";
            });
            return;
        }

        System.out.println("=== Sending attack ===");
        Gdx.app.postRunnable(() -> {
            staticStatusMessage = "Sending attack...";
            staticServerResponse = "Attack coordinates: X:" + attackX + " Y:" + attackY;
        });

        connectionExecutor.submit(() -> {
            try {
                String attackCommand = String.format("ATTACK:X:%d:Y:%d", attackX, attackY);

                /// System.out.println("Sending attack command: " + attackCommand);

                if (out != null && !out.checkError()) {
                    out.println(attackCommand);
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send ATTACK command");
                    }

                    System.out.println("✅ ATTACK command sent successfully");

                    String response = readWithTimeout(5000);
                }
            } catch (Exception e) {
                System.err.println("Error sending attack: " + e.getMessage());
                e.printStackTrace();

                Gdx.app.postRunnable(() -> {
                    staticStatusMessage = "Attack failed";
                    staticServerResponse = "Error: " + e.getMessage();
                });
            }
        });
    }

    private static void updateStaticState(ConnectionState state, String message) {
        staticConnectionState = state;
        staticStatusMessage = message;
        System.out.println("State: " + state + " - " + message);
    }

    @Override
    public void render(float delta) {
        // Синхронизируем состояние
        syncState();

        // Обновляем таймер анимации
        connectionTimer += delta * CONNECTION_ANIMATION_SPEED;

        // Обновляем UI stage
        uiStage.act(delta);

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

        // Заголовок с тенью
        drawTextWithShadow(titleFont, "MULTIPLAYER",
            MainGame.VIRTUAL_WIDTH / 2 - 220,
            MainGame.VIRTUAL_HEIGHT - 140,
            Color.CYAN, 4);

        // Подпись для поля ввода
        drawTextWithShadow(font, "YOUR NICKNAME:",
            MainGame.VIRTUAL_WIDTH / 2 - 140,
            MainGame.VIRTUAL_HEIGHT - 210,
            Color.YELLOW, 3);

        // Текущий ник (под полем ввода)
        String displayName = nameInputField.getText().isEmpty() ?
            currentPlayerName : nameInputField.getText();
        drawTextWithShadow(font, displayName,
            MainGame.VIRTUAL_WIDTH / 2 - 120,
            MainGame.VIRTUAL_HEIGHT - 250,
            new Color(0.8f, 1f, 0.8f, 1f), 3);

        // Статус подключения
        drawConnectionStatus(batch);

        // Координаты атаки
        drawAttackCoordinates(batch);

        batch.end();

        // Кнопки и индикатор
        drawButtons();
        drawNetworkIndicator();

        // Рисуем UI stage (поле ввода)
        uiStage.draw();

        // Частицы
        AshParticleSystem.update(delta);
    }

    private void drawTextWithShadow(BitmapFont font, String text, float x, float y, Color color, int shadowOffset) {
        // Тень
        font.setColor(LABEL_SHADOW_COLOR);
        font.draw(batch, text, x + shadowOffset, y - shadowOffset);

        // Основной текст
        font.setColor(color);
        font.draw(batch, text, x, y);

        font.setColor(Color.WHITE);
    }

    private void drawConnectionStatus(SpriteBatch batch) {
        float centerX = MainGame.VIRTUAL_WIDTH / 2 - 140;
        float centerY = MainGame.VIRTUAL_HEIGHT / 2 + 40;

        // Цвет и текст статуса
        Color statusColor;
        String statusText;
        String detailText = "";

        switch (connectionState) {
            case CONNECTING:
                statusColor = Color.YELLOW;
                statusText = "CONNECTING" + getConnectingDots();
                detailText = "Checking server availability...";
                break;
            case RECONNECTING:
                statusColor = Color.ORANGE;
                statusText = "RECONNECTING" + getConnectingDots();
                detailText = "Waiting before retry...";
                break;
            case CONNECTED:
                statusColor = Color.GREEN;
                statusText = "CONNECTED ✓";

                long inactiveTime = System.currentTimeMillis() - lastActivityTime;
                if (inactiveTime > 5000) {
                    detailText = "Idle for " + (inactiveTime / 1000) + "s";
                } else {
                    detailText = "Active";
                }
                break;
            case ERROR:
                statusColor = Color.RED;
                statusText = "ERROR!";
                detailText = statusMessage;
                break;
            case DISCONNECTED:
            default:
                statusColor = Color.GRAY;
                statusText = "DISCONNECTED";
                detailText = "Click network indicator to connect";
        }

        // Основной статус с тенью
        font.setColor(statusColor);
        font.getData().setScale(1.5f);
        drawTextWithShadow(font, statusText, centerX, centerY, statusColor, 3);
        font.getData().setScale(1.3f); // Возвращаем к нормальному размеру

        // Детальное сообщение
        if (!detailText.isEmpty()) {
            font.setColor(Color.LIGHT_GRAY);
            font.getData().setScale(1.1f);
            drawTextWithShadow(font, detailText, centerX, centerY - 50, Color.LIGHT_GRAY, 2);
            font.getData().setScale(1.3f); // Возвращаем к нормальному размеру
        }

        // Ответ сервера
        if (!serverResponse.isEmpty() && connectionState == ConnectionState.CONNECTED) {
            font.setColor(new Color(0.8f, 0.9f, 1f, 1f));
            font.getData().setScale(1.0f);

            String displayResponse = serverResponse.length() > 40 ?
                serverResponse.substring(0, 40) + "..." : serverResponse;

            drawTextWithShadow(font, "Server: " + displayResponse, 70, 160,
                new Color(0.8f, 0.9f, 1f, 1f), 2);
            font.getData().setScale(1.3f); // Возвращаем к нормальному размеру
        }
    }

    private void drawAttackCoordinates(SpriteBatch batch) {
        font.setColor(Color.ORANGE);
        font.getData().setScale(1.2f);

        float x = MainGame.VIRTUAL_WIDTH - 240;
        float y = 140;

        drawTextWithShadow(font, "Attack Coordinates:", x, y, Color.ORANGE, 2);
        drawTextWithShadow(font, "X: " + attackX, x + 30, y - 40, new Color(1f, 0.7f, 0.3f, 1f), 2);
        drawTextWithShadow(font, "Y: " + attackY, x + 30, y - 80, new Color(1f, 0.7f, 0.3f, 1f), 2);

        font.getData().setScale(1.3f); // Возвращаем к нормальному размеру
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

        // Рисуем тени для кнопок
        drawButtonShadows();

        // Кнопка FIND GAME
        drawEnhancedButton(findGameButton,
            connectionState == ConnectionState.CONNECTED ?
                new Color(0.2f, 0.5f, 0.2f, 0.95f) :
                new Color(0.4f, 0.4f, 0.4f, 0.95f),
            connectionState == ConnectionState.CONNECTED);

        // Кнопка ATTACK
        drawEnhancedButton(attackButton,
            connectionState == ConnectionState.CONNECTED ?
                new Color(0.6f, 0.2f, 0.2f, 0.95f) :
                new Color(0.4f, 0.4f, 0.4f, 0.95f),
            connectionState == ConnectionState.CONNECTED);

        // Кнопка BACK
        drawEnhancedButton(backButton,
            new Color(0.5f, 0.2f, 0.2f, 0.95f),
            true);

        // Текст кнопок
        batch.begin();
        font.getData().setScale(1.4f); // Увеличиваем шрифт для кнопок

        // Текст кнопки FIND GAME
        Color findGameTextColor = connectionState == ConnectionState.CONNECTED ?
            Color.WHITE : Color.GRAY;
        font.setColor(Color.BLACK);
        font.draw(batch, findGameButton.text,
            findGameButton.x + (findGameButton.width - 150) / 2 + 2,
            findGameButton.y + findGameButton.height / 2 + 8 - 2);

        font.setColor(findGameTextColor);
        font.draw(batch, findGameButton.text,
            findGameButton.x + (findGameButton.width - 150) / 2,
            findGameButton.y + findGameButton.height / 2 + 8);

        // Текст кнопки ATTACK
        Color attackTextColor = connectionState == ConnectionState.CONNECTED ?
            Color.WHITE : Color.GRAY;
        font.setColor(Color.BLACK);
        font.draw(batch, attackButton.text,
            attackButton.x + (attackButton.width - 240) / 2 + 2,
            attackButton.y + attackButton.height / 2 + 8 - 2);

        font.setColor(attackTextColor);
        font.draw(batch, attackButton.text,
            attackButton.x + (attackButton.width - 240) / 2,
            attackButton.y + attackButton.height / 2 + 8);

        // Текст кнопки BACK
        font.setColor(Color.BLACK);
        font.draw(batch, backButton.text,
            backButton.x + (backButton.width - 170) / 2 + 2,
            backButton.y + backButton.height / 2 + 8 - 2);

        font.setColor(Color.WHITE);
        font.draw(batch, backButton.text,
            backButton.x + (backButton.width - 170) / 2,
            backButton.y + backButton.height / 2 + 8);

        font.getData().setScale(1.3f); // Возвращаем к нормальному размеру
        batch.end();
    }

    private void drawButtonShadows() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(new Color(0, 0, 0, 0.4f));

        // Тени для всех кнопок
        shapeRenderer.rect(findGameButton.x + 6, findGameButton.y - 6,
            findGameButton.width, findGameButton.height);
        shapeRenderer.rect(attackButton.x + 6, attackButton.y - 6,
            attackButton.width, attackButton.height);
        shapeRenderer.rect(backButton.x + 6, backButton.y - 6,
            backButton.width, backButton.height);

        shapeRenderer.end();
    }

    private void drawEnhancedButton(SimpleButton button, Color baseColor, boolean enabled) {
        float actualX = button.x;
        float actualY = button.y;
        float actualWidth = button.width;
        float actualHeight = button.height;

        // Основной фон
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        Color buttonColor = button.isPressed ?
            baseColor.cpy().mul(0.7f, 0.7f, 0.7f, 1f) :
            (button.isHovered && enabled ?
                baseColor.cpy().mul(1.1f, 1.1f, 1.1f, 1f) :
                baseColor);

        shapeRenderer.setColor(buttonColor);

        // Закругленные углы
        float radius = 20f; // Увеличили радиус скругления
        shapeRenderer.rect(actualX + radius, actualY, actualWidth - 2 * radius, actualHeight);
        shapeRenderer.rect(actualX, actualY + radius, actualWidth, actualHeight - 2 * radius);
        shapeRenderer.circle(actualX + radius, actualY + radius, radius);
        shapeRenderer.circle(actualX + actualWidth - radius, actualY + radius, radius);
        shapeRenderer.circle(actualX + radius, actualY + actualHeight - radius, radius);
        shapeRenderer.circle(actualX + actualWidth - radius, actualY + actualHeight - radius, radius);
        shapeRenderer.end();

        // Обводка
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        Gdx.gl.glLineWidth(4); // Увеличили толщину обводки

        Color borderColor = button.isPressed ?
            new Color(1f, 1f, 1f, 0.9f) :
            (button.isHovered && enabled ?
                new Color(1f, 1f, 0.8f, 0.9f) :
                new Color(0.9f, 0.9f, 0.9f, 0.7f));

        shapeRenderer.setColor(borderColor);
        shapeRenderer.rect(actualX, actualY, actualWidth, actualHeight);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1);

        // Внутреннее свечение при наведении
        if (button.isHovered && enabled && !button.isPressed) {
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            shapeRenderer.setColor(new Color(1, 1, 1, 0.3f));
            shapeRenderer.rect(actualX + 3, actualY + 3, actualWidth - 6, actualHeight - 6);
            shapeRenderer.end();
        }
    }

    private void drawNetworkIndicator() {
        float actualX = networkIndicator.x + networkIndicator.getOffsetX();
        float actualY = networkIndicator.y + networkIndicator.getOffsetY();
        float actualWidth = networkIndicator.getScaledWidth();
        float actualHeight = networkIndicator.getScaledHeight();
        float radius = actualWidth / 2;
        float centerX = actualX + radius;
        float centerY = actualY + radius;

        // Тень индикатора
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(new Color(0, 0, 0, 0.4f));
        shapeRenderer.circle(centerX + 4, centerY - 4, radius);
        shapeRenderer.end();

        // Фон индикатора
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
        Gdx.gl.glLineWidth(5);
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
            float iconSize = actualWidth * 0.65f;
            float iconX = centerX - iconSize / 2;
            float iconY = centerY - iconSize / 2;

            // Тень иконки
            batch.setColor(0, 0, 0, 0.5f);
            batch.draw(icon, iconX + 3, iconY - 3, iconSize, iconSize);

            // Сама иконка
            batch.setColor(Color.WHITE);
            batch.draw(icon, iconX, iconY, iconSize, iconSize);
        }

        // Мигание при ошибке
        if (connectionState == ConnectionState.ERROR) {
            float errorAlpha = 0.5f + 0.5f * (float)Math.sin(connectionTimer * 8);
            batch.setColor(1, 0.3f, 0.3f, errorAlpha);
            float errorSize = actualWidth * 0.45f;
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

    @Override
    public boolean keyDown(int keycode) {
        return uiStage.keyDown(keycode);
    }

    @Override
    public boolean keyUp(int keycode) {
        return uiStage.keyUp(keycode);
    }

    @Override
    public boolean keyTyped(char character) {
        return uiStage.keyTyped(character);
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touchPos);

        // Сначала проверяем поле ввода
        if (isTouchInNameInputField(touchPos.x, touchPos.y)) {
            return uiStage.touchDown(screenX, screenY, pointer, button);
        }

        // Затем проверяем остальные кнопки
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

    private boolean isTouchInNameInputField(float touchX, float touchY) {
        float fieldX = nameInputField.getX();
        float fieldY = nameInputField.getY();
        float fieldWidth = nameInputField.getWidth();
        float fieldHeight = nameInputField.getHeight();

        return touchX >= fieldX && touchX <= fieldX + fieldWidth &&
            touchY >= fieldY && touchY <= fieldY + fieldHeight;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(touchPos);

        // Проверяем поле ввода (отправка имени при потере фокуса)
        if (nameInputField.hasKeyboardFocus()) {
            saveAndSendPlayerName();
        }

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
                game.setScreen(new MainMenuScreen(game));
            }
            return true;
        }

        return uiStage.touchUp(screenX, screenY, pointer, button);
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

            uiStage.touchDragged(screenX, screenY, pointer);
        }
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        return uiStage.mouseMoved(screenX, screenY);
    }

    @Override
    public boolean scrolled(float amountX, float amountY) {
        return uiStage.scrolled(amountX, amountY);
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        networkIndicator.isPressed = false;
        findGameButton.isPressed = false;
        attackButton.isPressed = false;
        backButton.isPressed = false;
        return uiStage.touchCancelled(screenX, screenY, pointer, button);
    }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height, true);
        uiStage.getViewport().update(width, height, true);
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
        saveAndSendPlayerName();
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        if (uiStage != null) {
            uiStage.dispose();
        }
        if (uiSkin != null) {
            uiSkin.dispose();
        }
        if (textFieldBackground != null) {
            textFieldBackground.dispose();
        }
        if (textFieldBackgroundFocused != null) {
            textFieldBackgroundFocused.dispose();
        }
    }

    public static void shutdown() {
        synchronized (connectionLock) {
            System.out.println("=== Shutting down multiplayer ===");

            updateStaticState(ConnectionState.DISCONNECTED, "Shutdown");

            if (connectionTask != null && !connectionTask.isDone()) {
                connectionTask.cancel(true);
            }
            if (monitorTask != null && !monitorTask.isDone()) {
                monitorTask.cancel(true);
            }

            closeConnectionStatic();

            if (connectionExecutor != null) {
                connectionExecutor.shutdownNow();
            }
            if (monitorExecutor != null) {
                monitorExecutor.shutdownNow();
            }

            isConnecting.set(false);
            isMonitoring.set(false);
            connectionId.set(0);
        }
    }

    private static void closeConnectionStatic() {
        System.out.println("Static: Closing connection...");

        try {
            if (out != null) {
                out.close();
                out = null;
            }
            if (in != null) {
                in.close();
                in = null;
            }
            if (socket != null) {
                socket.close();
                socket = null;
            }
        } catch (IOException e) {
            System.err.println("Error closing connection: " + e.getMessage());
        }
    }
}
