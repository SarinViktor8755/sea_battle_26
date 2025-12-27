package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Base64Coder;
import com.sea.battle.lite.MultiplayerScreen;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class NetworkManager {

    // Конфигурация сервера
    private static final String SERVER_HOST = "127.0.0.1";
    private static final int SERVER_PORT = 442;

    // Параметры таймаутов
    private static final int CONNECTION_TIMEOUT = 2000;
    private static final int SOCKET_TIMEOUT = 3000;
    private static final int HEARTBEAT_INTERVAL = 5000;
    private static final int HEARTBEAT_TIMEOUT = 10000;

    // Сетевое подключение
    private static Socket socket;
    private static PrintWriter out;
    private static BufferedReader in;

    // Исполнители потоков
    private static final ExecutorService connectionExecutor = Executors.newSingleThreadExecutor();
    private static final ExecutorService monitorExecutor = Executors.newSingleThreadExecutor();
    private static final ExecutorService requestExecutor = Executors.newFixedThreadPool(3);

    // Задачи
    private static Future<?> connectionTask;
    private static Future<?> monitorTask;

    // Флаги состояния
    private static final AtomicBoolean isConnecting = new AtomicBoolean(false);
    private static final AtomicBoolean isMonitoring = new AtomicBoolean(false);
    private static final AtomicInteger connectionId = new AtomicInteger(0);

    // Блокировка для синхронизации
    private static final Object connectionLock = new Object();

    // Таймеры активности
    private static long lastHeartbeatTime = 0;
    private static long lastActivityTime = 0;
    private static long lastReconnectTime = 0;

    // Данные игрока
    private static String playerName = "";
    private static String playerToken = "";

    // Callback интерфейс для результатов операций
    public interface NetworkCallback {
        void onSuccess(String response);
        void onError(String error);
        void onStatusUpdate(String status);
    }

    // Инициализация менеджера
    public static void initialize(String name) {
        playerName = name;
        playerToken = generatePlayerToken();
        System.out.println("NetworkManager initialized for player: " + playerName);
    }

    private static String generatePlayerToken() {
        String savedToken = Gdx.app.getPreferences("sea_battle_prefs").getString("player_token", "");
        if (savedToken.isEmpty()) {
            savedToken = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            Gdx.app.getPreferences("sea_battle_prefs").putString("player_token", savedToken).flush();
        }
        return savedToken;
    }

    // Подключение к серверу
    public static void connect(NetworkCallback callback) {
        synchronized (connectionLock) {
            if (isConnecting.get()) {
                if (callback != null) {
                    callback.onStatusUpdate("Already connecting...");
                }
                return;
            }

            System.out.println("=== Starting connection attempt ===");
            isConnecting.set(true);

            // Обновляем UI состояние
            updateStaticState(MultiplayerScreen.ConnectionState.CONNECTING, "Connecting to server...", callback);

            // Отменяем предыдущие задачи
            cancelConnectionTask();

            // Создаем новую задачу подключения
            connectionTask = connectionExecutor.submit(() -> performConnection(callback));
        }
    }

    private static void performConnection(NetworkCallback callback) {
        int currentConnectionId = connectionId.incrementAndGet();
        System.out.println("Connection attempt #" + currentConnectionId);

        try {
            // 1. Проверяем доступность сервера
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
                updateStaticState(MultiplayerScreen.ConnectionState.CONNECTED, "Connected!", callback);
                lastActivityTime = System.currentTimeMillis();

                // Запускаем мониторинг
                startConnectionMonitor(currentConnectionId, callback);

                // Уведомляем об успехе
                if (callback != null) {
                    callback.onSuccess(response);
                }
            } else {
                throw new IOException("No response from server (timeout)");
            }

        } catch (IOException e) {
            System.err.println("Connection failed: " + e.getMessage());
            updateStaticState(MultiplayerScreen.ConnectionState.ERROR, "Connection failed", callback);
            scheduleReconnection(callback);

            if (callback != null) {
                callback.onError(e.getMessage());
            }
        } catch (Exception e) {
            System.err.println("Unexpected error: " + e.getMessage());
            updateStaticState(MultiplayerScreen.ConnectionState.ERROR, "Unexpected error", callback);
            scheduleReconnection(callback);

            if (callback != null) {
                callback.onError(e.getMessage());
            }
        } finally {
            isConnecting.set(false);
            System.out.println("Connection attempt #" + currentConnectionId + " finished");
        }
    }

    private static boolean isServerAvailable() {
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

    private static void sendPlayerInfo() throws IOException {
        if (out != null && socket != null && socket.isConnected() && !socket.isClosed()) {
            String encodedName = Base64Coder.encodeString(playerName);
            String encodedToken = Base64Coder.encodeString(playerToken);

            String message = String.format("NAME:%s|TOKEN:%s|VERSION:1.0",
                encodedName, encodedToken);

            System.out.println("Sending player info: " + message);
            out.println(message);

            if (out.checkError()) {
                throw new IOException("Failed to send data");
            }
        } else {
            throw new IOException("Cannot send - connection not ready");
        }
    }

    private static String readWithTimeout(int timeoutMs) throws IOException {
        long startTime = System.currentTimeMillis();

        while (System.currentTimeMillis() - startTime < timeoutMs) {
            if (in != null && in.ready()) {
                return in.readLine();
            }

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

    private static void startConnectionMonitor(int expectedConnectionId, NetworkCallback callback) {
        synchronized (connectionLock) {
            if (isMonitoring.get()) {
                System.out.println("Monitor already running, stopping...");
                cancelMonitorTask();
            }

            isMonitoring.set(true);
            monitorTask = monitorExecutor.submit(() -> {
                monitorConnection(expectedConnectionId, callback);
            });

            System.out.println("Monitor started for connection #" + expectedConnectionId);
        }
    }

    private static void monitorConnection(int expectedConnectionId, NetworkCallback callback) {
        System.out.println("=== Starting monitor for connection #" + expectedConnectionId + " ===");

        try {
            while (isMonitoring.get() &&
                expectedConnectionId == connectionId.get() &&
                MultiplayerScreen.getStaticConnectionState() == MultiplayerScreen.ConnectionState.CONNECTED) {

                // Проверяем доступность соединения
                if (!isConnectionAlive()) {
                    System.out.println("Connection #" + expectedConnectionId + " is dead");
                    handleConnectionLost(callback);
                    break;
                }

                // Проверяем heartbeat таймаут
                long timeSinceActivity = System.currentTimeMillis() - lastActivityTime;
                if (timeSinceActivity > HEARTBEAT_TIMEOUT) {
                    System.out.println("Heartbeat timeout: " + timeSinceActivity + "ms");
                    handleConnectionLost(callback);
                    break;
                }

                // Отправляем heartbeat если нужно
                sendHeartbeatIfNeeded();

                // Пытаемся прочитать данные
                readAvailableData();

                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            System.out.println("Monitor interrupted");
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            System.err.println("Monitor error: " + e.getMessage());
            handleConnectionLost(callback);
        } finally {
            isMonitoring.set(false);
            System.out.println("=== Monitor for connection #" + expectedConnectionId + " stopped ===");
        }
    }

    private static boolean isConnectionAlive() {
        if (socket == null || socket.isClosed() || !socket.isConnected()) {
            return false;
        }

        if (!socket.isConnected()) {
            return false;
        }

        try {
            socket.getInputStream().available();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void sendHeartbeatIfNeeded() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastHeartbeatTime > HEARTBEAT_INTERVAL) {
            if (out != null && !out.checkError()) {
                try {
                    out.println("ping");
                    out.flush();
                    lastHeartbeatTime = currentTime;

                    if (out.checkError()) {
                        System.out.println("Heartbeat send failed");
                        handleConnectionLost(null);
                    } else {
                        System.out.println("Heartbeat sent");
                    }
                } catch (Exception e) {
                    System.err.println("Failed to send heartbeat: " + e.getMessage());
                    handleConnectionLost(null);
                }
            }
        }
    }

    private static void readAvailableData() {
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
                            MultiplayerScreen.setStaticServerResponse(finalResponse);
                            System.out.println("Server: " + finalResponse);
                        });
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("Read error: " + e.getMessage());
            handleConnectionLost(null);
        }
    }

    private static void handleConnectionLost(NetworkCallback callback) {
        System.out.println("=== Connection lost detected ===");

        Gdx.app.postRunnable(() -> {
            if (MultiplayerScreen.getStaticConnectionState() == MultiplayerScreen.ConnectionState.CONNECTED) {
                updateStaticState(MultiplayerScreen.ConnectionState.ERROR, "Connection lost", callback);
                scheduleReconnection(callback);
            }
        });
    }

    private static void scheduleReconnection(NetworkCallback callback) {
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastReconnectTime < 3000) {
            System.out.println("Too soon for reconnection, waiting...");
            return;
        }

        lastReconnectTime = currentTime;

        System.out.println("Scheduling reconnection in 3 seconds...");
        updateStaticState(MultiplayerScreen.ConnectionState.RECONNECTING, "Reconnecting in 3s...", callback);

        connectionExecutor.submit(() -> {
            try {
                Thread.sleep(3000);

                Gdx.app.postRunnable(() -> {
                    if (MultiplayerScreen.getStaticConnectionState() == MultiplayerScreen.ConnectionState.RECONNECTING ||
                        MultiplayerScreen.getStaticConnectionState() == MultiplayerScreen.ConnectionState.ERROR) {
                        connect(callback);
                    }
                });

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    // Поиск игры
    public static void findGame(int timeoutSeconds, NetworkCallback callback) {
        if (!isConnected()) {
            if (callback != null) {
                callback.onError("Not connected to server");
            }
            return;
        }

        System.out.println("=== Searching for game ===");
        if (callback != null) {
            callback.onStatusUpdate("Searching for opponents...");
        }

        requestExecutor.submit(() -> {
            try {
                if (out != null && !out.checkError()) {
                    out.println("FIND_GAME");
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send FIND_GAME request");
                    }

                    System.out.println("FIND_GAME request sent");

                    // Читаем ответ
                    String response = readWithTimeout(timeoutSeconds * 1000);

                    if (response != null) {
                        System.out.println("Server response to FIND_GAME: " + response);

                        Gdx.app.postRunnable(() -> {
                            MultiplayerScreen.setStaticServerResponse("Game search: " + response);

                            if (response.startsWith("MATCH_FOUND")) {
                                MultiplayerScreen.setStaticStatusMessage("Game found! Starting...");
                            } else if (response.startsWith("WAITING")) {
                                MultiplayerScreen.setStaticStatusMessage("Waiting for opponent...");
                            }
                        });

                        if (callback != null) {
                            callback.onSuccess(response);
                        }
                    } else {
                        String error = "No response to FIND_GAME request";
                        System.out.println(error);

                        if (callback != null) {
                            callback.onError(error);
                        }
                    }
                }
            } catch (Exception e) {
                System.err.println("Error finding game: " + e.getMessage());

                if (callback != null) {
                    callback.onError(e.getMessage());
                }
            }
        });
    }

    // Отправка атаки
    public static void sendAttack(int x, int y, NetworkCallback callback) {
        if (!isConnected()) {
            if (callback != null) {
                callback.onError("Not connected to server");
            }
            return;
        }

        System.out.println("=== Sending attack ===");
        if (callback != null) {
            callback.onStatusUpdate("Sending attack...");
        }

        requestExecutor.submit(() -> {
            try {
                String attackCommand = String.format("ATTACK:X:%d:Y:%d", x, y);
                System.out.println("Sending attack command: " + attackCommand);

                if (out != null && !out.checkError()) {
                    out.println(attackCommand);
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send ATTACK command");
                    }

                    System.out.println("✅ ATTACK command sent successfully");

                    // Читаем ответ сервера на атаку
                    String response = readWithTimeout(5000);

                    if (response != null) {
                        System.out.println("Server response to ATTACK: " + response);

//                        Gdx.app.postRunnable(() -> {
//                            MultiplayerScreen.setStaticServerResponse("Attack result: " + response);
//
//                            // Обрабатываем результат атаки
//                            if (response.startsWith("HIT")) {
//                                MultiplayerScreen.setStaticStatusMessage("🎯 Hit!");
//                                SoundManager.playExplosion();
//                            } else if (response.startsWith("MISS")) {
//                                MultiplayerScreen.setStaticStatusMessage("💦 Miss");
//                                SoundManager.playSplash();
//                            } else if (response.startsWith("INVALID")) {
//                                MultiplayerScreen.setStaticStatusMessage("❌ Invalid coordinates");
//                            } else if (response.startsWith("WIN")) {
//                                MultiplayerScreen.setStaticStatusMessage("🏆 You win!");
//                                SoundManager.playVictory();
//                            } else if (response.startsWith("LOSE")) {
//                                MultiplayerScreen.setStaticStatusMessage("💀 You lose");
//                                SoundManager.playDefeat();
//                            }
//                        });

                        if (callback != null) {
                            callback.onSuccess(response);
                        }
                    } else {
                        String error = "No response to ATTACK command";
                        System.out.println("⏰ " + error);

                        Gdx.app.postRunnable(() -> {
                            MultiplayerScreen.setStaticServerResponse(error);
                            MultiplayerScreen.setStaticStatusMessage("Attack timed out");
                        });

                        if (callback != null) {
                            callback.onError(error);
                        }
                    }
                }
            } catch (Exception e) {
                System.err.println("Error sending attack: " + e.getMessage());
                e.printStackTrace();

                if (callback != null) {
                    callback.onError(e.getMessage());
                }
            }
        });
    }

    // Отправка любого сообщения
    public static void sendMessage(String message, int timeoutSeconds, NetworkCallback callback) {
        if (!isConnected()) {
            if (callback != null) {
                callback.onError("Not connected to server");
            }
            return;
        }

        requestExecutor.submit(() -> {
            try {
                System.out.println("Sending message: " + message);

                if (out != null && !out.checkError()) {
                    out.println(message);
                    out.flush();

                    if (out.checkError()) {
                        throw new IOException("Failed to send message");
                    }

                    System.out.println("✅ Message sent successfully");

                    // Читаем ответ если указан таймаут
                    if (timeoutSeconds > 0) {
                        String response = readWithTimeout(timeoutSeconds * 1000);

                        if (response != null) {
                            System.out.println("Server response: " + response);

                            Gdx.app.postRunnable(() -> {
                                MultiplayerScreen.setStaticServerResponse(response);
                            });

                            if (callback != null) {
                                callback.onSuccess(response);
                            }
                        } else {
                            String error = "No response from server";
                            System.out.println("⏰ " + error);

                            if (callback != null) {
                                callback.onError(error);
                            }
                        }
                    } else {
                        if (callback != null) {
                            callback.onSuccess("Message sent");
                        }
                    }
                }
            } catch (Exception e) {
                System.err.println("Error sending message: " + e.getMessage());

                if (callback != null) {
                    callback.onError(e.getMessage());
                }
            }
        });
    }

    // Проверка подключения
    public static boolean isConnected() {
        return MultiplayerScreen.getStaticConnectionState() == MultiplayerScreen.ConnectionState.CONNECTED;
    }

    // Получение состояния подключения
    public static MultiplayerScreen.ConnectionState getConnectionState() {
        return MultiplayerScreen.getStaticConnectionState();
    }

    // Отключение от сервера
    public static void disconnect() {
        synchronized (connectionLock) {
            System.out.println("=== Manual disconnect ===");

            updateStaticState(MultiplayerScreen.ConnectionState.DISCONNECTED, "Disconnected", null);
            MultiplayerScreen.setStaticServerResponse("");

            cancelConnectionTask();
            cancelMonitorTask();
            closeConnection();

            isConnecting.set(false);
        }
    }

    // Переподключение
    public static void reconnect(NetworkCallback callback) {
        synchronized (connectionLock) {
            if (isConnecting.get()) {
                System.out.println("Already connecting, skipping manual reconnect");
                return;
            }

            System.out.println("=== Manual reconnection requested ===");
            disconnect();
            connect(callback);
        }
    }

    private static void cancelConnectionTask() {
        if (connectionTask != null && !connectionTask.isDone()) {
            connectionTask.cancel(true);
            System.out.println("Connection task cancelled");
        }
    }

    private static void cancelMonitorTask() {
        if (monitorTask != null && !monitorTask.isDone()) {
            monitorTask.cancel(true);
            System.out.println("Monitor task cancelled");
        }
        isMonitoring.set(false);
    }

    private static void closeConnection() {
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

    private static void updateStaticState(MultiplayerScreen.ConnectionState state, String message, NetworkCallback callback) {
        MultiplayerScreen.setStaticConnectionState(state);
        MultiplayerScreen.setStaticStatusMessage(message);

        if (callback != null) {
            callback.onStatusUpdate(message);
        }

        System.out.println("State: " + state + " - " + message);
    }

    // Завершение работы менеджера
    public static void shutdown() {
        synchronized (connectionLock) {
            System.out.println("=== Shutting down NetworkManager ===");

            MultiplayerScreen.setStaticConnectionState(MultiplayerScreen.ConnectionState.DISCONNECTED);
            MultiplayerScreen.setStaticStatusMessage("Shutdown");

            // Отменяем задачи
            if (connectionTask != null && !connectionTask.isDone()) {
                connectionTask.cancel(true);
            }
            if (monitorTask != null && !monitorTask.isDone()) {
                monitorTask.cancel(true);
            }

            // Закрываем соединение
            closeConnection();

            // Останавливаем исполнители
            if (connectionExecutor != null) {
                connectionExecutor.shutdownNow();
            }
            if (monitorExecutor != null) {
                monitorExecutor.shutdownNow();
            }
            if (requestExecutor != null) {
                requestExecutor.shutdownNow();
            }

            // Сбрасываем флаги
            isConnecting.set(false);
            isMonitoring.set(false);
            connectionId.set(0);
        }
    }


    //=================================================================
    // === УЛЬТРАКОМПАКТНОЕ КОДИРОВАНИЕ КОРАБЛЕЙ ===

    /**
     * Кодирует поле кораблей в компактную строку (10 символов)
     * Формат: каждый символ = 1 корабль (16 бит)
     * Структура битов: [size][x][y][orientation]
     */
    public static String encodeFieldToCompactString(Field field) {
        if (field == null || field.getShips() == null) {
            return "";
        }

        ArrayList<Ship> ships = field.getShips();
        StringBuilder encoded = new StringBuilder(ships.size());

        for (Ship ship : ships) {
            int code = 0;

            // Размер корабля: 1-4 → 0-3 (2 бита)
            int sizeCode = Math.max(0, Math.min(3, ship.size - 1));
            code |= (sizeCode << 14); // биты 14-15

            // Координата X: 0-9 → 0-9 (4 бита)
            int xCode = Math.max(0, Math.min(9, ship.x));
            code |= (xCode << 10); // биты 10-13

            // Координата Y: 0-9 → 0-9 (4 бита)
            int yCode = Math.max(0, Math.min(9, ship.y));
            code |= (yCode << 6); // биты 6-9

            // Ориентация: 0=однопалубный, 1=горизонтальный, 2=вертикальный (2 бита)
            int orientationCode;
            if (ship.size == 1) {
                orientationCode = 0; // однопалубный - ориентация не имеет значения
            } else {
                orientationCode = ship.orientation_horizontal ? 1 : 2;
            }
            code |= (orientationCode << 4); // биты 4-5

            // 4 бита в резерве для будущих расширений (биты 0-3)
            // Можно использовать для флагов или контрольной суммы

            // Преобразуем в символ Unicode (0-65535)
            char encodedChar = (char) code;
            encoded.append(encodedChar);
        }

        // Добавляем контрольную сумму (последние 2 символа)
        String result = encoded.toString();
        String checksum = calculateChecksum(result);

        return result + checksum;
    }

    /**
     * Декодирует компактную строку обратно в список кораблей
     */
    public static ArrayList<Ship> decodeCompactStringToShips(String encodedString) {
        ArrayList<Ship> ships = new ArrayList<>();

        if (encodedString == null || encodedString.length() < 12) {
            return ships; // Минимум 10 кораблей + 2 символа контрольной суммы
        }

        // Проверяем контрольную сумму
        String data = encodedString.substring(0, encodedString.length() - 2);
        String checksum = encodedString.substring(encodedString.length() - 2);

        if (!calculateChecksum(data).equals(checksum)) {
            System.err.println("Checksum mismatch! Data may be corrupted.");
            return ships;
        }

        // Декодируем корабли
        for (int i = 0; i < data.length(); i++) {
            char encodedChar = data.charAt(i);
            int code = (int) encodedChar;

            Ship ship = new Ship();

            // Извлекаем размер (биты 14-15)
            int sizeCode = (code >> 14) & 0b11;
            ship.size = (byte) (sizeCode + 1); // 0-3 → 1-4

            // Извлекаем X (биты 10-13)
            int xCode = (code >> 10) & 0b1111;
            ship.x = (byte) Math.max(0, Math.min(9, xCode));

            // Извлекаем Y (биты 6-9)
            int yCode = (code >> 6) & 0b1111;
            ship.y = (byte) Math.max(0, Math.min(9, yCode));

            // Извлекаем ориентацию (биты 4-5)
            int orientationCode = (code >> 4) & 0b11;

            // Определяем ориентацию
            if (ship.size == 1) {
                // Для однопалубного ориентация не важна
                ship.orientation_horizontal = true;
            } else if (orientationCode == 1) {
                ship.orientation_horizontal = true;
            } else if (orientationCode == 2) {
                ship.orientation_horizontal = false;
            } else {
                // По умолчанию горизонтальная
                ship.orientation_horizontal = true;
            }

            ships.add(ship);
        }

        return ships;
    }

    /**
     * Создает поле из компактной строки
     */
    public static Field createFieldFromCompactString(String encodedString) {
        ArrayList<Ship> ships = decodeCompactStringToShips(encodedString);

        if (ships.isEmpty()) {
            return null;
        }

        Field field = new Field();
        field.clear_field();

        for (Ship ship : ships) {
            field.add_ship_on_field(ship);
            field.getShips().add(ship);
        }

        return field;
    }

    /**
     * Вычисляет простую контрольную сумму (2 символа)
     */
    private static String calculateChecksum(String data) {
        if (data == null || data.isEmpty()) {
            return "00";
        }

        int sum1 = 0;
        int sum2 = 0;

        for (int i = 0; i < data.length(); i++) {
            sum1 = (sum1 + data.charAt(i)) % 255;
            sum2 = (sum2 + sum1) % 255;
        }

        // Преобразуем в два символа из безопасного диапазона
        char check1 = (char) ('A' + (sum1 % 26));
        char check2 = (char) ('A' + (sum2 % 26));

        return "" + check1 + check2;
    }

    /**
     * Альтернативный метод: кодирует ВСЁ поле (матрицу 10x10) в Base64
     * Еще более компактно: 13 байт → 18 символов Base64
     */
    public static String encodeMatrixToBase64(Field field) {
        if (field == null) {
            return "";
        }

        // Создаем битовую маску 10x10 = 100 бит
        boolean[][] matrix = new boolean[10][10];

        // Заполняем матрицу положением кораблей
        for (Ship ship : field.getShips()) {
            if (ship.orientation_horizontal) {
                for (int i = 0; i < ship.size; i++) {
                    int x = ship.x;
                    int y = ship.y + i;
                    if (x >= 0 && x < 10 && y >= 0 && y < 10) {
                        matrix[x][y] = true;
                    }
                }
            } else {
                for (int i = 0; i < ship.size; i++) {
                    int x = ship.x + i;
                    int y = ship.y;
                    if (x >= 0 && x < 10 && y >= 0 && y < 10) {
                        matrix[x][y] = true;
                    }
                }
            }
        }

        // Конвертируем в байты
        byte[] bytes = new byte[13]; // 104 бит, достаточно для 100
        int byteIndex = 0;
        int bitIndex = 7;

        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                if (matrix[x][y]) {
                    bytes[byteIndex] |= (1 << bitIndex);
                }

                bitIndex--;
                if (bitIndex < 0) {
                    bitIndex = 7;
                    byteIndex++;
                }
            }
        }

        // Кодируем в Base64
        java.util.Base64.Encoder encoder = java.util.Base64.getEncoder();
        String base64 = encoder.encodeToString(bytes);

        // Убираем padding если есть
        base64 = base64.replace("=", "");

        return base64;
    }

    /**
     * Декодирует Base64 обратно в матрицу
     */
    public static boolean[][] decodeBase64ToMatrix(String base64) {
        boolean[][] matrix = new boolean[10][10];

        try {
            // Восстанавливаем padding если нужно
            while (base64.length() % 4 != 0) {
                base64 += "=";
            }

            java.util.Base64.Decoder decoder = java.util.Base64.getDecoder();
            byte[] bytes = decoder.decode(base64);

            int byteIndex = 0;
            int bitIndex = 7;

            for (int x = 0; x < 10; x++) {
                for (int y = 0; y < 10; y++) {
                    if (byteIndex < bytes.length) {
                        boolean isShip = ((bytes[byteIndex] >> bitIndex) & 1) == 1;
                        matrix[x][y] = isShip;
                    }

                    bitIndex--;
                    if (bitIndex < 0) {
                        bitIndex = 7;
                        byteIndex++;
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Error decoding Base64: " + e.getMessage());
        }

        return matrix;
    }

    /**
     * Пример использования:
     *
     * // Отправка поля
     * String encoded = NetworkManager.encodeFieldToCompactString(playerField);
     * websocket.send("SHIPS:" + encoded);
     *
     * // Получение поля
     * String received = "SHIPS:ABC123...";
     * if (received.startsWith("SHIPS:")) {
     *     String encodedField = received.substring(6);
     *     Field opponentField = NetworkManager.createFieldFromCompactString(encodedField);
     * }
     */
}
