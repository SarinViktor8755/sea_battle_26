package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Interpolation;

import com.sea.battle.lite.AssetManager;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.service.I18n;

public class BattleRenderer {

    private final BattleScreen battleScreen;
    private final MainGame game;
    private final AssetManager assetManager;

    private final GlyphLayout glyphLayout = new GlyphLayout();
    private final ShapeRenderer shapeRenderer = new ShapeRenderer();

    private final Color tempColor = new Color();
    private final float[] sinTable = new float[360];

    private final StringBuilder stringBuilder = new StringBuilder(64);

    private int cellSize;
    private int fieldWidth;
    private int fieldHeight;
    private int playerFieldStartX, playerFieldStartY;
    private int opponentFieldStartX, opponentFieldStartY;
    private int centerX;

    private int[][] cellPositionsCacheX = new int[10][10];
    private int[][] cellPositionsCacheY = new int[10][10];

    private static final int VIRTUAL_WIDTH = 480;
    private static final int VIRTUAL_HEIGHT = 1000;
    private static final float TEXT_FLASH_SPEED = 0.005f;

    private BitmapFont font;
    private BitmapFont largeFont;

    public BattleRenderer(BattleScreen battleScreen, MainGame game) {
        this.battleScreen = battleScreen;
        this.game = game;
        this.assetManager = AssetManager.getInstance();

        this.font = assetManager.getFont("normal");
        this.largeFont = assetManager.getFont("large");

        for (int i = 0; i < 360; i++) {
            sinTable[i] = (float) Math.sin(i * Math.PI / 180.0);
        }
    }

    public void setFieldPositions(int cellSize, int fieldWidth, int fieldHeight,
                                  int playerFieldStartX, int playerFieldStartY,
                                  int opponentFieldStartX, int opponentFieldStartY,
                                  int centerX) {
        this.cellSize = cellSize;
        this.fieldWidth = fieldWidth;
        this.fieldHeight = fieldHeight;
        this.playerFieldStartX = playerFieldStartX;
        this.playerFieldStartY = playerFieldStartY;
        this.opponentFieldStartX = opponentFieldStartX;
        this.opponentFieldStartY = opponentFieldStartY;
        this.centerX = centerX;

        // cache for selection highlight (opponent field)
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                cellPositionsCacheX[row][col] = opponentFieldStartX + col * cellSize;
                cellPositionsCacheY[row][col] = opponentFieldStartY + (9 - row) * cellSize;
            }
        }
    }

    public void renderWorld(SpriteBatch batch,
                            Field playerField,
                            Field opponentField,
                            int km, int kop,
                            boolean playerTurn,
                            boolean aiIsThinking,
                            boolean gameFinished) {

        batch.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);
        shapeRenderer.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);

        // particles move
        if (battleScreen.getGameMatch().getMainParticles().hasActiveParticles()) {
            battleScreen.getGameMatch().getMainParticles().movedParticles();
        }

        batch.begin();
        // background
        TextureDrawSafe.draw(batch,
            AssetManager.getInstance().getTexture(AssetManager.BG_BATTLE),
            0, 0, VIRTUAL_WIDTH, VIRTUAL_HEIGHT);

        // TOP: player's own field
        drawField(batch, playerField, playerFieldStartX, playerFieldStartY, true);

        // BOTTOM: opponent field (clickable)
        drawField(batch, opponentField, opponentFieldStartX, opponentFieldStartY, false);

        // victory animations (skull) + particles
        drawVictoryAnimations(batch);

        if (battleScreen.getGameMatch().getMainParticles().hasActiveParticles()) {
            battleScreen.getGameMatch().getMainParticles().randerPartical(
                batch,
                assetManager.getTexture(AssetManager.WATER_PARTICLE),
                assetManager.getTexture(AssetManager.FIRE_PARTICLE)
            );
        }

        // selection highlight
        BattleInputProcessor inputProcessor = battleScreen.getInputProcessor();
        if (inputProcessor != null
            && inputProcessor.isSelecting()
            && playerTurn
            && !gameFinished
            && inputProcessor.getSelectedRow() >= 0
            && inputProcessor.getSelectedCol() >= 0) {
            drawSelection(batch, inputProcessor.getSelectedRow(), inputProcessor.getSelectedCol());
        }

        batch.setColor(Color.WHITE);
        batch.end();

        // grids
        drawGrid(playerFieldStartX, playerFieldStartY);
        drawGrid(opponentFieldStartX, opponentFieldStartY);

        // keep batch state sane
        batch.setColor(Color.WHITE);
        batch.setShader(null);
    }

    public void renderGameOverOverlay(SpriteBatch batch, String gameResultMessage, boolean showContinuePrompt) {
        batch.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);
        batch.begin();

        if (battleScreen.isGameFinished() && battleScreen.isShowStatistics()) {
            GameStatistics stats = battleScreen.getGameStatistics();

            // ВАЖНО: не привязываемся к языку/тексту
            boolean playerWon = (stats != null) && stats.isPlayerWon();

            drawStatisticsScreen(batch, stats, playerWon);
        } else {
            drawGameOverScreen(batch, gameResultMessage, showContinuePrompt);
        }

        batch.end();
        batch.setColor(Color.WHITE);
        batch.setShader(null);
    }


    private void drawField(SpriteBatch batch, Field field, int startX, int startY, boolean isPlayerField) {
        // IMPORTANT: background strictly around the grid only (no extra area above => no "black bar" behind labels)
        int pad = Math.max(3, cellSize / 20);
        batch.setColor(0.05f, 0.05f, 0.15f, 0.9f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE),
            startX - pad,
            startY - pad,
            fieldWidth + pad * 2,
            fieldHeight + pad * 2);
        batch.setColor(Color.WHITE);

        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                Cell cell = field.getCellmatrix(row, col);
                int x = startX + col * cellSize;
                int y = startY + (9 - row) * cellSize;
                drawCell(batch, cell, x, y, isPlayerField);
            }
        }
    }


    private void drawStatisticsScreen(SpriteBatch batch, GameStatistics stats, boolean playerWon) {

        // ===== 1) Компактная геометрия панели =====
        final float panelW = 400f;     // было 440
        final float panelH = 560f;     // было 650
        final float panelX = VIRTUAL_WIDTH / 2f - panelW / 2f;
        final float panelY = VIRTUAL_HEIGHT / 2f - panelH / 2f;

        final float padX = 18f;        // внутренние поля по X (меньше = "убрать пробелы")
        final float topPad = 16f;      // верхний отступ
        final float lineH = 24f;       // межстрочный интервал (меньше = компактнее)

        // Фон панели
        batch.setColor(0f, 0f, 0f, 0.92f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), panelX, panelY, panelW, panelH);
        batch.setColor(Color.WHITE);

        // Сохраним состояние шрифтов
        final Color oldFontColor = (font != null) ? font.getColor().cpy() : null;
        final float oldFontScaleX = (font != null) ? font.getData().scaleX : 1f;
        final float oldFontScaleY = (font != null) ? font.getData().scaleY : 1f;

        final Color oldLargeColor = (largeFont != null) ? largeFont.getColor().cpy() : null;
        final float oldLargeScaleX = (largeFont != null) ? largeFont.getData().scaleX : 1f;
        final float oldLargeScaleY = (largeFont != null) ? largeFont.getData().scaleY : 1f;

        float y = panelY + panelH - topPad;

        // ===== 2) Итоговый счёт (самый верх) =====
        if (largeFont != null) {
            largeFont.setColor(Color.GREEN);
            largeFont.getData().setScale(0.95f);

            String matchScore = I18n.t("stats.final_score") + ": " +
                battleScreen.getPlayerScore() + ":" + battleScreen.getOpponentScore();

            glyphLayout.setText(largeFont, matchScore);
            largeFont.draw(batch, matchScore, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);

            y -= 40f; // небольшой отступ вниз
        }

        // ===== 3) Победа / Поражение =====
        if (largeFont != null) {
            largeFont.setColor(playerWon ? Color.GREEN : Color.RED);
            largeFont.getData().setScale(1.7f);

            String title = playerWon ? I18n.t("battle.result.victory_ex") : I18n.t("battle.result.defeat_ex");
            glyphLayout.setText(largeFont, title);

            largeFont.draw(batch, title, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);

            y -= 50f;
        }

        // ===== 4) Статистика игрока =====
        if (font != null) {
            font.setColor(Color.CYAN);
            font.getData().setScale(1.25f);

            String playerTitle = I18n.t("stats.your_title");
            glyphLayout.setText(font, playerTitle);
            font.draw(batch, playerTitle, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);

            y -= 30f;

            font.setColor(Color.WHITE);
            font.getData().setScale(1.05f);

            final float leftX = panelX + padX;

            font.draw(batch, String.format(I18n.t("stats.shots"),  stats.getPlayerShots()),  leftX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.hits"),   stats.getPlayerHits()),   leftX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.misses"), stats.getPlayerMisses()), leftX, y); y -= lineH;

            float acc = stats.getPlayerAccuracy() * 100f;
            String accText = String.format(I18n.t("stats.accuracy"), acc);
            font.setColor(acc > 50f ? Color.GREEN : acc > 30f ? Color.YELLOW : Color.RED);
            font.draw(batch, accText, leftX, y);
            font.setColor(Color.WHITE);

            y -= (lineH + 18f); // разделитель между блоками (маленький, без “пустоты”)
        }

        // ===== 5) Статистика противника =====
        if (font != null) {
            font.setColor(Color.ORANGE);
            font.getData().setScale(1.25f);

            String opponentTitle = I18n.t("stats.opponent_title");
            glyphLayout.setText(font, opponentTitle);
            font.draw(batch, opponentTitle, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);

            y -= 30f;

            font.setColor(Color.WHITE);
            font.getData().setScale(1.05f);

            final float leftX = panelX + padX;

            font.draw(batch, String.format(I18n.t("stats.shots"),  stats.getOpponentShots()),  leftX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.hits"),   stats.getOpponentHits()),   leftX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.misses"), stats.getOpponentMisses()), leftX, y); y -= lineH;

            float acc = stats.getOpponentAccuracy() * 100f;
            String accText = String.format(I18n.t("stats.accuracy"), acc);
            font.setColor(acc > 50f ? Color.GREEN : acc > 30f ? Color.YELLOW : Color.RED);
            font.draw(batch, accText, leftX, y);
            font.setColor(Color.WHITE);
        }

        // ===== 6) Подсказка: мерцание раз в 0.5 сек и всегда влезает по ширине панели =====
        if (font != null) {
            String continueText = I18n.t("battle.tap_continue");

            // ON/OFF каждые 500 мс
            boolean on = ((System.currentTimeMillis() / 500L) % 2L) == 0L;
            float alpha = on ? 1f : 0.15f;

            float maxWidth = panelW - padX * 2f;
            float scale = 0.72f;

            font.getData().setScale(scale);
            glyphLayout.setText(font, continueText);
            if (glyphLayout.width > maxWidth) {
                scale *= (maxWidth / glyphLayout.width);
                font.getData().setScale(scale);
                glyphLayout.setText(font, continueText);
            }

            float cx = VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f;
            float cy = panelY + 34f;

            font.setColor(1f, 1f, 0.6f, alpha);
            font.draw(batch, continueText, cx, cy);
            font.setColor(Color.WHITE);
        }

        // ===== 7) Восстановление состояния =====
        if (font != null) {
            font.getData().setScale(oldFontScaleX, oldFontScaleY);
            font.setColor(oldFontColor);
        }
        if (largeFont != null) {
            largeFont.getData().setScale(oldLargeScaleX, oldLargeScaleY);
            largeFont.setColor(oldLargeColor);
        }
    }

    private void drawCell(SpriteBatch batch, Cell cell, int x, int y, boolean isPlayerField) {
        byte cellType = cell.getTip();

        int padding = cellSize / 15;
        int innerSize = cellSize - padding * 2;

        // dark outer cell
        batch.setColor(0.05f, 0.05f, 0.15f, 1);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), x, y, cellSize, cellSize);

        // light inner
        batch.setColor(0.9f, 0.9f, 0.95f, 1);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), x + padding, y + padding, innerSize, innerSize);
        batch.setColor(Color.WHITE);

        if (cellType == CELL_TYPE.OPEN_FREE) {
            batch.draw(assetManager.getTexture(AssetManager.WATER), x + padding, y + padding, innerSize, innerSize);
        } else if (cellType == CELL_TYPE.OPEN_WOUND) {
            batch.draw(assetManager.getTexture(AssetManager.SHIP_CELL), x + padding, y + padding, innerSize, innerSize);
            batch.draw(assetManager.getTexture(AssetManager.WATER), x + padding, y + padding, innerSize, innerSize);
        } else if (cellType == CELL_TYPE.OPEN_DEATH) {
            batch.draw(assetManager.getTexture(AssetManager.OPEN_DEATH), x + padding, y + padding, innerSize, innerSize);
            batch.draw(assetManager.getTexture(AssetManager.WATER), x + padding, y + padding, innerSize, innerSize);
        } else if (cellType == CELL_TYPE.UNOPENED_OCCUPIED && isPlayerField) {
            batch.setColor(0.0f, 0.192f, 0.533f, 1.0f);
            batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), x + padding, y + padding, innerSize, innerSize);
            batch.setColor(Color.WHITE);
        }
    }

    private void drawSelection(SpriteBatch batch, int selectedRow, int selectedCol) {
        int padding = cellSize / 15;
        int innerSize = cellSize - padding * 2;

        int selectedX = cellPositionsCacheX[selectedRow][selectedCol];
        int selectedY = cellPositionsCacheY[selectedRow][selectedCol];

        batch.setColor(1, 1, 1, 0.25f);

        // horizontal line
        for (int col = 0; col < 10; col++) {
            if (col != selectedCol) {
                int hx = opponentFieldStartX + col * cellSize;
                int hy = opponentFieldStartY + (9 - selectedRow) * cellSize;

                batch.setColor(0.05f, 0.05f, 0.15f, 1);
                batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), hx, hy, cellSize, cellSize);

                batch.setColor(1, 1, 1, 0.25f);
                batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), hx + padding, hy + padding, innerSize, innerSize);
            }
        }

        // vertical line
        for (int row = 0; row < 10; row++) {
            if (row != selectedRow) {
                int vx = opponentFieldStartX + selectedCol * cellSize;
                int vy = opponentFieldStartY + (9 - row) * cellSize;

                batch.setColor(0.05f, 0.05f, 0.15f, 1);
                batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), vx, vy, cellSize, cellSize);

                batch.setColor(1, 1, 1, 0.25f);
                batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), vx + padding, vy + padding, innerSize, innerSize);
            }
        }

        // selected cell highlight
        batch.setColor(0.8f, 0.9f, 1f, 0.4f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), selectedX + padding, selectedY + padding, innerSize, innerSize);
        batch.setColor(Color.WHITE);

        // cross mark
        batch.setColor(1, 0, 0, 0.9f);
        int crossSize = innerSize * 6 / 10;
        int crossX = selectedX + padding + (innerSize - crossSize) / 2;
        int crossY = selectedY + padding + (innerSize - crossSize) / 2;
        batch.draw(assetManager.getTexture(AssetManager.SHIP_CELL), crossX, crossY, crossSize, crossSize);

        batch.setColor(Color.WHITE);
    }

    private void drawGrid(int startX, int startY) {
        int gridLineWidth = Math.max(2, cellSize / 30);

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0.3f, 0.3f, 0.5f, 1);

        for (int col = 0; col <= 10; col++) {
            int x = startX + col * cellSize;
            shapeRenderer.rect(x - gridLineWidth / 2f, startY, gridLineWidth, fieldHeight);
        }
        for (int row = 0; row <= 10; row++) {
            int y = startY + row * cellSize;
            shapeRenderer.rect(startX, y - gridLineWidth / 2f, fieldWidth, gridLineWidth);
        }

        shapeRenderer.end();
    }

    private void drawVictoryAnimations(SpriteBatch batch) {
        int pause = battleScreen.getPause();
        if (pause > 0) {
            battleScreen.decrementPause();

            float progress = 1f - (pause / 120f);
            float alpha = Interpolation.circleOut.apply(progress);
            batch.setColor(1, 1, 1, alpha);
            int deathSize = cellSize * 3;

            if (battleScreen.getGameMatch().getOpponentField().isFailure()) {
                int x = opponentFieldStartX + fieldWidth / 2 - deathSize / 2;
                int y = opponentFieldStartY + fieldHeight / 2 - deathSize / 2;
                batch.draw(assetManager.getTexture(AssetManager.DEATH), x, y, deathSize, deathSize);
            }

            if (battleScreen.getGameMatch().getPlayerField().isFailure()) {
                int x = playerFieldStartX + fieldWidth / 2 - deathSize / 2;
                int y = playerFieldStartY + fieldHeight / 2 - deathSize / 2;
                batch.draw(assetManager.getTexture(AssetManager.DEATH), x, y, deathSize, deathSize);
            }

            batch.setColor(Color.WHITE);
        }
    }

    private void drawGameOverScreen(SpriteBatch batch, String resultMessage, boolean showContinuePrompt) {
        // dark overlay
        batch.setColor(0, 0, 0, 0.7f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), 0, 0, VIRTUAL_WIDTH, VIRTUAL_HEIGHT);
        batch.setColor(Color.WHITE);

        if (largeFont != null) {
            largeFont.setColor(Color.YELLOW);
            glyphLayout.setText(largeFont, resultMessage);
            float messageX = (VIRTUAL_WIDTH - glyphLayout.width) / 2f;
            float messageY = VIRTUAL_HEIGHT / 2f + 60;
            largeFont.draw(batch, resultMessage, messageX, messageY);
        }

        if (font != null) {
            font.setColor(Color.CYAN);
            font.getData().setScale(1.3f);

            String score = "Final Score: " + battleScreen.getPlayerScore() + ":" + battleScreen.getOpponentScore();
            glyphLayout.setText(font, score);
            float scoreX = (VIRTUAL_WIDTH - glyphLayout.width) / 2f;
            float scoreY = VIRTUAL_HEIGHT / 2f + 20;
            font.draw(batch, score, scoreX, scoreY);

            font.getData().setScale(1f);
            font.setColor(Color.WHITE);

            if (showContinuePrompt) {
                String continueText = "Tap anywhere to continue";
                glyphLayout.setText(font, continueText);
                float continueX = (VIRTUAL_WIDTH - glyphLayout.width) / 2f;
                float continueY = VIRTUAL_HEIGHT / 2f - 30;

                int sinIndex = (int) (System.currentTimeMillis() * TEXT_FLASH_SPEED) % 360;
                if (sinIndex < 0) sinIndex += 360;
                float alpha = sinTable[sinIndex] * 0.5f + 0.5f;

                tempColor.set(1, 1, 1, alpha);
                font.setColor(tempColor);
                font.draw(batch, continueText, continueX, continueY);
                font.setColor(Color.WHITE);
            }
        }
    }

    public void dispose() {
        if (shapeRenderer != null) shapeRenderer.dispose();
    }

    /**
     * Helper: avoid NPE if texture missing.
     */
    private static class TextureDrawSafe {
        static void draw(SpriteBatch batch, com.badlogic.gdx.graphics.Texture tex,
                         float x, float y, float w, float h) {
            if (tex != null) batch.draw(tex, x, y, w, h);
        }
    }
}
