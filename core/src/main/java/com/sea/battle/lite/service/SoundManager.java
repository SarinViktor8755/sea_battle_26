package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import java.util.HashSet;
import java.util.Set;

public class SoundManager {
    // Звуковые эффекты
    private static Sound waterHitSound;
    private static Sound shipHitSound;
    private static Sound shipDestroySound;
    private static Sound buttonClickSound;

    // Фоновая музыка
    private static Music backgroundMusic;
    private static boolean musicEnabled = true;
    private static boolean musicPlaying = false;
    private static boolean musicPaused = false;

    // Настройки громкости
    private static float masterVolume = 1.0f;
    private static float soundEffectsVolume = 1.0f;
    private static float musicVolume = 0.7f;
    private static boolean soundEnabled = true;

    // Режим полного отключения звука (Mute)
    private static boolean isMuted = false;
    private static float savedMasterVolume = 1.0f;

    // Защита от слишком частого воспроизведения
    private static long lastWaterHitTime = 0;
    private static long lastShipHitTime = 0;
    private static long lastButtonClickTime = 0;
    private static final long MIN_SOUND_DELAY = 100;

    // Для остановки длинных звуков
    private static Set<Long> activeSoundIds = new HashSet<>();

    /**
     * Инициализация звуковой системы
     */
    public static void initialize() {
        try {
            // Загружаем звуки
            waterHitSound = loadSound("bulk.mp3", "bulk.ogg", "bulk.wav");
            shipHitSound = loadSound("ship_hit.mp3", "ship_hit.ogg", "ship_hit.wav");
            shipDestroySound = loadSound("ship_destroy.mp3", "ship_destroy.ogg", "ship_destroy.wav");
            buttonClickSound = loadSound("button_click.mp3", "button_click.ogg", "button_click.wav");

            // Загружаем фоновую музыку
            backgroundMusic = loadMusic("music_ost.mp3");
            if (backgroundMusic != null) {
                backgroundMusic.setLooping(true);
                updateMusicVolume();
                System.out.println("Background music loaded successfully");
            } else {
                System.out.println("Background music file not found");
            }

            System.out.println("SoundManager initialized successfully");

        } catch (Exception e) {
            System.out.println("Error initializing SoundManager: " + e.getMessage());
            createDummySounds();
        }
    }

    /**
     * Обновление громкости музыки с учётом всех факторов
     */
    private static void updateMusicVolume() {
        if (backgroundMusic != null) {
            if (isMuted) {
                backgroundMusic.setVolume(0f);
            } else {
                backgroundMusic.setVolume(musicVolume * masterVolume);
            }
        }
    }

    /**
     * ВОСПРОИЗВЕДЕНИЕ музыки (не начинает заново, если уже играет)
     */
    public static void playBackgroundMusic() {
        if (isMuted || !musicEnabled || backgroundMusic == null) return;

        if (!musicPlaying) {
            // Если музыка не играет, запускаем её
            backgroundMusic.play();
            musicPlaying = true;
            musicPaused = false;
            // System.out.println("Background music started");
        } else if (musicPaused) {
            // Если музыка на паузе, возобновляем
            backgroundMusic.play();
            musicPaused = false;
            // System.out.println("Background music resumed");
        } else {
            // Если уже играет, ничего не делаем (не перезапускаем)
        }
    }

    /**
     * ПАУЗА музыки
     */
    public static void pauseBackgroundMusic() {
        if (backgroundMusic != null && musicPlaying && !musicPaused) {
            backgroundMusic.pause();
            musicPaused = true;
            // System.out.println("Background music paused");
        }
    }

    /**
     * ВОЗОБНОВЛЕНИЕ музыки (если была на паузе)
     */
    public static void resumeBackgroundMusic() {
        if (backgroundMusic != null && musicEnabled && !isMuted && musicPaused) {
            backgroundMusic.play();
            musicPaused = false;
            // System.out.println("Background music resumed");
        }
    }

    /**
     * ОСТАНОВКА музыки
     */
    public static void stopBackgroundMusic() {
        if (backgroundMusic != null && musicPlaying) {
            backgroundMusic.stop();
            musicPlaying = false;
            musicPaused = false;
            // System.out.println("Background music stopped");
        }
    }

    /**
     * Переключение экранов: плавное продолжение музыки
     */
    public static void switchToScreen(boolean shouldPlayMusic) {
        if (shouldPlayMusic) {
            // Если на этом экране должна играть музыка
            playBackgroundMusic();
        } else {
            // Если на этом экране музыка не нужна (например, во время битвы)
            pauseBackgroundMusic();
        }
    }

    /**
     * Полностью перезапустить музыку (например, при перезапуске игры)
     */
    public static void restartBackgroundMusic() {
        if (backgroundMusic != null && musicEnabled && !isMuted) {
            backgroundMusic.stop();
            backgroundMusic.play();
            musicPlaying = true;
            musicPaused = false;
            // System.out.println("Background music restarted");
        }
    }

    /**
     * ПРОВЕРКА: играет ли музыка сейчас
     */
    public static boolean isMusicPlaying() {
        return musicPlaying && !musicPaused;
    }

    /**
     * ПРОВЕРКА: находится ли музыка на паузе
     */
    public static boolean isMusicPaused() {
        return musicPaused;
    }

    /**
     * Полное отключение всех звуков (режим Mute)
     */
    public static void muteAll() {
        if (!isMuted) {
            // Сохраняем текущую громкость перед отключением
            savedMasterVolume = masterVolume;
            isMuted = true;

            // Полностью останавливаем все звуки
            stopAllSounds();
            stopBackgroundMusic();

            System.out.println("Sound muted (saved volume: " + savedMasterVolume + ")");
        }
    }

    /**
     * Включение звука после Mute
     */
    public static void unmuteAll() {
        if (isMuted) {
            isMuted = false;
            // Восстанавливаем сохранённую громкость
            setMasterVolume(savedMasterVolume);

            // Если музыка была включена, возобновляем её
            if (musicEnabled && backgroundMusic != null && !musicPlaying) {
                playBackgroundMusic();
            }

            System.out.println("Sound unmuted (restored volume: " + masterVolume + ")");
        }
    }

    /**
     * Переключение режима Mute
     */
    public static void toggleMute() {
        if (isMuted) {
            unmuteAll();
        } else {
            muteAll();
        }
    }

    /**
     * Проверка: включен ли режим Mute
     */
    public static boolean isMuted() {
        return isMuted;
    }

    /**
     * Воспроизведение звука попадания в воду
     */
    public static void playWaterHit() {
        if (isMuted || !soundEnabled || waterHitSound == null) return;

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastWaterHitTime < MIN_SOUND_DELAY) {
            return;
        }

        try {
            long soundId = waterHitSound.play(masterVolume * soundEffectsVolume);
            activeSoundIds.add(soundId);
            lastWaterHitTime = currentTime;
        } catch (Exception e) {
            System.out.println("Error playing water hit sound: " + e.getMessage());
        }
    }

    /**
     * Воспроизведение звука попадания в корабль
     */
    public static void playShipHit() {
        if (isMuted || !soundEnabled || shipHitSound == null) return;

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastShipHitTime < MIN_SOUND_DELAY) {
            return;
        }

        try {
            long soundId = shipHitSound.play(masterVolume * soundEffectsVolume * 0.8f);
            activeSoundIds.add(soundId);
            lastShipHitTime = currentTime;
        } catch (Exception e) {
            System.out.println("Error playing ship hit sound: " + e.getMessage());
        }
    }

    /**
     * Воспроизведение звука уничтожения корабля
     */
    public static void playShipDestroy() {
        if (isMuted || !soundEnabled || shipDestroySound == null) return;

        long currentTime = System.currentTimeMillis();
        try {
            long soundId = shipDestroySound.play(masterVolume * soundEffectsVolume);
            activeSoundIds.add(soundId);
        } catch (Exception e) {
            System.out.println("Error playing ship destroy sound: " + e.getMessage());
            playShipHit(); // Fallback
        }
    }

    /**
     * Воспроизведение звука клика по кнопке
     */
    public static void playButtonClick() {
        if (isMuted || !soundEnabled || buttonClickSound == null) return;

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastButtonClickTime < MIN_SOUND_DELAY) {
            return;
        }

        try {
            long soundId = buttonClickSound.play(masterVolume * soundEffectsVolume * 0.5f);
            activeSoundIds.add(soundId);
            lastButtonClickTime = currentTime;
        } catch (Exception e) {
            System.out.println("Error playing button click sound: " + e.getMessage());
        }
    }

    /**
     * Пытается загрузить музыку
     */
    private static Music loadMusic(String musicFile) {
        try {
            FileHandle file = Gdx.files.internal(musicFile);
            if (file.exists()) {
                System.out.println("Loading music: " + musicFile);
                return Gdx.audio.newMusic(file);
            }
        } catch (Exception e) {
            System.out.println("Music not found: " + musicFile);
        }
        return null;
    }

    /**
     * Пытается загрузить звук в разных форматах
     */
    private static Sound loadSound(String mp3File, String oggFile, String wavFile) {
        // Пробуем загрузить в порядке: OGG (лучше для LibGDX), WAV, MP3
        try {
            FileHandle file = Gdx.files.internal(oggFile);
            if (file.exists()) {
                System.out.println("Loading OGG: " + oggFile);
                return Gdx.audio.newSound(file);
            }
        } catch (Exception e) {
            System.out.println("OGG not found: " + oggFile);
        }

        try {
            FileHandle file = Gdx.files.internal(wavFile);
            if (file.exists()) {
                System.out.println("Loading WAV: " + wavFile);
                return Gdx.audio.newSound(file);
            }
        } catch (Exception e) {
            System.out.println("WAV not found: " + wavFile);
        }

        try {
            FileHandle file = Gdx.files.internal(mp3File);
            if (file.exists()) {
                System.out.println("Loading MP3: " + mp3File);
                return Gdx.audio.newSound(file);
            }
        } catch (Exception e) {
            System.out.println("MP3 not found: " + mp3File);
        }

        System.out.println("Sound file not found: " + mp3File);
        return null;
    }

    /**
     * Создание заглушек для звуков
     */
    private static void createDummySounds() {
        waterHitSound = new Sound() {
            @Override public long play() { return 0; }
            @Override public long play(float volume) { return 0; }
            @Override public long play(float volume, float pitch, float pan) { return 0; }
            @Override public long loop() { return 0; }
            @Override public long loop(float volume) { return 0; }
            @Override public long loop(float volume, float pitch, float pan) { return 0; }
            @Override public void stop() {}
            @Override public void pause() {}
            @Override public void resume() {}
            @Override public void dispose() {}
            @Override public void stop(long soundId) {}
            @Override public void pause(long soundId) {}
            @Override public void resume(long soundId) {}
            @Override public void setLooping(long soundId, boolean looping) {}
            @Override public void setPitch(long soundId, float pitch) {}
            @Override public void setVolume(long soundId, float volume) {}
            @Override public void setPan(long soundId, float pan, float volume) {}
        };
        shipHitSound = waterHitSound;
        shipDestroySound = waterHitSound;
        buttonClickSound = waterHitSound;

        // Заглушка для музыки
        backgroundMusic = new Music() {
            @Override public void play() {}
            @Override public void pause() {}
            @Override public void stop() {}
            @Override public boolean isPlaying() { return false; }
            @Override public void setLooping(boolean isLooping) {}
            @Override public boolean isLooping() { return false; }
            @Override public void setVolume(float volume) {}
            @Override public float getVolume() { return 0; }
            @Override public void setPan(float pan, float volume) {}
            @Override public void setPosition(float position) {}
            @Override public float getPosition() { return 0; }
            @Override public void dispose() {}
            @Override public void setOnCompletionListener(OnCompletionListener listener) {}
        };
    }

    // Геттеры и сеттеры для настроек громкости
    public static void setSoundEnabled(boolean enabled) {
        soundEnabled = enabled;
        if (!enabled) {
            stopAllSounds();
        }
    }

    public static boolean isSoundEnabled() {
        return soundEnabled;
    }

    public static void setMasterVolume(float volume) {
        if (isMuted && volume > 0) {
            // Если меняем громкость при Mute, автоматически выходим из Mute
            unmuteAll();
        }
        masterVolume = Math.max(0.0f, Math.min(1.0f, volume));
        updateMusicVolume();
    }

    public static float getMasterVolume() {
        return isMuted ? 0f : masterVolume;
    }

    /**
     * Получить фактическое значение громкости (без учёта Mute)
     */
    public static float getActualMasterVolume() {
        return masterVolume;
    }

    public static void setSoundEffectsVolume(float volume) {
        soundEffectsVolume = Math.max(0.0f, Math.min(1.0f, volume));
    }

    public static float getSoundEffectsVolume() {
        return soundEffectsVolume;
    }

    public static void setMusicVolume(float volume) {
        musicVolume = Math.max(0.0f, Math.min(1.0f, volume));
        updateMusicVolume();
    }

    public static float getMusicVolume() {
        return musicVolume;
    }

    public static void setMusicEnabled(boolean enabled) {
        musicEnabled = enabled;
        if (!enabled) {
            stopBackgroundMusic();
        } else if (!musicPlaying && !isMuted) {
            playBackgroundMusic();
        }
    }

    public static boolean isMusicEnabled() {
        return musicEnabled;
    }

    public static void stopAllSounds() {
        if (waterHitSound != null) waterHitSound.stop();
        if (shipHitSound != null) shipHitSound.stop();
        if (shipDestroySound != null) shipDestroySound.stop();
        if (buttonClickSound != null) buttonClickSound.stop();
        activeSoundIds.clear();
    }

    public static void stopSound(long soundId) {
        if (waterHitSound != null) waterHitSound.stop(soundId);
        if (shipHitSound != null) shipHitSound.stop(soundId);
        activeSoundIds.remove(soundId);
    }

    public static void cleanup() {
        if (activeSoundIds.size() > 100) {
            activeSoundIds.clear();
        }
    }

    public static void dispose() {
        stopAllSounds();
        stopBackgroundMusic();

        if (waterHitSound != null) {
            waterHitSound.dispose();
            waterHitSound = null;
        }
        if (shipHitSound != null && shipHitSound != waterHitSound) {
            shipHitSound.dispose();
            shipHitSound = null;
        }
        if (shipDestroySound != null) {
            shipDestroySound.dispose();
            shipDestroySound = null;
        }
        if (buttonClickSound != null) {
            buttonClickSound.dispose();
            buttonClickSound = null;
        }
        if (backgroundMusic != null) {
            backgroundMusic.dispose();
            backgroundMusic = null;
        }

        activeSoundIds.clear();
        System.out.println("SoundManager disposed");
    }

    public static void checkSoundFiles() {
        System.out.println("Checking sound files...");
        String[] soundFiles = {"bulk.mp3", "bulk.ogg", "bulk.wav",
            "ship_hit.mp3", "ship_hit.ogg", "ship_hit.wav",
            "ship_destroy.mp3", "ship_destroy.ogg", "ship_destroy.wav",
            "button_click.mp3", "button_click.ogg", "button_click.wav",
            "music_ost.mp3"};

        for (String fileName : soundFiles) {
            FileHandle file = Gdx.files.internal(fileName);
            if (file.exists()) {
                System.out.println("✓ Found: " + fileName + " (" + file.length() + " bytes)");
            }
        }
    }
}
