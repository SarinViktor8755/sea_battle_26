package com.sea.battle.lite;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.graphics.OrthographicCamera;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.SoundManager;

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
        setScreen(new MainMenuScreen(this));
    }


    // Метод для переключения экрана (простой вариант без анимации)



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
        batch.dispose();
        assetManager.dispose();

        // Освобождаем звуковые ресурсы
        SoundManager.dispose();

        if (getScreen() != null) {
            getScreen().dispose();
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
            }
        }
    }
}
