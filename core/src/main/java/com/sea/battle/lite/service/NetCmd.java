package com.sea.battle.lite.service;

/**
 * Compact client-server command list to reduce traffic.
 *
 * Format:
 *   Client -> Server:  "<code>|<payload...>"
 *   Server -> Client:  "<code>|<payload...>"
 *
 * IMPORTANT:
 *  - For simplicity we keep payloads pipe-separated text.
 *  - Names can be Base64 (libGDX Base64Coder compatible).
 */
public final class NetCmd {

    private NetCmd() {}

    // Client -> Server
    public static final int C_FIND_GAME        = 10; // start random matchmaking
    public static final int C_CANCEL_SEARCH    = 11; // cancel matchmaking
    public static final int C_PLAY_WITH_FRIEND = 12; // friend mode init (create/join room later)
    public static final int C_PING             = 15; // optional numeric ping

    // Server -> Client
    public static final int S_PONG        = 100;
    public static final int S_SEARCHING   = 101; // optional: still searching
    public static final int S_MATCH_FOUND = 103; // 103|matchId|b64(opponentName)|placeSeconds
    public static final int S_ROOM_ID     = 104; // 104|roomId
    public static final int S_INVIDE     = 301; // 104|INVIDE
    public static String c(int code, String... parts) {
        StringBuilder sb = new StringBuilder();
        sb.append(code);
        if (parts != null) {
            for (String p : parts) {
                sb.append('|');
                if (p != null) sb.append(p);
            }
        }
        return sb.toString();
    }

    public static int tryParseCode(String s) {
        if (s == null) return -1;
        s = s.trim();
        if (s.isEmpty()) return -1;
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }
}
