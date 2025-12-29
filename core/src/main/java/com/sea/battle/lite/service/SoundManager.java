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

    // Ограничение параллельных звуков (важно на Android)
    private static final int MAX_CONCURRENT_SFX = 6;

    // Минимальные задержки между одинаковыми эффектами (ms)
    private static final long WATER_HIT_DELAY_MS = 120;
    private static final long SHIP_HIT_DELAY_MS  = 120;
    private static final long SHIP_DESTROY_DELAY_MS = 80;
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

    // Volume
    private static float masterVolume = 1.0f;
    private static float sfxVolume = 1.0f;
    private static float musicVolume = 1.0f;

    // Throttle
    private static long lastWaterHitMs = 0;
    private static long lastShipHitMs = 0;
    private static long lastShipDestroyMs = 0;
    private static long lastClickMs = 0;

    // Очередь играющих SFX, чтобы резать хвост (не плодить десятки стримов)
    private static final Deque<PlayingSfx> playingQueue = new ArrayDeque<>(MAX_CONCURRENT_SFX);

    private static class PlayingSfx {
        final Sound sound;
        final long id;
        PlayingSfx(Sound sound, long id) {
            this.sound = sound;
            this.id = id;
        }
    }

    public static void initialize() {
        if (initialized) return;

        waterHitSound = loadSound("bulk.ogg", "bulk.wav", "bulk.mp3");
        shipHitSound = loadSound("ship_hit.ogg", "ship_hit.wav", "ship_hit.mp3");
        shipDestroySound = loadSound("ship_destroy.ogg", "ship_destroy.wav", "ship_destroy.mp3");
        buttonClickSound = loadSound("button_click.ogg", "button_click.wav", "button_click.mp3");

        // Музыку берём из твоего AssetManager (как было у тебя)
        backgroundMusic = AssetManager.getInstance().getBackgroundMusic();
        if (backgroundMusic != null) {
            backgroundMusic.setLooping(true);
            applyMusicVolume();
        }

        initialized = true;
        Gdx.app.log(TAG, "Initialized");
    }

    private static Sound loadSound(String... candidates) {
        for (String name : candidates) {
            try {
                FileHandle fh = Gdx.files.internal(name);
                if (fh.exists()) {
                    return Gdx.audio.newSound(fh);
                }
            } catch (Throwable ignored) {
            }
        }
        Gdx.app.error(TAG, "Sound not found. Tried: " + String.join(", ", candidates));
        return null;
    }

    // -------------------- Public control --------------------

    public static void dispose() {
        stopAllSounds();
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
    }

    public static void setSoundEnabled(boolean enabled) {
        soundEnabled = enabled;
    }

    public static void setMusicEnabled(boolean enabled) {
        musicEnabled = enabled;
        if (!enabled) {
            stopBackgroundMusic();
        } else {
            playBackgroundMusic();
        }
    }

    public static boolean isMuted() {
        return muted;
    }

    public static void toggleMute() {
        setMuted(!muted);
    }

    public static void setMuted(boolean value) {
        muted = value;
        if (muted) {
            stopAllSounds();
            pauseBackgroundMusic();
        } else {
            applyMusicVolume();
            if (musicEnabled) playBackgroundMusic();
        }
    }

    public static void setMasterVolume(float v) {
        masterVolume = clamp01(v);
        applyMusicVolume();
    }

    public static void setSfxVolume(float v) {
        sfxVolume = clamp01(v);
    }

    public static void setMusicVolume(float v) {
        musicVolume = clamp01(v);
        applyMusicVolume();
    }

    // -------------------- Music --------------------

    public static void playBackgroundMusic() {
        if (!initialized) {
            Gdx.app.log(TAG, "playBackgroundMusic() called before initialize()");
            return;
        }
        if (muted || !musicEnabled) return;
        if (backgroundMusic == null) {
            Gdx.app.error(TAG, "backgroundMusic is NULL (check AssetManager.getBackgroundMusic())");
            return;
        }
        if (!backgroundMusic.isPlaying()) {
            applyMusicVolume();
            backgroundMusic.play();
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

    private static void applyMusicVolume() {
        if (backgroundMusic != null) {
            float v = muted ? 0f : (masterVolume * musicVolume);
            backgroundMusic.setVolume(clamp01(v));
        }
    }

    /** Для вызова из ApplicationListener.pause() */
    public static void onPause() {
        pauseBackgroundMusic();
    }

    /** Для вызова из ApplicationListener.resume() */
    public static void onResume() {
        if (musicEnabled && !muted) {
            playBackgroundMusic();
        }
    }

    // -------------------- SFX --------------------

    public static void playWaterHit() {
        if (!initialized) {
            Gdx.app.log(TAG, "playWaterHit() called before initialize()");
            return;
        }
        if (muted || !soundEnabled) return;

        if (waterHitSound == null) {
            Gdx.app.error(TAG, "waterHitSound is NULL. Check asset path/name for bulk.*");
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastWaterHitMs < WATER_HIT_DELAY_MS) return;
        lastWaterHitMs = now;

        playSfxInternal(waterHitSound, masterVolume * sfxVolume);
    }

    public static void playShipHit() {
        if (!initialized) {
            Gdx.app.log(TAG, "playShipHit() called before initialize()");
            return;
        }
        if (muted || !soundEnabled) return;

        if (shipHitSound == null) {
            Gdx.app.error(TAG, "shipHitSound is NULL. Check asset path/name for ship_hit.*");
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastShipHitMs < SHIP_HIT_DELAY_MS) return;
        lastShipHitMs = now;

        playSfxInternal(shipHitSound, masterVolume * sfxVolume * 0.8f);
    }

    public static void playShipDestroy() {
        if (!initialized) {
            Gdx.app.log(TAG, "playShipDestroy() called before initialize()");
            return;
        }
        if (muted || !soundEnabled) return;

        if (shipDestroySound == null) {
            Gdx.app.error(TAG, "shipDestroySound is NULL. Check asset path/name for ship_destroy.*");
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastShipDestroyMs < SHIP_DESTROY_DELAY_MS) return;
        lastShipDestroyMs = now;

        playSfxInternal(shipDestroySound, masterVolume * sfxVolume);
    }

    public static void playButtonClick() {
        if (!initialized) {
            Gdx.app.log(TAG, "playButtonClick() called before initialize()");
            return;
        }
        if (muted || !soundEnabled) return;

        if (buttonClickSound == null) {
            Gdx.app.error(TAG, "buttonClickSound is NULL. Check asset path/name for button_click.*");
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastClickMs < CLICK_DELAY_MS) return;
        lastClickMs = now;

        playSfxInternal(buttonClickSound, masterVolume * sfxVolume * 0.5f);
    }

    public static void stopAllSounds() {
        if (!initialized) return;

        try { if (waterHitSound != null) waterHitSound.stop(); } catch (Throwable ignored) {}
        try { if (shipHitSound != null) shipHitSound.stop(); } catch (Throwable ignored) {}
        try { if (shipDestroySound != null) shipDestroySound.stop(); } catch (Throwable ignored) {}
        try { if (buttonClickSound != null) buttonClickSound.stop(); } catch (Throwable ignored) {}

        playingQueue.clear();
    }

    private static void playSfxInternal(Sound sound, float volume) {
        // режем хвост очереди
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

    private static float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }
}
