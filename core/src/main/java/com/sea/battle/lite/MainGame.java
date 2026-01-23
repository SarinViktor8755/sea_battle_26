package com.sea.battle.lite;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.RendererPool;
import com.sea.battle.lite.service.SoundManager;
import com.sea.battle.lite.service.NetworkManager;

public class MainGame extends Game {
    SpriteBatch batch;
    OrthographicCamera camera;
    Viewport viewport;

    // Используем синглтон AssetManager
    private final AssetManager assetManager = AssetManager.getInstance();

    public static final int VIRTUAL_WIDTH = 480;
    public static final int VIRTUAL_HEIGHT = 1000;

    @Override
    public void create() {
        batch = new SpriteBatch();
        assetManager.loadAll();

        // 👇 Добавьте эту строку
        AshParticleSystem.init();

        camera = new OrthographicCamera();
        viewport = new FitViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT, camera);
        viewport.apply();

        SoundManager.initialize();
        I18n.init();
        setScreen(new MainMenuScreen(this));

        // Добавляем обработчик закрытия приложения
        Gdx.app.addLifecycleListener(new com.badlogic.gdx.LifecycleListener() {
            @Override
            public void pause() {
                // Не нужно делать ничего особенного при паузе
            }

            @Override
            public void resume() {
                // Не нужно делать ничего особенного при возобновлении
            }

            @Override
            public void dispose() {
                // Этот метод вызывается при завершении приложения
                System.out.println("Application is closing, performing cleanup...");
                cleanup();
            }
        });
    }

    @Override
    public void render() {
        // Простой рендер текущего экрана
        super.render();
    }

    @Override
    public void resize(int width, int height) {
        viewport.update(width, height);
        camera.position.set(VIRTUAL_WIDTH / 2, VIRTUAL_HEIGHT / 2, 0);
        camera.update();

        if (getScreen() != null) {
            getScreen().resize(width, height);
        }
    }

    @Override
    public void dispose() {
        System.out.println("MainGame.dispose() called");
        cleanup();
    }

    private void cleanup() {
        System.out.println("Starting cleanup process...");

        try {
            // 1. Останавливаем текущий экран
            if (getScreen() != null) {
                System.out.println("Disposing current screen...");
                getScreen().dispose();
            }

// 2. Останавливаем звук
            System.out.println("Disposing sound...");
            SoundManager.disposeStatic(); // Используем статический метод

            // 3. Останавливаем NetworkManager
            System.out.println("Shutting down NetworkManager...");
            NetworkManager.shutdown();

            // 4. Останавливаем систему частиц
            System.out.println("Disposing particle system...");
            AshParticleSystem.dispose();

            // 5. Освобождаем ресурсы AssetManager
            System.out.println("Disposing AssetManager...");
            assetManager.dispose();

            // 6. Освобождаем SpriteBatch
            System.out.println("Disposing SpriteBatch...");
            if (batch != null) {
                batch.dispose();
                batch = null;
            }

            // 7. Очищаем общий ShapeRenderer
            System.out.println("Disposing shared renderers...");
            RendererPool.dispose();

            System.out.println("Cleanup completed successfully!");

        } catch (Exception e) {
            System.err.println("Error during cleanup: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public SpriteBatch getBatch() {
        return batch;
    }

    public OrthographicCamera getCamera() {
        return camera;
    }

    public Viewport getViewport() {
        return viewport;
    }

    public AssetManager getAssetManager() {
        return assetManager;
    }

    public void setScreenWithTransition(final com.badlogic.gdx.Screen newScreen) {
        com.badlogic.gdx.Screen old = getScreen();
        if (old == newScreen) return;

        // Важно: именно super, чтобы было явно, что вызываем реализацию Game
        super.setScreen(newScreen);

        // Освобождаем ресурсы старого экрана
        if (old != null) {
            try {
                old.dispose();
            } catch (Throwable t) {
                // Не падаем из-за dispose; при желании можно залогировать через Gdx.app.error(...)
                System.err.println("Error disposing old screen: " + t.getMessage());
            }
        }
    }
}
