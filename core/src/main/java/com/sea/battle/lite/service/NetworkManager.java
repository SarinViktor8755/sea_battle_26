package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.Base64Coder;
import com.sea.battle.lite.multiplayer.MultiplayerScreen;

/**
 * NetworkManager (client-side protocol dispatcher).
 *
 * IMPORTANT:
 *  - There must be EXACTLY ONE TCP connection to the server.
 *  - That connection is maintained by MultiplayerScreen's headless net driver.
 *  - NetworkManager does NOT open its own sockets anymore.
 *  - MultiplayerScreen.parseIncomingLine(...) must forward every incoming line to NetworkManager.ingestLine(...).
 *
 * Outgoing commands are sent via MultiplayerScreen.sendCommand(...).
 */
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
    private static String playerName = "Player";
    private static String token = "";
    private static String version = "1.0";

    private static String yourRoomCode = "";
    private static String currentRoomCode = "";
    private static String opponentName = "";

    private static volatile String lastStatusMessage = "";

    private static final String PREFS_NAME = "sea_battle_net";
    private static final String PREF_TOKEN = "token";
    private static final String PREF_NAME = "name";

    private NetworkManager() {}

    // ---- public API (compat) ----

    /** Called once at app start (optional). */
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

    public static boolean isConnected() {
        return MultiplayerScreen.getSharedConnectionState() == MultiplayerScreen.ConnectionState.CONNECTED;
    }

    public static String getYourRoomCode() { return yourRoomCode; }
    public static String getCurrentRoomCode() { return currentRoomCode; }
    public static String getOpponentName() { return opponentName; }
    public static String getLastStatusMessage() { return lastStatusMessage; }

    /** No-op now (single shared socket is owned by MultiplayerScreen). */
    public static void connectIfNeeded() { /* intentional no-op */ }

    /** No-op now (socket owned by MultiplayerScreen). */
    public static void shutdown() { /* intentional no-op */ }

    /** No-op now (socket owned by MultiplayerScreen). */
    public static void disconnect() { /* intentional no-op */ }

    // ---- friend-flow commands ----

    /** Request/create your room (server replies: 104|XXXXXX). */
    public static void startPlayWithFriend() {
        sendLine("12");
    }

    /** Join friend room by 6-digit code. */
    public static void joinRoom(String code) {
        code = (code == null) ? "" : code.trim();
        sendLine("JOIN|" + code);
    }

    /** Send placement (Base64 30 bytes). */
    public static void sendPlacement(String placementB64) {
        sendLine("PLACEMENT|" + ((placementB64 == null) ? "" : placementB64.trim()));
    }

    /** Shoot: x=col, y=row. */
    public static void sendShot(int colX, int rowY) {
        sendLine("SHOT|" + colX + "|" + rowY);
    }

    /** Leave current room. */
    public static void leave() {
        sendLine("LEAVE");
    }

    // ---- incoming protocol dispatcher ----

    /**
     * Called by MultiplayerScreen.parseIncomingLine(line) for EVERY incoming line.
     * This method updates internal state and triggers callbacks for placement/battle screens.
     */
    public static void ingestLine(String line) {
        if (line == null) return;
        line = line.trim();
        if (line.isEmpty()) return;

        lastStatusMessage = line;

        // numeric protocol: CODE|...
        String[] p = line.split("\\|");
        int code = toInt(p[0]);

        switch (code) {
            case 104: { // room code
                yourRoomCode = (p.length >= 2) ? p[1].trim() : "";
                if (onRoomCode != null) onRoomCode.onRoomCode(yourRoomCode);
                break;
            }
            case 106: { // paired / joined room: 106|b64OppName|roomCode
                String opp = (p.length >= 2) ? unb64(p[1].trim()) : "";
                String room = (p.length >= 3) ? p[2].trim() : "";
                if (!room.isEmpty()) currentRoomCode = room;
                if (!opp.isEmpty()) opponentName = opp;

                if (onPaired != null) onPaired.onPaired(currentRoomCode, opponentName);
                break;
            }
            case 201: { // readiness: 201|yourReady|oppReady|b64OppName
                boolean you = (p.length >= 2) && "1".equals(p[1].trim());
                boolean oppReady = (p.length >= 3) && "1".equals(p[2].trim());
                String opp = (p.length >= 4) ? unb64(p[3].trim()) : "";

                if (!opp.isEmpty()) opponentName = opp;

                if (onPlacementStatus != null) onPlacementStatus.onStatus(you, oppReady, opponentName);
                break;
            }
            case 202: { // start battle: 202|yourTurn|b64OppName
                boolean yourTurn = (p.length >= 2) && "1".equals(p[1].trim());
                String opp = (p.length >= 3) ? unb64(p[2].trim()) : "";
                if (!opp.isEmpty()) opponentName = opp;

                if (onMatchStart != null) onMatchStart.onStart(yourTurn, opponentName);
                break;
            }
            case 211: // you shot: 211|x|y|res|shipLen|yourTurnNow
            case 212: { // opponent shot: 212|x|y|res|shipLen|yourTurnNow
                boolean youAreShooter = (code == 211);
                int x = (p.length >= 2) ? toInt(p[1].trim()) : 0;
                int y = (p.length >= 3) ? toInt(p[2].trim()) : 0;
                String res = (p.length >= 4) ? p[3].trim() : "";
                int shipLen = (p.length >= 5) ? toInt(p[4].trim()) : 0;
                boolean yourTurnNow = (p.length >= 6) && "1".equals(p[5].trim());

                if (onShotResult != null) onShotResult.onShot(youAreShooter, x, y, res, shipLen, yourTurnNow);
                break;
            }
            case 220: { // game over: 220|you|b64Opp OR 220|opponent|b64Opp
                boolean youWin = (p.length >= 2) && "you".equalsIgnoreCase(p[1].trim());
                String opp = (p.length >= 3) ? unb64(p[2].trim()) : "";
                if (!opp.isEmpty()) opponentName = opp;

                if (onGameOver != null) onGameOver.onGameOver(youWin, opponentName);
                break;
            }
            case 802: { // opponent disconnected: 802|b64OppName
                String opp = (p.length >= 2) ? unb64(p[1].trim()) : "";
                if (!opp.isEmpty()) opponentName = opp;

                // Treat as disconnect from match: return to MultiplayerScreen from placement/battle
                if (onDisconnected != null) onDisconnected.onDisconnected("opponent_left");
                break;
            }
            case 303: { // legacy text reason: 303|opponent_left
                if (onDisconnected != null) onDisconnected.onDisconnected("opponent_left");
                break;
            }
            case 900: { // server error: 900|error_code
                // Keep lastStatusMessage; UI screens decide what to do.
                break;
            }
            default:
                // ignore
                break;
        }
    }

    // ---- helpers ----

    private static void sendLine(String cmd) {
        if (cmd == null) return;
        boolean ok = MultiplayerScreen.sendCommand(cmd);
        if (!ok) {
            // If UI wants to handle reconnection: notify
            if (onDisconnected != null) onDisconnected.onDisconnected("send_failed");
        }
    }

    private static Preferences prefs() {
        return Gdx.app.getPreferences(PREFS_NAME);
    }

    private static String unb64(String s) {
        try {
            if (s == null || s.isEmpty()) return "";
            return Base64Coder.decodeString(s);
        } catch (Exception e) {
            return "";
        }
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
