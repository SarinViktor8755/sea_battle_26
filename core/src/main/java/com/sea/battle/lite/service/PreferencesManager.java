package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;

public class PreferencesManager {
    private static final String PREFS_NAME = "sea_battle_prefs";
    private static final String KEY_PLAYER_NAME = "player_name";

    private static Preferences prefs;

    private static Preferences getPrefs() {
        if (prefs == null) {
            prefs = Gdx.app.getPreferences(PREFS_NAME);
        }
        return prefs;
    }

    public static void savePlayerName(String name) {
        if (name != null && !name.trim().isEmpty()) {
            getPrefs().putString(KEY_PLAYER_NAME, name.trim());
            getPrefs().flush(); // Сохраняем на диск
        }
    }

    public static String getPlayerName() {
        return getPrefs().getString(KEY_PLAYER_NAME, "Player");
    }

    public static void clearAll() {
        getPrefs().clear();
        getPrefs().flush();
    }

    private static final String KEY_LANG = "lang";

    public static void saveLanguage(String lang) {
        getPrefs().putString(KEY_LANG, lang);
        getPrefs().flush();
    }

    public static String getLanguage() {
        return getPrefs().getString(KEY_LANG, "en");
    }
}
