package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.TimeUtils;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

public class MainMenuScreen implements Screen, InputProcessor {
    private final MainGame game;

    private BitmapFont font;
    private BitmapFont titleFont;
    private GlyphLayout layout;
    private ShapeRenderer shapeRenderer;
    private long lastHoverSoundTime;

    // Кнопки
    private SimpleButton singlePlayerButton;
    private SimpleButton multiPlayerButton;
    private SimpleButton muteSoundButton;

    // Иконки для кнопок
    private Texture singlePlayerIcon;
    private Texture multiPlayerIcon;
    private Texture muteIcon;
    private Texture unmuteIcon;

    // Цвета кнопок
    private final Color singlePlayerColor = new Color(0.2f, 0.4f, 0.8f, 0.95f);
    private final Color multiplayerColor = new Color(0.8f, 0.4f, 0.1f, 0.95f);

    // Для шейдера
    private ShaderProgram flagShader;
    private float shaderTime = 0f;

    public MainMenuScreen(MainGame game) {
        this.game = game;
        this.layout = new GlyphLayout();
        this.shapeRenderer = new ShapeRenderer();
        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        singlePlayerIcon = assets.getTexture("icon_single");
        multiPlayerIcon = assets.getTexture("icon_multi");

        // Загружаем иконки для кнопки MUTE используя константы AssetManager
        muteIcon = assets.getTexture(AssetManager.MUTE); // Иконка выключенного звука
        unmuteIcon = assets.getTexture(AssetManager.UNMUTE); // Иконка включенного звука

        createButtons();

        // Загружаем шейдер
        ShaderProgram.pedantic = false;
        flagShader = new ShaderProgram(
            Gdx.files.internal("shaders/flag.vert"),
            Gdx.files.internal("shaders/flag.frag")
        );
        if (!flagShader.isCompiled()) {
            System.err.println("Shader compilation failed: " + flagShader.getLog());
        }
    }

    private void createButtons() {
        float buttonWidth = MainGame.VIRTUAL_WIDTH * 0.8f;
        float buttonHeight = 90;
        float buttonSpacing = 20;
        float bottomMargin = 80;

        // SINGLE PLAYER (центр)
        singlePlayerButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2,
            bottomMargin + buttonHeight + buttonSpacing,
            buttonWidth, buttonHeight, "SINGLE PLAYER"
        );

        // MULTIPLAYER (центр, ниже SINGLE PLAYER)
        multiPlayerButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2,
            bottomMargin,
            buttonWidth, buttonHeight, "MULTIPLAYER"
        );

        // Квадратная кнопка MUTE 90x90 в правой части ВЫШЕ SINGLE PLAYER
        float muteButtonSize = 60; // Квадрат 90x90
        float margin = 50; // Отступ от края
        muteSoundButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH - muteButtonSize - margin, // Справа (от правого края)
            bottomMargin + buttonHeight + buttonSpacing + 100, // ВЫШЕ SINGLE PLAYER (на 100px выше)
            muteButtonSize, muteButtonSize, "" // Пустой текст, только иконка
        );
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        SoundManager.playBackgroundMusic();
        lastHoverSoundTime = TimeUtils.millis();
    }

    private Vector3 getTouchInVirtualCoords(float screenX, float screenY) {
        Vector3 touch = new Vector3(screenX, screenY, 0);
        return game.getViewport().unproject(touch);
    }

    @Override
    public void render(float delta) {
        // Обновление кнопок
        singlePlayerButton.update(delta);
        multiPlayerButton.update(delta);
        muteSoundButton.update(delta);

        // Clear screen
        Gdx.gl.glClearColor(0.05f, 0.05f, 0.1f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        game.getViewport().apply();
        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);
        batch.begin();

        // Draw background
        Texture background = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        if (background != null) {
            batch.draw(background, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // Частицы
        AshParticleSystem.render(batch);

        // Draw title
        drawTitle(batch);

        batch.end();

        // Draw buttons
        drawButtons();

        // Обновляем частицы
        AshParticleSystem.update(delta);
    }

    private void drawTitle(SpriteBatch batch) {
        shaderTime += Gdx.graphics.getDeltaTime();
        Texture logoTex = game.getAssetManager().getTexture(AssetManager.TITLE_LOGO);
        if (logoTex == null) {
            // fallback на текст
            titleFont.getData().setScale(3.0f);
            titleFont.setColor(Color.CYAN);
            layout.setText(titleFont, "SEA BATTLE");
            float titleX = MainGame.VIRTUAL_WIDTH / 2 - layout.width / 2;
            float titleY = MainGame.VIRTUAL_HEIGHT - 100;
            titleFont.setColor(0, 0.3f, 0.5f, 0.7f);
            titleFont.draw(batch, "SEA BATTLE", titleX + 3, titleY - 3);
            titleFont.setColor(Color.CYAN);
            titleFont.draw(batch, "SEA BATTLE", titleX, titleY);
            titleFont.getData().setScale(2.5f);
            return;
        }

        // Параметры флага
        float targetWidth = 400f;
        float scale = targetWidth / logoTex.getWidth();
        float scaledWidth = logoTex.getWidth() * scale;
        float scaledHeight = logoTex.getHeight() * scale;

        float drawX = MainGame.VIRTUAL_WIDTH / 2f - scaledWidth / 2f;
        float drawY = MainGame.VIRTUAL_HEIGHT - 100f - scaledHeight;

        // Применяем шейдер
        if (flagShader.isCompiled()) {
            batch.setShader(flagShader);
            flagShader.setUniformf("u_time", shaderTime);
            flagShader.setUniformf("u_amplitude", 7.0f);
            flagShader.setUniformf("u_frequency", 15.0f);
            flagShader.setUniformf("u_speed", 2.5f);
            flagShader.setUniformMatrix("u_projTrans", batch.getProjectionMatrix());
            flagShader.setUniformi("u_texture", 0);
        }

        batch.draw(logoTex, drawX, drawY, scaledWidth, scaledHeight);

        // Возвращаем обычный шейдер
        batch.setShader(null);
    }

    private void drawButtons() {
        SpriteBatch batch = game.getBatch();

        // Рисуем тени для всех кнопок
        drawButtonShadows();

        // Рисуем фоны для всех кнопок
        drawButtonBackgrounds();

        batch.begin();

        // Рисуем основные кнопки с иконками и текстом
        drawButtonIconsAndText(batch);

        // Рисуем кнопку MUTE с иконкой
        drawMuteButton(batch);

        batch.end();
    }

    private void drawButtonShadows() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        // Тень для каждой кнопки
        drawShadow(singlePlayerButton);
        drawShadow(multiPlayerButton);
        drawShadow(muteSoundButton);  // Тень для кнопки MUTE
    }

    private void drawShadow(SimpleButton button) {
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(new Color(0, 0, 0, 0.3f));
        shapeRenderer.rect(button.x + 6, button.y - 6, button.getScaledWidth(), button.getScaledHeight());
        shapeRenderer.end();
    }

    private void drawButtonBackgrounds() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);

        // MULTIPLAYER (самая нижняя)
        drawEnhancedButton(multiPlayerButton, multiplayerColor);

        // SINGLE PLAYER (посередине)
        drawEnhancedButton(singlePlayerButton, singlePlayerColor);

        // Кнопка MUTE - квадратная с закругленными углами
        Color muteColor;
        if (SoundManager.isMuted()) {
            muteColor = new Color(0.7f, 0.2f, 0.2f, 0.9f);  // Красный при выключенном звуке
        } else {
            muteColor = new Color(0.2f, 0.6f, 0.2f, 0.9f);  // Зеленый при включенном звуке
        }
        drawEnhancedMuteButton(muteSoundButton, muteColor); // Используем квадратную версию
    }

    private void drawEnhancedButton(SimpleButton button, Color baseColor) {
        float actualX = button.x + button.getOffsetX();
        float actualY = button.y + button.getOffsetY();
        float actualWidth = button.getScaledWidth();
        float actualHeight = button.getScaledHeight();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        if (button.isPressed) {
            shapeRenderer.setColor(baseColor.cpy().mul(0.7f, 0.7f, 0.7f, 1f));
        } else if (button.isHovered) {
            float pulseAlpha = button.getPulseAlpha();
            Color hoverColor = baseColor.cpy();
            hoverColor.a = pulseAlpha;
            shapeRenderer.setColor(hoverColor);
        } else {
            shapeRenderer.setColor(baseColor);
        }

        float radius = 12f;
        shapeRenderer.rect(actualX + radius, actualY, actualWidth - 2 * radius, actualHeight);
        shapeRenderer.rect(actualX, actualY + radius, actualWidth, actualHeight - 2 * radius);
        shapeRenderer.circle(actualX + radius, actualY + radius, radius);
        shapeRenderer.circle(actualX + actualWidth - radius, actualY + radius, radius);
        shapeRenderer.circle(actualX + radius, actualY + actualHeight - radius, radius);
        shapeRenderer.circle(actualX + actualWidth - radius, actualY + actualHeight - radius, radius);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        Gdx.gl.glLineWidth(2);
        if (button.isPressed) {
            shapeRenderer.setColor(new Color(0, 1, 0, 0.8f));
        } else if (button.isHovered) {
            shapeRenderer.setColor(new Color(0, 0.8f, 1, 0.8f));
        } else {
            shapeRenderer.setColor(new Color(0, 0.6f, 1, 0.8f));
        }
        shapeRenderer.rect(actualX, actualY, actualWidth, actualHeight);

        if (!button.isPressed) {
            shapeRenderer.setColor(new Color(1, 1, 1, 0.2f));
            shapeRenderer.rect(actualX + 1, actualY + 1, actualWidth - 2, actualHeight - 2);
        }
        shapeRenderer.end();

        Gdx.gl.glLineWidth(1);

        if (button.isHovered && !button.isPressed) {
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            shapeRenderer.setColor(new Color(1, 1, 1, 0.3f));
            shapeRenderer.rect(actualX - 1, actualY - 1, actualWidth + 2, actualHeight + 2);
            shapeRenderer.end();
        }
    }

    private void drawEnhancedMuteButton(SimpleButton button, Color baseColor) {
        float actualX = button.x + button.getOffsetX();
        float actualY = button.y + button.getOffsetY();
        float actualWidth = button.getScaledWidth();
        float actualHeight = button.getScaledHeight();

        // Основной фон кнопки
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        if (button.isPressed) {
            shapeRenderer.setColor(baseColor.cpy().mul(0.7f, 0.7f, 0.7f, 1f)); // Темнее при нажатии
        } else if (button.isHovered) {
            float pulseAlpha = button.getPulseAlpha();
            Color hoverColor = baseColor.cpy();
            hoverColor.a = pulseAlpha;
            shapeRenderer.setColor(hoverColor); // Пульсация при наведении
        } else {
            shapeRenderer.setColor(baseColor); // Стандартный цвет
        }

        // Рисуем квадрат с закругленными углами
        float radius = 15f;
        shapeRenderer.rect(actualX + radius, actualY, actualWidth - 2 * radius, actualHeight);
        shapeRenderer.rect(actualX, actualY + radius, actualWidth, actualHeight - 2 * radius);
        shapeRenderer.circle(actualX + radius, actualY + radius, radius);
        shapeRenderer.circle(actualX + actualWidth - radius, actualY + radius, radius);
        shapeRenderer.circle(actualX + radius, actualY + actualHeight - radius, radius);
        shapeRenderer.circle(actualX + actualWidth - radius, actualY + actualHeight - radius, radius);
        shapeRenderer.end();

        // Обводка кнопки
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        Gdx.gl.glLineWidth(3);
        if (button.isPressed) {
            shapeRenderer.setColor(new Color(1, 1, 0, 0.8f)); // Желтая обводка при нажатии
        } else if (button.isHovered) {
            shapeRenderer.setColor(new Color(1, 1, 1, 0.8f)); // Белая обводка при наведении
        } else {
            shapeRenderer.setColor(new Color(0.9f, 0.9f, 0.9f, 0.6f)); // Светло-серая обводка
        }
        shapeRenderer.rect(actualX, actualY, actualWidth, actualHeight);
        shapeRenderer.end();

        Gdx.gl.glLineWidth(1);
    }

    private void drawButtonIconsAndText(SpriteBatch batch) {
        drawButtonWithIcon(batch, singlePlayerButton, singlePlayerIcon, new Color(0.8f, 0.9f, 1, 1));
        drawButtonWithIcon(batch, multiPlayerButton, multiPlayerIcon, new Color(1, 0.9f, 0.8f, 1));
    }

    private void drawButtonWithIcon(SpriteBatch batch, SimpleButton button, Texture icon, Color hoverTextColor) {
        float actualX = button.x + button.getOffsetX();
        float actualY = button.y + button.getOffsetY();
        float actualWidth = button.getScaledWidth();
        float actualHeight = button.getScaledHeight();

        if (icon != null) {
            float iconSize = actualHeight * 0.6f;
            float iconX = actualX + 25;
            float iconY = actualY + (actualHeight - iconSize) / 2;

            batch.setColor(0, 0, 0, 0.5f);
            batch.draw(icon, iconX + 2, iconY - 2, iconSize, iconSize);
            batch.setColor(Color.WHITE);
            batch.draw(icon, iconX, iconY, iconSize, iconSize);
        }

        font.getData().setScale(1.8f);
        font.setColor(0, 0, 0, 0.7f);
        layout.setText(font, button.text);
        float textX = actualX + (actualWidth - layout.width) / 2;
        float textY = actualY + (actualHeight + layout.height) / 2;
        if (icon != null) textX += 15;
        font.draw(batch, button.text, textX + 2, textY - 2);

        if (button.isPressed) {
            font.setColor(Color.GREEN);
        } else if (button.isHovered) {
            font.setColor(hoverTextColor);
        } else {
            font.setColor(Color.WHITE);
        }
        font.draw(batch, button.text, textX, textY);
        font.getData().setScale(1.5f);
    }

    private void drawMuteButton(SpriteBatch batch) {
        float actualX = muteSoundButton.x + muteSoundButton.getOffsetX();
        float actualY = muteSoundButton.y + muteSoundButton.getOffsetY();
        float actualWidth = muteSoundButton.getScaledWidth();
        float actualHeight = muteSoundButton.getScaledHeight();
        float centerX = actualX + actualWidth / 2;
        float centerY = actualY + actualHeight / 2;

        // Выбираем правильную иконку в зависимости от состояния
        Texture currentIcon = SoundManager.isMuted() ? muteIcon : unmuteIcon;

        if (currentIcon != null) {
            // Размер иконки (70% от размера кнопки)
            float iconSize = actualWidth * 0.7f;
            float iconX = centerX - iconSize / 2;
            float iconY = centerY - iconSize / 2;

            // Тень иконки
            batch.setColor(0, 0, 0, 0.5f);
            batch.draw(currentIcon, iconX + 2, iconY - 2, iconSize, iconSize);

            // Основная иконка с цветом в зависимости от состояния
            if (muteSoundButton.isPressed) {
                batch.setColor(Color.YELLOW);
            } else if (muteSoundButton.isHovered) {
                batch.setColor(new Color(1, 1, 1, 0.9f));
            } else if (SoundManager.isMuted()) {
                // Красноватый при выключенном звуке
                batch.setColor(new Color(1f, 0.6f, 0.6f, 1f));
            } else {
                // Зеленоватый при включенном звуке
                batch.setColor(new Color(0.6f, 1f, 0.6f, 1f));
            }
            batch.draw(currentIcon, iconX, iconY, iconSize, iconSize);
        } else {
            // Если иконки не загрузились, рисуем символ
            drawMuteFallback(batch, centerX, centerY);
        }

        // Сбрасываем цвет для остальной отрисовки
        batch.setColor(Color.WHITE);
    }

    // Заглушка если иконки не загрузились
    private void drawMuteFallback(SpriteBatch batch, float centerX, float centerY) {
        // Рисуем символ вместо иконки
        String muteSymbol = SoundManager.isMuted() ? "✗" : "✓";
        font.getData().setScale(3.0f); // Большой символ

        // Тень символа
        font.setColor(0, 0, 0, 0.7f);
        layout.setText(font, muteSymbol);
        float textX = centerX - layout.width / 2;
        float textY = centerY + layout.height / 2;
        font.draw(batch, muteSymbol, textX + 2, textY - 2);

        // Основной символ
        if (muteSoundButton.isPressed) {
            font.setColor(Color.YELLOW);
        } else if (muteSoundButton.isHovered) {
            font.setColor(Color.WHITE);
        } else if (SoundManager.isMuted()) {
            font.setColor(new Color(1f, 0.5f, 0.5f, 1f)); // Красный
        } else {
            font.setColor(new Color(0.5f, 1f, 0.5f, 1f)); // Зеленый
        }
        font.draw(batch, muteSymbol, textX, textY);

        font.getData().setScale(1.5f); // Возвращаем стандартный размер
    }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height, true);
    }

    @Override
    public void pause() {}

    @Override
    public void resume() {
        Gdx.input.setInputProcessor(this);
    }

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        if (shapeRenderer != null) {
            shapeRenderer.dispose();
            shapeRenderer = null;
        }
        if (flagShader != null) {
            flagShader.dispose();
            flagShader = null;
        }
    }

    // Input processor methods
    @Override
    public boolean keyDown(int keycode) { return false; }
    @Override
    public boolean keyUp(int keycode) { return false; }
    @Override
    public boolean keyTyped(char character) { return false; }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        singlePlayerButton.isPressed = false;
        multiPlayerButton.isPressed = false;
        muteSoundButton.isPressed = false;
        singlePlayerButton.isHovered = false;
        multiPlayerButton.isHovered = false;
        muteSoundButton.isHovered = false;
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        if (Gdx.app.getType() == com.badlogic.gdx.Application.ApplicationType.Desktop) {
            Vector3 virtualPos = getTouchInVirtualCoords(screenX, screenY);
            boolean wasHoveredSP = singlePlayerButton.isHovered;
            boolean wasHoveredMP = multiPlayerButton.isHovered;
            boolean wasHoveredMute = muteSoundButton.isHovered;

            singlePlayerButton.isHovered = singlePlayerButton.contains(virtualPos.x, virtualPos.y);
            multiPlayerButton.isHovered = multiPlayerButton.contains(virtualPos.x, virtualPos.y);
            muteSoundButton.isHovered = muteSoundButton.contains(virtualPos.x, virtualPos.y);

            long currentTime = TimeUtils.millis();
            if ((singlePlayerButton.isHovered && !wasHoveredSP) ||
                (multiPlayerButton.isHovered && !wasHoveredMP) ||
                (muteSoundButton.isHovered && !wasHoveredMute)) {
                if (currentTime - lastHoverSoundTime > 200) {
                    lastHoverSoundTime = currentTime;
                }
            }
        }
        return false;
    }

    @Override
    public boolean scrolled(float amountX, float amountY) { return false; }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;
        Vector3 virtualPos = getTouchInVirtualCoords(screenX, screenY);
        if (virtualPos.x < 0 || virtualPos.y < 0 ||
            virtualPos.x > MainGame.VIRTUAL_WIDTH || virtualPos.y > MainGame.VIRTUAL_HEIGHT) {
            return false;
        }

        if (singlePlayerButton.contains(virtualPos.x, virtualPos.y)) {
            singlePlayerButton.isPressed = true;
            singlePlayerButton.isHovered = true;
            SoundManager.playButtonClick();
            return true;
        }
        if (multiPlayerButton.contains(virtualPos.x, virtualPos.y)) {
            multiPlayerButton.isPressed = true;
            multiPlayerButton.isHovered = true;
            SoundManager.playButtonClick();
            return true;
        }
        if (muteSoundButton.contains(virtualPos.x, virtualPos.y)) {
            muteSoundButton.isPressed = true;
            muteSoundButton.isHovered = true;
            SoundManager.playButtonClick();  // Проигрываем звук клика перед возможным отключением
            return true;
        }
        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        boolean spWasPressed = singlePlayerButton.isPressed;
        boolean mpWasPressed = multiPlayerButton.isPressed;
        boolean muteWasPressed = muteSoundButton.isPressed;

        singlePlayerButton.isPressed = false;
        multiPlayerButton.isPressed = false;
        muteSoundButton.isPressed = false;

        if (spWasPressed || mpWasPressed || muteWasPressed) {
            Vector3 virtualPos = getTouchInVirtualCoords(screenX, screenY);
            if (virtualPos.x < 0 || virtualPos.y < 0 ||
                virtualPos.x > MainGame.VIRTUAL_WIDTH || virtualPos.y > MainGame.VIRTUAL_HEIGHT) {
                singlePlayerButton.isHovered = false;
                multiPlayerButton.isHovered = false;
                muteSoundButton.isHovered = false;
                return true;
            }

            if (spWasPressed && singlePlayerButton.contains(virtualPos.x, virtualPos.y)) {
                game.setScreen(new ShipPlacementScreen(game));
                return true;
            }
            if (mpWasPressed && multiPlayerButton.contains(virtualPos.x, virtualPos.y)) {
                game.setScreen(new MultiplayerScreen(game));
                return true;
            }
            if (muteWasPressed && muteSoundButton.contains(virtualPos.x, virtualPos.y)) {
                SoundManager.toggleMute();  // Переключаем режим Mute
                return true;
            }
        }

        singlePlayerButton.isHovered = false;
        multiPlayerButton.isHovered = false;
        muteSoundButton.isHovered = false;
        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer == 0) {
            Vector3 virtualPos = getTouchInVirtualCoords(screenX, screenY);
            singlePlayerButton.isHovered = singlePlayerButton.contains(virtualPos.x, virtualPos.y);
            multiPlayerButton.isHovered = multiPlayerButton.contains(virtualPos.x, virtualPos.y);
            muteSoundButton.isHovered = muteSoundButton.contains(virtualPos.x, virtualPos.y);

            if (singlePlayerButton.isPressed && !singlePlayerButton.isHovered)
                singlePlayerButton.isHovered = false;
            if (multiPlayerButton.isPressed && !multiPlayerButton.isHovered)
                multiPlayerButton.isHovered = false;
            if (muteSoundButton.isPressed && !muteSoundButton.isHovered)
                muteSoundButton.isHovered = false;
        }
        return false;
    }


}
