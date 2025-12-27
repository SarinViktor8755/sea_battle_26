package com.sea.battle.lite.service;

public class ScreenAdapter {
    // Базовые размеры игры (референсные)
    public static final float VIRTUAL_WIDTH = 580f;
    public static final float VIRTUAL_HEIGHT = 1000f;

    // Текущие размеры экрана
    public static float screenWidth;
    public static float screenHeight;

    // Масштабные коэффициенты
    public static float scaleX = 1f;
    public static float scaleY = 1f;
    public static float scale = 1f;

    // Для отладки
    public static String screenInfo = "";

    public static void update(int width, int height) {
        screenWidth = width;
        screenHeight = height;

        // Вычисляем масштаб
        scaleX = width / VIRTUAL_WIDTH;
        scaleY = height / VIRTUAL_HEIGHT;
        scale = Math.min(scaleX, scaleY); // Используем минимальный масштаб для сохранения пропорций

        screenInfo = String.format("Screen: %dx%d, Scale: %.2f", width, height, scale);
    }

    // Конвертация виртуальных координат в реальные
    public static float toRealX(float virtualX) {
        return virtualX * scaleX;
    }

    public static float toRealY(float virtualY) {
        return virtualY * scaleY;
    }

    public static float toRealWidth(float virtualWidth) {
        return virtualWidth * scale;
    }

    public static float toRealHeight(float virtualHeight) {
        return virtualHeight * scale;
    }
}
