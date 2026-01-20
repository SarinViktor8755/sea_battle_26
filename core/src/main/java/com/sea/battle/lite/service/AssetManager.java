package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.utils.ObjectMap;

public class AssetManager {


    private static AssetManager instance;
    private final com.badlogic.gdx.assets.AssetManager manager;
    private final ObjectMap<String, Texture> textures;
    private final ObjectMap<String, Sound> sounds;
    private final ObjectMap<String, BitmapFont> fonts;
    private Music backgroundMusic;

    // === Ключи текстур ===
    public static final String BUTTON_SMALL = "littel_button";
    public static final String CONNECT = "connect_icon";
    public static final String BACKGROUND = "background";
    public static final String SHIP_CELL = "ship_cell";
    public static final String WATER = "water";
    public static final String OPEN_FREE = "open_free";
    public static final String OPEN_DEATH = "open_death";
    public static final String DEATH = "death";
    public static final String WATER_PARTICLE = "water_particle";
    public static final String FIRE_PARTICLE = "fire_particle";
    public static final String TITLE_LOGO = "tile.png";
    public static final String BG_BATTLE = "20260110.png";
    public static final String MUTE = "mute_icon.png";
    public static final String UNMUTE = "unmute_icon.png";

    public static final String TILE_RU = "tile.png";
    public static final String TILE_EN = "tile_en.png";

    private static final String FONT_TTF = "font/fondOne.ttf";

    public static final String MENU_BUTTON_BG = "menu_button_bg";
    public static final String LIST_STATISTIC = "list_statistic";

    private AssetManager() {
        manager = new com.badlogic.gdx.assets.AssetManager();
        textures = new ObjectMap<>();
        sounds = new ObjectMap<>();
        fonts = new ObjectMap<>();
    }

    public static AssetManager getInstance() {
        if (instance == null) {
            instance = new AssetManager();
        }
        return instance;
    }

    public com.badlogic.gdx.assets.AssetManager getManager() {
        return manager;
    }

    public void loadAll() {
        // Текстуры
        loadTexture("20260110.png", BG_BATTLE);
        loadTexture("tile.png", TITLE_LOGO);
        loadTexture("connect_icon.png", CONNECT);
        loadTexture("backGroundMenu.png", BACKGROUND);
        loadTexture("a.png", SHIP_CELL);
        loadTexture("b.png", WATER);
        loadTexture("OPEN_FREE.png", OPEN_FREE);
        loadTexture("OPEN_DEATH.png", OPEN_DEATH);
        loadTexture("death.png", DEATH);
        loadTexture("wp.png", WATER_PARTICLE);
        loadTexture("fp.png", FIRE_PARTICLE);
        loadTexture("mute_icon.png", MUTE);
        loadTexture("unmute_icon.png", UNMUTE);

        loadTexture("button.png", MENU_BUTTON_BG);
        loadTexture("list_statistic.png", LIST_STATISTIC);
        loadTexture("littel_button.png", BUTTON_SMALL);

        // Звуки
        loadSoundInPriority("water_hit", "bulk");
        loadSoundInPriority("ship_hit", "ship_hit");
        loadSoundInPriority("ship_destroy", "ship_destroy");
        loadSoundInPriority("button_click", "button_click");

        // 🎵 Музыка — раскомментировано!
        loadMusic("music_ost.mp3"); // ← должно быть раскомментировано!

        // Шрифты
        createTtfFonts();
        loadTexture("tile.png", TILE_RU);
        loadTexture("tile_en.png", TILE_EN);

        manager.finishLoading();
        System.out.println("Assets loaded successfully");

        manager.finishLoading();
        System.out.println("Assets loaded successfully");


    }


    public String getTitleLogoKey() {
        return "en".equalsIgnoreCase(I18n.lang()) ? TILE_EN : TILE_RU;
    }

    private void loadTexture(String file, String key) {
        try {
            if (Gdx.files.internal(file).exists()) {
                manager.load(file, Texture.class);
                manager.finishLoadingAsset(file);
                Texture texture = manager.get(file, Texture.class);
                texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                textures.put(key, texture);
            } else {
                System.out.println("Texture not found: " + file);
            }
        } catch (Exception e) {
            System.err.println("Error loading texture " + file + ": " + e.getMessage());
        }
    }

    private void loadSoundInPriority(String key, String baseName) {
        String[] extensions = {".ogg", ".wav", ".mp3"};
        for (String ext : extensions) {
            String filename = baseName + ext;
            if (Gdx.files.internal(filename).exists()) {
                try {
                    manager.load(filename, Sound.class);
                    manager.finishLoadingAsset(filename);
                    sounds.put(key, manager.get(filename, Sound.class));
                    return;
                } catch (Exception e) {
                    System.err.println("Error loading sound " + filename + ": " + e.getMessage());
                }
            }
        }
        System.out.println("Sound not found: " + baseName + " (tried .ogg, .wav, .mp3)");
    }

    private void loadMusic(String file) {
        try {
            if (Gdx.files.internal(file).exists()) {
                manager.load(file, Music.class);
                manager.finishLoadingAsset(file);
                backgroundMusic = manager.get(file, Music.class);
                backgroundMusic.setLooping(true);
                backgroundMusic.setVolume(0.7f);
                System.out.println("✅ Music loaded: " + file);
            } else {
                System.out.println("❌ Music file not found: " + file);
            }
        } catch (Exception e) {
            System.err.println("Error loading music " + file + ": " + e.getMessage());
        }
    }

    private void createSimpleFonts() {
        fonts.put("normal", new BitmapFont());
        fonts.put("title", new BitmapFont());
        fonts.put("large", new BitmapFont());
        fonts.put("small", new BitmapFont());
        // Масштабирование (если нужно — лучше делать в рендере)
    }

    // === Геттеры ===
    public Texture getTexture(String key) { return textures.get(key); }
    public Sound getSound(String key) { return sounds.get(key); }
    public BitmapFont getFont(String key) { return fonts.get(key); }
    public Music getBackgroundMusic() { return backgroundMusic; } // ← важный геттер

    public void dispose() {
        System.out.println("Disposing AssetManager...");
        if (backgroundMusic != null) {
            backgroundMusic.stop();
            backgroundMusic.dispose();
        }
        for (BitmapFont font : fonts.values()) font.dispose();
        manager.dispose();
        textures.clear();
        sounds.clear();
        fonts.clear();
        instance = null;
    }

    // Символы: латиница (DEFAULT_CHARS) + кириллица + типографика
    private static final String CYRILLIC =
        "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ" +
            "абвгдеёжзийклмнопрстуфхцчшщъыьэюя";

    private static final String EXTRA =
        "№«»—–…•×÷€™“”\"'✓✔☑♪♬";

    private static final String FONT_CHARS =
        com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.DEFAULT_CHARS
            + CYRILLIC + EXTRA;

    private void createTtfFonts() {
        // Если TTF не найден — откатимся на дефолтные шрифты, чтобы игра не падала
        if (!Gdx.files.internal(FONT_TTF).exists()) {
            System.out.println("❌ Font not found: " + FONT_TTF + " -> fallback to BitmapFont()");
            createSimpleFonts(); // ваш старый метод можно оставить как fallback
            return;
        }

        FreeTypeFontGenerator gen = null;
        try {
            gen = new FreeTypeFontGenerator(Gdx.files.internal(FONT_TTF));

            fonts.put("small",  gen.generateFont(makeFontParam(12)));
            fonts.put("normal", gen.generateFont(makeFontParam(16)));
            fonts.put("large",  gen.generateFont(makeFontParam(20)));
            fonts.put("title",  gen.generateFont(makeFontParam(28)));

            System.out.println("✅ TTF fonts generated from: " + FONT_TTF);
        } catch (Exception e) {
            System.err.println("Error generating TTF fonts: " + e.getMessage());
            createSimpleFonts();
        } finally {
            if (gen != null) gen.dispose();
        }
    }

    private FreeTypeFontGenerator.FreeTypeFontParameter makeFontParam(int sizePx) {
        FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
        p.size = sizePx;
        p.characters = FONT_CHARS;

        // Фильтры + mipmaps для приятного масштабирования
        p.genMipMaps = true;
        p.minFilter = Texture.TextureFilter.MipMapLinearLinear;
        p.magFilter = Texture.TextureFilter.Linear;

        // Читаемость на фоне
        p.color = Color.WHITE;
        p.borderWidth = 1;
        p.borderColor = new Color(0, 0, 0, 0.25f);
        p.shadowOffsetX = 2;
        p.shadowOffsetY = 2;
        p.shadowColor = new Color(0, 0, 0, 0.35f);

        p.kerning = true;

        p.shadowOffsetX = 1;
        p.shadowOffsetY = 1;
        p.borderWidth = 1;
        return p;
    }
}

