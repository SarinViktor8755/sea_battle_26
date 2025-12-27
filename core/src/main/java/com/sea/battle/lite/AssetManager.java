package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.utils.ObjectMap;

public class AssetManager {
    private static AssetManager instance;
    private final com.badlogic.gdx.assets.AssetManager manager;
    private final ObjectMap<String, Texture> textures;
    private final ObjectMap<String, Sound> sounds;
    private final ObjectMap<String, BitmapFont> fonts;
    private Music backgroundMusic;

    // Константы для ключей


    public static final String CONNECT = "connect_icon";
    public static final String BACKGROUND = "background";
    public static final String SHIP_CELL = "ship_cell";
    public static final String WATER = "water";
    public static final String OPEN_FREE = "open_free";
    public static final String OPEN_DEATH = "open_death";
    public static final String DEATH = "death";
    public static final String WATER_PARTICLE = "water_particle";
    public static final String FIRE_PARTICLE = "fire_particle";

    // В класс AssetManager добавьте константы
    public static final String TITLE_LOGO = "tile.png";
    public static final String BG_BATTLE = "bg_game.jpg";

    public static final String MUTE = "mute_icon.png";
    public static final String UNMUTE = "unmute_icon.png";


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
      //  System.out.println("Loading assets...");
        loadTexture("bg_game.jpg", BG_BATTLE);
        loadTexture("tile.png", TITLE_LOGO);
        loadTexture("connect_icon.png", CONNECT);
        // В методе loadTextures():


        loadTexture("tile.png", TITLE_LOGO);
        // Загружаем текстуры
        loadTexture("backGroundMenu.png", BACKGROUND);
        loadTexture("a.png", SHIP_CELL);
        loadTexture("b.png", WATER);
        loadTexture("OPEN_FREE.png", OPEN_FREE);
        loadTexture("OPEN_DEATH.png", OPEN_DEATH);
        loadTexture("death.png", DEATH);
        loadTexture("wp.png", WATER_PARTICLE);
        loadTexture("fp.png", FIRE_PARTICLE);

        loadTexture("tile.png", "title_logo");

        // В метод loadAll() добавьте загрузку текстур кораблей
        loadTexture("mute_icon.png", MUTE);
        loadTexture("unmute_icon.png", UNMUTE);

        // Загружаем звуки (пробуем разные форматы)
        loadSoundInPriority("water_hit", "bulk");
        loadSoundInPriority("ship_hit", "ship_hit");
        loadSoundInPriority("ship_destroy", "ship_destroy");
        loadSoundInPriority("button_click", "button_click");

        // Загружаем музыку
        loadMusic("music_ost.mp3");

        // Создаем простые шрифты
        createSimpleFonts();

        // Ждем загрузки всех ассетов
        manager.finishLoading();
        //System.out.println("Assets loaded successfully");
    }

    private void loadTexture(String file, String key) {
        try {
            if (Gdx.files.internal(file).exists()) {
                System.out.println("Loading texture: " + file);
                manager.load(file, Texture.class);
                manager.finishLoadingAsset(file);
                Texture texture = manager.get(file, Texture.class);
                texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
                textures.put(key, texture);
            } else {
                System.out.println("Texture not found: " + file);
            }
        } catch (Exception e) {
            System.out.println("Error loading texture " + file + ": " + e.getMessage());
        }
    }

    private void loadSoundInPriority(String key, String baseName) {
        // Пробуем в порядке приоритета: OGG -> WAV -> MP3
        String[] extensions = {".ogg", ".wav", ".mp3"};

        for (String ext : extensions) {
            String filename = baseName + ext;
            if (Gdx.files.internal(filename).exists()) {
                try {
                    System.out.println("Loading sound: " + filename);
                    manager.load(filename, Sound.class);
                    manager.finishLoadingAsset(filename);
                    sounds.put(key, manager.get(filename, Sound.class));
                    return;
                } catch (Exception e) {
                    System.out.println("Error loading sound " + filename + ": " + e.getMessage());
                }
            }
        }
//        System.out.println("Sound not found: " + baseName + " (tried .ogg, .wav, .mp3)");
    }

    private void loadMusic(String file) {
        try {
            if (Gdx.files.internal(file).exists()) {
                System.out.println("Loading music: " + file);
                manager.load(file, Music.class);
                manager.finishLoadingAsset(file);
                backgroundMusic = manager.get(file, Music.class);
                backgroundMusic.setLooping(true);
                backgroundMusic.setVolume(0.7f);
            } else {
                System.out.println("Music not found: " + file);
            }
        } catch (Exception e) {
            System.out.println("Error loading music " + file + ": " + e.getMessage());
        }
    }

    private void createSimpleFonts() {
        // Создаем простые BitmapFont без FreeType
        try {
            // Нормальный шрифт
            BitmapFont normalFont = new BitmapFont();
            normalFont.getData().setScale(1.5f);
            fonts.put("normal", normalFont);

            // Шрифт заголовка
            BitmapFont titleFont = new BitmapFont();
            titleFont.getData().setScale(2.5f);
            fonts.put("title", titleFont);

            // Большой шрифт
            BitmapFont largeFont = new BitmapFont();
            largeFont.getData().setScale(2.0f);
            fonts.put("large", largeFont);

            // Маленький шрифт
            BitmapFont smallFont = new BitmapFont();
            smallFont.getData().setScale(1.0f);
            fonts.put("small", smallFont);

            System.out.println("Fonts created successfully");
        } catch (Exception e) {
            System.out.println("Error creating fonts: " + e.getMessage());
        }
    }

    // Геттеры для ресурсов
    public Texture getTexture(String key) {
        return textures.get(key);
    }

    public Sound getSound(String key) {
        return sounds.get(key);
    }

    public BitmapFont getFont(String key) {
        return fonts.get(key);
    }

    public Music getBackgroundMusic() {
        return backgroundMusic;
    }

    public float getProgress() {
        return manager.getProgress();
    }

    public boolean update() {
        return manager.update();
    }

    public void dispose() {
        System.out.println("Disposing AssetManager...");

        // Останавливаем музыку
        if (backgroundMusic != null) {
            backgroundMusic.stop();
        }

        // Освобождаем шрифты
        for (BitmapFont font : fonts.values()) {
            font.dispose();
        }
        fonts.clear();

        // Освобождаем менеджер (текстуры и звуки будут освобождены автоматически)
        manager.dispose();

        textures.clear();
        sounds.clear();

        instance = null;
    }
}
