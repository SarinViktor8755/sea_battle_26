package com.sea.battle.lite.service;

import com.badlogic.gdx.math.MathUtils;

public class SimpleButton {
    public float x, y, width, height;
    public String text;
    public boolean isPressed = false;
    public boolean isHovered = false;

    private float pulseTime = 0;
    private float pressScale = 1.0f;

    public SimpleButton(float x, float y, float width, float height, String text) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.text = text;
    }

    public void update(float delta) {
        pulseTime += delta;

        // Анимация нажатия
        if (isPressed && pressScale > 0.95f) {
            pressScale -= delta * 3;
        } else if (!isPressed && pressScale < 1.0f) {
            pressScale += delta * 3;
        }
        pressScale = MathUtils.clamp(pressScale, 0.95f, 1.0f);
    }

    public boolean contains(float pointX, float pointY) {
        return pointX >= x && pointX <= x + width &&
                pointY >= y && pointY <= y + height;
    }

    public float getPulseAlpha() {
        return 0.7f + 0.3f * MathUtils.sin(pulseTime * 3);
    }

    public float getPressScale() {
        return pressScale;
    }

    public float getScaledWidth() {
        return width * pressScale;
    }

    public float getScaledHeight() {
        return height * pressScale;
    }

    public float getOffsetX() {
        return (width - getScaledWidth()) / 2;
    }

    public float getOffsetY() {
        return (height - getScaledHeight()) / 2;
    }
}