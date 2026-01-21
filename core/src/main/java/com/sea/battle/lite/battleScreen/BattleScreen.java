package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.badlogic.gdx.math.Vector2;

import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.MainMenuScreen;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;

public class BattleScreen implements Screen {

    private final MainGame game;
    private final AssetManager assetManager;

    private SpriteBatch batch;
    private Game_match game_match;

    // Global score
    private static int playerScore = 0;
    private static int opponentScore = 0;

    // Новые поля для системы сложности
    private static int consecutiveWins = 0;
    private static int consecutiveLosses = 0;
    private static float difficultyOverride = -1f; // -1 = auto, 0-1 = forced
    private static boolean forceMaxDifficulty = false; // Флаг принудительной максимальной сложности

    // Game stats / AI
    private GameStatistics stats;
    private AdvancedAI advancedAI = new AdvancedAI();

    private boolean playerTurn = true;
    private boolean needsProcessLogic = false;

    private boolean aiIsThinking = false;
    private float aiThinkingDelay = 0.2f;
    private float aiThinkingTimer = 0f;

    // Game over state
    private boolean gameFinished = false;
    private String gameResultMessage = "";
    private boolean showContinuePrompt = false;
    private boolean showStatistics = false;
    private float gameOverTimer = 0f;

    // Statistics appear animation
    private static final float STATISTICS_APPEAR_DURATION = 0.5f;
    private float statisticsAnimTime = 0f;
    private float statisticsAnimValue = 1f; // 0..1 (Interpolation)
    private boolean statisticsAnimFinished = true;

    // NEW: minimum time to keep statistics visible after it fully appeared
    private static final float STATISTICS_MIN_VISIBLE_AFTER_APPEAR = 1.5f;
    private float statisticsVisibleTimer = 0f;
    private static final float GAME_OVER_DELAY = 1.5f;

    private boolean victorySoundPlayed = false;
    private boolean defeatSoundPlayed = false;

    // Viewport
    private com.badlogic.gdx.graphics.OrthographicCamera camera;
    private Viewport viewport;

    public static final int VIRTUAL_WIDTH = 480;
    public static final int VIRTUAL_HEIGHT = 1000;

    // Field geometry (computed from UI slots)
    private int cellSize;
    private int fieldWidth;
    private int fieldHeight;

    // Player (TOP) and Opponent (BOTTOM) positions
    private int playerFieldStartX, playerFieldStartY;
    private int opponentFieldStartX, opponentFieldStartY;

    private int centerX;

    // Particles pause flag (used by renderer animations)
    private int pause = 0;

    // Reuse pools
    private final ArrayList<int[]> tempShipCellsPool = new ArrayList<>();

    private String opponentShipsString = "4:1|3:2|2:3|1:4";

    // Renderer
    private BattleRenderer renderer;

    // Input
    private BattleInputProcessor inputProcessor;

    // ===== Scene2D UI (Tables) =====
    private Stage stage;
    private static Skin uiSkin; // Статический Skin для повторного использования
    private Texture uiWhiteTexture;

    private Table root;
    private Label turnLabel;
    private Label scoreLabel;
    private Label shipsLabel;
    private TextButton menuBtn;
    private TextButton muteBtn;

    private FieldSlot playerFieldSlot;
    private FieldSlot opponentFieldSlot;

    private final Vector2 tmp = new Vector2();
    private boolean layoutDirty = true;

    private static final Color UI_BLUE = new Color(1f, 1f, 1f, 1f);

    private static final boolean DEBUG_UI = false;

    private Texture bgTexture;

    public BattleScreen(MainGame game) {
        this.game = game;
        this.assetManager = AssetManager.getInstance();
        this.stats = new GameStatistics();
    }

    @Override
    public void show() {
        SoundManager.stopBackgroundMusic();

        // Reset flags
        victorySoundPlayed = false;
        defeatSoundPlayed = false;
        pause = 0;

        // Viewport
        camera = new com.badlogic.gdx.graphics.OrthographicCamera();
        viewport = new FitViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT, camera);
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
        camera.position.set(VIRTUAL_WIDTH / 2f, VIRTUAL_HEIGHT / 2f, 0);
        camera.update();

        batch = game.getBatch();

        // Применяем настройки сложности перед началом игры
        applyDifficultySettings();

        System.out.println("=== NEW GAME STARTED ===");
        System.out.println("Player score: " + playerScore + " | AI score: " + opponentScore);
        System.out.println("Consecutive wins: " + consecutiveWins + " | Consecutive losses: " + consecutiveLosses);
        System.out.println("Difficulty override: " + (difficultyOverride >= 0 ? difficultyOverride : "AUTO"));

        // Init match
        game_match = new Game_match();
        stats.reset();

        // Setup ships
        setupPlayerShips();
        stats.initializeShips(game_match.getPlayerField(), game_match.getOpponentField());
        game_match.getOpponentField().auto_ras();

        // Build UI and compute field sizes from UI
        buildUi();
        computeFieldSizeForUi();
        applyFieldSlotSizes();
        updateFieldStartsFromSlots();

        // Renderer
        renderer = new BattleRenderer(this, game);
        renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
            playerFieldStartX, playerFieldStartY,
            opponentFieldStartX, opponentFieldStartY,
            centerX);

        // Input processors: first game (field), then stage (menu button)
        inputProcessor = new BattleInputProcessor(this);
        InputMultiplexer mux = new InputMultiplexer(inputProcessor, stage);
        Gdx.input.setInputProcessor(mux);

        // State
        needsProcessLogic = false;
        aiIsThinking = false;
        aiThinkingTimer = 0f;
        gameFinished = false;
        showContinuePrompt = false;
        showStatistics = false;
        statisticsAnimTime = 0f;
        statisticsAnimValue = 1f;
        statisticsAnimFinished = true;
        statisticsVisibleTimer = 0f;
        gameOverTimer = 0f;
        playerTurn = true;
        inputProcessor.updateSelection(-1, -1, false);

        // Initial ships string
        updateOpponentShipsString();

        // Ensure batch state sane
        resetBatchState();

        // Обновляем тексты
        updateLocalizedTexts();
    }

    private void updateLocalizedTexts() {
        if (menuBtn != null) {
            menuBtn.setText(I18n.t("common.menu"));
        }
        updateMuteButtonText();
        updateTurnLabel();
        updateScoreLabel();
        updateShipsLabel();
    }

    private void updateMuteButtonText() {
        if (muteBtn == null) return;
        // Localized label via I18n
        muteBtn.setText(SoundManager.isMuted()
            ? I18n.t("common.unmute")
            : I18n.t("common.mute"));
    }

    private void updateTurnLabel() {
        if (turnLabel == null) return;

        if (!gameFinished) {
            if (aiIsThinking) {
                turnLabel.setColor(Color.ORANGE);
                turnLabel.setText(I18n.t("battle.turn.ai_thinking"));
            } else if (!playerTurn) {
                turnLabel.setColor(Color.ORANGE);
                turnLabel.setText(I18n.t("battle.turn.opponent"));
            } else {
                turnLabel.setColor(Color.CYAN);
                turnLabel.setText(I18n.t("battle.turn.you"));
            }
        } else {
            turnLabel.setColor(Color.YELLOW);
            turnLabel.setText(gameResultMessage);
        }
    }

    private void updateScoreLabel() {
        if (scoreLabel == null) return;
        scoreLabel.setText(String.format(I18n.t("battle.score"), playerScore, opponentScore));
    }

    private void updateShipsLabel() {
        if (shipsLabel == null) return;
        shipsLabel.setText(opponentShipsString);
    }

    private void setupPlayerShips() {
        game_match.getPlayerField().clear_field();
        if (ShipPlacementScreen.hasSavedPlacement()) {
            ArrayList<Ship> savedShips = ShipPlacementScreen.lastPlacement;
            game_match.getPlayerField().setCustomShips(savedShips);
            game_match.getPlayerField().search_dead_ships();
            game_match.getPlayerField().auto_completion_the_card();
        } else {
            game_match.getPlayerField().auto_ras();
        }
    }

    // ===== СИСТЕМА СЛОЖНОСТИ =====

    /**
     * Вычисляет сложность для следующей игры на основе текущих результатов
     */
    private void calculateNextGameDifficulty() {
        int scoreDiff = playerScore - opponentScore;

        System.out.println("\n=== CALCULATING NEXT GAME DIFFICULTY ===");
        System.out.println("Score diff: " + scoreDiff);
        System.out.println("Consecutive wins: " + consecutiveWins);
        System.out.println("Consecutive losses: " + consecutiveLosses);

        // Правило 1: Если игрок выиграл 3 подряд - следующая игра на максимальной сложности
        if (consecutiveWins >= 3) {
            difficultyOverride = 0.9f; // EXPERT
            forceMaxDifficulty = true; // Отключаем адаптивную логику
            System.out.println("RULE 1: 3+ consecutive wins - forcing EXPERT difficulty (no adaptive)");
            return;
        }

        // Правило 2: Если игрок проиграл 3 подряд - снижаем сложность
        if (consecutiveLosses >= 3) {
            difficultyOverride = 0.3f; // EASY
            forceMaxDifficulty = false;
            System.out.println("RULE 2: 3+ consecutive losses - forcing EASY difficulty");
            return;
        }

        // Правило 3: Если счёт почти равный (разница 1) в пользу игрока - максимальная сложность
        if (scoreDiff == 1) {
            difficultyOverride = 0.9f; // EXPERT
            forceMaxDifficulty = true; // Отключаем адаптивную логику
            System.out.println("RULE 3: Score diff +1 for player - forcing EXPERT difficulty (no adaptive)");
            return;
        }

        // Правило 4: Если игрок проигрывает по счёту - средняя сложность
        if (scoreDiff < 0) {
            difficultyOverride = 0.5f; // MEDIUM
            forceMaxDifficulty = false;
            System.out.println("RULE 4: Player is losing - forcing MEDIUM difficulty");
            return;
        }

        // Правило 5: Если игрок выигрывает с большим отрывом - увеличиваем сложность
        if (scoreDiff >= 2) {
            difficultyOverride = 0.7f; // HARD
            forceMaxDifficulty = false;
            System.out.println("RULE 5: Player winning by 2+ - forcing HARD difficulty");
            return;
        }

        // По умолчанию - авто режим (MEDIUM)
        difficultyOverride = -1f;
        forceMaxDifficulty = false;
        System.out.println("RULE DEFAULT: Using AUTO difficulty (MEDIUM)");
    }

    /**
     * Применяет настройки сложности к AI перед началом игры
     */
    private void applyDifficultySettings() {
        advancedAI.reset();

        if (difficultyOverride >= 0) {
            // Применяем принудительную сложность
            if (difficultyOverride >= 0.85f) {
                advancedAI.setDifficulty(AdvancedAI.Difficulty.EXPERT);
                if (forceMaxDifficulty) {
                    // Фиксируем сложность на максимуме, отключая адаптацию
                    advancedAI.setAdaptiveDifficulty(0.95f);
                    advancedAI.disableAdaptiveLogic();
                }
                System.out.println("Applied: EXPERT difficulty" + (forceMaxDifficulty ? " (FIXED, no adaptive)" : ""));
            } else if (difficultyOverride >= 0.65f) {
                advancedAI.setDifficulty(AdvancedAI.Difficulty.HARD);
                advancedAI.enableAdaptiveLogic();
                System.out.println("Applied: HARD difficulty");
            } else if (difficultyOverride >= 0.35f) {
                advancedAI.setDifficulty(AdvancedAI.Difficulty.MEDIUM);
                advancedAI.enableAdaptiveLogic();
                System.out.println("Applied: MEDIUM difficulty");
            } else {
                advancedAI.setDifficulty(AdvancedAI.Difficulty.EASY);
                advancedAI.enableAdaptiveLogic();
                System.out.println("Applied: EASY difficulty");
            }
        } else {
            // Авто режим - по умолчанию MEDIUM
            advancedAI.setDifficulty(AdvancedAI.Difficulty.MEDIUM);
            advancedAI.enableAdaptiveLogic();
            System.out.println("Applied: AUTO difficulty (MEDIUM)");
        }
    }

    /**
     * Сбрасывает счётчики серий (например, при возврате в меню)
     */
    public static void resetStreaks() {
        consecutiveWins = 0;
        consecutiveLosses = 0;
        difficultyOverride = -1f;
        forceMaxDifficulty = false;
        System.out.println("Streaks reset to zero");
    }

    // ===== UI build =====
    private void buildUi() {
        // Создаем новый Stage если нужно
        if (stage != null) {
            stage.dispose();
        }
        stage = new Stage(viewport, batch);

        // Создаем Skin только если он еще не создан
        if (uiSkin == null) {
            createSkin();
        }

        root = new Table();
        root.setFillParent(true);
        root.top().padTop(8).padLeft(10).padRight(10);
        stage.addActor(root);

        // Header row: MENU on the LEFT + MUTE on the RIGHT (mirrors MENU)
        menuBtn = new TextButton("", uiSkin, "btnMenu");
        menuBtn.getLabel().setAlignment(Align.center);
        menuBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                returnToMenu();
            }
        });

        muteBtn = new TextButton("", uiSkin, "btnMenu");
        muteBtn.getLabel().setAlignment(Align.center);
        muteBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                boolean wasMuted = SoundManager.isMuted();

                // Click sound should be heard both ways:
                // - if muting -> play click BEFORE muting
                // - if unmuting -> unmute first, THEN play click
                if (!wasMuted) {
                    SoundManager.playButtonClick();
                    SoundManager.toggleMute();
                } else {
                    SoundManager.toggleMute();
                    SoundManager.playButtonClick();
                }

                // In BattleScreen we keep background music off
                SoundManager.stopBackgroundMusic();

                updateMuteButtonText();
            }
        });

        Table header = new Table();
        header.left();
        header.add(menuBtn).size(120, 44).left();
        header.add().expandX().fillX();
        header.add(muteBtn).size(120, 44).right();

        root.add(header).expandX().fillX().row();

        // Player field slot (TOP)
        playerFieldSlot = new FieldSlot();
        root.add(playerFieldSlot).center().padTop(8).row();

        // Spacer
        root.add().expandY().fillY().row();

        // Info block BETWEEN fields: turn label + midBar
        turnLabel = new Label("", uiSkin, "normal");
        turnLabel.setAlignment(Align.center);

        // SCORE smaller, ships as before
        scoreLabel = new Label("", uiSkin, "normal");
        shipsLabel = new Label("", uiSkin, "blue");

        Table midBar = new Table();
        // Добавляем паддинг для отодвигания от краев рамки
        midBar.add(scoreLabel).expandX().left().padLeft(30);  // Отодвигаем scoreLabel левее
        midBar.add(shipsLabel).right().padRight(30);          // Отодвигаем shipsLabel правее

        // Используем текстуру button.png для фона info блока
        Texture buttonTex = assetManager.getTexture(AssetManager.MENU_BUTTON_BG);
        com.badlogic.gdx.scenes.scene2d.utils.Drawable infoBgDrawable;

        if (buttonTex != null) {
            // Создаем NinePatch для корректного растяжения текстуры button.png
            NinePatch patch = new NinePatch(buttonTex, 12, 12, 12, 12); // Берем по 12 пикселей с каждой стороны для сохранения скруглений
            infoBgDrawable = new com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable(patch);
        } else {
            // Fallback на темный фон если текстура не найдена
            infoBgDrawable = uiSkin.newDrawable("white", new Color(0, 0, 0, 0.7f));
        }

        Table info = new Table();
        // Добавляем верхний отступ, чтобы поднять весь блок выше между полями
        info.padTop(20 );  // Поднимаем блок на 15 пикселей выше
        info.add(turnLabel).expandX().center().padBottom(4).row();
        info.add(midBar).expandX().fillX().row();
        info.setBackground(infoBgDrawable);

        root.add(info).expandX().fillX().padBottom(8).row();

        // Opponent field slot (BOTTOM)
        opponentFieldSlot = new FieldSlot();
        root.add(opponentFieldSlot).center().padBottom(14).row();

        if (DEBUG_UI) {
            stage.setDebugAll(true);
            root.debugAll();
        }

        layoutDirty = true;
    }

    private void createSkin() {
        uiSkin = new Skin();

        // Используем готовую текстуру из AssetManager (не создаем заново)
        Texture buttonTex = assetManager.getTexture("littel_button");


        if (buttonTex == null) {
            // Fallback: создаем простую белую текстуру
            System.out.println("littel_button texture not found in AssetManager, using fallback");
            Pixmap pm = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            pm.setColor(Color.WHITE);
            pm.fill();
            buttonTex = new Texture(pm);
            pm.dispose();
            uiWhiteTexture = buttonTex; // Сохраняем для dispose
        } else {
            uiWhiteTexture = null; // Не управляем этой текстурой - она из AssetManager
        }

        // Добавляем текстуру в Skin (используем "white" для совместимости)
        if (buttonTex != null) {
            uiSkin.add("white", buttonTex);
        } else {
            // Если текстура не найдена, создаем белую пиксельную текстуру
            Pixmap pm = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            pm.setColor(Color.WHITE);
            pm.fill();
            Texture whiteTex = new Texture(pm);
            pm.dispose();
            uiSkin.add("white", whiteTex);
            uiWhiteTexture = whiteTex; // Сохраняем для dispose
        }

        // Fonts
        BitmapFont fontNormal = assetManager.getFont("normal");
        BitmapFont fontSmall  = assetManager.getFont("small");
        BitmapFont fontLarge  = assetManager.getFont("large");

        if (fontNormal == null) fontNormal = new BitmapFont();
        if (fontSmall  == null) fontSmall  = fontNormal;
        if (fontLarge  == null) fontLarge  = fontNormal;

        // Label styles
        Label.LabelStyle normal = new Label.LabelStyle(fontNormal, Color.WHITE);
        Label.LabelStyle blue = new Label.LabelStyle(fontNormal, UI_BLUE);
        Label.LabelStyle blueSmall = new Label.LabelStyle(fontSmall, UI_BLUE);

        uiSkin.add("normal", normal);
        uiSkin.add("blue", blue);
        uiSkin.add("blueSmall", blueSmall);

        // Button style (normal) - используем текстуру littel_button.png
        TextButton.TextButtonStyle btn = new TextButton.TextButtonStyle();
        btn.font = fontNormal;
        btn.fontColor = Color.WHITE;

        // Создаем Drawable с правильным цветом
        com.badlogic.gdx.scenes.scene2d.utils.Drawable upDrawable = uiSkin.newDrawable("white", Color.WHITE);
        com.badlogic.gdx.scenes.scene2d.utils.Drawable downDrawable = uiSkin.newDrawable("white", new Color(0.8f, 0.8f, 0.8f, 1f));

        btn.up = upDrawable;
        btn.down = downDrawable;
        uiSkin.add("btn", btn);

        // Button style for MENU (bigger font)
        TextButton.TextButtonStyle btnMenu = new TextButton.TextButtonStyle(btn);
        btnMenu.font = fontLarge;
        uiSkin.add("btnMenu", btnMenu);
    }

    private void disposeUiIfNeeded() {
        if (stage != null) {
            stage.dispose();
            stage = null;
        }
        // Не удаляем uiSkin - он статический и используется повторно
        // Не удаляем uiWhiteTexture здесь
    }

    private void computeFieldSizeForUi() {
        int vw = VIRTUAL_WIDTH;
        int vh = VIRTUAL_HEIGHT;

        // Width constraints
        int sideMargin = 20;
        int availableW = vw - sideMargin * 2;

        // Height constraints: header + top field + spacer + info + bottom field
        int headerH = 52;
        int infoH = 52;
        int bottomPad = 14;
        int topPadBetweenHeaderAndPlayer = 8;
        int minSpacer = 40;

        int availableForFields = vh - headerH - infoH - bottomPad - topPadBetweenHeaderAndPlayer - minSpacer;

        int halfH = availableForFields / 2;
        int fieldSide = Math.min(availableW, halfH);

        int cs = fieldSide / 10;
        cellSize = MathUtils.clamp(cs, 30, 45);

        fieldWidth = cellSize * 10;
        fieldHeight = fieldWidth;

        centerX = vw / 2;
    }

    private void applyFieldSlotSizes() {
        if (playerFieldSlot != null) playerFieldSlot.setSize(fieldWidth, fieldHeight);
        if (opponentFieldSlot != null) opponentFieldSlot.setSize(fieldWidth, fieldHeight);
        layoutDirty = true;
    }

    private void updateFieldStartsFromSlots() {
        if (stage == null || playerFieldSlot == null || opponentFieldSlot == null) return;

        // Ensure layout is computed
        root.invalidateHierarchy();
        root.validate();

        // Player (TOP)
        tmp.set(0, 0);
        playerFieldSlot.localToStageCoordinates(tmp);
        playerFieldStartX = Math.round(tmp.x);
        playerFieldStartY = Math.round(tmp.y);

        // Opponent (BOTTOM)
        tmp.set(0, 0);
        opponentFieldSlot.localToStageCoordinates(tmp);
        opponentFieldStartX = Math.round(tmp.x);
        opponentFieldStartY = Math.round(tmp.y);

        layoutDirty = false;

        // Push positions to renderer
        if (renderer != null) {
            renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
                playerFieldStartX, playerFieldStartY,
                opponentFieldStartX, opponentFieldStartY,
                centerX);
        }
    }

    // ===== Render =====
    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.2f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();
        camera.update();

        // Recompute slots if needed (resize / first frame)
        if (layoutDirty) {
            updateFieldStartsFromSlots();
        }

        // Update timers
        if (gameFinished) {
            gameOverTimer += delta;
            if (gameOverTimer >= GAME_OVER_DELAY && !showContinuePrompt) {
                showContinuePrompt = true;
            }
        }

        // Statistics panel appear animation (0.5s)
        if (showStatistics && !statisticsAnimFinished) {
            statisticsAnimTime += delta;
            float t = Math.min(1f, statisticsAnimTime / STATISTICS_APPEAR_DURATION);
            statisticsAnimValue = Interpolation.pow5In.apply(t);
            if (t >= 1f) statisticsAnimFinished = true;
        }

        // NEW: start counting only after the statistics panel fully appeared
        if (showStatistics) {
            if (statisticsAnimFinished) {
                statisticsVisibleTimer += delta;
            } else {
                statisticsVisibleTimer = 0f;
            }
        } else {
            statisticsVisibleTimer = 0f;
        }

        if (aiIsThinking && !gameFinished) {
            aiThinkingTimer -= delta;
            if (aiThinkingTimer <= 0) {
                aiIsThinking = false;
                needsProcessLogic = true;
            }
        }

        // Disable UI touches on game over (optional; keeps "tap anywhere to continue" clean)
        if (stage != null) {
            stage.getRoot().setTouchable(gameFinished ? Touchable.disabled : Touchable.enabled);
        }

        // World render (fields, background, particles, selection)
        renderer.renderWorld(batch,
            game_match.getPlayerField(),
            game_match.getOpponentField(),
            playerScore,
            opponentScore,
            playerTurn,
            aiIsThinking,
            gameFinished
        );

        // Game logic tick
        if (needsProcessLogic && !gameFinished) {
            processGameLogic();
            needsProcessLogic = false;
        }

        // UI
        updateTurnLabel();
        updateScoreLabel();
        updateShipsLabel();
        stage.act(delta);
        stage.draw();

        // Overlay on top of UI (game over)
        if (gameFinished) {
            renderer.renderGameOverOverlay(batch, gameResultMessage, showContinuePrompt);
        }
        resetBatchState();
    }

    private void resetBatchState() {
        if (batch != null) {
            batch.setColor(Color.WHITE);
            batch.setShader(null);
        }
    }

    // ===== Input helpers =====
    public boolean isTouchInOpponentField(float touchX, float touchY) {
        return touchX >= opponentFieldStartX && touchX <= opponentFieldStartX + fieldWidth
            && touchY >= opponentFieldStartY && touchY <= opponentFieldStartY + fieldHeight;
    }

    public int[] getCellFromTouch(float touchX, float touchY) {
        int col = (int) ((touchX - opponentFieldStartX) / cellSize);
        int row = 9 - (int) ((touchY - opponentFieldStartY) / cellSize);
        col = Math.max(0, Math.min(9, col));
        row = Math.max(0, Math.min(9, row));
        return new int[]{col, row};
    }

    public void performPlayerAttack(int row, int col) {
        if (gameFinished) {
            if (showStatistics) {
                // While the appear animation is playing, ignore taps.
                if (!statisticsAnimFinished) return;

                // NEW: keep visible at least 1.5s after fully appeared
                if (statisticsVisibleTimer < STATISTICS_MIN_VISIBLE_AFTER_APPEAR) return;

                showStatistics = false;
                handleContinueClick();
                return;
            }

            // Fallback: if statistics were disabled, respect the old delay.
            if (!showContinuePrompt) return;
            handleContinueClick();
            return;
        }

        if (row >= 0 && col >= 0 && playerTurn && !aiIsThinking && !gameFinished) {
            Cell targetCell = game_match.getOpponentField().getCellmatrix(row, col);
            if (targetCell.getTip() != CELL_TYPE.UNOPENED &&
                targetCell.getTip() != CELL_TYPE.UNOPENED_OCCUPIED) {
                return;
            }

            boolean attackSuccess = game_match.getOpponentField().take_attac(row, col);
            if (!attackSuccess) return;

            game_match.getOpponentField().search_dead_ships();
            game_match.getOpponentField().auto_completion_the_card();

            Cell updatedCell = game_match.getOpponentField().getCellmatrix(row, col);
            byte resultType = updatedCell.getTip();

            boolean wasHit = (resultType == CELL_TYPE.OPEN_WOUND || resultType == CELL_TYPE.OPEN_DEATH);
            stats.recordPlayerShot(wasHit);
            if (resultType == CELL_TYPE.OPEN_DEATH) {
                stats.updatePlayerShipsDestroyed(game_match.getOpponentField());
            }

            int particleX = opponentFieldStartX + col * cellSize + cellSize / 2;
            int particleY = opponentFieldStartY + (9 - row) * cellSize + cellSize / 2;

            if (resultType == CELL_TYPE.OPEN_FREE) {
                SoundManager.playWaterHit();
                game_match.getMainParticles().addWaterParticles(particleX, particleY, 17);
                playerTurn = false;
                aiIsThinking = true;
                aiThinkingTimer = aiThinkingDelay;
            } else if (resultType == CELL_TYPE.OPEN_WOUND) {
                SoundManager.playShipHit();
                game_match.getMainParticles().addFireParticles(particleX, particleY, 29);
                playerTurn = true;
            } else if (resultType == CELL_TYPE.OPEN_DEATH) {
                SoundManager.playShipDestroy();
                game_match.getMainParticles().addFireParticles(particleX, particleY, 46);
                addExplosionFromShipCells(row, col, game_match.getOpponentField());
                playerTurn = true;
                updateOpponentShipsString();
            }

            checkGameEnd();
            inputProcessor.updateSelection(-1, -1, false);
        }
    }

    private void handleContinueClick() {
        SoundManager.playButtonClick();
        restart();
        game.setScreenWithTransition(new ShipPlacementScreen(game, true));
    }

    public void returnToMenu() {
        SoundManager.playButtonClick();
        resetBatchState();
        game.setScreenWithTransition(new MainMenuScreen(game));
    }

    private void processGameLogic() {
        boolean attackSuccess = false;
        int attempts = 0;

        do {
            Coordinates aiTarget = advancedAI.makeMove(game_match.getPlayerField().getField_matrix());
            if (aiTarget != null) {
                int opponentRow = aiTarget.getX();
                int opponentCol = aiTarget.getY();

                Cell originalCell = game_match.getPlayerField().getCellmatrix(opponentRow, opponentCol);
                if (originalCell.getTip() != CELL_TYPE.UNOPENED &&
                    originalCell.getTip() != CELL_TYPE.UNOPENED_OCCUPIED) {
                    attempts++;
                    continue;
                }

                boolean attack = game_match.getPlayerField().take_attac(opponentRow, opponentCol);
                if (attack) {
                    game_match.getPlayerField().search_dead_ships();
                    game_match.getPlayerField().auto_completion_the_card();

                    Cell updatedCell = game_match.getPlayerField().getCellmatrix(opponentRow, opponentCol);
                    byte resultType = updatedCell.getTip();

                    boolean wasHit = (resultType == CELL_TYPE.OPEN_WOUND || resultType == CELL_TYPE.OPEN_DEATH);
                    stats.recordOpponentShot(wasHit);
                    if (resultType == CELL_TYPE.OPEN_DEATH) {
                        stats.updateOpponentShipsDestroyed(game_match.getPlayerField());
                    }

                    int particleX = playerFieldStartX + opponentCol * cellSize + cellSize / 2;
                    int particleY = playerFieldStartY + (9 - opponentRow) * cellSize + cellSize / 2;

                    if (resultType == CELL_TYPE.OPEN_FREE) {
                        SoundManager.playWaterHit();
                        game_match.getMainParticles().addWaterParticles(particleX, particleY, 16);
                        playerTurn = true;
                    } else if (resultType == CELL_TYPE.OPEN_WOUND) {
                        SoundManager.playShipHit();
                        game_match.getMainParticles().addFireParticles(particleX, particleY, 24);
                        aiIsThinking = true;
                        aiThinkingTimer = aiThinkingDelay;
                        playerTurn = false;
                    } else if (resultType == CELL_TYPE.OPEN_DEATH) {
                        SoundManager.playShipDestroy();
                        game_match.getMainParticles().addFireParticles(particleX, particleY, 33);
                        addExplosionFromShipCells(opponentRow, opponentCol, game_match.getPlayerField());
                        aiIsThinking = true;
                        aiThinkingTimer = aiThinkingDelay;
                        playerTurn = false;
                    }

                    advancedAI.updateHitResult(opponentRow, opponentCol,
                        game_match.getPlayerField().getField_matrix(), wasHit);

                    checkGameEnd();
                    attackSuccess = true;
                }
            }

            attempts++;
            if (attempts > 100) break;
        } while (!attackSuccess);

        inputProcessor.updateSelection(-1, -1, false);
    }

    private void addExplosionFromShipCells(int row, int col, Field field) {
        findDestroyedShipCells(row, col, field, tempShipCellsPool);
        for (int[] cell : tempShipCellsPool) {
            int cellRow = cell[0];
            int cellCol = cell[1];

            int particleX;
            int particleY;

            if (field == game_match.getPlayerField()) {
                particleX = playerFieldStartX + cellCol * cellSize + cellSize / 2;
                particleY = playerFieldStartY + (9 - cellRow) * cellSize + cellSize / 2;
            } else {
                particleX = opponentFieldStartX + cellCol * cellSize + cellSize / 2;
                particleY = opponentFieldStartY + (9 - cellRow) * cellSize + cellSize / 2;
            }

            game_match.getMainParticles().addFireParticles(particleX, particleY, 13);
        }
        tempShipCellsPool.clear();
    }

    private void findDestroyedShipCells(int startRow, int startCol, Field field, ArrayList<int[]> output) {
        output.clear();
        Cell[][] matrix = field.getField_matrix();

        int col = startCol;
        while (col < 10 && (matrix[startRow][col].getTip() == CELL_TYPE.OPEN_DEATH ||
            matrix[startRow][col].getTip() == CELL_TYPE.OPEN_WOUND)) {
            output.add(new int[]{startRow, col});
            col++;
        }

        col = startCol - 1;
        while (col >= 0 && (matrix[startRow][col].getTip() == CELL_TYPE.OPEN_DEATH ||
            matrix[startRow][col].getTip() == CELL_TYPE.OPEN_WOUND)) {
            output.add(new int[]{startRow, col});
            col--;
        }

        int row = startRow;
        while (row < 10 && (matrix[row][startCol].getTip() == CELL_TYPE.OPEN_DEATH ||
            matrix[row][startCol].getTip() == CELL_TYPE.OPEN_WOUND)) {
            if (!containsCell(output, row, startCol)) output.add(new int[]{row, startCol});
            row++;
        }

        row = startRow - 1;
        while (row >= 0 && (matrix[row][startCol].getTip() == CELL_TYPE.OPEN_DEATH ||
            matrix[row][startCol].getTip() == CELL_TYPE.OPEN_WOUND)) {
            if (!containsCell(output, row, startCol)) output.add(new int[]{row, startCol});
            row--;
        }
    }

    private boolean containsCell(ArrayList<int[]> cells, int row, int col) {
        for (int[] cell : cells) {
            if (cell[0] == row && cell[1] == col) return true;
        }
        return false;
    }

    private void checkGameEnd() {
        System.out.println(advancedAI.getDifficulty());
        if (gameFinished) return;

        game_match.getPlayerField().search_dead_ships();
        game_match.getOpponentField().search_dead_ships();
        game_match.getPlayerField().auto_completion_the_card();
        game_match.getOpponentField().auto_completion_the_card();

        boolean opponentLost = game_match.getOpponentField().isFailure();
        boolean playerLost = game_match.getPlayerField().isFailure();

        if (opponentLost || playerLost) {
            if (opponentLost) {
                playerScore++;
                stats.setPlayerWon(true);
                gameResultMessage = I18n.t("battle.result.victory_ex");

                // Обновляем счётчики серий
                consecutiveWins++;
                consecutiveLosses = 0;

                System.out.println("=== PLAYER WON! ===");
                System.out.println("Consecutive wins now: " + consecutiveWins);
                System.out.println("Score: " + playerScore + " - " + opponentScore);

            } else {
                opponentScore++;
                stats.setPlayerWon(false);
                gameResultMessage = I18n.t("battle.result.defeat_ex");

                // Обновляем счётчики серий
                consecutiveLosses++;
                consecutiveWins = 0;

                System.out.println("=== AI WON! ===");
                System.out.println("Consecutive losses now: " + consecutiveLosses);
                System.out.println("Score: " + playerScore + " - " + opponentScore);
            }

            // Рассчитываем сложность для следующей игры
            calculateNextGameDifficulty();

            stats.updateFinalStats(game_match.getPlayerField(), game_match.getOpponentField());

            gameFinished = true;
            gameOverTimer = 0f;
            showContinuePrompt = false;
            showStatistics = true;

            // reset statistics animation
            statisticsAnimTime = 0f;
            statisticsAnimValue = 0f;
            statisticsAnimFinished = false;

            // NEW: reset hold timer
            statisticsVisibleTimer = 0f;

            playerTurn = true;
            inputProcessor.updateSelection(-1, -1, false);

            aiIsThinking = false;
            pause = 120;

            if (opponentLost && !victorySoundPlayed) {
                SoundManager.playShipDestroy();
                victorySoundPlayed = true;
            } else if (playerLost && !defeatSoundPlayed) {
                SoundManager.playWaterHit();
                defeatSoundPlayed = true;
            }
        }
    }

    private void updateOpponentShipsString() {
        Field opponentField = game_match.getOpponentField();
        if (opponentField == null) {
            opponentShipsString = "4:1|3:2|2:3|1:4";
            return;
        }

        ArrayList<Ship> allShips = opponentField.getShips();

        int total4 = 0, total3 = 0, total2 = 0, total1 = 0;
        int destroyed4 = 0, destroyed3 = 0, destroyed2 = 0, destroyed1 = 0;

        Cell[][] matrix = opponentField.getField_matrix();

        for (Ship ship : allShips) {
            boolean isDestroyed = true;

            if (!ship.orientation_horizontal) {
                for (int i = ship.x; i < ship.x + ship.size; i++) {
                    if (i >= 0 && i < 10) {
                        byte tip = matrix[i][ship.y].getTip();
                        if (tip != CELL_TYPE.OPEN_DEATH && tip != CELL_TYPE.OPEN_WOUND) {
                            isDestroyed = false;
                            break;
                        }
                    }
                }
            } else {
                for (int i = ship.y; i < ship.y + ship.size; i++) {
                    if (i >= 0 && i < 10) {
                        byte tip = matrix[ship.x][i].getTip();
                        if (tip != CELL_TYPE.OPEN_DEATH && tip != CELL_TYPE.OPEN_WOUND) {
                            isDestroyed = false;
                            break;
                        }
                    }
                }
            }

            switch (ship.size) {
                case 4:
                    total4++;
                    if (isDestroyed) destroyed4++;
                    break;
                case 3:
                    total3++;
                    if (isDestroyed) destroyed3++;
                    break;
                case 2:
                    total2++;
                    if (isDestroyed) destroyed2++;
                    break;
                case 1:
                    total1++;
                    if (isDestroyed) destroyed1++;
                    break;
            }
        }

        if (total4 == 0 && total3 == 0 && total2 == 0 && total1 == 0) {
            total4 = 1;
            total3 = 2;
            total2 = 3;
            total1 = 4;
        }

        int remaining4 = Math.max(0, total4 - destroyed4);
        int remaining3 = Math.max(0, total3 - destroyed3);
        int remaining2 = Math.max(0, total2 - destroyed2);
        int remaining1 = Math.max(0, total1 - destroyed1);

        opponentShipsString = String.format(I18n.t("battle.ships_compact"),
            remaining4, remaining3, remaining2, remaining1);
    }

    public void restart() {
        victorySoundPlayed = false;
        defeatSoundPlayed = false;

        game_match.getOpponentField().clear_field();
        game_match.getOpponentField().auto_ras();

        game_match.getPlayerField().clear_field();
        stats.reset();

        setupPlayerShips();
        stats.initializeShips(game_match.getPlayerField(), game_match.getOpponentField());

        gameFinished = false;
        gameResultMessage = "";
        showContinuePrompt = false;
        showStatistics = false;
        statisticsAnimTime = 0f;
        statisticsAnimValue = 1f;
        statisticsAnimFinished = true;
        statisticsVisibleTimer = 0f;
        gameOverTimer = 0f;
        pause = 0;

        playerTurn = true;
        inputProcessor.updateSelection(-1, -1, false);

        aiIsThinking = false;
        needsProcessLogic = false;

        advancedAI.reset();

        updateOpponentShipsString();
        resetBatchState();
    }

    // ===== Getters used by renderer/input =====
    public Viewport getViewport() { return viewport; }
    public Game_match getGameMatch() { return game_match; }
    public BattleInputProcessor getInputProcessor() { return inputProcessor; }

    public int getPause() { return pause; }
    public void decrementPause() { if (pause > 0) pause--; }

    public boolean isGameFinished() { return gameFinished; }
    public boolean isAiThinking() { return aiIsThinking; }
    public boolean isPlayerTurn() { return playerTurn && !gameFinished; }

    public int getCellSize() { return cellSize; }
    public int getFieldWidth() { return fieldWidth; }
    public int getFieldHeight() { return fieldHeight; }
    public int getPlayerFieldStartX() { return playerFieldStartX; }
    public int getPlayerFieldStartY() { return playerFieldStartY; }
    public int getOpponentFieldStartX() { return opponentFieldStartX; }
    public int getOpponentFieldStartY() { return opponentFieldStartY; }

    public int getPlayerScore() { return playerScore; }
    public int getOpponentScore() { return opponentScore; }

    public String getOpponentShipsString() { return opponentShipsString; }

    // Геттеры для доступа из BattleRenderer
    public boolean isShowStatistics() {
        return showStatistics;
    }

    public String getGameResultMessage() {
        return gameResultMessage;
    }

    public GameStatistics getGameStatistics() {
        return stats;
    }

    public float getStatisticsAnimValue() {
        return statisticsAnimValue;
    }

    public boolean isStatisticsAnimFinished() {
        return statisticsAnimFinished;
    }

    // NEW: close statistics only after it fully appeared and stayed visible long enough
    public boolean canCloseStatisticsNow() {
        return showStatistics
            && statisticsAnimFinished
            && statisticsVisibleTimer >= STATISTICS_MIN_VISIBLE_AFTER_APPEAR;
    }

    // ===== Screen lifecycle =====
    @Override
    public void resize(int width, int height) {
        viewport.update(width, height, true);
        camera.position.set(VIRTUAL_WIDTH / 2f, VIRTUAL_HEIGHT / 2f, 0);
        camera.update();

        computeFieldSizeForUi();
        applyFieldSlotSizes();

        layoutDirty = true;
        resetBatchState();
    }

    @Override public void pause() { }
    @Override public void resume() { }

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
        resetBatchState();
    }

    @Override
    public void dispose() {
        if (renderer != null) renderer.dispose();
        disposeUiIfNeeded();

        // Dispose текстуры только если мы создали ее сами (fallback)
        if (uiWhiteTexture != null) {
            uiWhiteTexture.dispose();
            uiWhiteTexture = null;
        }

        // Не удаляем bgTexture - он больше не создается отдельно
        // Вместо этого используем Drawable из Skin

        tempShipCellsPool.clear();
        resetBatchState();
    }

    // Статический метод для очистки ресурсов при выходе из игры
    public static void disposeStaticResources() {
        if (uiSkin != null) {
            uiSkin.dispose();
            uiSkin = null;
        }
    }

    private static class FieldSlot extends Actor { }
}
