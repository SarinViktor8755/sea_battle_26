package com.sea.battle.lite.service;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.files.FileHandle;
import com.sea.battle.lite.AssetManager;

import java.util.ArrayDeque;
import java.util.Deque;

public final class SoundManager {

    private SoundManager() {}

    private static final String TAG = "SoundManager";

    // Ограничение на одновременные SFX-стримы (важно для AudioTrack/SoundPool)
    private static final int MAX_CONCURRENT_SFX = 6;

    // Минимальные задержки между одинаковыми эффектами (ms)
    private static final long WATER_HIT_DELAY_MS = 120;
    private static final long SHIP_HIT_DELAY_MS  = 120;
    private static final long CLICK_DELAY_MS     = 100;

    // SFX
    private static Sound waterHitSound;
    private static Sound shipHitSound;
    private static Sound shipDestroySound;
    private static Sound buttonClickSound;

    // Music
    private static Music backgroundMusic;

    // State
    private static boolean initialized = false;

    private static boolean soundEnabled = true;
    private static boolean musicEnabled = true;

    private static boolean muted = false;

    private static float masterVolume = 1.0f;
    private static float sfxVolume = 1.0f;
    private static float musicVolume = 0.7f;

    // Анти-спам по времени
    private static long lastWaterHitMs = 0;
    private static long lastShipHitMs = 0;
    private static long lastClickMs = 0;

    // Трекер проигрываний, чтобы можно было “срезать” хвост при превышении MAX_CONCURRENT_SFX
    private static final Deque<PlayingSfx> playingQueue = new ArrayDeque<>(MAX_CONCURRENT_SFX + 2);

    private static final class PlayingSfx {
        final Sound sound;
        final long id;
        PlayingSfx(Sound sound, long id) {
            this.sound = sound;
            this.id = id;
        }
    }

    /** Инициализация — безопасно вызывать многократно. */
    public static void initialize() {
        if (initialized) return;

        waterHitSound = loadSound("bulk.ogg", "bulk.wav", "bulk.mp3");
        shipHitSound = loadSound("ship_hit.ogg", "ship_hit.wav", "ship_hit.mp3");
        shipDestroySound = loadSound("ship_destroy.ogg", "ship_destroy.wav", "ship_destroy.mp3");
        buttonClickSound = loadSound("button_click.ogg", "button_click.wav", "button_click.mp3");

        if (backgroundMusic == null) {
            System.out.println("❌ backgroundMusic is NULL! Music file not loaded.");
        } else {
            System.out.println("✅ backgroundMusic loaded successfully.");
        }

        // ✅ ВМЕСТО ЭТОГО — получаем из AssetManager:
        backgroundMusic = AssetManager.getInstance().getBackgroundMusic();

        if (backgroundMusic != null) {
            backgroundMusic.setLooping(true);
            applyMusicVolume();
        }

        initialized = true;
    }

    /** Для вызова из ApplicationListener.pause() */
    public static void onPause() {
        // СFX можно не трогать, а музыку — паузим, чтобы не держать декодер/аудио в фоне.
        pauseBackgroundMusic();
    }

    /** Для вызова из ApplicationListener.resume() */
    public static void onResume() {
        // Возобновляем только если музыка включена и не mute.
        if (musicEnabled && !muted) {
            playBackgroundMusic();
        }
    }

    // -------------------- Music --------------------

    public static void playBackgroundMusic() {
        if (!initialized) return;
        if (muted || !musicEnabled || backgroundMusic == null) return;

        // LibGDX Music сам держит состояние, не нужно дублировать флагами.
        if (!backgroundMusic.isPlaying()) {
            applyMusicVolume();
            backgroundMusic.play();
        }

        if (backgroundMusic != null) {
            if (!backgroundMusic.isPlaying()) {
                System.out.println("▶️ Starting background music...");
                backgroundMusic.play();
            }
        } else {
            System.out.println("🔇 backgroundMusic is NULL, cannot play.");
        }
    }

    public static void pauseBackgroundMusic() {
        if (!initialized) return;
        if (backgroundMusic != null && backgroundMusic.isPlaying()) {
            backgroundMusic.pause();
        }
    }

    public static void stopBackgroundMusic() {
        if (!initialized) return;
        if (backgroundMusic != null) {
            backgroundMusic.stop();
        }
    }

    public static boolean isMusicPlaying() {
        return backgroundMusic != null && backgroundMusic.isPlaying();
    }

    // -------------------- SFX --------------------

    public static void playWaterHit() {
        if (!initialized) return;
        if (muted || !soundEnabled || waterHitSound == null) return;

        long now = System.currentTimeMillis();
        if (now - lastWaterHitMs < WATER_HIT_DELAY_MS) return;
        lastWaterHitMs = now;

        playSfxInternal(waterHitSound, masterVolume * sfxVolume);
    }

    public static void playShipHit() {
        if (!initialized) return;
        if (muted || !soundEnabled || shipHitSound == null) return;

        long now = System.currentTimeMillis();
        if (now - lastShipHitMs < SHIP_HIT_DELAY_MS) return;
        lastShipHitMs = now;

        playSfxInternal(shipHitSound, masterVolume * sfxVolume * 0.8f);
    }

    public static void playShipDestroy() {
        if (!initialized) return;
        if (muted || !soundEnabled || shipDestroySound == null) return;

        playSfxInternal(shipDestroySound, masterVolume * sfxVolume);
    }

    public static void playButtonClick() {
        if (!initialized) return;
        if (muted || !soundEnabled || buttonClickSound == null) return;

        long now = System.currentTimeMillis();
        if (now - lastClickMs < CLICK_DELAY_MS) return;
        lastClickMs = now;

        playSfxInternal(buttonClickSound, masterVolume * sfxVolume * 0.5f);
    }

    private static void playSfxInternal(Sound sound, float volume) {
        // “Срезаем” хвост, чтобы не плодить десятки параллельных AudioTrack/SoundPool streams
        while (playingQueue.size() >= MAX_CONCURRENT_SFX) {
            PlayingSfx oldest = playingQueue.pollFirst();
            if (oldest != null) {
                try { oldest.sound.stop(oldest.id); } catch (Throwable ignored) {}
            }
        }

        try {
            long id = sound.play(clamp01(volume));
            if (id != -1) {
                playingQueue.addLast(new PlayingSfx(sound, id));
            }
        } catch (Throwable t) {
            Gdx.app.error(TAG, "SFX play failed: " + t.getMessage(), t);
        }
    }

    public static void stopAllSounds() {
        if (!initialized) return;

        // Останавливаем всё у каждого Sound + чистим очередь
        try { if (waterHitSound != null) waterHitSound.stop(); } catch (Throwable ignored) {}
        try { if (shipHitSound != null) shipHitSound.stop(); } catch (Throwable ignored) {}
        try { if (shipDestroySound != null) shipDestroySound.stop(); } catch (Throwable ignored) {}
        try { if (buttonClickSound != null) buttonClickSound.stop(); } catch (Throwable ignored) {}

        playingQueue.clear();
    }

    // -------------------- Mute / Volume / Settings --------------------

    public static void muteAll() {
        muted = true;
        stopAllSounds();
        stopBackgroundMusic();
        applyMusicVolume(); // на всякий, чтобы volume стало 0
    }

    public static void unmuteAll() {
        muted = false;
        applyMusicVolume();
        if (musicEnabled) playBackgroundMusic();
    }

    public static boolean isMuted() {
        return muted;
    }

    public static void setSoundEnabled(boolean enabled) {
        soundEnabled = enabled;
        if (!enabled) stopAllSounds();
    }

    public static boolean isSoundEnabled() {
        return soundEnabled;
    }

    public static void setMusicEnabled(boolean enabled) {
        musicEnabled = enabled;
        if (!enabled) {
            stopBackgroundMusic();
        } else if (!muted) {
            playBackgroundMusic();
        }
    }

    public static boolean isMusicEnabled() {
        return musicEnabled;
    }

    public static void setMasterVolume(float volume) {
        masterVolume = clamp01(volume);
        applyMusicVolume();
    }

    public static float getMasterVolume() {
        return muted ? 0f : masterVolume;
    }

    public static void setSoundEffectsVolume(float volume) {
        sfxVolume = clamp01(volume);
    }

    public static float getSoundEffectsVolume() {
        return sfxVolume;
    }

    public static void setMusicVolume(float volume) {
        musicVolume = clamp01(volume);
        applyMusicVolume();
    }

    public static float getMusicVolume() {
        return musicVolume;
    }

    private static void applyMusicVolume() {
        if (backgroundMusic == null) return;
        if (muted) {
            backgroundMusic.setVolume(0f);
        } else {
            backgroundMusic.setVolume(clamp01(masterVolume * musicVolume));
        }
    }

    // -------------------- Loading / Dispose --------------------

    private static Sound loadSound(String oggFile, String wavFile, String mp3File) {
        Sound s = tryLoadSound(oggFile);
        if (s != null) return s;

        s = tryLoadSound(wavFile);
        if (s != null) return s;

        return tryLoadSound(mp3File);
    }

    private static Sound tryLoadSound(String fileName) {
        try {
            FileHandle fh = Gdx.files.internal(fileName);
            if (fh.exists()) {
                Gdx.app.log(TAG, "Loading SFX: " + fileName);
                return Gdx.audio.newSound(fh);
            }
        } catch (Throwable t) {
            Gdx.app.error(TAG, "Failed to load SFX " + fileName + ": " + t.getMessage(), t);
        }
        return null;
    }

    private static Music loadMusic(String fileName) {
        try {
            FileHandle fh = Gdx.files.internal(fileName);
            if (fh.exists()) {
                Gdx.app.log(TAG, "Loading Music: " + fileName);
                return Gdx.audio.newMusic(fh);
            }
        } catch (Throwable t) {
            Gdx.app.error(TAG, "Failed to load Music " + fileName + ": " + t.getMessage(), t);
        }
        return null;
    }

    public static void dispose() {
        // Делает dispose безопасным для повторного вызова
        stopAllSounds();
        stopBackgroundMusic();

        try { if (waterHitSound != null) waterHitSound.dispose(); } catch (Throwable ignored) {}
        try { if (shipHitSound != null) shipHitSound.dispose(); } catch (Throwable ignored) {}
        try { if (shipDestroySound != null) shipDestroySound.dispose(); } catch (Throwable ignored) {}
        try { if (buttonClickSound != null) buttonClickSound.dispose(); } catch (Throwable ignored) {}
        try { if (backgroundMusic != null) backgroundMusic.dispose(); } catch (Throwable ignored) {}

        waterHitSound = null;
        shipHitSound = null;
        shipDestroySound = null;
        buttonClickSound = null;
        backgroundMusic = null;

        playingQueue.clear();

        initialized = false;
        Gdx.app.log(TAG, "Disposed");
    }

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }

    public static void toggleMute() {
        if (isMuted()) {
            unmuteAll();
        } else {
            muteAll();
        }
    }
    public static boolean toggleMuteAndGetState() {
        toggleMute();
        return isMuted();
    }
}
