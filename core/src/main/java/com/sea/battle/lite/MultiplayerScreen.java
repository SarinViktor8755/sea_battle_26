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
import com.badlogic.gdx.utils.Base64Coder;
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

    // Кнопки
    private SimpleButton backButton;
    private SimpleButton networkIndicator;
    private SimpleButton findGameButton;
    private SimpleButton attackButton; // Новая кнопка атаки

    // Иконки
    private Texture connectedIcon;
    private Texture connectingIcon;
    private Texture disconnectedIcon;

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
    private String playerName;
    private String playerToken;

    // Координаты для атаки (можно менять)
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

        // Данные игрока
        this.playerName = PreferencesManager.getPlayerName();
        this.playerToken = generatePlayerToken();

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
            String encodedName = Base64Coder.encodeString(playerName);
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

        // В реальном приложении здесь будет отправка запроса на поиск игры
        connectionExecutor.submit(() -> {
            try {
                // Отправляем запрос на поиск игры
                if (out != null && !out.checkError()) {
                    out.println("FIND_GAME");
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send FIND_GAME request");
                    }

                    System.out.println("FIND_GAME request sent");

                    // Читаем ответ (таймаут 10 секунд)
                    String response = readWithTimeout(10000);

                    Gdx.app.postRunnable(() -> {
                        if (response != null) {
                            staticServerResponse = "Game search: " + response;
                            System.out.println("Server response to FIND_GAME: " + response);

                            // Здесь можно обработать ответ сервера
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
                // Формируем команду атаки
                String attackCommand = String.format("ATTACK:X:%d:Y:%d", attackX, attackY);

                System.out.println("Sending attack command: " + attackCommand);

                // Отправляем команду атаки
                if (out != null && !out.checkError()) {
                    out.println(attackCommand);
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send ATTACK command");
                    }

                    System.out.println("✅ ATTACK command sent successfully");

                    // Читаем ответ сервера на атаку
                    String response = readWithTimeout(5000);

//                    Gdx.app.postRunnable(() -> {
//                        if (response != null) {
//                            staticServerResponse = "Attack result: " + response;
//                            System.out.println("Server response to ATTACK: " + response);
//
//                            // Обрабатываем результат атаки
//                            if (response.startsWith("HIT")) {
//                                staticStatusMessage = "🎯 Hit!";
//                                SoundManager.playExplosion(); // Звук попадания
//                            } else if (response.startsWith("MISS")) {
//                                staticStatusMessage = "💦 Miss";
//                                SoundManager.playSplash(); // Звук промаха
//                            } else if (response.startsWith("INVALID")) {
//                                staticStatusMessage = "❌ Invalid coordinates";
//                            } else if (response.startsWith("WIN")) {
//                                staticStatusMessage = "🏆 You win!";
//                                SoundManager.playVictory(); // Звук победы
//                            } else if (response.startsWith("LOSE")) {
//                                staticStatusMessage = "💀 You lose";
//                                SoundManager.playDefeat(); // Звук поражения
//                            }
//                        } else {
//                            staticServerResponse = "No response to ATTACK command";
//                            staticStatusMessage = "Attack timed out";
//                            System.out.println("⏰ Timeout waiting for attack response");
//                        }
//                    });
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

    // Статический метод для обновления состояния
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
        font.draw(batch, "Player: " + playerName,
            MainGame.VIRTUAL_WIDTH / 2 - 100,
            MainGame.VIRTUAL_HEIGHT - 150);
        font.getData().setScale(1.0f);

        // Статус подключения
        drawConnectionStatus(batch);

        // Техническая информация (только для отладки)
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

                // Показываем время с последней активности
                long inactiveTime = System.currentTimeMillis() - lastActivityTime;
                if (inactiveTime > 5000) {
                    detailText = "Idle for " + (inactiveTime / 1000) + "s";
                } else {
                    detailText = "Active";
                }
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

        // Информация о подключении
        String debugInfo = String.format("Connecting: %s | Monitoring: %s | ID: %d",
            isConnecting.get() ? "YES" : "NO",
            isMonitoring.get() ? "YES" : "NO",
            connectionId.get());

        font.draw(batch, debugInfo, 20, 40);

        // Время последней активности
        long inactiveTime = System.currentTimeMillis() - lastActivityTime;
        String timeInfo = String.format("Last activity: %ds ago",
            inactiveTime / 1000);

        font.draw(batch, timeInfo, 20, 25);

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

        // Изменяем цвет если не подключены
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

        // Изменяем цвет обводки если не подключены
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

        // Изменяем цвет если не подключены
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

        // Изменяем цвет обводки если не подключены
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

            // Простой крестик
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
                game.setScreen(new MainMenuScreen(game));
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
    }

    // Статический метод для полного отключения
    public static void shutdown() {
        synchronized (connectionLock) {
            System.out.println("=== Shutting down multiplayer ===");

            updateStaticState(ConnectionState.DISCONNECTED, "Shutdown");

            // Отменяем задачи
            if (connectionTask != null && !connectionTask.isDone()) {
                connectionTask.cancel(true);
            }
            if (monitorTask != null && !monitorTask.isDone()) {
                monitorTask.cancel(true);
            }

            // Закрываем соединение (статический метод)
            closeConnectionStatic();

            // Останавливаем исполнители
            if (connectionExecutor != null) {
                connectionExecutor.shutdownNow();
            }
            if (monitorExecutor != null) {
                monitorExecutor.shutdownNow();
            }

            // Сбрасываем флаги
            isConnecting.set(false);
            isMonitoring.set(false);
            connectionId.set(0);
        }
    }

    // Статический метод для закрытия соединения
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
