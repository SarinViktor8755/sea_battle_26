package com.sea.battle.lite.service;

import com.badlogic.gdx.graphics.glutils.ShapeRenderer;

public class RendererPool {
    private static ShapeRenderer shapeRenderer;

    public static ShapeRenderer getShapeRenderer() {
        if (shapeRenderer == null) {
            shapeRenderer = new ShapeRenderer();
        }
        return shapeRenderer;
    }

    public static ShapeRenderer getShapeRendererSafe() {
        if (shapeRenderer == null) {
            shapeRenderer = new ShapeRenderer();
        }
        return shapeRenderer;
    }

    public static void dispose() {
        if (shapeRenderer != null) {
            try {
                shapeRenderer.dispose();
            } catch (Exception e) {
                System.err.println("Error disposing shared ShapeRenderer: " + e.getMessage());
            } finally {
                shapeRenderer = null;
            }
        }
    }

    // Новый метод для проверки и пересоздания
    public static void ensureInitialized() {
        if (shapeRenderer == null) {
            shapeRenderer = new ShapeRenderer();
        }
    }
}
