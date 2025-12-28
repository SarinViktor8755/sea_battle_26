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

    // === Ключи текстур ===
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
        // Текстуры
        loadTexture("bg_game.jpg", BG_BATTLE);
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

        // Звуки
        loadSoundInPriority("water_hit", "bulk");
        loadSoundInPriority("ship_hit", "ship_hit");
        loadSoundInPriority("ship_destroy", "ship_destroy");
        loadSoundInPriority("button_click", "button_click");

        // 🎵 Музыка — раскомментировано!
        loadMusic("music_ost.mp3"); // ← должно быть раскомментировано!

        // Шрифты
        createSimpleFonts();

        manager.finishLoading();
        System.out.println("Assets loaded successfully");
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
}
