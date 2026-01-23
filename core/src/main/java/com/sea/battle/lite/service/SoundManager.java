package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.Disposable;

public class SoundManager implements Disposable {

    private static SoundManager instance;
    private final AssetManager assetManager;

    private Music backgroundMusic;
    private Sound buttonClickSound;
    private Sound waterHitSound;
    private Sound shipHitSound;
    private Sound shipDestroySound;

    private static boolean isMuted = false;
    private static float musicVolume = 0.5f;
    private static float soundVolume = 0.7f;

    private SoundManager() {
        assetManager = AssetManager.getInstance();
        loadSounds();
        loadMuteStateFromPreferences();
    }

    public static SoundManager getInstance() {
        if (instance == null) {
            instance = new SoundManager();
        }
        return instance;
    }

    private void loadSounds() {
        try {
            // Используем getTexture() для текстур, getSound() для звуков
            // В AssetManager должен быть метод getMusic() или getSound() для музыки
            // Для теста создадим временную музыку или загрузим как Sound
            buttonClickSound = assetManager.getSound("button_click");
            waterHitSound = assetManager.getSound("water_hit");
            shipHitSound = assetManager.getSound("ship_hit");
            shipDestroySound = assetManager.getSound("ship_destroy");

            // Если backgroundMusic загружается как Sound, нужно переделать
            // Временно отключаем фондовую музыку или используем Sound
            backgroundMusic = Gdx.audio.newMusic(Gdx.files.internal("music/background.mp3"));

            if (backgroundMusic != null) {
                backgroundMusic.setLooping(true);
                backgroundMusic.setVolume(isMuted ? 0f : musicVolume);
            }
        } catch (Exception e) {
            System.err.println("Error loading sounds: " + e.getMessage());
            // Создаем заглушки, чтобы избежать NPE
            backgroundMusic = null;
        }
    }

    private void loadMuteStateFromPreferences() {
        boolean savedMuted = Gdx.app.getPreferences("sea_battle_prefs")
            .getBoolean("sound_muted", false);

        isMuted = savedMuted;

        // Загружаем громкость (опционально)
        musicVolume = Gdx.app.getPreferences("sea_battle_prefs")
            .getFloat("music_volume", 0.5f);
        soundVolume = Gdx.app.getPreferences("sea_battle_prefs")
            .getFloat("sound_volume", 0.7f);

        applyVolumes();
    }

    private void saveMuteStateToPreferences() {
        Gdx.app.getPreferences("sea_battle_prefs")
            .putBoolean("sound_muted", isMuted)
            .putFloat("music_volume", musicVolume)
            .putFloat("sound_volume", soundVolume)
            .flush();
    }

    private void applyVolumes() {
        if (backgroundMusic != null) {
            backgroundMusic.setVolume(isMuted ? 0f : musicVolume);
        }
    }

    public static void initialize() {
        // Для обратной совместимости - просто создаем экземпляр
        getInstance();
    }

    public static void playBackgroundMusic() {
        SoundManager manager = getInstance();
        if (manager.backgroundMusic != null && !isMuted) {
            if (!manager.backgroundMusic.isPlaying()) {
                manager.backgroundMusic.play();
            }
        }
    }

    public static void stopBackgroundMusic() {
        SoundManager manager = getInstance();
        if (manager.backgroundMusic != null && manager.backgroundMusic.isPlaying()) {
            manager.backgroundMusic.stop();
        }
    }

    public static void pauseBackgroundMusic() {
        SoundManager manager = getInstance();
        if (manager.backgroundMusic != null && manager.backgroundMusic.isPlaying()) {
            manager.backgroundMusic.pause();
        }
    }

    public static void resumeBackgroundMusic() {
        SoundManager manager = getInstance();
        if (manager.backgroundMusic != null && !manager.backgroundMusic.isPlaying() && !isMuted) {
            manager.backgroundMusic.play();
        }
    }

    public static void playButtonClick() {
        if (isMuted) return;
        SoundManager manager = getInstance();
        if (manager.buttonClickSound != null) {
            manager.buttonClickSound.play(soundVolume);
        }
    }

    public static void playWaterHit() {
        if (isMuted) return;
        SoundManager manager = getInstance();
        if (manager.waterHitSound != null) {
            manager.waterHitSound.play(soundVolume);
        }
    }

    public static void playShipHit() {
        if (isMuted) return;
        SoundManager manager = getInstance();
        if (manager.shipHitSound != null) {
            manager.shipHitSound.play(soundVolume);
        }
    }

    public static void playShipDestroy() {
        if (isMuted) return;
        SoundManager manager = getInstance();
        if (manager.shipDestroySound != null) {
            manager.shipDestroySound.play(soundVolume);
        }
    }

    public static void toggleMute() {
        isMuted = !isMuted;
        getInstance().applyVolumes();

        // Если включаем звук и музыка не играет - запускаем
        if (!isMuted) {
            SoundManager manager = getInstance();
            if (manager.backgroundMusic != null && !manager.backgroundMusic.isPlaying()) {
                manager.backgroundMusic.play();
            }
        }

        // Сохраняем состояние
        getInstance().saveMuteStateToPreferences();
    }

    public static void setMuted(boolean muted) {
        isMuted = muted;
        getInstance().applyVolumes();
        getInstance().saveMuteStateToPreferences();
    }

    public static boolean isMuted() {
        return isMuted;
    }

    public static void setMusicVolume(float volume) {
        musicVolume = Math.max(0f, Math.min(1f, volume));
        getInstance().applyVolumes();
        getInstance().saveMuteStateToPreferences();
    }

    public static void setSoundVolume(float volume) {
        soundVolume = Math.max(0f, Math.min(1f, volume));
        getInstance().saveMuteStateToPreferences();
    }

    public static float getMusicVolume() {
        return musicVolume;
    }

    public static float getSoundVolume() {
        return soundVolume;
    }

    public void disposeInstance() {
        if (backgroundMusic != null) {
            backgroundMusic.dispose();
            backgroundMusic = null;
        }
        if (buttonClickSound != null) {
            buttonClickSound.dispose();
            buttonClickSound = null;
        }
        if (waterHitSound != null) {
            waterHitSound.dispose();
            waterHitSound = null;
        }
        if (shipHitSound != null) {
            shipHitSound.dispose();
            shipHitSound = null;
        }
        if (shipDestroySound != null) {
            shipDestroySound.dispose();
            shipDestroySound = null;
        }

        instance = null;
    }

    @Override
    public void dispose() {
        disposeInstance();
    }

    public static void disposeStatic() {
        if (instance != null) {
            instance.dispose();
        }
    }
}
