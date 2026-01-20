package com.sea.battle.lite.service;

import java.util.Date;
import java.util.Locale;

public final class NetDebug {
    private NetDebug() {}

    /** Включить/выключить всё логирование сети */
    public static volatile boolean ENABLED = true;

    /** Скрывать heartbeat (ping/pong), чтобы не засорять консоль */
    public static volatile boolean HIDE_HEARTBEAT = false;

    /** Маскировать токены в строках вида TOKEN:xxxx или "token":"xxxx" */
    public static volatile boolean MASK_TOKENS = true;

    /** Ограничение длины выводимой строки (0 = без ограничений) */
    public static volatile int MAX_LEN = 400;

    public static void tx(String channel, String line) {
        if (!ENABLED) return;
        if (line == null) line = "null";
        if (HIDE_HEARTBEAT && isHeartbeat(line)) return;
        System.out.println(ts() + " [" + channel + "] >> " + sanitize(line));
    }

    public static void rx(String channel, String line) {
        if (!ENABLED) return;
        if (line == null) line = "null";
        if (HIDE_HEARTBEAT && isHeartbeat(line)) return;
        System.out.println(ts() + " [" + channel + "] << " + sanitize(line));
    }

    public static void err(String channel, String msg, Throwable t) {
        System.err.println(ts() + " [" + channel + "] !! " + msg);
        if (t != null) t.printStackTrace();
    }

    private static String ts() {
        // HH:MM:SS.mmm
        return String.format(Locale.US, "%tT.%<tL", new Date());
    }

    private static boolean isHeartbeat(String s) {
        String t = s.trim().toLowerCase(Locale.ROOT);
        // legacy ping/pong
        if (t.equals("ping") || t.equals("pong")) return true;
        // numeric ping/pong по вашему NetCmd: 15 / 100
        if (t.equals("15") || t.startsWith("15|")) return true;
        if (t.equals("100") || t.startsWith("100|")) return true;
        return false;
    }

    private static String sanitize(String s) {
        String out = s;

        if (MASK_TOKENS) {
            // TOKEN:xxxx|...  -> TOKEN:***
            out = out.replaceAll("(?i)TOKEN:[^|\\s]+", "TOKEN:***");
            // "token":"xxxx" -> "token":"***"
            out = out.replaceAll("(?i)\"token\"\\s*:\\s*\"[^\"]+\"", "\"token\":\"***\"");
        }

        if (MAX_LEN > 0 && out.length() > MAX_LEN) {
            int cut = MAX_LEN;
            out = out.substring(0, cut) + "...(" + (s.length() - cut) + " more)";
        }
        return out;
    }
}

