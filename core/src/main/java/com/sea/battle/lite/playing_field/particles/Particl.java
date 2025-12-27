package com.sea.battle.lite.playing_field.particles;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;

public class Particl {
    private Vector2 position;
    private Vector2 velocity;
    private Vector2 gravity;
    private float delta;
    private byte particleType; // 0=вода, 1=огонь
    private float size;
    private float rotation;
    private float rotationSpeed;

    public Particl() {
        this.position = new Vector2();
        this.velocity = new Vector2(0,5);
        this.gravity = new Vector2(0,-10);
        this.delta = -1;
        this.particleType = 0;
        this.size = 7.5f; // Уменьшили с 10 до 7.5 (25%)
        this.rotation = 0;
        this.rotationSpeed = 0;
    }

    public void move() {
        position.add(velocity.cpy().scl(Gdx.graphics.getDeltaTime()));
        velocity.add(gravity.cpy().scl(Gdx.graphics.getDeltaTime()));
        delta = delta - Gdx.graphics.getDeltaTime();

        // Вращение частицы
        rotation += rotationSpeed * Gdx.graphics.getDeltaTime();

        // Подергивание для эффекта пламени
        if (particleType == 1) {
            velocity.x += MathUtils.random(-50f, 50f) * Gdx.graphics.getDeltaTime();
        }
    }

    public void setWaterParticle(float xp, float yp) {
        this.position.set(xp, yp);
        this.gravity.set(0, -3500f);
        this.delta = MathUtils.random(0.4f, 0.8f);
        this.velocity = new Vector2(
                MathUtils.random(-200, 200),
                MathUtils.random(150, 300)
        );
        this.particleType = 0;
        this.size = MathUtils.random(6, 9); // Уменьшили с 8-12 до 6-9 (25%)
        this.rotation = MathUtils.random(0, 360);
        this.rotationSpeed = MathUtils.random(-180, 180);
    }

    public void setFireParticle(float xp, float yp) {
        this.position.set(xp, yp);
        this.gravity.set(0, -2000f);
        this.delta = MathUtils.random(0.3f, 0.6f);
        this.velocity = new Vector2(
                MathUtils.random(-350, 350),
                MathUtils.random(200, 400)
        );
        this.particleType = 1;
        this.size = MathUtils.random(7.5f, 12); // Уменьшили с 10-16 до 7.5-12 (25%)
        this.rotation = MathUtils.random(0, 360);
        this.rotationSpeed = MathUtils.random(-360, 360);
    }

    public Vector2 getPosition() {
        return position;
    }

    public float getDelta() {
        return delta;
    }

    public byte getParticleType() {
        return particleType;
    }

    public float getSize() {
        return size;
    }

    public float getRotation() {
        return rotation;
    }

    public boolean isLive(){
        return delta > 0;
    }
}