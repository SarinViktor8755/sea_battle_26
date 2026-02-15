package com.sea.battle.lite.multiplayer;


import com.sea.battle.lite.service.PreferencesManager;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Base64Coder;
import com.sea.battle.lite.MainMenuScreen;
import com.sea.battle.lite.PlayWithFriendScreen;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.NetCmd;
import com.sea.battle.lite.service.NetDebug;
import com.sea.battle.lite.service.NetworkManager;

import com.sea.battle.lite.service.RendererPool;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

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

/**
 * Multiplayer main screen:
 * - keeps connection indicator
 * - keeps nickname input
 * - has 2 buttons: Find Opponent / Play With Friend
 *
 * IMPORTANT NETWORK RULE:
 *   Only the monitor thread reads from BufferedReader.
 *   UI actions only send commands.
 */
public class MultiplayerScreen implements Screen, InputProcessor {

    private final MainGame game;
    private final SpriteBatch batch;
    private ShapeRenderer shapeRenderer;
    private final BitmapFont font;
    private final BitmapFont titleFont;

    private Texture menuButtonBgTex; // button.png background

    // UI
    private Stage uiStage;
    private Skin uiSkin;
    private TextField nameInputField;

    private SimpleButton networkIndicator;
    private SimpleButton findOpponentButton;
    private SimpleButton playWithFriendButton;
    private SimpleButton backButton;

    private Texture connectedIcon;
    private Texture connectingIcon;
    private Texture disconnectedIcon;

    // Text measuring
    private final GlyphLayout glyphLayout = new GlyphLayout();
    private String lastLang = "";

    // TextField textures
    private Texture textFieldBackground;
    private Texture textFieldBackgroundFocused;

    // Player data
    private String currentPlayerName;
    private String playerToken;
    private volatile boolean nameSentToServer = false;

    // Connection state
    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        ERROR,
        RECONNECTING
    }

    private static volatile ConnectionState staticConnectionState = ConnectionState.DISCONNECTED;
    private static volatile String staticStatusMessage = "";

    // Last received 6-digit room code from server (104|XXXXXX)
    private static volatile String staticRoomCode = "";

    public static String getSharedRoomCode() {
        return staticRoomCode;
    }



    // ---------------------------------------------------------------------
    // Headless network driver
    // ---------------------------------------------------------------------
    // Чтобы получать приглашения (301) на любых экранах, держим постоянный "драйвер"
    // подключения, который НЕ устанавливается как Screen и поэтому не будет dispose() при переходах.
    private static volatile MultiplayerScreen netDriver;
    private static final Object netDriverLock = new Object();

    /** Подключиться к серверу, если ещё не подключены. Можно вызывать с любого экрана. */
    public static void connectIfNeeded(MainGame game) {
        if (game == null) return;

        if (netDriver == null) {
            synchronized (netDriverLock) {
                if (netDriver == null) {
                    netDriver = new MultiplayerScreen(game, true); // headless driver
                }
            }
        }

        if (staticConnectionState == ConnectionState.DISCONNECTED ||
            staticConnectionState == ConnectionState.ERROR) {
            try {
                netDriver.startConnection();
            } catch (Throwable t) {
                // Не падаем из UI из-за сетевой ошибки
                updateStaticState(ConnectionState.ERROR, I18n.t("mp.conn.error"));
            }
        }
    }

    // Shared: match + room events (consumed by other screens)
    public static final class PendingMatch {
        public final String matchId;
        public final String opponentName;
        public final int placeSeconds;

        public PendingMatch(String matchId, String opponentName, int placeSeconds) {
            this.matchId = (matchId == null) ? "" : matchId;
            this.opponentName = (opponentName == null) ? "" : opponentName;
            this.placeSeconds = placeSeconds;
        }
    }

    private static final Object eventLock = new Object();
    private static volatile PendingMatch pendingMatch = null;
    private static volatile String pendingRoomId = null;

    public static PendingMatch consumePendingMatch() {
        synchronized (eventLock) {
            PendingMatch m = pendingMatch;
            pendingMatch = null;
            return m;
        }
    }

    public static String consumePendingRoomId() {
        synchronized (eventLock) {
            String r = pendingRoomId;
            pendingRoomId = null;
            return r;
        }
    }

    private static void setPendingMatch(PendingMatch m) {
        synchronized (eventLock) {
            pendingMatch = m;
        }
    }

    private static void setPendingRoomId(String roomId) {
        synchronized (eventLock) {
            pendingRoomId = roomId;
        }
    }

    // Network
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

    // Server config
    // Source of truth for defaults
// Единственный источник адреса сервера (НЕ дублировать в других классах)
    //public static volatile String SERVER_HOST =\ "194.87.102.229";
    //public static volatile String SERVER_HOST = "172.0.0.1";
   // public static volatile String SERVER_HOST = "192.168.0.5";
    public static volatile String SERVER_HOST = "192.168.250.88";
    public static volatile int SERVER_PORT = 442;

    // (опционально) удобные геттеры/сеттеры
    public static String getServerHost() { return SERVER_HOST; }
    public static int getServerPort() { return SERVER_PORT; }

    public static void setServer(String host, int port) {
        if (host != null && !host.trim().isEmpty()) SERVER_HOST = host.trim();
        if (port > 0 && port <= 65535) SERVER_PORT = port;
    }

    // Source of truth for current config (used everywhere: connect(), reconnect(), etc.)


    // Timers & timeouts
    private float connectionTimer = 0f;
    private static final float CONNECTION_ANIMATION_SPEED = 2f;
    private static final int CONNECTION_TIMEOUT = 2000;
    private static final int SOCKET_TIMEOUT = 3000;
    private static final int HEARTBEAT_INTERVAL = 5000;
    private static final int HEARTBEAT_TIMEOUT = 10000;
    private static long lastHeartbeatTime = 0;
    private static long lastActivityTime = 0;
    private static long lastReconnectTime = 0;

    // Colors
    private static final Color INPUT_FIELD_COLOR = new Color(0.15f, 0.15f, 0.25f, 0.95f);
    private static final Color INPUT_FIELD_FOCUSED_COLOR = new Color(0.2f, 0.2f, 0.35f, 0.95f);
    private static final Color INPUT_FIELD_BORDER_COLOR = new Color(0.4f, 0.6f, 1f, 0.8f);
    private static final Color LABEL_SHADOW_COLOR = new Color(0f, 0f, 0f, 0.5f);

    /** Внутренний конструктор: headless режим (только сеть, без UI ресурсов). */
    private MultiplayerScreen(MainGame game, boolean headless) {
        this.game = game;
        this.batch = game.getBatch();
        this.shapeRenderer = null;

        // В headless-режиме UI не создаём
        this.font = null;
        this.titleFont = null;
        this.menuButtonBgTex = null;

        this.uiStage = null;
        this.uiSkin = null;
        this.nameInputField = null;

        this.networkIndicator = null;
        this.findOpponentButton = null;
        this.playWithFriendButton = null;
        this.backButton = null;

        this.connectedIcon = null;
        this.connectingIcon = null;
        this.disconnectedIcon = null;

        this.textFieldBackground = null;
        this.textFieldBackgroundFocused = null;

        // Player identity (for handshake)
        this.currentPlayerName = PreferencesManager.getPlayerName();
        if (this.currentPlayerName == null || this.currentPlayerName.trim().isEmpty()) {
            this.currentPlayerName = "Player" + (int)(Math.random() * 1000);
            PreferencesManager.setPlayerName(this.currentPlayerName);
        }
        this.playerToken = generatePlayerToken();
        this.nameSentToServer = false;

        syncState();
    }


    public MultiplayerScreen(MainGame game) {
        this.game = game;
        this.batch = game.getBatch();
        this.shapeRenderer = RendererPool.getShapeRenderer();

        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        this.menuButtonBgTex = assets.getTexture(AssetManager.MENU_BUTTON_BG);
        this.connectedIcon = assets.getTexture(AssetManager.CONNECT);
        this.disconnectedIcon = assets.getTexture(AssetManager.MUTE);
        this.connectingIcon = assets.getTexture(AssetManager.WATER);

        // Player name
        this.currentPlayerName = PreferencesManager.getPlayerName();
        if (this.currentPlayerName == null || this.currentPlayerName.trim().isEmpty()) {
            this.currentPlayerName = "Player" + (int)(Math.random() * 1000);
            PreferencesManager.setPlayerName(this.currentPlayerName);
        }
        this.playerToken = generatePlayerToken();

        // UI
        createTextFieldTextures();
        initUI();
        createButtons();

        syncState();

        System.out.println("MultiplayerScreen created. Player: " + currentPlayerName);
    }

    private void createTextFieldTextures() {
        int width = 400;
        int height = 70;

        Pixmap pixmap = new Pixmap(width, height, Pixmap.Format.RGBA8888);

        // normal background
        pixmap.setColor(INPUT_FIELD_COLOR);
        pixmap.fillRectangle(8, 0, width - 16, height);
        pixmap.fillRectangle(0, 8, width, height - 16);
        pixmap.fillCircle(8, 8, 8);
        pixmap.fillCircle(width - 8, 8, 8);
        pixmap.fillCircle(8, height - 8, 8);
        pixmap.fillCircle(width - 8, height - 8, 8);

        pixmap.setColor(INPUT_FIELD_BORDER_COLOR);
        for (int i = 0; i < 3; i++) {
            pixmap.drawRectangle(i, i, width - 2*i, height - 2*i);
        }
        textFieldBackground = new Texture(pixmap);

        // focused background
        pixmap.setColor(INPUT_FIELD_FOCUSED_COLOR);
        pixmap.fillRectangle(8, 0, width - 16, height);
        pixmap.fillRectangle(0, 8, width, height - 16);
        pixmap.fillCircle(8, 8, 8);
        pixmap.fillCircle(width - 8, 8, 8);
        pixmap.fillCircle(8, height - 8, 8);
        pixmap.fillCircle(width - 8, height - 8, 8);

        pixmap.setColor(new Color(0.6f, 0.8f, 1f, 1f));
        for (int i = 0; i < 4; i++) {
            pixmap.drawRectangle(i, i, width - 2*i, height - 2*i);
        }
        textFieldBackgroundFocused = new Texture(pixmap);

        pixmap.dispose();
    }

    private void initUI() {
        uiStage = new Stage(game.getViewport(), batch);
        uiSkin = new Skin();

        TextField.TextFieldStyle style = new TextField.TextFieldStyle();
        style.font = font;
        style.fontColor = Color.WHITE;
        style.cursor = UiDrawables.createCursor(font);
        style.selection = UiDrawables.createSelection();
        style.background = new com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable(
            new NinePatch(textFieldBackground, 12, 12, 12, 12)
        );
        style.focusedBackground = new com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable(
            new NinePatch(textFieldBackgroundFocused, 12, 12, 12, 12)
        );

        uiSkin.add("default", style);
    }

    public static String getHost() { return MultiplayerScreen.SERVER_HOST; }
    public static int getPort() { return MultiplayerScreen.SERVER_PORT; }

    private void createButtons() {
        // Nick input (keep wide)
        float inputWidth  = MainGame.VIRTUAL_WIDTH * 0.85f;
        float inputHeight = 70f;

        float inputX = MainGame.VIRTUAL_WIDTH / 2f - inputWidth / 2f;
        float inputY = MainGame.VIRTUAL_HEIGHT - 320f;

        nameInputField = new TextField(currentPlayerName, uiSkin, "default");
        nameInputField.setPosition(inputX, inputY);
        nameInputField.setSize(inputWidth, inputHeight);
        nameInputField.setMaxLength(20);
        nameInputField.setMessageText(I18n.t("mp.nickname_hint"));
        nameInputField.setAlignment(Align.center);
        nameInputField.setTextFieldListener((textField, key) -> {
            if (key == '\n' || key == '\r') {
                saveAndSendPlayerName();
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
        });
        nameInputField.setTextFieldFilter((textField, c) ->
            Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ' ' || c == '.'
        );
        uiStage.addActor(nameInputField);

        // Network indicator
        float indicatorSize = 80f;
        float margin = 50f;
        networkIndicator = new SimpleButton(
            MainGame.VIRTUAL_WIDTH - indicatorSize - margin,
            MainGame.VIRTUAL_HEIGHT - indicatorSize - margin,
            indicatorSize, indicatorSize, ""
        );

        // Bottom buttons (~380x90, like MainMenu proportions)
        float buttonWidth  = Math.min(380f, MainGame.VIRTUAL_WIDTH * 0.85f);
        float buttonHeight = 90f;
        float spacing = 20f;

        float bx = MainGame.VIRTUAL_WIDTH / 2f - buttonWidth / 2f;

        float backY = 80f;
        float playY = backY + buttonHeight + spacing;
        float findY = playY + buttonHeight + spacing;

        findOpponentButton = new SimpleButton(
            bx, findY,
            buttonWidth, buttonHeight,
            I18n.t("mp.btn.find_opponent")
        );

        playWithFriendButton = new SimpleButton(
            bx, playY,
            buttonWidth, buttonHeight,
            I18n.t("mp.btn.play_with_friend")
        );

        backButton = new SimpleButton(
            bx, backY,
            buttonWidth, buttonHeight,
            I18n.t("common.back_to_menu")
        );
    }

    private void updateLocalizedTexts() {
        if (findOpponentButton != null) findOpponentButton.text = I18n.t("mp.btn.find_opponent");
        if (playWithFriendButton != null) playWithFriendButton.text = I18n.t("mp.btn.play_with_friend");
        if (backButton != null) backButton.text = I18n.t("common.back_to_menu");
        if (nameInputField != null) nameInputField.setMessageText(I18n.t("mp.nickname_hint"));
    }

    private void saveAndSendPlayerName() {
        String newName = nameInputField.getText().trim();
        if (newName.isEmpty()) {
            newName = "Player" + (int)(Math.random() * 1000);
            nameInputField.setText(newName);
        }

        if (!newName.equals(currentPlayerName)) {
            currentPlayerName = newName;
            PreferencesManager.setPlayerName(this.currentPlayerName);
            nameSentToServer = false;
        }

        if (staticConnectionState == ConnectionState.CONNECTED) {
            sendPlayerNameToServer();
        }
    }

    private void sendPlayerNameToServer() {
        if (staticConnectionState != ConnectionState.CONNECTED || nameSentToServer) return;

        connectionExecutor.submit(() -> {
            try {
                String encodedName = Base64Coder.encodeString(currentPlayerName);
                String encodedToken = Base64Coder.encodeString(playerToken);

                String message = String.format("UPDATE_NAME:%s|TOKEN:%s", encodedName, encodedToken);

                if (out != null && !out.checkError()) {
                    NetDebug.tx("MP", message);
                    out.println(message);
                    out.flush();
                    if (!out.checkError()) {
                        nameSentToServer = true;
                    }
                }
            } catch (Exception e) {
                nameSentToServer = false;
                NetDebug.err("MP", "sendPlayerNameToServer exception: " + e.getMessage(), e);
            }
        });
    }


    private String generatePlayerToken() {
        String saved = Gdx.app.getPreferences("sea_battle_prefs").getString("player_token", "");
        if (saved.isEmpty()) {
            saved = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            Gdx.app.getPreferences("sea_battle_prefs").putString("player_token", saved).flush();
        }
        return saved;
    }

    private void syncState() {
        // nothing to copy now (we render from staticConnectionState + staticStatusMessage)
    }

    // Shared state accessors for other screens
    public static ConnectionState getSharedConnectionState() {
        return staticConnectionState;
    }

    public static String getSharedStatusMessage() {
        return staticStatusMessage;
    }

    public static void setSharedStatusMessage(String msg) {
        staticStatusMessage = (msg == null) ? "" : msg;
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        SoundManager.playBackgroundMusic();

        lastLang = I18n.lang();
        updateLocalizedTexts();

        MultiplayerScreen.connectIfNeeded(game);
    }

    private void startConnection() {
        synchronized (connectionLock) {
            if (isConnecting.get()) return;

            isConnecting.set(true);
            updateStaticState(ConnectionState.CONNECTING, I18n.t("mp.detail.checking_server"));

            // clear last room code (will be received from server as 104|XXXXXX)
            staticRoomCode = "";

            cancelConnectionTask();
            connectionTask = connectionExecutor.submit(this::performConnection);
        }
    }

    private void performConnection() {
        int currentConnId = connectionId.incrementAndGet();

        try {
            if (!isServerAvailable()) throw new IOException("Server is not available");

            socket = new Socket();
            socket.setSoTimeout(SOCKET_TIMEOUT);

            InetSocketAddress address = new InetSocketAddress(getHost(), getPort());
            socket.connect(address, CONNECTION_TIMEOUT);

            out = new PrintWriter(socket.getOutputStream(), true);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream()));

            sendPlayerInfo();

            // read one line (welcome) BEFORE monitor starts
            String response = readWithTimeout(5000);
            if (response == null) throw new IOException("No response from server (timeout)");

            // Server may send 104|XXXXXX (room code) or other protocol lines right after hello
            try { parseIncomingLine(response.trim()); } catch (Exception ignored) {}

            Gdx.app.postRunnable(() -> {
                updateStaticState(ConnectionState.CONNECTED, I18n.t("mp.conn.connected"));
                lastActivityTime = System.currentTimeMillis();

                nameSentToServer = false;
                sendPlayerNameToServer();

                startConnectionMonitor(currentConnId);
            });

        } catch (Exception e) {
            Gdx.app.postRunnable(() -> {
                updateStaticState(ConnectionState.ERROR, I18n.t("mp.conn.error"));
                scheduleReconnection();
            });
        } finally {
            isConnecting.set(false);
        }
    }

    private boolean isServerAvailable() {
        Socket test = null;
        try {
            test = new Socket();
            test.connect(new InetSocketAddress(getHost(), getPort()), 1000);
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            if (test != null) try { test.close(); } catch (IOException ignored) {}
        }
    }

    private void sendPlayerInfo() throws IOException {
        if (out == null || socket == null || !socket.isConnected() || socket.isClosed()) {
            throw new IOException("Cannot send - connection not ready");
        }
        String encodedName = Base64Coder.encodeString(currentPlayerName);
        String encodedToken = Base64Coder.encodeString(playerToken);

        String message = String.format("NAME:%s|TOKEN:%s|VERSION:1.0", encodedName, encodedToken);
        NetDebug.tx("MP", message);
        out.println(message);
        out.flush();
        if (out.checkError()) throw new IOException("Failed to send data");
    }

    private String readWithTimeout(int timeoutMs) throws IOException {
        long start = System.currentTimeMillis();
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (in != null && in.ready()) {
                String line = in.readLine();
                if (line != null) NetDebug.rx("MP", line.trim());
                return line;
            }
            if (socket == null || socket.isClosed() || !socket.isConnected()) {
                throw new IOException("Socket closed while reading");
            }
            try { Thread.sleep(50); } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new IOException("Read interrupted");
            }
        }
        return null;
    }

    private void startConnectionMonitor(int expectedConnectionId) {
        synchronized (connectionLock) {
            cancelMonitorTask();
            isMonitoring.set(true);
            monitorTask = monitorExecutor.submit(() -> monitorConnection(expectedConnectionId));
        }
    }

    private void monitorConnection(int expectedConnectionId) {
        try {
            while (isMonitoring.get() &&
                expectedConnectionId == connectionId.get() &&
                staticConnectionState == ConnectionState.CONNECTED) {

                if (!isConnectionAlive()) {
                    handleConnectionLost();
                    break;
                }

                long timeSinceActivity = System.currentTimeMillis() - lastActivityTime;
                if (timeSinceActivity > HEARTBEAT_TIMEOUT) {
                    handleConnectionLost();
                    break;
                }

                sendHeartbeatIfNeeded();
                readAvailableLines();

                Thread.sleep(250);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            NetDebug.err("MP", "monitorConnection exception: " + e.getMessage(), e);
            handleConnectionLost();
        } finally {
            isMonitoring.set(false);
        }
    }

    private boolean isConnectionAlive() {
        if (socket == null || socket.isClosed() || !socket.isConnected()) return false;
        try {
            socket.getInputStream().available();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void sendHeartbeatIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastHeartbeatTime > HEARTBEAT_INTERVAL) {
            if (out != null && !out.checkError()) {
                NetDebug.tx("MP", "ping");
                out.println("ping");
                out.flush();
                lastHeartbeatTime = now;
                if (out.checkError()) handleConnectionLost();
            }
        }
    }


    /**
     * Read all available lines (non-blocking), parse them, update shared events.
     */
    private void readAvailableLines() {
        try {
            while (in != null && in.ready()) {
                String line = in.readLine();
                if (line == null) return;

                String trimmed = line.trim();
                if (!trimmed.isEmpty()) NetDebug.rx("MP", trimmed);

                lastActivityTime = System.currentTimeMillis();
                parseIncomingLine(trimmed);
            }
        } catch (IOException e) {
            NetDebug.err("MP", "readAvailableLines IOException: " + e.getMessage(), e);
            handleConnectionLost();
        }
    }

    private void parseIncomingLine(String line) {
        if (line.isEmpty()) return;

        // legacy heartbeat
        if ("pong".equalsIgnoreCase(line)) return;

        // Forward ALL incoming protocol lines to NetworkManager dispatcher (single shared socket).
        try { NetworkManager.ingestLine(line); } catch (Throwable ignored) {}

        // numeric protocol (pipe-separated)
        // Examples:
        // 103|MATCH-1-2|Qm90|45
        // 104|ROOM123
        // 100 (pong)
        String[] parts = line.split("\\|");
        int code = NetCmd.tryParseCode(parts[0]);

        if (code == NetCmd.S_PONG) {
            return;
        }

        if (code == NetCmd.S_ROOM_ID) { // S_ROOM_ID должен быть равен 104
            String roomId = (parts.length >= 2) ? parts[1] : "";

            // Сохраняем номер комнаты
            staticRoomCode = roomId;

            // Также сохраняем для других экранов
            setPendingRoomId(roomId);

            // Обновляем статусное сообщение
            staticStatusMessage = line;
            return;
        }

        if (code == NetCmd.S_INVIDE) { // Приглашение от другого игрока
            // Формат: 301|<b64(opponentName)>|<b64(opponentToken)>|<roomCode>
            if (parts.length >= 4) {
                String opponentName = safeB64Decode(parts[1]);
                String opponentToken = safeB64Decode(parts[2]);
                String roomCode = parts[3];

                // Показываем всплывающее окно приглашения
                InvitationPopup popup = InvitationPopup.getInstance(game);
                Gdx.app.postRunnable(() -> {
                    popup.showInvitation(opponentName, opponentToken, roomCode);
                });
            }
            return;
        }

        if (code == NetCmd.S_ROOM_ID) {
            String roomId = (parts.length >= 2) ? parts[1] : "";

            // Save room code for displaying on MultiplayerScreen
            staticRoomCode = roomId;

            // Keep for other screens (if needed)
            setPendingRoomId(roomId);

            // Important: PlayWithFriendScreen polls shared status message for 104|...
            staticStatusMessage = line;
            return;
        }

        // 109|TOKEN|<b64token> (optional server response)
        if (code == 109) {
            if (parts.length >= 3) {
                String tok = safeB64Decode(parts[2]);
                if (tok != null && !tok.isEmpty()) {
                    playerToken = tok;
                    try {
                        Gdx.app.getPreferences("sea_battle_prefs").putString("player_token", tok).flush();
                    } catch (Exception ignored) {}
                }
            }
            return;
        }

        if (code == NetCmd.S_MATCH_FOUND) {
            String matchId = (parts.length >= 2) ? parts[1] : "";
            String opponentB64 = (parts.length >= 3) ? parts[2] : "";
            String opponentName = safeB64Decode(opponentB64);
            int placeSec = 45;
            if (parts.length >= 4) {
                try { placeSec = Integer.parseInt(parts[3]); } catch (Exception ignored) {}
            }
            setPendingMatch(new PendingMatch(matchId, opponentName, placeSec));
            return;
        }

        // Friend paired: 106|<b64(oppName)>|<roomCode>
        if (code == 106) {
            String opponentName = "";
            String roomCode = "";
            if (parts.length >= 2) opponentName = safeB64Decode(parts[1]);
            if (parts.length >= 3) roomCode = parts[2];

            // matchId используем как roomCode
            setPendingMatch(new PendingMatch(roomCode, opponentName, 0));
            staticStatusMessage = line; // пусть увидят другие экраны (не обязательно)
            return;
        }

        // legacy text protocol
        if (line.startsWith("MATCH_FOUND")) {
            // MATCH_FOUND|Opponent: NAME (ID:xx)|MATCH_ID:xxx
            String opponent = extractOpponentLegacy(line);
            String matchId = extractMatchIdLegacy(line);
            setPendingMatch(new PendingMatch(matchId, opponent, 45));
            return;
        }

        // keep last status message for debug (not drawn on screen)
        staticStatusMessage = line;
    }

    private String extractOpponentLegacy(String line) {
        // tries to find "Opponent:" or "Противник:"
        try {
            String lower = line.toLowerCase();
            int idx = lower.indexOf("opponent:");
            if (idx < 0) idx = lower.indexOf("противник:");
            if (idx >= 0) {
                String tail = line.substring(idx);
                int colon = tail.indexOf(':');
                String after = tail.substring(colon + 1).trim();
                int bar = after.indexOf('|');
                if (bar >= 0) after = after.substring(0, bar);
                return after.trim();
            }
        } catch (Exception ignored) {}
        return "Opponent";
    }

    private String extractMatchIdLegacy(String line) {
        try {
            String lower = line.toLowerCase();
            int idx = lower.indexOf("match_id:");
            if (idx >= 0) {
                String after = line.substring(idx + "match_id:".length()).trim();
                int bar = after.indexOf('|');
                if (bar >= 0) after = after.substring(0, bar);
                return after.trim();
            }
        } catch (Exception ignored) {}
        return "MATCH";
    }

    private String safeB64Decode(String maybeB64) {
        try {
            if (maybeB64 == null || maybeB64.isEmpty()) return "";
            return Base64Coder.decodeString(maybeB64);
        } catch (Exception e) {
            return maybeB64;
        }
    }

    private void handleConnectionLost() {
        Gdx.app.postRunnable(() -> {
            if (staticConnectionState == ConnectionState.CONNECTED) {
                updateStaticState(ConnectionState.ERROR, I18n.t("mp.conn.error"));
                scheduleReconnection();
            }
        });
    }

    private void scheduleReconnection() {
        long now = System.currentTimeMillis();
        if (now - lastReconnectTime < 3000) return;
        lastReconnectTime = now;

        updateStaticState(ConnectionState.RECONNECTING, I18n.t("mp.conn.reconnecting"));

        connectionExecutor.submit(() -> {
            try {
                Thread.sleep(3000);
                Gdx.app.postRunnable(() -> {
                    if (staticConnectionState == ConnectionState.RECONNECTING ||
                        staticConnectionState == ConnectionState.ERROR) {
                        startConnection();
                    }
                });
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void cancelConnectionTask() {
        if (connectionTask != null && !connectionTask.isDone()) {
            connectionTask.cancel(true);
        }
    }

    private void cancelMonitorTask() {
        if (monitorTask != null && !monitorTask.isDone()) {
            monitorTask.cancel(true);
        }
        isMonitoring.set(false);
    }

    private void closeConnection() {
        try {
            if (out != null) { out.close(); out = null; }
            if (in != null) { in.close(); in = null; }
            if (socket != null) { socket.close(); socket = null; }
        } catch (IOException ignored) {}
    }

    private void disconnect() {
        synchronized (connectionLock) {
            updateStaticState(ConnectionState.DISCONNECTED, I18n.t("mp.conn.disconnected"));
            cancelConnectionTask();
            cancelMonitorTask();
            closeConnection();
            isConnecting.set(false);
        }
    }

    protected void reconnect() {
        synchronized (connectionLock) {
            if (isConnecting.get()) return;
            disconnect();
            startConnection();
        }
    }

    private static void updateStaticState(ConnectionState state, String message) {
        staticConnectionState = state;
        staticStatusMessage = (message == null) ? "" : message;
    }

    /**
     * Public helper: send a command without reading.
     * (All reads are done by the monitor thread.)
     */
    public static boolean sendCommand(String cmd) {
        if (cmd == null) return false;
        if (staticConnectionState != ConnectionState.CONNECTED) return false;
        try {
            if (out != null && !out.checkError()) {
                NetDebug.tx("MP", cmd);
                out.println(cmd);
                out.flush();
                return !out.checkError();
            }
        } catch (Exception e) {
            NetDebug.err("MP", "sendCommand exception: " + e.getMessage() + " cmd=" + cmd, e);
        }
        return false;
    }


    @Override
    public void render(float delta) {
        if (!I18n.lang().equals(lastLang)) {
            lastLang = I18n.lang();
            updateLocalizedTexts();
        }

        // -----------------------------------------------------------------
        // Invitation popup MUST be modal and MUST render last.
        // Note: a 301 invite can arrive while we are already on this screen,
        // so we enforce the input processor here, not only in show().
        // -----------------------------------------------------------------
        InvitationPopup popup = InvitationPopup.getInstance(game);
        final boolean popupVisible = popup.isVisible();
        if (popupVisible) {
            if (Gdx.input.getInputProcessor() != popup) {
                Gdx.input.setInputProcessor(popup);
            }
        } else {
            if (Gdx.input.getInputProcessor() != this) {
                Gdx.input.setInputProcessor(this);
            }
        }

        connectionTimer += delta * CONNECTION_ANIMATION_SPEED;
        uiStage.act(delta);

        // Button press-scale animation (like MainMenuScreen)
        // While popup is visible, do not animate underlying buttons.
        if (!popupVisible) {
            if (networkIndicator != null) networkIndicator.update(delta);
            if (findOpponentButton != null) findOpponentButton.update(delta);
            if (playWithFriendButton != null) playWithFriendButton.update(delta);
            if (backButton != null) backButton.update(delta);
        }

        // Update invitation popup
        popup.update(delta);

        Gdx.gl.glClearColor(0.05f, 0.05f, 0.1f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        game.getViewport().apply();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();

        Texture background = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        if (background != null) {
            batch.draw(background, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        AshParticleSystem.render(batch);

        // Title
        drawTextWithShadow(titleFont, I18n.t("mp.title"),
            MainGame.VIRTUAL_WIDTH / 2f - 220,
            MainGame.VIRTUAL_HEIGHT - 140,
            Color.CYAN, 4);

        // Nickname label
        drawTextWithShadow(font, I18n.t("mp.nickname_label"),
            MainGame.VIRTUAL_WIDTH / 2f - 140,
            MainGame.VIRTUAL_HEIGHT - 210,
            Color.YELLOW, 3);

        // Connection status (no "Active" and no "Server:" line)
        drawConnectionStatus();

        batch.end();

        drawButtons();
        drawNetworkIndicator();

        uiStage.draw();

        // IMPORTANT: render popup AFTER all UI/stage/shape rendering.
        // Otherwise menu buttons will be drawn on top of it.
        if (popupVisible) {
            batch.begin();
            popup.render(batch);
            batch.end();
        }

        AshParticleSystem.update(delta);
    }

    private void drawTextWithShadow(BitmapFont f, String text, float x, float y, Color color, int shadowOffset) {
        f.setColor(LABEL_SHADOW_COLOR);
        f.draw(batch, text, x + shadowOffset, y - shadowOffset);

        f.setColor(color);
        f.draw(batch, text, x, y);

        f.setColor(Color.WHITE);
    }

    private void drawConnectionStatus() {
        float x = MainGame.VIRTUAL_WIDTH / 2f - 140f;
        float y = MainGame.VIRTUAL_HEIGHT / 2f + 40f;

        Color c;
        String text;
        String detail = "";

        switch (staticConnectionState) {
            case CONNECTING:
                c = Color.YELLOW;
                text = I18n.t("mp.conn.connecting") + getConnectingDots();
                detail = I18n.t("mp.detail.checking_server");
                break;
            case RECONNECTING:
                c = Color.ORANGE;
                text = I18n.t("mp.conn.reconnecting") + getConnectingDots();
                detail = I18n.t("mp.detail.wait_before_retry");
                break;
            case CONNECTED:
                c = Color.GREEN;
                text = I18n.t("mp.conn.connected");

                // Используем сохраненный номер комнаты
                String codeStr = (staticRoomCode == null || staticRoomCode.isEmpty()) ? "......" : staticRoomCode;
                String fmt = I18n.t("mp.conn.number");
                if (fmt == null || fmt.trim().isEmpty() || fmt.equals("mp.conn.number")) {
                    fmt = "CONNECT NUMBER: %s";
                }
                try {
                    detail = String.format(fmt, codeStr);
                } catch (Exception e) {
                    detail = "CONNECT NUMBER: " + codeStr;
                }
                break;
            case ERROR:
                c = Color.RED;
                text = I18n.t("mp.conn.error");
                detail = staticStatusMessage;
                break;
            case DISCONNECTED:
            default:
                c = Color.GRAY;
                text = I18n.t("mp.conn.disconnected");
                detail = I18n.t("mp.detail.click_indicator");
                break;
        }

        font.getData().setScale(1.5f);
        drawTextWithShadow(font, text, x, y, c, 3);

        if (detail != null && !detail.isEmpty()) {
            font.getData().setScale(1.1f);
            drawTextWithShadow(font, detail, x, y - 50f, Color.LIGHT_GRAY, 2);
        }

        font.getData().setScale(1.0f);
    }

    private String getConnectingDots() {
        int dotCount = ((int) connectionTimer) % 4;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < dotCount; i++) sb.append('.');
        return sb.toString();
    }

    private void drawButtons() {
        boolean connected = (staticConnectionState == ConnectionState.CONNECTED);

        batch.setProjectionMatrix(game.getCamera().combined);

        // Fallback: if texture not loaded, use old shape buttons
        if (menuButtonBgTex == null) {
            shapeRenderer.setProjectionMatrix(game.getCamera().combined);

            drawEnhancedButton(findOpponentButton,
                connected ? new Color(0.2f, 0.5f, 0.2f, 0.95f) : new Color(0.4f, 0.4f, 0.4f, 0.95f),
                connected);

            drawEnhancedButton(playWithFriendButton,
                connected ? new Color(0.2f, 0.4f, 0.7f, 0.95f) : new Color(0.4f, 0.4f, 0.4f, 0.95f),
                connected);

            drawEnhancedButton(backButton,
                new Color(0.5f, 0.2f, 0.2f, 0.95f),
                true);

            batch.begin();
            Color disabledText = new Color(0.75f, 0.75f, 0.75f, 1f);
            drawButtonTextCentered(findOpponentButton, connected ? Color.WHITE : disabledText, 1.4f);
            drawButtonTextCentered(playWithFriendButton, connected ? Color.WHITE : disabledText, 1.4f);
            drawButtonTextCentered(backButton, Color.WHITE, 1.4f);
            batch.end();
            return;
        }

        batch.begin();

        drawTexturedMenuButton(findOpponentButton, connected);
        drawTexturedMenuButton(playWithFriendButton, connected);
        drawTexturedMenuButton(backButton, true);

        Color disabledText = new Color(0.75f, 0.75f, 0.75f, 1f);
        drawButtonTextCentered(findOpponentButton, connected ? Color.WHITE : disabledText, 1.4f);
        drawButtonTextCentered(playWithFriendButton, connected ? Color.WHITE : disabledText, 1.4f);
        drawButtonTextCentered(backButton, Color.WHITE, 1.4f);

        batch.end();
    }

    private void drawTexturedMenuButton(SimpleButton button, boolean enabled) {
        if (button == null || menuButtonBgTex == null) return;

        float x = button.x + button.getOffsetX();
        float y = button.y + button.getOffsetY();
        float w = button.getScaledWidth();
        float h = button.getScaledHeight();

        float alpha;
        if (!enabled) {
            alpha = 0.55f;
        } else if (button.isPressed) {
            alpha = 0.80f;
        } else if (button.isHovered) {
            alpha = 1.00f;
        } else {
            alpha = 0.95f;
        }

        float tint = enabled ? 1f : 0.70f;
        batch.setColor(tint, tint, tint, alpha);
        batch.draw(menuButtonBgTex, x, y, w, h);
        batch.setColor(Color.WHITE);
    }

    private void drawButtonTextCentered(SimpleButton button, Color textColor, float desiredScale) {
        if (button == null || font == null) return;

        String text = (button.text == null) ? "" : button.text;

        final Color oldColor = font.getColor().cpy();
        final float oldScaleX = font.getData().scaleX;
        final float oldScaleY = font.getData().scaleY;

        // account press scale offsets
        float bx = button.x + button.getOffsetX();
        float by = button.y + button.getOffsetY();
        float bw = button.getScaledWidth();
        float bh = button.getScaledHeight();

        final float padding = 22f;
        final float maxWidth = Math.max(10f, bw - padding * 2f);

        float scale = desiredScale;
        font.getData().setScale(scale);
        glyphLayout.setText(font, text);

        if (glyphLayout.width > maxWidth && glyphLayout.width > 0.0001f) {
            scale = scale * (maxWidth / glyphLayout.width);
            font.getData().setScale(scale);
            glyphLayout.setText(font, text);
        }

        float x = bx + (bw - glyphLayout.width) / 2f;
        float y = by + (bh + glyphLayout.height) / 2f;

        font.setColor(textColor);
        font.draw(batch, text, x, y);

        font.getData().setScale(oldScaleX, oldScaleY);
        font.setColor(oldColor);
    }

    private void drawEnhancedButton(SimpleButton button, Color baseColor, boolean enabled) {
        if (button == null) return;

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
        Color border = button.isPressed ? new Color(1f, 1f, 1f, 0.9f)
            : (button.isHovered && enabled ? new Color(1f, 1f, 0.8f, 0.9f) : new Color(0.9f, 0.9f, 0.9f, 0.7f));
        shapeRenderer.setColor(border);
        shapeRenderer.rect(x, y, w, h);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1);

        if (button.isHovered && enabled && !button.isPressed) {
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            shapeRenderer.setColor(new Color(1, 1, 1, 0.3f));
            shapeRenderer.rect(x + 3, y + 3, w - 6, h - 6);
            shapeRenderer.end();
        }
    }

    private void drawNetworkIndicator() {
        float x = networkIndicator.x + networkIndicator.getOffsetX();
        float y = networkIndicator.y + networkIndicator.getOffsetY();
        float w = networkIndicator.getScaledWidth();
        float r = w / 2f;
        float cx = x + r;
        float cy = y + r;

        shapeRenderer.setProjectionMatrix(game.getCamera().combined);

        // shadow
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(new Color(0, 0, 0, 0.4f));
        shapeRenderer.circle(cx + 4, cy - 4, r);
        shapeRenderer.end();

        // background
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        Color ic = getIndicatorColor();
        if (networkIndicator.isPressed) ic = ic.cpy().mul(0.7f, 0.7f, 0.7f, 1f);
        shapeRenderer.setColor(ic);
        shapeRenderer.circle(cx, cy, r);
        shapeRenderer.end();

        // border
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(Color.WHITE);
        Gdx.gl.glLineWidth(5);
        shapeRenderer.circle(cx, cy, r);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1);

        // pulse
        if (staticConnectionState == ConnectionState.CONNECTING ||
            staticConnectionState == ConnectionState.RECONNECTING) {
            float pulse = 0.7f + 0.3f * (float)Math.sin(connectionTimer * 4);
            float pr = r * pulse;

            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            shapeRenderer.setColor(1, 1, 1, 0.3f);
            shapeRenderer.circle(cx, cy, pr);
            shapeRenderer.end();
        }

        // icon
        batch.begin();
        Texture icon = getIndicatorIcon();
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

    private Color getIndicatorColor() {
        switch (staticConnectionState) {
            case CONNECTING: return new Color(1f, 0.8f, 0f, 0.9f);
            case RECONNECTING: return new Color(1f, 0.5f, 0f, 0.9f);
            case CONNECTED: return new Color(0f, 0.8f, 0f, 0.9f);
            case ERROR: return new Color(0.8f, 0f, 0f, 0.9f);
            default: return new Color(0.5f, 0.5f, 0.5f, 0.9f);
        }
    }

    private Texture getIndicatorIcon() {
        switch (staticConnectionState) {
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

        // TextField first
        if (isTouchInNameInputField(pos.x, pos.y)) {
            return uiStage.touchDown(screenX, screenY, pointer, button);
        }

        boolean connected = (staticConnectionState == ConnectionState.CONNECTED);

        if (networkIndicator.contains(pos.x, pos.y)) {
            networkIndicator.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        if (findOpponentButton.contains(pos.x, pos.y) && connected) {
            findOpponentButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        if (playWithFriendButton.contains(pos.x, pos.y) && connected) {
            playWithFriendButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        if (backButton.contains(pos.x, pos.y)) {
            backButton.isPressed = true;
            SoundManager.playButtonClick();
            return true;
        }

        return false;
    }

    private boolean isTouchInNameInputField(float touchX, float touchY) {
        if (nameInputField == null) return false;
        float x = nameInputField.getX();
        float y = nameInputField.getY();
        float w = nameInputField.getWidth();
        float h = nameInputField.getHeight();
        return touchX >= x && touchX <= x + w && touchY >= y && touchY <= y + h;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 pos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(pos);

        // Save name when leaving focus
        if (nameInputField != null && nameInputField.hasKeyboardFocus()) {
            saveAndSendPlayerName();
        }

        boolean connected = (staticConnectionState == ConnectionState.CONNECTED);

        if (networkIndicator.isPressed) {
            networkIndicator.isPressed = false;
            if (networkIndicator.contains(pos.x, pos.y)) {
                reconnect();
            }
            return true;
        }

        if (findOpponentButton.isPressed) {
            findOpponentButton.isPressed = false;
            if (findOpponentButton.contains(pos.x, pos.y) && connected) {
                saveAndSendPlayerName();

                // send only (do not read!)
                sendCommand(NetCmd.c(NetCmd.C_FIND_GAME));

                game.setScreen(new SearchingOpponentScreen(game));
            }
            return true;
        }

        if (playWithFriendButton.isPressed) {
            playWithFriendButton.isPressed = false;
            if (playWithFriendButton.contains(pos.x, pos.y) && connected) {
                saveAndSendPlayerName();

                // send only (do not read!)
                sendCommand(NetCmd.c(NetCmd.C_PLAY_WITH_FRIEND));

                game.setScreen(new PlayWithFriendScreen(game));
            }
            return true;
        }

        if (backButton.isPressed) {
            backButton.isPressed = false;
            if (backButton.contains(pos.x, pos.y)) {
                game.setScreen(new MainMenuScreen(game));
            }
            return true;
        }

        return uiStage.touchUp(screenX, screenY, pointer, button);
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer == 0) {
            Vector3 pos = new Vector3(screenX, screenY, 0);
            game.getViewport().unproject(pos);

            networkIndicator.isHovered = networkIndicator.contains(pos.x, pos.y);
            findOpponentButton.isHovered = findOpponentButton.contains(pos.x, pos.y);
            playWithFriendButton.isHovered = playWithFriendButton.contains(pos.x, pos.y);
            backButton.isHovered = backButton.contains(pos.x, pos.y);

            uiStage.touchDragged(screenX, screenY, pointer);
        }
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        Vector3 pos = new Vector3(screenX, screenY, 0);
        game.getViewport().unproject(pos);

        networkIndicator.isHovered = networkIndicator.contains(pos.x, pos.y);
        findOpponentButton.isHovered = findOpponentButton.contains(pos.x, pos.y);
        playWithFriendButton.isHovered = playWithFriendButton.contains(pos.x, pos.y);
        backButton.isHovered = backButton.contains(pos.x, pos.y);

        return false;
    }

    @Override public boolean keyDown(int keycode) { return uiStage.keyDown(keycode); }
    @Override public boolean keyUp(int keycode) { return uiStage.keyUp(keycode); }
    @Override public boolean keyTyped(char character) { return uiStage.keyTyped(character); }
    @Override public boolean scrolled(float amountX, float amountY) { return uiStage.scrolled(amountX, amountY); }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        networkIndicator.isPressed = false;
        findOpponentButton.isPressed = false;
        playWithFriendButton.isPressed = false;
        backButton.isPressed = false;
        return uiStage.touchCancelled(screenX, screenY, pointer, button);
    }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height, true);
        uiStage.getViewport().update(width, height, true);
    }

    @Override public void pause() {}
    @Override public void resume() { Gdx.input.setInputProcessor(this); }
    @Override public void hide() { Gdx.input.setInputProcessor(null); saveAndSendPlayerName(); }

    @Override
    public void dispose() {
        shapeRenderer = null;

        if (uiStage != null) uiStage.dispose();
        if (uiSkin != null) uiSkin.dispose();
        if (textFieldBackground != null) textFieldBackground.dispose();
        if (textFieldBackgroundFocused != null) textFieldBackgroundFocused.dispose();
    }

    public static void shutdown() {
        synchronized (connectionLock) {
            updateStaticState(ConnectionState.DISCONNECTED, I18n.t("mp.conn.disconnected"));

            if (connectionTask != null && !connectionTask.isDone()) connectionTask.cancel(true);
            if (monitorTask != null && !monitorTask.isDone()) monitorTask.cancel(true);

            closeConnectionStatic();

            connectionExecutor.shutdownNow();
            monitorExecutor.shutdownNow();

            isConnecting.set(false);
            isMonitoring.set(false);
            connectionId.set(0);
        }
    }

    private static void closeConnectionStatic() {
        try {
            if (out != null) { out.close(); out = null; }
            if (in != null) { in.close(); in = null; }
            if (socket != null) { socket.close(); socket = null; }
        } catch (IOException ignored) {}
    }

    /**
     * Small helper for TextField drawables.
     */
    private static final class UiDrawables {
        private static com.badlogic.gdx.scenes.scene2d.utils.Drawable createCursor(BitmapFont font) {
            Pixmap cursorPixmap = new Pixmap(4, (int)(font.getLineHeight() * 1.2f), Pixmap.Format.RGBA8888);
            cursorPixmap.setColor(new Color(1f, 1f, 1f, 0.8f));
            cursorPixmap.fill();
            com.badlogic.gdx.scenes.scene2d.utils.Drawable cursor =
                new com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable(
                    new com.badlogic.gdx.graphics.g2d.Sprite(new Texture(cursorPixmap)));
            cursorPixmap.dispose();
            return cursor;
        }

        private static com.badlogic.gdx.scenes.scene2d.utils.Drawable createSelection() {
            Pixmap selectionPixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            selectionPixmap.setColor(new Color(0.3f, 0.5f, 0.8f, 0.5f));
            selectionPixmap.fill();
            com.badlogic.gdx.scenes.scene2d.utils.Drawable selection =
                new com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable(
                    new com.badlogic.gdx.graphics.g2d.Sprite(new Texture(selectionPixmap)));
            selectionPixmap.dispose();
            return selection;
        }
    }
}
