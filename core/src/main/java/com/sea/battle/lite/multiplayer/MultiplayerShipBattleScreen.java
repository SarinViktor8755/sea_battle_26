package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.MainMenuScreen;
import com.sea.battle.lite.battleScreen.GameStatistics;
import com.sea.battle.lite.battleScreen.Game_match;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.NetworkManager;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;

/**
 * Multiplayer battle screen.
 *
 * Требования:
 *  - внешний вид как в BattleScreen (фон + частицы + UI: turn/score/ships + MENU/MUTE)
 *  - поле соперника сверху, поле игрока снизу (удобно на телефоне)
 */
public class MultiplayerShipBattleScreen implements Screen {

    // Viewport (match BattleScreen)
    public static final int VIRTUAL_WIDTH = 480;
    public static final int VIRTUAL_HEIGHT = 1000;

    private final MainGame game;
    private final AssetManager assetManager;

    private SpriteBatch batch;

    private com.badlogic.gdx.graphics.OrthographicCamera camera;
    private Viewport viewport;

    // Match data
    private Game_match game_match;
    private final GameStatistics stats;

    private String opponentName;
    private boolean myTurn;

    // Scores (simple, hit-based)
    private int myScore = 0;
    private int oppScore = 0;

    // Geometry (computed from UI slots)
    private int cellSize;
    private int fieldWidth;
    private int fieldHeight;

    // Positions: opponent TOP, player BOTTOM
    private int playerFieldStartX, playerFieldStartY;
    private int opponentFieldStartX, opponentFieldStartY;

    private int centerX;

    // Renderer + input
    private MultiplayerBattleRenderer renderer;
    private MultiplayerBattleInputProcessor inputProcessor;

    // ===== Scene2D UI =====
    private Stage stage;
    private static Skin uiSkin;
    private Texture uiWhiteTexture;

    private Table root;
    private Label turnLabel;
    private Label scoreLabel;
    private Label shipsLabel;
    private TextButton menuBtn;
    private TextButton muteBtn;

    // IMPORTANT: fields layout matches BattleScreen: Player TOP, Opponent BOTTOM
    private FieldSlot opponentFieldSlot;
    private FieldSlot playerFieldSlot;

    private final Vector2 tmp = new Vector2();
    private boolean layoutDirty = true;

    private static final Color UI_BLUE = new Color(1f, 1f, 1f, 1f);

    // Pools for explosion effects (copy of BattleScreen logic)
    private final ArrayList<int[]> tempShipCellsPool = new ArrayList<>();

    private boolean gameFinished = false;
    private String gameResultMessage = "";


    // ===== Game-over / statistics overlay (match BattleScreen behaviour) =====
    private static final float GAME_OVER_DELAY = 1.2f;
    private static final float STATISTICS_APPEAR_DURATION = 0.5f;
    private static final float STATISTICS_MIN_VISIBLE_AFTER_APPEAR = 1.5f;

    private float gameOverTimer = 0f;
    private boolean showContinuePrompt = false;

    private boolean showStatistics = false;
    private float statisticsAnimTime = 0f;
    private float statisticsAnimValue = 0f;
    private boolean statisticsAnimFinished = false;
    private float statisticsVisibleTimer = 0f;

    // Particles/victory animation pause (used by renderer)
    private int pause = 0;

    public MultiplayerShipBattleScreen(MainGame game, String opponentName, boolean yourTurn) {
        this.game = game;
        this.assetManager = AssetManager.getInstance();
        this.stats = new GameStatistics();
        this.opponentName = (opponentName == null) ? "" : opponentName;
        this.myTurn = yourTurn;
    }

    @Override
    public void show() {
        // Battle screen typically uses no background music
        SoundManager.stopBackgroundMusic();

        // Viewport
        camera = new com.badlogic.gdx.graphics.OrthographicCamera();
        viewport = new FitViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT, camera);
        viewport.update(Gdx.graphics.getWidth(), Gdx.graphics.getHeight(), true);
        camera.position.set(VIRTUAL_WIDTH / 2f, VIRTUAL_HEIGHT / 2f, 0);
        camera.update();

        batch = game.getBatch();

        // Init match container (for particles + fields)
        game_match = new Game_match();
        stats.reset();

        // Player ships from placement
        setupPlayerShipsFromPlacement();

        // Ensure opponent field is clean
        game_match.getOpponentField().clear_field();
        game_match.getOpponentField().getShips().clear();


        // Init statistics baseline (opponent ships list may be empty => default fleet)
        stats.initializeShips(game_match.getPlayerField(), game_match.getOpponentField());
        // Build UI, compute layout, create renderer/input
        buildUi();
        computeFieldSizeForUi();
        applyFieldSlotSizes();
        updateFieldStartsFromSlots();

        renderer = new MultiplayerBattleRenderer(this, game);
        inputProcessor = new MultiplayerBattleInputProcessor(this);

        // Input (buttons + field)
        InputMultiplexer mux = new InputMultiplexer();
        mux.addProcessor(stage);
        mux.addProcessor(inputProcessor);
        Gdx.input.setInputProcessor(mux);

        // Localized texts
        updateLocalizedTexts();

        // Network callbacks
        NetworkManager.setOnShotResult((youAreShooter, colX, rowY, result, shipLen, yourTurnNow) -> {
            // NOTE: net thread -> postRunnable
            Gdx.app.postRunnable(() -> onShotResult(youAreShooter, colX, rowY, result, shipLen, yourTurnNow));
        });

        NetworkManager.setOnGameOver((youWin, opp) -> {
            Gdx.app.postRunnable(() -> {
                gameFinished = true;
                gameResultMessage = youWin
                    ? I18n.t("battle.result.win")
                    : I18n.t("battle.result.lose");
                // Keep on screen; user can go MENU; placement will be opened by server next match anyway
                updateTurnLabel();

                // Statistics overlay
                showStatistics = true;
                statisticsAnimTime = 0f;
                statisticsAnimValue = 0f;
                statisticsAnimFinished = false;
                statisticsVisibleTimer = 0f;
                stats.setPlayerWon(youWin);
                stats.updateFinalStats(game_match.getPlayerField(), game_match.getOpponentField());
            });
        });

        NetworkManager.setOnDisconnected(reason -> {
            Gdx.app.postRunnable(() -> game.setScreenWithTransition(new MultiplayerScreen(game)));
        });
    }

    @Override
    public void hide() {
        // Avoid callbacks pointing to disposed screen
        NetworkManager.setOnShotResult(null);
        NetworkManager.setOnGameOver(null);
        NetworkManager.setOnDisconnected(null);
    }

    private void setupPlayerShipsFromPlacement() {
        game_match.getPlayerField().clear_field();
        if (ShipPlacementScreen.hasSavedPlacement()) {
            ArrayList<Ship> savedShips = ShipPlacementScreen.lastPlacement;
            game_match.getPlayerField().setCustomShips(savedShips);
            game_match.getPlayerField().search_dead_ships();
            game_match.getPlayerField().auto_completion_the_card();
        } else {
            // fallback
            game_match.getPlayerField().auto_ras();
        }
    }

    private void onShotResult(boolean youAreShooter, int colX, int rowY, String result, int shipLen, boolean yourTurnNow) {
        // Update turn first
        this.myTurn = yourTurnNow;

        final String r = (result == null) ? "" : result.trim().toLowerCase();
        final boolean isHit = !"miss".equals(r);

        // Statistics (must be recorded for overlay)
        if (youAreShooter) stats.recordPlayerShot(isHit);
        else stats.recordOpponentShot(isHit);

        // Apply to correct field
        if (youAreShooter) {
            applyResultToField(game_match.getOpponentField(), rowY, colX, r, shipLen);
            updateScoreFromResult(true, r);
            playParticlesAndSounds(game_match.getOpponentField(), rowY, colX, r);
        } else {
            applyResultToField(game_match.getPlayerField(), rowY, colX, r, shipLen);
            updateScoreFromResult(false, r);
            playParticlesAndSounds(game_match.getPlayerField(), rowY, colX, r);
        }

        updateLocalizedTexts();
    }


    private void updateScoreFromResult(boolean shooterIsYou, String result) {
        if (result == null) return;
        String r = result.trim().toLowerCase();

        // Trigger skull/victory animation on sink
        if ("sunk".equals(r) || "win".equals(r) || "lose".equals(r)) {
            pause = 120;
        }
        if ("miss".equals(r)) return;
        if (shooterIsYou) myScore++;
        else oppScore++;
    }

    private void playParticlesAndSounds(Field field, int row, int col, String result) {
        if (result == null) return;
        String r = result.trim().toLowerCase();

        int particleX;
        int particleY;

        if (field == game_match.getPlayerField()) {
            particleX = playerFieldStartX + col * cellSize + cellSize / 2;
            particleY = playerFieldStartY + (9 - row) * cellSize + cellSize / 2;
        } else {
            particleX = opponentFieldStartX + col * cellSize + cellSize / 2;
            particleY = opponentFieldStartY + (9 - row) * cellSize + cellSize / 2;
        }

        if ("miss".equals(r)) {
            SoundManager.playWaterHit();
            game_match.getMainParticles().addWaterParticles(particleX, particleY, 17);
        } else if ("hit".equals(r)) {
            SoundManager.playShipHit();
            game_match.getMainParticles().addFireParticles(particleX, particleY, 29);
        } else if ("sunk".equals(r) || "win".equals(r) || "lose".equals(r)) {
            SoundManager.playShipDestroy();
            game_match.getMainParticles().addFireParticles(particleX, particleY, 46);

            // Extra explosion across destroyed ship cells (as in BattleScreen)
            addExplosionFromShipCells(row, col, field);
        }
    }

    private void applyResultToField(Field field, int row, int col, String rLower, int shipLen) {
        if (field == null) return;
        Cell[][] m = field.getField_matrix();
        if (m == null) return;
        if (row < 0 || row >= 10 || col < 0 || col >= 10) return;

        if (rLower == null) return;
        String r = rLower.trim().toLowerCase();

        // Ignore if already opened (server can resend)
        byte tip = m[row][col].getTip();
        if (tip == CELL_TYPE.OPEN_FREE || tip == CELL_TYPE.OPEN_WOUND || tip == CELL_TYPE.OPEN_DEATH) {
            // Still run auto-completion to keep diagonals/water consistent
            field.search_dead_ships();
            field.auto_completion_the_card();
            return;
        }

        if ("miss".equals(r)) {
            m[row][col].setTip(CELL_TYPE.OPEN_FREE);

        } else if ("hit".equals(r)) {
            m[row][col].setTip(CELL_TYPE.OPEN_WOUND);

        } else if ("sunk".equals(r) || "win".equals(r) || "lose".equals(r)) {
            // Server says ship is destroyed: mark all connected WOUND/DEATH cells as DEATH
            m[row][col].setTip(CELL_TYPE.OPEN_DEATH);
            markSunkShipCells(field, row, col, shipLen);

        } else {
            // unknown token -> do nothing
        }

        // IMPORTANT: replicate BattleScreen behaviour (diagonals + water around destroyed ships)
        field.search_dead_ships();
        field.auto_completion_the_card();
    }

    /**
     * Marks all cells of a sunk ship as OPEN_DEATH, so that auto_completion_the_card()
     * can place crosses around the whole ship (as in single-player).
     *
     * Works even for opponentField where ship list is empty: it uses only OPEN_WOUND/OPEN_DEATH cluster.
     */
    private void markSunkShipCells(Field field, int row, int col, int shipLen) {
        if (field == null) return;
        Cell[][] m = field.getField_matrix();
        if (m == null) return;

        tempShipCellsPool.clear();
        findDestroyedShipCells(row, col, field, tempShipCellsPool);

        // Fallback: at least current cell
        if (tempShipCellsPool.isEmpty()) {
            tempShipCellsPool.add(new int[]{row, col});
        }

        // If we have length but detected fewer cells, try to expand by walking from each cell
        // through OPEN_WOUND/OPEN_DEATH neighbors (safety for edge cases).
        if (shipLen > 0 && tempShipCellsPool.size() < shipLen) {
            boolean changed;
            do {
                changed = false;
                for (int k = 0; k < tempShipCellsPool.size(); k++) {
                    int[] p = tempShipCellsPool.get(k);
                    int pr = p[0], pc = p[1];
                    int[][] dirs = {{1,0},{-1,0},{0,1},{0,-1}};
                    for (int[] d : dirs) {
                        int nr = pr + d[0], nc = pc + d[1];
                        if (nr < 0 || nr >= 10 || nc < 0 || nc >= 10) continue;
                        byte t = m[nr][nc].getTip();
                        if (t == CELL_TYPE.OPEN_WOUND || t == CELL_TYPE.OPEN_DEATH) {
                            boolean exists = false;
                            for (int[] e : tempShipCellsPool) {
                                if (e[0] == nr && e[1] == nc) { exists = true; break; }
                            }
                            if (!exists) {
                                tempShipCellsPool.add(new int[]{nr, nc});
                                changed = true;
                            }
                        }
                    }
                }
            } while (changed && tempShipCellsPool.size() < shipLen);
        }

        for (int[] p : tempShipCellsPool) {
            int rr = p[0], cc = p[1];
            if (rr < 0 || rr >= 10 || cc < 0 || cc >= 10) continue;
            m[rr][cc].setTip(CELL_TYPE.OPEN_DEATH);
        }
        tempShipCellsPool.clear();
    }


    // Copy of BattleScreen explosion helper (adapted for swapped fields)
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
        if (matrix == null) return;

        int col = startCol;
        while (col < 10 && (matrix[startRow][col].getTip() == CELL_TYPE.OPEN_DEATH
            || matrix[startRow][col].getTip() == CELL_TYPE.OPEN_WOUND)) col++;
        int right = col - 1;

        col = startCol;
        while (col >= 0 && (matrix[startRow][col].getTip() == CELL_TYPE.OPEN_DEATH
            || matrix[startRow][col].getTip() == CELL_TYPE.OPEN_WOUND)) col--;
        int left = col + 1;

        int row = startRow;
        while (row < 10 && (matrix[row][startCol].getTip() == CELL_TYPE.OPEN_DEATH
            || matrix[row][startCol].getTip() == CELL_TYPE.OPEN_WOUND)) row++;
        int down = row - 1;

        row = startRow;
        while (row >= 0 && (matrix[row][startCol].getTip() == CELL_TYPE.OPEN_DEATH
            || matrix[row][startCol].getTip() == CELL_TYPE.OPEN_WOUND)) row--;
        int up = row + 1;

        // Decide orientation by longest span
        int horizLen = right - left + 1;
        int vertLen = down - up + 1;

        if (horizLen >= vertLen) {
            for (int c = left; c <= right; c++) {
                output.add(new int[]{startRow, c});
            }
        } else {
            for (int r = up; r <= down; r++) {
                output.add(new int[]{r, startCol});
            }
        }
    }

    // ===== UI (copied from BattleScreen, with field order swapped) =====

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
        muteBtn.setText(SoundManager.isMuted()
            ? I18n.t("common.unmute")
            : I18n.t("common.mute"));
    }

    private boolean isRu() {
        String lang = I18n.lang();
        return lang != null && lang.toLowerCase().startsWith("ru");
    }

    private String getOpponentTurnText() {
        String name = opponentName;
        if (name == null || name.trim().isEmpty()) name = NetworkManager.getOpponentName();
        if (name == null || name.trim().isEmpty()) return I18n.t("battle.turn.opponent");
        name = name.trim();
        if (isRu()) return "Ходит " + name;
        // English
        return name + "'s turn";
    }


    private void updateTurnLabel() {
        if (turnLabel == null) return;

        if (!gameFinished) {
            if (!myTurn) {
                turnLabel.setColor(Color.ORANGE);
                turnLabel.setText(getOpponentTurnText());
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
        // Use the same key as BattleScreen (battle.score = "Score: %d : %d" etc)
        scoreLabel.setText(String.format(I18n.t("battle.score"), myScore, oppScore));
    }

    private void updateShipsLabel() {
        if (shipsLabel == null) return;
        // For multiplayer we keep a short label with opponent name (visual parity)
        String name = (opponentName == null || opponentName.isEmpty()) ? I18n.t("battle.opponent") : opponentName;
        shipsLabel.setText(name);
    }

    private void buildUi() {
        if (stage != null) {
            stage.dispose();
        }
        stage = new Stage(viewport, batch);

        if (uiSkin == null) {
            createSkin();
        }

        root = new Table();
        root.setFillParent(true);
        root.top().padTop(8).padLeft(10).padRight(10);
        stage.addActor(root);

        // Header row: MENU left + MUTE right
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
                if (!wasMuted) {
                    SoundManager.playButtonClick();
                    SoundManager.toggleMute();
                } else {
                    SoundManager.toggleMute();
                    SoundManager.playButtonClick();
                }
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

        // TOP: Player field slot (your ships)
        playerFieldSlot = new FieldSlot();
        root.add(playerFieldSlot).center().padTop(8).row();

        // Spacer
        root.add().expandY().fillY().row();

        // Info block BETWEEN fields
        turnLabel = new Label("", uiSkin, "normal");
        turnLabel.setAlignment(Align.center);

        scoreLabel = new Label("", uiSkin, "normal");
        shipsLabel = new Label("", uiSkin, "blue");

        Table midBar = new Table();
        midBar.add(scoreLabel).expandX().left().padLeft(30);
        midBar.add(shipsLabel).right().padRight(30);

        Texture buttonTex = assetManager.getTexture(AssetManager.MENU_BUTTON_BG);
        com.badlogic.gdx.scenes.scene2d.utils.Drawable infoBgDrawable;

        if (buttonTex != null) {
            NinePatch patch = new NinePatch(buttonTex, 12, 12, 12, 12);
            infoBgDrawable = new NinePatchDrawable(patch);
        } else {
            infoBgDrawable = uiSkin.newDrawable("white", new Color(0, 0, 0, 0.7f));
        }

        Table info = new Table();
        info.padTop(20);
        info.add(turnLabel).expandX().center().padBottom(4).row();
        info.add(midBar).expandX().fillX().row();
        info.setBackground(infoBgDrawable);

        root.add(info).expandX().fillX().padBottom(8).row();

        // BOTTOM: Opponent field slot (clickable)
        opponentFieldSlot = new FieldSlot();
        root.add(opponentFieldSlot).center().padBottom(14).row();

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

    private void computeFieldSizeForUi() {
        int vw = VIRTUAL_WIDTH;
        int vh = VIRTUAL_HEIGHT;

        int sideMargin = 20;
        int availableW = vw - sideMargin * 2;

        int headerH = 52;
        int infoH = 52;
        int bottomPad = 14;
        int topPadBetweenHeaderAndTopField = 8;
        int minSpacer = 40;

        int availableForFields = vh - headerH - infoH - bottomPad - topPadBetweenHeaderAndTopField - minSpacer;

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

        if (renderer != null) {
            renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
                playerFieldStartX, playerFieldStartY,
                opponentFieldStartX, opponentFieldStartY,
                centerX);
        }
    }

    // ===== Input helpers (used by InputProcessor/Renderer) =====

    public Viewport getViewport() { return viewport; }

    public Game_match getGameMatch() { return game_match; }

    public MultiplayerBattleInputProcessor getInputProcessor() { return inputProcessor; }

    public boolean isPlayerTurn() { return myTurn && !gameFinished; }
    // ===== Compatibility getters used by MultiplayerBattleRenderer (mirrors BattleScreen API) =====
    public int getPlayerScore() { return myScore; }
    public int getOpponentScore() { return oppScore; }

    public boolean isShowStatistics() { return showStatistics; }
    public GameStatistics getGameStatistics() { return stats; }
    public float getStatisticsAnimValue() { return statisticsAnimValue; }

    public int getPause() { return pause; }
    public void decrementPause() { if (pause > 0) pause--; }

    public boolean canCloseStatisticsNow() {
        return showStatistics && statisticsAnimFinished && statisticsVisibleTimer >= STATISTICS_MIN_VISIBLE_AFTER_APPEAR;
    }



    public boolean isAiThinking() { return false; }

    public boolean isGameFinished() { return gameFinished; }

    public boolean isTouchInOpponentField(float touchX, float touchY) {
        return touchX >= opponentFieldStartX && touchX <= opponentFieldStartX + fieldWidth
            && touchY >= opponentFieldStartY && touchY <= opponentFieldStartY + fieldHeight;
    }

    public int[] getCellFromTouch(float touchX, float touchY) {
        int col = (int) ((touchX - opponentFieldStartX) / cellSize);
        int row = 9 - (int) ((touchY - opponentFieldStartY) / cellSize);
        return new int[]{col, row};
    }

    public int getCellSize() { return cellSize; }
    public int getFieldWidth() { return fieldWidth; }
    public int getFieldHeight() { return fieldHeight; }
    public int getPlayerFieldStartX() { return playerFieldStartX; }
    public int getPlayerFieldStartY() { return playerFieldStartY; }
    public int getOpponentFieldStartX() { return opponentFieldStartX; }
    public int getOpponentFieldStartY() { return opponentFieldStartY; }
    public int getCenterX() { return centerX; }

    public void performPlayerAttack(int row, int col) {
        if (gameFinished) {
            // Tap-to-continue behaviour (match BattleScreen)
            if (showStatistics) {
                if (!statisticsAnimFinished) return;
                if (statisticsVisibleTimer < STATISTICS_MIN_VISIBLE_AFTER_APPEAR) return;

                showStatistics = false;
                handleContinueClick();
                return;
            }

            if (!showContinuePrompt) return;
            handleContinueClick();
            return;
        }

        // Continue tap (not used in MP)
        if (row < 0 || col < 0) return;

        // prevent shooting same cell again (client-side)
        Cell[][] m = game_match.getOpponentField().getField_matrix();
        if (m == null) return;

        byte t = m[row][col].getTip();
        if (t == CELL_TYPE.OPEN_FREE || t == CELL_TYPE.OPEN_WOUND || t == CELL_TYPE.OPEN_DEATH) return;

        // IMPORTANT: server expects x=col, y=row
        NetworkManager.sendShot(col, row);

        // wait for server -> not your turn until response says so
        myTurn = false;
        updateTurnLabel();
    }

    private void returnToMenu() {
        SoundManager.playButtonClick();
        goBackToRoom();
    }

    private void goBackToRoom() {
        // Stay paired in the same room; do NOT send LEAVE here.
        hide();

        String name = opponentName;
        if (name == null || name.trim().isEmpty()) name = NetworkManager.getOpponentName();
        if (name == null) name = "";
        name = name.trim();

        String room = NetworkManager.getCurrentRoomCode();
        if (room == null) room = "";
        room = room.trim();

        // Go back to ship placement to allow replay with the same opponent.
        try {
            game.setScreenWithTransition(new MultiplayerShipPlacementScreen(game, room, name, 60));
        } catch (Throwable ignored) {
            game.setScreen(new MultiplayerShipPlacementScreen(game, room, name, 60));
        }
    }

    // ===== Render =====
    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.2f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();
        camera.update();

        if (layoutDirty) {
            updateFieldStartsFromSlots();
        }

        // Timers (match BattleScreen)
        if (gameFinished) {
            gameOverTimer += delta;
            if (gameOverTimer >= GAME_OVER_DELAY && !showContinuePrompt) {
                showContinuePrompt = true;
            }
        } else {
            gameOverTimer = 0f;
            showContinuePrompt = false;
        }

        // Statistics panel appear animation
        if (showStatistics && !statisticsAnimFinished) {
            statisticsAnimTime += delta;
            float t = Math.min(1f, statisticsAnimTime / STATISTICS_APPEAR_DURATION);
            statisticsAnimValue = Interpolation.pow5In.apply(t);
            if (t >= 1f) statisticsAnimFinished = true;
        }

        // Count only after fully appeared
        if (showStatistics) {
            if (statisticsAnimFinished) statisticsVisibleTimer += delta;
            else statisticsVisibleTimer = 0f;
        } else {
            statisticsVisibleTimer = 0f;
        }

        // Disable UI touches on game over (keeps "tap anywhere to continue" clean)
        if (stage != null) {
            stage.getRoot().setTouchable(gameFinished ? Touchable.disabled : Touchable.enabled);
        }

        // World render
        if (renderer != null && game_match != null) {
            renderer.renderWorld(batch,
                game_match.getPlayerField(),
                game_match.getOpponentField(),
                myScore,
                oppScore,
                myTurn,
                false,
                gameFinished
            );
        }

        // UI
        if (stage != null) {
            updateTurnLabel();
            updateScoreLabel();
            updateShipsLabel();
            stage.act(delta);
            stage.draw();
        }

        // Overlay on top of UI (game over)
        if (gameFinished && renderer != null) {
            renderer.renderGameOverOverlay(batch, gameResultMessage, showContinuePrompt);
        }

        resetBatchState();
    }

    @Override
    public void resize(int width, int height) {
        if (viewport != null) {
            viewport.update(width, height, true);
            layoutDirty = true;
        }
    }

    @Override public void pause() {}
    @Override public void resume() {}

    @Override
    public void dispose() {
        hide();

        if (stage != null) {
            stage.dispose();
            stage = null;
        }

        // Dispose only fallback texture we created (not asset manager textures)
        if (uiWhiteTexture != null) {
            try { uiWhiteTexture.dispose(); } catch (Throwable ignored) {}
            uiWhiteTexture = null;
        }

        renderer = null;
        inputProcessor = null;
    }

    /**
     * Slot-actor used only for layout measurement in Scene2D.
     * BattleScreen uses a private FieldSlot; multiplayer needs its own.
     */
    private static class FieldSlot extends Actor { }

    private void resetBatchState() {
        if (batch != null) {
            batch.setColor(Color.WHITE);
            batch.setShader(null);
        }
    }


    // Called when user taps/clicks after game finished and statistics can be closed.

    // Called when user taps/clicks after game finished and statistics can be closed.
    private void handleContinueClick() {
        // After the battle, return to the same room/placement screen to replay with the same opponent.
        try {
            goBackToRoom();
        } catch (Throwable ignored) {
            // Ultimate fallback
            try {
                game.setScreen(new MainMenuScreen(game));
            } catch (Throwable ignored2) {
                // no-op
            }
        }
    }

}

