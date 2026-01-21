package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.Base64Coder;
import com.sea.battle.lite.multiplayer.MultiplayerScreen;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class NetworkManager {


    public interface OnRoomCode { void onRoomCode(String code); }
    public interface OnPaired { void onPaired(String roomCode, String opponentName); }
    public interface OnPlacementStatus { void onStatus(boolean youReady, boolean oppReady, String opponentName); }
    public interface OnMatchStart { void onStart(boolean yourTurn, String opponentName); }
    public interface OnShotResult { void onShot(boolean youAreShooter, int colX, int rowY, String result, int shipLen, boolean yourTurnNow); }
    public interface OnGameOver { void onGameOver(boolean youWin, String opponentName); }
    public interface OnDisconnected { void onDisconnected(String reason); }

    private static OnRoomCode onRoomCode;
    private static OnPaired onPaired;
    private static OnPlacementStatus onPlacementStatus;
    private static OnMatchStart onMatchStart;
    private static OnShotResult onShotResult;
    private static OnGameOver onGameOver;
    private static OnDisconnected onDisconnected;

    public static void setOnRoomCode(OnRoomCode cb) { onRoomCode = cb; }
    public static void setOnPaired(OnPaired cb) { onPaired = cb; }
    public static void setOnPlacementStatus(OnPlacementStatus cb) { onPlacementStatus = cb; }
    public static void setOnMatchStart(OnMatchStart cb) { onMatchStart = cb; }
    public static void setOnShotResult(OnShotResult cb) { onShotResult = cb; }
    public static void setOnGameOver(OnGameOver cb) { onGameOver = cb; }
    public static void setOnDisconnected(OnDisconnected cb) { onDisconnected = cb; }

    // ---- state ----
    private static final ConcurrentLinkedQueue<String> inbox = new ConcurrentLinkedQueue<>();

    private static Socket socket;
    private static BufferedReader in;
    private static PrintWriter out;
    private static Thread readerThread;

    private static volatile boolean connected = false;


    private static String playerName = "Player";
    private static String token = "";
    private static String version = "1.0";

    private static String yourRoomCode = "";
    private static String currentRoomCode = "";
    private static String opponentName = "";

    private static volatile String lastStatusMessage = "";

    private static final String PREFS_NAME = "sea_battle_net";
    private static final String PREF_TOKEN = "token";
    private static final String PREF_HOST = "host";
    private static final String PREF_PORT = "port";
    private static final String PREF_NAME = "name";

    private NetworkManager() {}

    // ---- public API ----

    public static void initialize(String name) {
        Preferences p = prefs();
        if (name != null && !name.trim().isEmpty()) {
            playerName = name.trim();
            p.putString(PREF_NAME, playerName).flush();
        } else {
            playerName = p.getString(PREF_NAME, playerName);
        }


        token = p.getString(PREF_TOKEN, "");
        if (token == null || token.length() < 16) {
            token = TokenGenerator.generateToken(24);
            p.putString(PREF_TOKEN, token).flush();
        }
    }

//    public static void setServer(String h, int p) {
//        if (h != null && !h.trim().isEmpty()) host = h.trim();
//        if (p > 0) port = p;
//        prefs().putString(PREF_HOST, host).putInteger(PREF_PORT, port).flush();
//    }

    public static boolean isConnected() { return connected; }
    public static String getYourRoomCode() { return yourRoomCode; }
    public static String getOpponentName() { return opponentName; }
    public static String getLastStatusMessage() { return lastStatusMessage; }

    /** Очередь входящих строк (если хотите поллить в render()). */
    public static String pollMessage() { return inbox.poll(); }

    public static void connectIfNeeded() {
        if (connected) return;
        connect();
    }


    public static void shutdown() {
        disconnect();
    }

    public static void disconnect() {
        try { connected = false; } catch (Exception ignored) {}
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        socket = null; in = null; out = null;
        if (readerThread != null) {
            try { readerThread.interrupt(); } catch (Exception ignored) {}
            readerThread = null;
        }
    }

    // ---- friend-flow commands ----

    /** Запросить/создать вашу комнату (сервер пришлёт 104|XXXXXX). */
    public static void startPlayWithFriend() {
        connectIfNeeded();
        sendLine("PLAYWITHFRIEND");
    }

    /** Присоединиться к комнате друга по 6-значному коду. */
    public static void joinRoom(String code) {
        connectIfNeeded();
        code = (code == null) ? "" : code.trim();
        sendLine("JOIN|" + code);
    }

    /** Отправить расстановку (Base64 30 bytes). */
    public static void sendPlacement(String placementB64) {
        connectIfNeeded();
        sendLine("PLACEMENT|" + placementB64);
    }

    /** Выстрел: x=колонка (0..9), y=строка (0..9). */
    public static void sendShot(int colX, int rowY) {
        connectIfNeeded();
        sendLine("SHOT|" + colX + "|" + rowY);
    }

    public static void leaveRoom() {
        connectIfNeeded();
        sendLine("LEAVE");
        currentRoomCode = "";
        opponentName = "";
    }

    // ---- internal ----

    private static void connect() {
        try {
            socket = new Socket(MultiplayerScreen.SERVER_HOST, MultiplayerScreen.SERVER_PORT);
            socket.setTcpNoDelay(true);

            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new PrintWriter(socket.getOutputStream(), true);

            connected = true;
            lastStatusMessage = "connected";

            // handshake
            String hello = "NAME:" + b64(playerName) + "|TOKEN:" + b64(token) + "|VERSION:" + version;
            sendLine(hello);

            readerThread = new Thread(NetworkManager::readerLoop, "NetReader");
            readerThread.setDaemon(true);
            readerThread.start();

        } catch (Exception e) {
            connected = false;
            lastStatusMessage = "connect_error: " + e.getMessage();
            if (onDisconnected != null) onDisconnected.onDisconnected("connect_error");
        }
    }

    private static void readerLoop() {
        try {
            String line;
            while (connected && (line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;

                NetDebug.rx("NET", line);     // <<< ВХОДЯЩЕЕ

                inbox.add(line);
                handleLine(line);
            }
        } catch (Exception e) {
            NetDebug.err("NET", "readerLoop exception: " + e.getMessage(), e);
        } finally {
            boolean wasConnected = connected;
            connected = false;
            if (wasConnected) {
                if (onDisconnected != null) onDisconnected.onDisconnected("disconnect");
            }
        }
    }


    private static void handleLine(String line) {
        lastStatusMessage = line;

        // 104|<yourCode>
        if (line.startsWith("104|")) {
            yourRoomCode = safePart(line, 1);
            if (onRoomCode != null) onRoomCode.onRoomCode(yourRoomCode);
            return;
        }

        // 106|<b64(opponentName)>|<roomCode>   (paired)
        if (line.startsWith("106|")) {
            String oppB64 = safePart(line, 1);
            String room = safePart(line, 2);
            opponentName = unb64(oppB64);
            currentRoomCode = room;
            if (onPaired != null) onPaired.onPaired(currentRoomCode, opponentName);
            return;
        }

        // 201|<youReady 0/1>|<oppReady 0/1>|<b64(oppName)>
        if (line.startsWith("201|")) {
            boolean youReady = "1".equals(safePart(line, 1));
            boolean oppReady = "1".equals(safePart(line, 2));
            String opp = unb64(safePart(line, 3));
            if (!opp.isEmpty()) opponentName = opp;
            if (onPlacementStatus != null) onPlacementStatus.onStatus(youReady, oppReady, opponentName);
            return;
        }

        // 202|<yourTurn 0/1>|<b64(oppName)>  (match start)
        if (line.startsWith("202|")) {
            boolean yourTurn = "1".equals(safePart(line, 1));
            String opp = unb64(safePart(line, 2));
            if (!opp.isEmpty()) opponentName = opp;
            if (onMatchStart != null) onMatchStart.onStart(yourTurn, opponentName);
            return;
        }

        // 211|x|y|<miss|hit|sunk|win>|shipLen|<yourTurn 0/1>  (to shooter)
        if (line.startsWith("211|")) {
            int x = toInt(safePart(line, 1));
            int y = toInt(safePart(line, 2));
            String result = safePart(line, 3);
            int shipLen = toInt(safePart(line, 4));
            boolean yourTurn = "1".equals(safePart(line, 5));
            if (onShotResult != null) onShotResult.onShot(true, x, y, result, shipLen, yourTurn);
            return;
        }

        // 212|x|y|<miss|hit|sunk|lose>|shipLen|<yourTurn 0/1> (to defender)
        if (line.startsWith("212|")) {
            int x = toInt(safePart(line, 1));
            int y = toInt(safePart(line, 2));
            String result = safePart(line, 3);
            int shipLen = toInt(safePart(line, 4));
            boolean yourTurn = "1".equals(safePart(line, 5));
            if (onShotResult != null) onShotResult.onShot(false, x, y, result, shipLen, yourTurn);
            return;
        }

        // 220|<you|opponent>|<b64(oppName)>
        if (line.startsWith("220|")) {
            String who = safePart(line, 1);
            String opp = unb64(safePart(line, 2));
            if (!opp.isEmpty()) opponentName = opp;
            boolean youWin = "you".equalsIgnoreCase(who);
            if (onGameOver != null) onGameOver.onGameOver(youWin, opponentName);
            return;
        }

        // 230|<disconnect|timeout>
        if (line.startsWith("230|")) {
            String reason = safePart(line, 1);
            if (onDisconnected != null) onDisconnected.onDisconnected(reason);
        }
    }

    private static void sendLine(String line) {
        try {
            if (!connected || out == null) return;

            NetDebug.tx("NET", line);        // >>> ИСХОДЯЩЕЕ

            out.println(line);
            out.flush();
        } catch (Exception e) {
            NetDebug.err("NET", "sendLine exception: " + e.getMessage(), e);
        }
    }


    private static Preferences prefs() {
        return Gdx.app.getPreferences(PREFS_NAME);
    }

    private static String b64(String s) {
        if (s == null) s = "";
        return Base64Coder.encodeString(s);
    }

    private static String unb64(String s) {
        try {
            if (s == null || s.isEmpty()) return "";
            return Base64Coder.decodeString(s);
        } catch (Exception e) {
            return "";
        }
    }

    private static String safePart(String line, int idx) {
        String[] p = line.split("\\|");
        return (idx >= 0 && idx < p.length) ? p[idx] : "";
    }

    private static int toInt(String s) {
        try { return Integer.parseInt(s); } catch (Exception e) { return 0; }
    }

    /** простой генератор токена без внешних зависимостей */
    private static final class TokenGenerator {
        private static final char[] ALPH = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();
        static String generateToken(int n) {
            StringBuilder sb = new StringBuilder(n);
            for (int i = 0; i < n; i++) {
                int r = (int)(Math.random() * ALPH.length);
                sb.append(ALPH[r]);
            }
            return sb.toString();
        }
    }
}
