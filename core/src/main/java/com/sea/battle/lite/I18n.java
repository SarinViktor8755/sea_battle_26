package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

/**
 * I18n helper.
 *
 * IMPORTANT: properties are loaded as UTF-8 (not ISO-8859-1),
 * so you can store Russian strings directly without \\uXXXX escapes.
 */
public class I18n {

    private static Properties props = new Properties();
    private static String currentLang = "en";

    public static void load(String lang) {
        if (lang == null || lang.trim().isEmpty()) {
            lang = "en";
        }
        currentLang = lang;

        props.clear();

        String fileName = "i18n/strings_" + lang + ".properties";
        FileHandle fh = Gdx.files.internal(fileName);

        if (!fh.exists()) {
            // fallback
            fileName = "i18n/strings_en.properties";
            fh = Gdx.files.internal(fileName);
            currentLang = "en";
        }

        try (Reader reader = new InputStreamReader(fh.read(), StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static String t(String key) {
        if (key == null) return "";
        return props.getProperty(key, key);
    }

    public static String lang() {
        return currentLang;
    }
}
