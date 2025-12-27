package com.sea.battle.lite.playing_field.particles;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import java.util.ArrayDeque;

public class MainParticles {
    ArrayDeque<Particl> particls;
    private boolean hasActiveParticlesCache = false;
    private int cacheFrame = 0;
    private static final int CACHE_FRAMES = 10;

    public MainParticles() {
        this.particls = new ArrayDeque<>();
        for (int i = 0; i < 1000; i++) {
            particls.add(new Particl());
        }
    }

    public void movedParticles() {
        boolean anyActive = false;
        for (Particl p : particls) {
            if (p.isLive()) {
                p.move();
                anyActive = true;
            }
        }

        if (anyActive) {
            hasActiveParticlesCache = true;
            cacheFrame = 0;
        }
    }

    // Метод для воды (промах)
    public void addWaterParticles(float xp, float yp, int count) {
        for (int i = 0; i < count; i++) {
            Particl particl = this.particls.pollLast();
            if (particl != null) {
                particl.setWaterParticle(xp, yp);
                particls.offerFirst(particl);
            }
        }
        hasActiveParticlesCache = true;
        cacheFrame = 0;
    }

    // Метод для огня (попадание в корабль)
    public void addFireParticles(float xp, float yp, int count) {
        for (int i = 0; i < count; i++) {
            Particl particl = this.particls.pollLast();
            if (particl != null) {
                particl.setFireParticle(xp, yp);
                particls.offerFirst(particl);
            }
        }
        hasActiveParticlesCache = true;
        cacheFrame = 0;
    }

    // Старый метод для обратной совместимости
    public void addPartical(float xp, float yp, byte tip) {
        if (tip == com.sea.battle.lite.playing_field.CELL_TYPE.OPEN_FREE) {
            addWaterParticles(xp, yp, 10);
        } else if (tip == com.sea.battle.lite.playing_field.CELL_TYPE.OPEN_WOUND) {
            addFireParticles(xp, yp, 15);
        }
    }

    public void randerPartical(SpriteBatch spriteBatch, Texture waterTexture, Texture fireTexture) {
        boolean anyActive = false;
        for (Particl p : particls) {
            if (p.isLive()) {
                float alpha = p.getDelta() * 2.5f;
                if (alpha > 1) alpha = 1;

                if (p.getParticleType() == 0) { // Вода
                    spriteBatch.setColor(0.4f, 0.6f, 1f, alpha * 0.8f);

                    // Уменьшаем размер при отрисовке еще на 25% для более изящного вида
                    float drawSize = p.getSize() * 0.75f;

                    spriteBatch.draw(waterTexture,
                            p.getPosition().x - drawSize/2,
                            p.getPosition().y - drawSize/2,
                            drawSize/2, drawSize/2,
                            drawSize, drawSize,
                            1, 1,
                            p.getRotation(),
                            0, 0,
                            (int)waterTexture.getWidth(),
                            (int)waterTexture.getHeight(),
                            false, false);
                } else { // Огонь
                    float fireAlpha = alpha * 0.9f;
                    spriteBatch.setColor(
                            1f,
                            0.3f + alpha * 0.7f,
                            0.1f,
                            fireAlpha
                    );

                    // Уменьшаем размер при отрисовке еще на 25% для более изящного вида
                    float drawSize = p.getSize() * 0.75f;

                    spriteBatch.draw(fireTexture,
                            p.getPosition().x - drawSize/2,
                            p.getPosition().y - drawSize/2,
                            drawSize/2, drawSize/2,
                            drawSize, drawSize,
                            1, 1,
                            p.getRotation(),
                            0, 0,
                            (int)fireTexture.getWidth(),
                            (int)fireTexture.getHeight(),
                            false, false);
                }
                anyActive = true;
            }
        }
        spriteBatch.setColor(1, 1, 1, 1);

        if (anyActive) {
            hasActiveParticlesCache = true;
            cacheFrame = 0;
        } else if (cacheFrame++ > CACHE_FRAMES) {
            cacheFrame = 0;
            hasActiveParticlesCache = false;
        }
    }

    // Старый метод для обратной совместимости
    public void randerPartical(SpriteBatch spriteBatch, Texture texture) {
        randerPartical(spriteBatch, texture, texture);
    }

    public boolean hasActiveParticles() {
        return hasActiveParticlesCache;
    }
}