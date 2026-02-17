package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Interpolation;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Matrix4;

import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.service.I18n;

public class BattleRenderer {

   // private static int fbo = 0;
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

// === Field FBO cache (avoid redrawing 10x10 cells every frame) ===
private FrameBuffer playerFieldFbo;
private FrameBuffer opponentFieldFbo;
private TextureRegion playerFieldRegion;
private TextureRegion opponentFieldRegion;

private int playerFboW = -1, playerFboH = -1;
private int opponentFboW = -1, opponentFboH = -1;

private long playerFieldSignature = Long.MIN_VALUE;
private long opponentFieldSignature = Long.MIN_VALUE;

private boolean playerFboDirty = true;
private boolean opponentFboDirty = true;

private final Matrix4 fboProjection = new Matrix4();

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

        invalidateFieldFboCache();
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
        int fboW = fieldWidth + pad * 2;
        int fboH = fieldHeight + pad * 2;

        if (fboW <= 0 || fboH <= 0) {
            // fallback (should not happen, but keep safe)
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
            return;
        }

        ensureFieldFbo(isPlayerField, fboW, fboH);

        long signature = computeFieldSignature(field);

        boolean dirty = isPlayerField ? playerFboDirty : opponentFboDirty;
        long lastSig = isPlayerField ? playerFieldSignature : opponentFieldSignature;

        if (dirty || signature != lastSig) {
            // Re-render field into FBO only when it changed (killed / wounded / marked / shot)
            batch.end();
            renderFieldToFbo(batch, field, isPlayerField, pad, fboW, fboH);
           // fbo++;
            System.out.println("FBO Create" );

            // restore screen projection and continue normal rendering
            batch.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);
            batch.begin();

            if (isPlayerField) {
                playerFboDirty = false;
                playerFieldSignature = signature;
            } else {
                opponentFboDirty = false;
                opponentFieldSignature = signature;
            }
        }

        TextureRegion region = isPlayerField ? playerFieldRegion : opponentFieldRegion;
        if (region != null) {
            batch.setColor(Color.WHITE);
            batch.draw(region, startX - pad, startY - pad, fboW, fboH);
        } else {
            // ultra-safe fallback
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
    }



    private void drawStatisticsScreen(SpriteBatch batch, GameStatistics stats, boolean playerWon) {

        // Animation: 0..1, pow5In
        final float anim = Math.max(0f, Math.min(1f, battleScreen.getStatisticsAnimValue()));
        final float alphaAnim = anim;
        final float scaleAnim = 0.85f + 0.15f * anim;

        // Keep background (panel) and text appearance in sync:
        // - panel stays slightly translucent at the end (0.92)
        // - text is synced with panel during animation, but becomes fully opaque when anim finishes
        final float panelAlpha = 0.92f * alphaAnim;
        final float textAlpha = (anim >= 1f) ? 1f : panelAlpha;

        // ===== 1) Panel geometry (scaled) =====
        final float basePanelW = 400f;
        final float basePanelH = 560f;

        final float panelW = basePanelW * scaleAnim;
        final float panelH = basePanelH * scaleAnim;
        final float panelX = VIRTUAL_WIDTH / 2f - panelW / 2f;
        final float panelY = VIRTUAL_HEIGHT / 2f - panelH / 2f;

        final float padX = 18f * scaleAnim;
        final float topPad = 16f * scaleAnim;
        final float lineH = 28f * scaleAnim;

        // Panel background: use button.png (AssetManager.MENU_BUTTON_BG)
        com.badlogic.gdx.graphics.Texture panelTex = assetManager.getTexture(AssetManager.LIST_STATISTIC);
        if (panelTex == null) panelTex = assetManager.getTexture(AssetManager.MENU_BUTTON_BG);
        if (panelTex == null) panelTex = assetManager.getTexture(AssetManager.OPEN_FREE);

        batch.setColor(1f, 1f, 1f, panelAlpha);
        if (panelTex != null) batch.draw(panelTex, panelX, panelY, panelW, panelH);

        // IMPORTANT:
        // BitmapFont.draw() uses the font color baked into vertices; SpriteBatch alpha is not a
        // reliable way to fade text. Therefore we apply alphaAnim to the font colors directly.
        // Keep SpriteBatch color at full alpha for text.
        batch.setColor(1f, 1f, 1f, 1f);

        // Save font state
        final Color oldFontColor = (font != null) ? font.getColor().cpy() : null;
        final float oldFontScaleX = (font != null) ? font.getData().scaleX : 1f;
        final float oldFontScaleY = (font != null) ? font.getData().scaleY : 1f;

        final Color oldLargeColor = (largeFont != null) ? largeFont.getColor().cpy() : null;
        final float oldLargeScaleX = (largeFont != null) ? largeFont.getData().scaleX : 1f;
        final float oldLargeScaleY = (largeFont != null) ? largeFont.getData().scaleY : 1f;

        float y = panelY + panelH - topPad;
        float leftX = panelX + padX;
        float rightX = panelX + panelW - padX;
        float maxWidth = panelW - padX * 2f;

        // ===== 2) Final score (top) - УВЕЛИЧЕН НА 25% =====
        if (largeFont != null) {
            // Увеличиваем размер шрифта примерно на 25% (с 1.05 до 1.31)
            largeFont.getData().setScale(1.31f * scaleAnim);
            tempColor.set(Color.GREEN);
            tempColor.a = textAlpha;
            largeFont.setColor(tempColor);

            String matchScore = I18n.t("stats.final_score") + ": " +
                battleScreen.getPlayerScore() + ":" + battleScreen.getOpponentScore();

            glyphLayout.setText(largeFont, matchScore);
            largeFont.draw(batch, matchScore, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);

            // Добавляем отступ сверху 20 пикселей (учитывая масштабирование)
            y -= (40f * scaleAnim + 20f * scaleAnim);
        }

        // ===== 3) Victory / Defeat =====
        if (largeFont != null) {
            largeFont.getData().setScale(1.85f * scaleAnim);
            tempColor.set(playerWon ? Color.GREEN : Color.RED);
            tempColor.a = textAlpha;
            largeFont.setColor(tempColor);

            String title = playerWon
                ? I18n.t("battle.result.victory_ex")
                : I18n.t("battle.result.defeat_ex");

            glyphLayout.setText(largeFont, title);
            largeFont.draw(batch, title, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);
            y -= 50f * scaleAnim;
        }

        // ===== 4) Player statistics =====
        if (font != null) {
            font.getData().setScale(1.35f * scaleAnim);
            tempColor.set(Color.CYAN);
            tempColor.a = textAlpha;
            font.setColor(tempColor);

            String playerTitle = I18n.t("stats.your_title");
            glyphLayout.setText(font, playerTitle);
            font.draw(batch, playerTitle, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);
            y -= 30f * scaleAnim;

            font.getData().setScale(1.18f * scaleAnim);
            tempColor.set(Color.WHITE);
            tempColor.a = textAlpha;
            font.setColor(tempColor);

            final float leftBlockX = panelX + padX;

            font.draw(batch, String.format(I18n.t("stats.shots"),  stats.getPlayerShots()),  leftBlockX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.hits"),   stats.getPlayerHits()),   leftBlockX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.misses"), stats.getPlayerMisses()), leftBlockX, y); y -= lineH;

            float acc = stats.getPlayerAccuracy() * 100f;
            String accText = String.format(I18n.t("stats.accuracy"), acc);
            tempColor.set(acc > 50f ? Color.GREEN : acc > 30f ? Color.YELLOW : Color.RED);
            tempColor.a = textAlpha;
            font.setColor(tempColor);
            font.draw(batch, accText, leftBlockX, y);

            // separator
            y -= (lineH + 18f * scaleAnim);
        }

        // ===== 5) Opponent statistics =====
        if (font != null) {
            font.getData().setScale(1.35f * scaleAnim);
            tempColor.set(Color.ORANGE);
            tempColor.a = textAlpha;
            font.setColor(tempColor);

            String opponentTitle = I18n.t("stats.opponent_title");
            glyphLayout.setText(font, opponentTitle);
            font.draw(batch, opponentTitle, VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f, y);
            y -= 30f * scaleAnim;

            font.getData().setScale(1.18f * scaleAnim);
            tempColor.set(Color.WHITE);
            tempColor.a = textAlpha;
            font.setColor(tempColor);

            final float leftBlockX = panelX + padX;

            font.draw(batch, String.format(I18n.t("stats.shots"),  stats.getOpponentShots()),  leftBlockX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.hits"),   stats.getOpponentHits()),   leftBlockX, y); y -= lineH;
            font.draw(batch, String.format(I18n.t("stats.misses"), stats.getOpponentMisses()), leftBlockX, y); y -= lineH;

            float acc = stats.getOpponentAccuracy() * 100f;
            String accText = String.format(I18n.t("stats.accuracy"), acc);
            tempColor.set(acc > 50f ? Color.GREEN : acc > 30f ? Color.YELLOW : Color.RED);
            tempColor.a = textAlpha;
            font.setColor(tempColor);
            font.draw(batch, accText, leftBlockX, y);

            // ===== 6) Continue hint (only after animation finished) =====
            if (battleScreen.canCloseStatisticsNow()) {
                String continueText = I18n.t("battle.tap_continue");

                float baseScale = 0.82f * scaleAnim;
                font.getData().setScale(baseScale);

                glyphLayout.setText(font, continueText);
                if (glyphLayout.width > maxWidth) {
                    float scale = baseScale * (maxWidth / glyphLayout.width);
                    font.getData().setScale(scale);
                    glyphLayout.setText(font, continueText);
                }

                float cx = VIRTUAL_WIDTH / 2f - glyphLayout.width / 2f;
                float cy = panelY + 70f * scaleAnim; // lifted from the bottom edge

                // ON/OFF each 500 ms (requested: flash once per 0.5 sec)
                boolean on = ((System.currentTimeMillis() / 500L) % 2L) == 0L;
                float a = on ? 1f : 0.15f;

                font.setColor(1f, 1f, 0.6f, a);
                font.draw(batch, continueText, cx, cy);
                font.setColor(Color.WHITE);
            }
        }

        // Restore state
        if (font != null) {
            font.getData().setScale(oldFontScaleX, oldFontScaleY);
            font.setColor(oldFontColor);
        }
        if (largeFont != null) {
            largeFont.getData().setScale(oldLargeScaleX, oldLargeScaleY);
            largeFont.setColor(oldLargeColor);
        }

        batch.setColor(Color.WHITE);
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

            // Use the same i18n key as the statistics panel
            String score = I18n.t("stats.final_score") + ": " +
                battleScreen.getPlayerScore() + ":" + battleScreen.getOpponentScore();
            glyphLayout.setText(font, score);
            float scoreX = (VIRTUAL_WIDTH - glyphLayout.width) / 2f;
            float scoreY = VIRTUAL_HEIGHT / 2f + 20;
            font.draw(batch, score, scoreX, scoreY);

            font.getData().setScale(1f);
            font.setColor(Color.WHITE);

            if (showContinuePrompt) {
                String continueText = I18n.t("battle.tap_continue");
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
        disposeFieldFbos();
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


private void invalidateFieldFboCache() {
    playerFboDirty = true;
    opponentFboDirty = true;
}

private void disposeFieldFbos() {
    if (playerFieldFbo != null) {
        playerFieldFbo.dispose();
        playerFieldFbo = null;
    }
    if (opponentFieldFbo != null) {
        opponentFieldFbo.dispose();
        opponentFieldFbo = null;
    }
    playerFieldRegion = null;
    opponentFieldRegion = null;
    playerFboW = playerFboH = -1;
    opponentFboW = opponentFboH = -1;
    playerFieldSignature = Long.MIN_VALUE;
    opponentFieldSignature = Long.MIN_VALUE;
    playerFboDirty = true;
    opponentFboDirty = true;
}

private void ensureFieldFbo(boolean isPlayerField, int w, int h) {
    if (isPlayerField) {
        if (playerFieldFbo == null || playerFboW != w || playerFboH != h) {
            if (playerFieldFbo != null) playerFieldFbo.dispose();
            playerFieldFbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
            playerFboW = w;
            playerFboH = h;
            playerFieldRegion = new TextureRegion(playerFieldFbo.getColorBufferTexture());
            playerFieldRegion.flip(false, true);
            playerFboDirty = true;
            playerFieldSignature = Long.MIN_VALUE;
        }
    } else {
        if (opponentFieldFbo == null || opponentFboW != w || opponentFboH != h) {
            if (opponentFieldFbo != null) opponentFieldFbo.dispose();
            opponentFieldFbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
            opponentFboW = w;
            opponentFboH = h;
            opponentFieldRegion = new TextureRegion(opponentFieldFbo.getColorBufferTexture());
            opponentFieldRegion.flip(false, true);
            opponentFboDirty = true;
            opponentFieldSignature = Long.MIN_VALUE;
        }
    }
}

private long computeFieldSignature(Field field) {
    // FNV-1a (fast enough and stable)
    long hash = 1469598103934665603L;
    for (int row = 0; row < 10; row++) {
        for (int col = 0; col < 10; col++) {
            // tip encodes: killed / wounded / marked / shot / hidden
            hash ^= (field.getCellmatrix(row, col).getTip() & 0xFF);
            hash *= 1099511628211L;
        }
    }
    return hash;
}

private void renderFieldToFbo(SpriteBatch batch, Field field, boolean isPlayerField, int pad, int fboW, int fboH) {
    FrameBuffer fbo = isPlayerField ? playerFieldFbo : opponentFieldFbo;
    if (fbo == null) return;

    fbo.begin();
    Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
    Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

    fboProjection.setToOrtho2D(0, 0, fboW, fboH);
    batch.setProjectionMatrix(fboProjection);

    batch.begin();

    // background around the grid (cached too)
    batch.setColor(0.05f, 0.05f, 0.15f, 0.9f);
    batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), 0, 0, fboW, fboH);
    batch.setColor(Color.WHITE);

    // grid cells
    for (int row = 0; row < 10; row++) {
        for (int col = 0; col < 10; col++) {
            Cell cell = field.getCellmatrix(row, col);
            int x = pad + col * cellSize;
            int y = pad + (9 - row) * cellSize;
            drawCell(batch, cell, x, y, isPlayerField);
        }
    }

    batch.setColor(Color.WHITE);
    batch.end();
    fbo.end();

    // 🔥 ВОТ ЭТО КЛЮЧЕВО
    battleScreen.getViewport().apply();
    battleScreen.getViewport().getCamera().update();
    batch.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);
    System.out.println("FBO_NEW ");
}
}

