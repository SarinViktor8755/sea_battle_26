package com.sea.battle.lite;

import static com.sea.battle.lite.service.AssetManager.TILE_EN;
import static com.sea.battle.lite.service.AssetManager.TILE_RU;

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
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.TimeUtils;
import com.sea.battle.lite.multiplayer.MultiplayerScreen;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

public class MainMenuScreen implements Screen, InputProcessor {
    private final MainGame game;

    private final GlyphLayout layout = new GlyphLayout();
    private final ShapeRenderer shapeRenderer = new ShapeRenderer();

    private BitmapFont font;

    private Texture menuButtonBgTex;

    private long lastHoverSoundTime;

    // UI
    private SimpleButton singlePlayerButton;
    private SimpleButton multiPlayerButton;
    private SimpleButton muteSoundButton;
    private SimpleButton languageButton;

    // Icons
    private Texture singlePlayerIcon;
    private Texture multiPlayerIcon;
    private Texture muteIcon;
    private Texture unmuteIcon;

    private float logoAnimTime = 0f;

    // 1.5 секунды полный цикл (увеличение+уменьшение)
    private static final float LOGO_PULSE_PERIOD = 1.5f;

    // амплитуда пульса: 0.06 = ±6% (можете поставить 0.08 для более заметно)
    private static final float LOGO_PULSE_AMPLITUDE = 0.06f;

    // базовый масштаб
    private static final float LOGO_BASE_SCALE = 1.0f;

    // Colors
    private final Color singlePlayerColor = new Color(0.2f, 0.4f, 0.8f, 0.95f);
    private final Color multiplayerColor  = new Color(0.8f, 0.4f, 0.1f, 0.95f);
    private final Color topButtonsColor   = new Color(0.10f, 0.10f, 0.12f, 0.90f);
    private final Color topButtonsColor2  = new Color(0.12f, 0.12f, 0.18f, 0.90f);

    // Title shader
    private ShaderProgram flagShader;
    private float shaderTime = 0f;

    // Text scale
    private static final float BUTTON_TEXT_SCALE = 1.5f;
    private static final float LANG_TEXT_SCALE   = 1.2f;

    // Language state
    private boolean languageChanging = false;

    public MainMenuScreen(MainGame game) {
        this.game = game;

        AssetManager assets = game.getAssetManager();
        this.font = assets.getFont("normal");
        // this.titleFont = assets.getFont("title");

        singlePlayerIcon = assets.getTexture("icon_single");
        multiPlayerIcon  = assets.getTexture("icon_multi");

        menuButtonBgTex = assets.getTexture(AssetManager.MENU_BUTTON_BG);

        muteIcon   = assets.getTexture(AssetManager.MUTE);
        unmuteIcon = assets.getTexture(AssetManager.UNMUTE);

        createButtons();
        updateButtonTexts(); // Обновляем тексты сразу

        ShaderProgram.pedantic = false;
//        flagShader = new ShaderProgram(
//            Gdx.files.internal("shaders/flag.vert"),
//            Gdx.files.internal("shaders/flag.frag")
//        );
//        if (!flagShader.isCompiled()) {
//            System.err.println("Shader compilation failed: " + flagShader.getLog());
//        }
    }

    private void createButtons() {
        float buttonWidth   = MainGame.VIRTUAL_WIDTH * 0.8f;
        float buttonHeight  = 90f;
        float buttonSpacing = 20f;
        float bottomMargin  = 80f;

        // Создаем кнопки с временными текстами
        singlePlayerButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2f - buttonWidth / 2f,
            bottomMargin + buttonHeight + buttonSpacing,
            buttonWidth, buttonHeight,
            "SINGLE PLAYER"
        );

        multiPlayerButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2f - buttonWidth / 2f,
            bottomMargin,
            buttonWidth, buttonHeight,
            "MULTIPLAYER"
        );

        float square = 60f;
        float marginRight = 50f;
        float yTop = bottomMargin + buttonHeight + buttonSpacing + 100f;

        // MUTE справа
        muteSoundButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH - square - marginRight,
            yTop,
            square, square,
            ""
        );

        // LANGUAGE слева от MUTE
        float spacing = 15f;
        languageButton = new SimpleButton(
            muteSoundButton.x - square - spacing,
            yTop,
            square, square,
            I18n.lang().toUpperCase()
        );
    }

    private void updateButtonTexts() {
        // Получаем локализованные тексты
        singlePlayerButton.text = I18n.t("menu.single");
        multiPlayerButton.text  = I18n.t("menu.multiplayer");

        // Обновляем язык на кнопке
        languageButton.text = I18n.lang().toUpperCase();

        // Логируем для отладки
        System.out.println("Language updated to: " + I18n.lang());
        System.out.println("Single player text: " + singlePlayerButton.text);
        System.out.println("Multiplayer text: " + multiPlayerButton.text);
    }

    private void toggleLanguage() {
        if (languageChanging) return;

        languageChanging = true;

        // Определяем следующий язык
        String nextLang = "ru".equalsIgnoreCase(I18n.lang()) ? "en" : "ru";

        // Проигрываем звук нажатия
        SoundManager.playButtonClick();

        // Меняем язык через I18n
        I18n.setLanguage(nextLang);

        // Обновляем тексты на кнопках
        updateButtonTexts();

        // Сбрасываем флаг после небольшой задержки
        Gdx.app.postRunnable(() -> {
            try {
                Thread.sleep(100); // Небольшая задержка для плавности
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            languageChanging = false;
        });

        System.out.println("Language toggled to: " + I18n.lang());
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        SoundManager.playBackgroundMusic();
        lastHoverSoundTime = TimeUtils.millis();

        // Убедимся, что тексты актуальны при показе экрана
        updateButtonTexts();
    }

    @Override
    public void hide() {
        if (Gdx.input.getInputProcessor() == this) {
            Gdx.input.setInputProcessor(null);
        }
    }

    private Vector3 getTouchInVirtualCoords(float screenX, float screenY) {
        Vector3 touch = new Vector3(screenX, screenY, 0);
        return game.getViewport().unproject(touch);
    }

    @Override
    public void render(float delta) {
        // Обновляем состояние кнопок
        singlePlayerButton.update(delta);
        multiPlayerButton.update(delta);
        muteSoundButton.update(delta);
        languageButton.update(delta);

        // Очищаем экран
        Gdx.gl.glClearColor(0.05f, 0.05f, 0.1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        game.getViewport().apply();

        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();

        // Рисуем фон
        Texture background = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        if (background != null) {
            batch.draw(background, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // Рисуем частицы
        AshParticleSystem.render(batch);

        // Рисуем заголовок
        drawTitle(batch,delta);

        batch.end();

        // Рисуем кнопки
        drawButtons();

        // Обновляем частицы
        AshParticleSystem.update(delta);
    }


    private void drawTitle(SpriteBatch batch,float delta) {

        String lang = I18n.lang(); // "ru" / "en"
        String logoKey = "en".equalsIgnoreCase(lang) ? TILE_EN : TILE_RU;
        Texture logoTex = game.getAssetManager().getTexture(game.getAssetManager().getTitleLogoKey());
       // logoTex.setFilter(Texture.TextureFilter.Linear,Texture.TextureFilter.Linear);
        logoAnimTime += delta ;

// синус от -1 до +1 с периодом 1.5с


        float pulse = Interpolation.pow5In.apply(MathUtils.sin((logoAnimTime / LOGO_PULSE_PERIOD) * MathUtils.PI2));
        float scale = (LOGO_BASE_SCALE + LOGO_PULSE_AMPLITUDE * pulse) ;

// Размер логотипа на экране (пример — подстройте под ваш текущий расчёт)
        float logoW = MainGame.VIRTUAL_WIDTH * 0.95f;
        float aspect = (float) logoTex.getHeight() / (float) logoTex.getWidth();
        float logoH = logoW * aspect;

// Позиция (центр по X)
        float logoX = (MainGame.VIRTUAL_WIDTH - logoW) / 2f;
        float logoY = MainGame.VIRTUAL_HEIGHT - logoH - 50f;

// ВАЖНО: origin в центре, чтобы масштаб шел из центра
        batch.draw(
            logoTex,
            logoX, logoY,
            logoW / 2f, logoH / 2f,     // originX, originY
            logoW, logoH,               // width, height
            scale, scale,               // scaleX, scaleY
            0f,                         // rotation
            0, 0,
            logoTex.getWidth(), logoTex.getHeight(),
            false, false
        );
    }

    private void drawButtons() {
        // 1) Фоны квадратных кнопок (ShapeRenderer) — СНАЧАЛА
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);

        Color muteBg = SoundManager.isMuted()
            ? new Color(0.7f, 0.2f, 0.2f, 0.9f)
            : new Color(0.2f, 0.6f, 0.2f, 0.9f);
        drawEnhancedSquareButton(muteSoundButton, muteBg);

        Color langBg = "ru".equalsIgnoreCase(I18n.lang())
            ? new Color(0.45f, 0.25f, 0.75f, 0.9f)
            : new Color(0.2f, 0.45f, 0.85f, 0.9f);
        drawEnhancedSquareButton(languageButton, langBg);

        // 2) Всё текстурное/текст — ПОТОМ (SpriteBatch поверх)
        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();

        // Фон двух больших кнопок (button.png)
        drawTexturedMenuButton(batch, singlePlayerButton);
        drawTexturedMenuButton(batch, multiPlayerButton);

        // Иконки + текст двух больших кнопок
        drawButtonIconAndText(batch, singlePlayerButton, singlePlayerIcon);
        drawButtonIconAndText(batch, multiPlayerButton, multiPlayerIcon);

        // Иконка mute + текст/значок
        drawMuteButton(batch);

        // Текст языка (RU/EN) на кнопке
        drawLanguageButton(batch);

        batch.end();
    }

    private void drawTexturedMenuButton(SpriteBatch batch, SimpleButton button) {
        if (button == null || batch == null) return;

        float x = button.x + button.getOffsetX();
        float y = button.y + button.getOffsetY();
        float w = button.getScaledWidth();
        float h = button.getScaledHeight();

        if (menuButtonBgTex == null) return;

        float alpha = 0.95f;
        if (button.isPressed) alpha = 0.80f;
        else if (button.isHovered) alpha = 1.00f;

        batch.setColor(1f, 1f, 1f, alpha);
        batch.draw(menuButtonBgTex, x, y, w, h);
        batch.setColor(Color.WHITE);
    }

    private void drawEnhancedButton(SimpleButton button, Color baseColor) {
        float x = button.x + button.getOffsetX();
        float y = button.y + button.getOffsetY();
        float w = button.getScaledWidth();
        float h = button.getScaledHeight();

        Color fill = baseColor.cpy();
        if (button.isPressed) {
            fill.mul(0.75f, 0.75f, 0.75f, 1f);
        } else if (button.isHovered) {
            float a = button.getPulseAlpha();
            fill.a = a;
        }

        float radius = 18f;

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(fill);

        // Закругленный прямоугольник
        shapeRenderer.rect(x + radius, y, w - 2 * radius, h);
        shapeRenderer.rect(x, y + radius, w, h - 2 * radius);
        shapeRenderer.circle(x + radius, y + radius, radius);
        shapeRenderer.circle(x + w - radius, y + radius, radius);
        shapeRenderer.circle(x + radius, y + h - radius, radius);
        shapeRenderer.circle(x + w - radius, y + h - radius, radius);
        shapeRenderer.end();

        // Тонкая обводка
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(1f, 1f, 1f, 0.35f);
        shapeRenderer.rect(x + 1f, y + 1f, w - 2f, h - 2f);
        shapeRenderer.end();
    }

    private void drawEnhancedSquareButton(SimpleButton button, Color baseColor) {
        float x = button.x + button.getOffsetX();
        float y = button.y + button.getOffsetY();
        float w = button.getScaledWidth();
        float h = button.getScaledHeight();

        Color fill = baseColor.cpy();
        if (button.isPressed) {
            fill.mul(0.75f, 0.75f, 0.75f, 1f);
        } else if (button.isHovered) {
            float a = button.getPulseAlpha();
            fill.a = a;
        }

        float radius = 15f;

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(fill);

        shapeRenderer.rect(x + radius, y, w - 2 * radius, h);
        shapeRenderer.rect(x, y + radius, w, h - 2 * radius);
        shapeRenderer.circle(x + radius, y + radius, radius);
        shapeRenderer.circle(x + w - radius, y + radius, radius);
        shapeRenderer.circle(x + radius, y + h - radius, radius);
        shapeRenderer.circle(x + w - radius, y + h - radius, radius);

        shapeRenderer.end();
    }

    private void drawButtonIconAndText(SpriteBatch batch, SimpleButton button, Texture icon) {
        float x = button.x + button.getOffsetX();
        float y = button.y + button.getOffsetY();
        float w = button.getScaledWidth();
        float h = button.getScaledHeight();

        // Область иконки (левая часть)
        float padding = 18f;
        float iconSize = h * 0.55f;
        float iconX = x + padding;
        float iconY = y + (h - iconSize) / 2f;

        if (icon != null) {
            batch.setColor(Color.WHITE);
            batch.draw(icon, iconX, iconY, iconSize, iconSize);
        }

        // Область текста — теперь занимает всю оставшуюся ширину, но центрируется
        float textAreaX = iconX + iconSize + padding;
        float textAreaW = x + w - padding - textAreaX;

        String text = (button.text == null) ? "" : button.text;

        // Сохраняем текущий масштаб шрифта
        float oldX = font.getData().scaleX;
        float oldY = font.getData().scaleY;

        // Подбираем масштаб, чтобы текст поместился
        float scale = fitScale(font, text, BUTTON_TEXT_SCALE, textAreaW);
        font.getData().setScale(scale);

        layout.setText(font, text);

        // Центрируем текст относительно всей кнопки, а не только текстовой области
        float textX = x + (w - layout.width) / 2f; // ← центр кнопки
        float textY = y + (h + layout.height) / 2f;

        // Тень текста
        font.setColor(0f, 0f, 0f, 0.35f);
        font.draw(batch, text, textX + 2f, textY - 2f);

        // Основной текст
        font.setColor(Color.WHITE);
        font.draw(batch, text, textX, textY);

        // Восстанавливаем масштаб
        font.getData().setScale(oldX, oldY);
        font.setColor(Color.WHITE);
    }

    private float fitScale(BitmapFont f, String text, float desiredScale, float maxWidth) {
        float oldX = f.getData().scaleX;
        float oldY = f.getData().scaleY;

        f.getData().setScale(desiredScale);
        layout.setText(f, text);

        float scale = desiredScale;
        if (layout.width > maxWidth && layout.width > 0.0001f) {
            scale = desiredScale * (maxWidth / layout.width);
        }

        f.getData().setScale(oldX, oldY);
        return scale;
    }

    private void drawMuteButton(SpriteBatch batch) {
        float x = muteSoundButton.x + muteSoundButton.getOffsetX();
        float y = muteSoundButton.y + muteSoundButton.getOffsetY();
        float w = muteSoundButton.getScaledWidth();
        float h = muteSoundButton.getScaledHeight();

        float cx = x + w / 2f;
        float cy = y + h / 2f;

        Texture currentIcon = SoundManager.isMuted() ? muteIcon : unmuteIcon;

        if (currentIcon != null) {
            float iconSize = w * 0.70f;
            float iconX = cx - iconSize / 2f;
            float iconY = cy - iconSize / 2f;

            if (SoundManager.isMuted()) {
                batch.setColor(1f, 0.6f, 0.6f, 1f);
            } else {
                batch.setColor(0.6f, 1f, 0.6f, 1f);
            }

            batch.draw(currentIcon, iconX, iconY, iconSize, iconSize);
            batch.setColor(Color.WHITE);
            return;
        }

        // Fallback: рисуем "X" / "♪"
        float oldX = font.getData().scaleX;
        float oldY = font.getData().scaleY;

        font.getData().setScale(1.2f);
        String t = SoundManager.isMuted() ? "M" : "S";
        layout.setText(font, t);

        float tx = cx - layout.width / 2f;
        float ty = cy + layout.height / 2f;

        font.setColor(Color.WHITE);
        font.draw(batch, t, tx, ty);

        font.getData().setScale(oldX, oldY);
    }

    private void drawLanguageButton(SpriteBatch batch) {
        float x = languageButton.x + languageButton.getOffsetX();
        float y = languageButton.y + languageButton.getOffsetY();
        float w = languageButton.getScaledWidth();
        float h = languageButton.getScaledHeight();

        String t = (languageButton.text == null) ? "" : languageButton.text;

        float oldX = font.getData().scaleX;
        float oldY = font.getData().scaleY;

        float scale = fitScale(font, t, LANG_TEXT_SCALE, w * 0.9f);
        font.getData().setScale(scale);

        layout.setText(font, t);
        float tx = x + (w - layout.width) / 2f;
        float ty = y + (h + layout.height) / 2f;

        font.setColor(Color.WHITE);
        font.draw(batch, t, tx, ty);

        font.getData().setScale(oldX, oldY);
        font.setColor(Color.WHITE);
    }

    // ===== Input обработка =====

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 v = getTouchInVirtualCoords(screenX, screenY);
        if (v.x < 0 || v.y < 0 || v.x > MainGame.VIRTUAL_WIDTH || v.y > MainGame.VIRTUAL_HEIGHT) return false;

        if (singlePlayerButton.contains(v.x, v.y)) {
            singlePlayerButton.isPressed = true;
            singlePlayerButton.isHovered = true;
            SoundManager.playButtonClick();
            return true;
        }
        if (multiPlayerButton.contains(v.x, v.y)) {
            multiPlayerButton.isPressed = true;
            multiPlayerButton.isHovered = true;
            SoundManager.playButtonClick();
            return true;
        }
        if (muteSoundButton.contains(v.x, v.y)) {
            muteSoundButton.isPressed = true;
            muteSoundButton.isHovered = true;
            SoundManager.playButtonClick();
            return true;
        }
        if (languageButton.contains(v.x, v.y)) {
            languageButton.isPressed = true;
            languageButton.isHovered = true;
            SoundManager.playButtonClick();
            return true;
        }
        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        boolean sp = singlePlayerButton.isPressed;
        boolean mp = multiPlayerButton.isPressed;
        boolean mu = muteSoundButton.isPressed;
        boolean la = languageButton.isPressed;

        singlePlayerButton.isPressed = false;
        multiPlayerButton.isPressed = false;
        muteSoundButton.isPressed = false;
        languageButton.isPressed = false;

        Vector3 v = getTouchInVirtualCoords(screenX, screenY);
        boolean inside = !(v.x < 0 || v.y < 0 || v.x > MainGame.VIRTUAL_WIDTH || v.y > MainGame.VIRTUAL_HEIGHT);

        if (!inside) {
            singlePlayerButton.isHovered = false;
            multiPlayerButton.isHovered = false;
            muteSoundButton.isHovered = false;
            languageButton.isHovered = false;
            return false;
        }

        if (sp && singlePlayerButton.contains(v.x, v.y)) {
            game.setScreenWithTransition(new ShipPlacementScreen(game));
            return true;
        }
        if (mp && multiPlayerButton.contains(v.x, v.y)) {
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }
        if (mu && muteSoundButton.contains(v.x, v.y)) {
            SoundManager.toggleMute();
            return true;
        }
        if (la && languageButton.contains(v.x, v.y)) {
            toggleLanguage();
            return true;
        }

        singlePlayerButton.isHovered = false;
        multiPlayerButton.isHovered = false;
        muteSoundButton.isHovered = false;
        languageButton.isHovered = false;
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        Vector3 v = getTouchInVirtualCoords(screenX, screenY);

        // Обновляем hover при перетаскивании
        if (singlePlayerButton.isPressed) singlePlayerButton.isHovered = singlePlayerButton.contains(v.x, v.y);
        if (multiPlayerButton.isPressed)  multiPlayerButton.isHovered  = multiPlayerButton.contains(v.x, v.y);
        if (muteSoundButton.isPressed)   muteSoundButton.isHovered   = muteSoundButton.contains(v.x, v.y);
        if (languageButton.isPressed)    languageButton.isHovered    = languageButton.contains(v.x, v.y);

        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        if (Gdx.app.getType() == com.badlogic.gdx.Application.ApplicationType.Desktop) {
            Vector3 v = getTouchInVirtualCoords(screenX, screenY);

            boolean wasSP = singlePlayerButton.isHovered;
            boolean wasMP = multiPlayerButton.isHovered;
            boolean wasMU = muteSoundButton.isHovered;
            boolean wasLA = languageButton.isHovered;

            singlePlayerButton.isHovered = singlePlayerButton.contains(v.x, v.y);
            multiPlayerButton.isHovered  = multiPlayerButton.contains(v.x, v.y);
            muteSoundButton.isHovered    = muteSoundButton.contains(v.x, v.y);
            languageButton.isHovered     = languageButton.contains(v.x, v.y);

            long now = TimeUtils.millis();
            if ((singlePlayerButton.isHovered && !wasSP) ||
                (multiPlayerButton.isHovered && !wasMP) ||
                (muteSoundButton.isHovered && !wasMU) ||
                (languageButton.isHovered && !wasLA)) {
                if (now - lastHoverSoundTime > 200) {
                    lastHoverSoundTime = now;
                    // Можно добавить звук наведения
                }
            }
        }
        return false;
    }

    @Override public boolean keyDown(int keycode) { return false; }
    @Override public boolean keyUp(int keycode) { return false; }
    @Override public boolean keyTyped(char character) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }

    @Override
    public void resize(int width, int height) {
        // FitViewport обновляется в MainGame.resize()
    }

    @Override
    public void pause() {}

    @Override
    public void resume() {}

    @Override
    public void dispose() {
        if (flagShader != null) {
            flagShader.dispose();
            flagShader = null;
        }
        shapeRenderer.dispose();

        if (Gdx.input.getInputProcessor() == this) {
            Gdx.input.setInputProcessor(null);
        }
    }
}
