package com.sea.battle.lite.service;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.TimeUtils;
import com.sea.battle.lite.AssetManager;
import com.sea.battle.lite.MainGame;

public class AshParticleSystem {

    // ===== Основные настройки =====
    public static final int MAX_PARTICLES = 40;
    public static final long SPAWN_INTERVAL = 30; // чаще спавн — плотнее поток
    public static final float BASE_SPEED = 80f;   // базовая скорость частиц

    // ===== Диапазоны =====
    public static final float MIN_SIZE = 1f;
    public static final float MAX_SIZE = 8f;
    public static final float MIN_LIFETIME = 10f;
    public static final float MAX_LIFETIME = 18f;

    // ===== Статические поля =====
    private static Array<AshParticle> activeParticles = new Array<>(MAX_PARTICLES);
    private static Array<AshParticle> inactiveParticles = new Array<>(MAX_PARTICLES);
    private static Texture particleTexture;
    private static long lastSpawnTime = TimeUtils.millis();

    // ===== Инициализация =====
    public static void init() {
        particleTexture = AssetManager.getInstance().getTexture(AssetManager.FIRE_PARTICLE);
        initPool();
    }

    private static void initPool() {
        activeParticles.clear();
        inactiveParticles.clear();
        for (int i = 0; i < MAX_PARTICLES; i++) {
            inactiveParticles.add(new AshParticle());
        }
    }

    // ===== Обновление =====
    public static void update(float delta) {
        // Обновляем активные частицы
        for (int i = activeParticles.size - 1; i >= 0; i--) {
            AshParticle p = activeParticles.get(i);
            p.update(delta);
            if (!p.active) {
                activeParticles.removeIndex(i);
                inactiveParticles.add(p);
            }
        }

        // Спавним новые
        if (TimeUtils.timeSinceMillis(lastSpawnTime) > SPAWN_INTERVAL && inactiveParticles.size > 0) {
            lastSpawnTime = TimeUtils.millis();
            int count = MathUtils.random(1, 2);
            for (int i = 0; i < count && inactiveParticles.size > 0; i++) {
                AshParticle p = inactiveParticles.pop();
                p.activate();
                activeParticles.add(p);
            }
        }
    }

    // ===== Отрисовка =====
    public static void render(SpriteBatch batch) {
        if (particleTexture == null || activeParticles.size == 0) return;

        for (AshParticle p : activeParticles) {
            p.render(batch, particleTexture);
        }

        // 🔥 КРИТИЧЕСКИ ВАЖНО: сброс цвета!
        batch.setColor(Color.WHITE);
    }

    public static void dispose() {
        activeParticles.clear();
        inactiveParticles.clear();
    }

    // ===== Частица =====
    public static class AshParticle {
        float startX, startY;
        float x, y;
        float speed;
        float size;
        float rotation;
        float rotationSpeed;
        float lifetime;
        float maxLifetime;
        boolean active;

        // Параметры DOOM-стиля движения
        float sineAmplitude;      // амплитуда синуса (по Y)
        float sineFrequency;      // частота синуса
        float sinePhase;          // фаза синуса
        float horizontalJitter;   // горизонтальная турбулентность
        float jitterSpeed;        // скорость турбулентности
        float jitterPhase;        // фаза турбулентности

        // Мерцание
        float baseBrightness;
        float flickerSpeed;
        float flickerPhase;

        public void activate() {
            // Начальная позиция — слева за экраном
            startX = -MathUtils.random(50f, 150f);
            startY = MathUtils.random(0, MainGame.VIRTUAL_HEIGHT);

            x = startX;
            y = startY;

            // Скорость: немного варьируется
            speed = BASE_SPEED * MathUtils.random(0.7f, 1.4f);

            // Время жизни
            maxLifetime = MathUtils.random(MIN_LIFETIME, MAX_LIFETIME);
            lifetime = 0f;

            // Размер
            size = MathUtils.random(MIN_SIZE, MAX_SIZE);

            // Вращение
            rotation = MathUtils.random(0, 360);
            rotationSpeed = MathUtils.random(-60f, 60f);

            // Синусоидальное движение (DOOM-стиль!)
            sineAmplitude = MathUtils.random(40f, 100f);          // сильное колебание
            sineFrequency = MathUtils.random(0.2f, 0.6f);         // плавные волны
            sinePhase = MathUtils.random(0, MathUtils.PI2);

            // Горизонтальная турбулентность (лёгкое дрожание)
            horizontalJitter = MathUtils.random(5f, 15f);
            jitterSpeed = MathUtils.random(1.0f, 3.0f);
            jitterPhase = MathUtils.random(0, MathUtils.PI2);

            // Мерцание
            baseBrightness = MathUtils.random(0.85f, 1.0f);
            flickerSpeed = MathUtils.random(5f, 12f);
            flickerPhase = MathUtils.random(0, MathUtils.PI2);

            active = true;
        }

        public void deactivate() {
            active = false;
        }

        public void update(float delta) {
            if (!active) return;

            lifetime += delta;

            // Основное движение вправо
            x = startX + speed * lifetime;

            // Синусоидальное движение по Y (плавные волны — как в DOOM)
            float sineY = MathUtils.sin(lifetime * sineFrequency + sinePhase) * sineAmplitude;
            y = startY + sineY;

            // Горизонтальная турбулентность (хаотичные колебания)
            float jitterX = MathUtils.sin(lifetime * jitterSpeed + jitterPhase) * horizontalJitter;
            x += jitterX;

            // Вращение
            rotation += rotationSpeed * delta;

            // Условия уничтожения
            if (x > MainGame.VIRTUAL_WIDTH + 200 ||
                    y < -100 ||
                    y > MainGame.VIRTUAL_HEIGHT + 100 ||
                    lifetime > maxLifetime) {
                deactivate();
            }
        }

        public void render(SpriteBatch batch, Texture texture) {
            if (!active || texture == null) return;

            // Мерцание: ±20% яркости
            float flicker = 1.0f + MathUtils.sin(lifetime * flickerSpeed + flickerPhase) * 0.2f;
            float brightness = MathUtils.clamp(baseBrightness * flicker, 0.7f, 1.0f);

            // Ярко-жёлтый цвет (как угольки/искры)
            batch.setColor(1.0f * brightness, 1.0f * brightness, 0.0f, 1.0f);

            float halfSize = size / 2f;
            batch.draw(texture,
                    x - halfSize, y - halfSize,
                    halfSize, halfSize,
                    size, size,
                    1, 1,
                    rotation,
                    0, 0,
                    texture.getWidth(), texture.getHeight(),
                    false, false);
        }
    }
}