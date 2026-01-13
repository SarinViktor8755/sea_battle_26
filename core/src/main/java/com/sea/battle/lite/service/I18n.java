package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.files.FileHandle;
import java.util.Properties;

public class I18n {
    private static String currentLang = "en";
    private static java.util.Map<String, String> strings = new java.util.HashMap<>();

    public static void init() {
        // Загружаем язык из настроек
        Preferences prefs = Gdx.app.getPreferences("sea_battle_prefs");
        String savedLang = prefs.getString("language", "en");
        setLanguage(savedLang);
    }

    public static void setLanguage(String lang) {
        currentLang = lang;

        // Сохраняем в настройках
        Preferences prefs = Gdx.app.getPreferences("sea_battle_prefs");
        prefs.putString("language", lang);
        prefs.flush();

        // Загружаем строки
        loadLanguage(lang);
    }

    public static String lang() {
        return currentLang;
    }

    public static String t(String key) {
        String value = strings.get(key);
        return value != null ? value : key;
    }

    private static void loadLanguage(String lang) {
        strings.clear();

        String fileName = "i18n/strings" + (lang.equals("en") ? "" : "_" + lang) + ".properties";
        FileHandle file = Gdx.files.internal(fileName);

        if (file.exists()) {
            try {
                Properties props = new Properties();
                props.load(file.read());

                for (String key : props.stringPropertyNames()) {
                    strings.put(key, props.getProperty(key));
                }

                System.out.println("Loaded " + strings.size() + " strings for language: " + lang);
            } catch (Exception e) {
                System.err.println("Error loading language file: " + fileName);
                e.printStackTrace();
            }
        } else {
            System.err.println("Language file not found: " + fileName);
        }
    }
}
