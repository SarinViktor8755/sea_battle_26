package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.sea.battle.lite.AssetManager;
import com.sea.battle.lite.service.Button;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;


public class BattleRenderer {
    private final BattleScreen battleScreen;
    private final MainGame game;

    private final AssetManager assetManager;

    // Используем один экземпляр GlyphLayout для всего класса
    private final GlyphLayout glyphLayout = new GlyphLayout();

    // Создаем ShapeRenderer здесь (временно, пока не добавим в AssetManager)
    private final ShapeRenderer shapeRenderer = new ShapeRenderer();

    // Кешированные значения для оптимизации
    private final Color tempColor = new Color();
    private final float[] sinTable = new float[360];

    // Кешируем часто используемые строки
    private final StringBuilder stringBuilder = new StringBuilder(32);

    // Размеры
    private int cellSize;
    private int fieldWidth;
    private int fieldHeight;
    private int playerFieldStartX, playerFieldStartY;
    private int opponentFieldStartX, opponentFieldStartY;
    private int centerX;

    // Кеш для позиций ячеек
    private int[][] cellPositionsCacheX = new int[10][10];
    private int[][] cellPositionsCacheY = new int[10][10];

    // Константы
    private static final int VIRTUAL_WIDTH = 480;
    private static final int VIRTUAL_HEIGHT = 1000;
    private static final float TEXT_FLASH_SPEED = 0.005f;

    // Шрифты
    private BitmapFont font;
    private BitmapFont largeFont;

    public BattleRenderer(BattleScreen battleScreen, MainGame game) {
        this.battleScreen = battleScreen;
        this.game = game;
        this.assetManager = AssetManager.getInstance();

        // Получаем шрифты из AssetManager
        this.font = assetManager.getFont("normal");
        this.largeFont = assetManager.getFont("large");

        // Инициализация таблицы синусов для мигания текста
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

        // Кешируем позиции ячеек для быстрого доступа
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                cellPositionsCacheX[row][col] = opponentFieldStartX + col * cellSize;
                cellPositionsCacheY[row][col] = opponentFieldStartY + (9 - row) * cellSize;
            }
        }
    }

    // === ЕДИНСТВЕННЫЙ МЕТОД render ===
    public void render(SpriteBatch batch, Field playerField, Field opponentField,
                       int km, int kop, boolean playerTurn, boolean aiIsThinking,
                       boolean gameFinished, String gameResultMessage, boolean showContinuePrompt) {
        // Устанавливаем проекционную матрицу
        batch.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);
        shapeRenderer.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);

        // Обновляем частицы ТОЛЬКО если есть активные
        if (battleScreen.getGameMatch().getMainParticles().hasActiveParticles()) {
            battleScreen.getGameMatch().getMainParticles().movedParticles();
        }

        // === Отрисовка основного содержимого ===
        // Устанавливаем проекционную матрицу
        batch.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);
        shapeRenderer.setProjectionMatrix(battleScreen.getViewport().getCamera().combined);

        batch.begin();

        // Рисуем фоновую картинку
       // Texture background = assetManager.getTexture("bg_game.jpg");

            batch.draw(AssetManager.getInstance().getTexture(AssetManager.BG_BATTLE),  0, 0, VIRTUAL_WIDTH, VIRTUAL_HEIGHT);


        // Поле игрока — с динамическим заголовком
        stringBuilder.setLength(0);
        stringBuilder.append(aiIsThinking ? "AI Thinking..." : "Opponent's turn");
        drawField(batch, playerField, playerFieldStartX, playerFieldStartY, stringBuilder.toString(), true);

        // Поле противника — с отображением счёта
        stringBuilder.setLength(0);
        stringBuilder.append("SCORE: ").append(km).append(":").append(kop).append("    ").append(battleScreen.getOpponentShipsString());
        drawField(batch, opponentField, opponentFieldStartX, opponentFieldStartY, stringBuilder.toString(), false);



        batch.end();

        // Отрисовка сетки полей
        drawGrid(playerFieldStartX, playerFieldStartY);
        drawGrid(opponentFieldStartX, opponentFieldStartY);

        // Отрисовка частиц и UI
        batch.begin();
        drawVictoryAnimations(batch);
        batch.setColor(1, 1, 1, 1);

        if (battleScreen.getGameMatch().getMainParticles().hasActiveParticles()) {
            battleScreen.getGameMatch().getMainParticles().randerPartical(
                batch,
                assetManager.getTexture(AssetManager.WATER_PARTICLE),
                assetManager.getTexture(AssetManager.FIRE_PARTICLE)
            );
        }

        drawUI(batch, km, kop, playerTurn, aiIsThinking, gameFinished);

        // Кнопка "MENU"
        Button backButton = battleScreen.getBackButton();
        font.setColor(Color.WHITE);
        font.draw(batch, backButton.text,
            backButton.x + 10,
            backButton.y + backButton.height / 2 + 5);

        // Выделение ячейки при наведении
        BattleInputProcessor inputProcessor = battleScreen.getInputProcessor();
        if (inputProcessor.isSelecting() && playerTurn && !gameFinished &&
            inputProcessor.getSelectedRow() >= 0 && inputProcessor.getSelectedCol() >= 0) {
            drawSelection(batch, inputProcessor.getSelectedRow(), inputProcessor.getSelectedCol());
        }
        // === ОСТАВШИЕСЯ КОРАБЛИ ПРОТИВНИКА ===
        drawOpponentRemainingShips(batch);
        batch.end();

        // Контур кнопки "MENU"
// 1. Сначала рисуем ЗАЛИТЫЙ прямоугольник с полупрозрачностью
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
// Цвет #b88751 с alpha = 0.7f (полупрозрачный)
        shapeRenderer.setColor(0.721f, 0.529f, 0.318f, 0.7f);
        shapeRenderer.rect(backButton.x, backButton.y, backButton.width, backButton.height);
        shapeRenderer.end();

// 2. Текст кнопки (белый или темный для контраста)
        batch.begin();
// Для контраста на оранжевом фоне лучше темный текст
        // font.setColor(0.1f, 0.1f, 0.1f, 1f); // Темно-серый текст
// Или можно белый с тенью:
 font.setColor(Color.WHITE);
        font.draw(batch, backButton.text,
            backButton.x + 10,
            backButton.y + backButton.height / 2 + 5);
        batch.end();

// 3. Толстый контур (3 пикселя) - тоже можно сделать полупрозрачным
        Gdx.gl.glLineWidth(5);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
// Контур темнее основного цвета
        shapeRenderer.setColor(0.6f, 0.4f, 0.2f, 0.8f);
        shapeRenderer.rect(backButton.x, backButton.y, backButton.width, backButton.height);
        shapeRenderer.end();
        Gdx.gl.glLineWidth(1); // Сброс толщины




        // Экран завершения игры
        if (gameFinished) {
            drawGameOverScreen(batch, gameResultMessage, showContinuePrompt);
        }
    }

    // === НОВЫЙ МЕТОД drawField с поддержкой заголовка ===
    private void drawField(SpriteBatch batch, Field field, int startX, int startY, String title, boolean isPlayerField) {
        // Темный фон поля для контраста
        batch.setColor(0.05f, 0.05f, 0.15f, 0.9f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE),
            startX - cellSize / 10,
            startY - cellSize / 10,
            fieldWidth + cellSize / 5,
            fieldHeight + cellSize * 4 / 5);
        batch.setColor(1, 1, 1, 1);

        // Ячейки поля
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                Cell cell = field.getCellmatrix(row, col);
                int x = startX + col * cellSize;
                int y = startY + (9 - row) * cellSize;
                drawCell(batch, cell, x, y, isPlayerField);
            }
        }

        // ЗАГОЛОВОК ПОЛЯ
        Color headerColor = isPlayerField ? Color.CYAN : Color.YELLOW;
        font.setColor(headerColor);

        font.getData().setScale(1.0f);
        glyphLayout.setText(font, title);
        // Уменьшаем шрифт, если не влезает
        if (glyphLayout.width > fieldWidth * 0.9f) {
            font.getData().setScale(0.8f);
            glyphLayout.setText(font, title);
        }

        int titleX = startX + fieldWidth / 2 - (int) glyphLayout.width / 2;
        int titleY = startY + fieldHeight + cellSize / 2;
        font.draw(batch, title, titleX, titleY);

        font.getData().setScale(1.0f);
        font.setColor(Color.WHITE);
    }

    private void drawGameOverScreen(SpriteBatch batch, String resultMessage, boolean showContinuePrompt) {
        // Полупрозрачный черный фон
        batch.begin();
        batch.setColor(0, 0, 0, 0.7f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), 0, 0, VIRTUAL_WIDTH, VIRTUAL_HEIGHT);
        batch.setColor(1, 1, 1, 1);

        // Сообщение о результате
        largeFont.setColor(Color.YELLOW);
        glyphLayout.setText(largeFont, resultMessage);
        float messageX = (VIRTUAL_WIDTH - glyphLayout.width) / 2;
        float messageY = VIRTUAL_HEIGHT / 2 + 50;
        largeFont.draw(batch, resultMessage, messageX, messageY);

        // Итоговый счет
        font.setColor(Color.CYAN);
        font.getData().setScale(1.5f);

        stringBuilder.setLength(0);
        stringBuilder.append("Final Score: ")
            .append(battleScreen.getPlayerScore())
            .append(":")
            .append(battleScreen.getOpponentScore());

        glyphLayout.setText(font, stringBuilder);
        float scoreX = (VIRTUAL_WIDTH - glyphLayout.width) / 2;
        float scoreY = VIRTUAL_HEIGHT / 2;
        font.draw(batch, stringBuilder, scoreX, scoreY);
        font.getData().setScale(1.0f);

        // Инструкция для продолжения
        if (showContinuePrompt) {
            font.setColor(Color.WHITE);
            String continueText = "Tap anywhere to continue";
            glyphLayout.setText(font, continueText);
            float continueX = (VIRTUAL_WIDTH - glyphLayout.width) / 2;
            float continueY = VIRTUAL_HEIGHT / 2 - 50;

            // Мигающий текст с использованием предрасчитанной таблицы синусов
            int sinIndex = (int) (System.currentTimeMillis() * TEXT_FLASH_SPEED) % 360;
            if (sinIndex < 0) sinIndex += 360;
            float alpha = sinTable[sinIndex] * 0.5f + 0.5f;

            tempColor.set(1, 1, 1, alpha);
            font.setColor(tempColor);
            font.draw(batch, continueText, continueX, continueY);
        }

        batch.end();
    }

    private void drawCell(SpriteBatch batch, Cell cell, int x, int y, boolean isPlayerField) {
        byte cellType = cell.getTip();

        // Увеличиваем отступ между ячейками
        int padding = cellSize / 15;
        int innerSize = cellSize - padding * 2;

        // Темный фон под ячейке (будет виден как граница)
        batch.setColor(0.05f, 0.05f, 0.15f, 1);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), x, y, cellSize, cellSize);

        // Светлый фон ячейки
        batch.setColor(0.9f, 0.9f, 0.95f, 1);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), x + padding, y + padding, innerSize, innerSize);
        batch.setColor(1, 1, 1, 1);

        // Содержимое ячейки в зависимости от типа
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
            batch.setColor(1, 1, 1, 1);
        }
    }


    private void drawOpponentRemainingShips(SpriteBatch batch) {
        // Просто рисуем статическую строку из BattleScreen
        String shipsText = battleScreen.getOpponentShipsString();

        // Позиция для отображения
        int opponentFieldStartY = battleScreen.getOpponentFieldStartY();
        int fieldCenterX = battleScreen.getOpponentFieldStartX() + battleScreen.getFieldWidth() / 2;
        float y = opponentFieldStartY - 30;

        // Используем шрифт
        BitmapFont font = this.font;

        // Рисуем текст
        font.setColor(Color.YELLOW);
        font.getData().setScale(1.2f);

        GlyphLayout layout = new GlyphLayout();
        layout.setText(font, shipsText);

        float x = fieldCenterX - layout.width / 2;
        font.draw(batch, shipsText, x, y);

        // Восстанавливаем
        font.getData().setScale(1.0f);
        font.setColor(Color.WHITE);
    }

// Вспомогательные методы:

    // Извлекает корабли из поля
    private java.util.ArrayList<com.sea.battle.lite.playing_field.Ship> extractShipsFromField(Field field) {
        java.util.ArrayList<com.sea.battle.lite.playing_field.Ship> ships =
            new java.util.ArrayList<>();
        Cell[][] matrix = field.getField_matrix();
        boolean[][] visited = new boolean[10][10];

        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                if (!visited[i][j] && matrix[i][j].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                    // Проверяем горизонтально
                    int length = 1;
                    while (j + length < 10 && matrix[i][j + length].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                        length++;
                    }

                    if (length > 1) {
                        // Горизонтальный корабль
                        com.sea.battle.lite.playing_field.Ship ship = new com.sea.battle.lite.playing_field.Ship();
                        ship.x = (byte) i;
                        ship.y = (byte) j;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = true;
                        ships.add(ship);

                        for (int k = 0; k < length; k++) {
                            visited[i][j + k] = true;
                        }
                        continue;
                    }

                    // Проверяем вертикально
                    length = 1;
                    while (i + length < 10 && matrix[i + length][j].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                        length++;
                    }

                    if (length > 1) {
                        // Вертикальный корабль
                        com.sea.battle.lite.playing_field.Ship ship = new com.sea.battle.lite.playing_field.Ship();
                        ship.x = (byte) i;
                        ship.y = (byte) j;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = false;
                        ships.add(ship);

                        for (int k = 0; k < length; k++) {
                            visited[i + k][j] = true;
                        }
                    } else if (length == 1) {
                        // Однопалубный корабль
                        com.sea.battle.lite.playing_field.Ship ship = new com.sea.battle.lite.playing_field.Ship();
                        ship.x = (byte) i;
                        ship.y = (byte) j;
                        ship.size = 1;
                        ship.orientation_horizontal = true;
                        ships.add(ship);
                        visited[i][j] = true;
                    }
                }
            }
        }

        return ships;
    }

    // Считает корабли определенного размера
    private int countShipsOfSize(java.util.ArrayList<com.sea.battle.lite.playing_field.Ship> ships, int size) {
        int count = 0;
        for (com.sea.battle.lite.playing_field.Ship ship : ships) {
            if (ship.size == size) {
                count++;
            }
        }
        return count;
    }

    // Проверяет, уничтожен ли корабль
    private boolean isShipDestroyed(com.sea.battle.lite.playing_field.Ship ship, Cell[][] matrix) {
        if (!ship.orientation_horizontal) {
            // Вертикальный корабль
            for (int i = ship.x; i < ship.x + ship.size; i++) {
                if (i >= 0 && i < 10) {
                    byte tip = matrix[i][ship.y].getTip();
                    if (tip != CELL_TYPE.OPEN_DEATH && tip != CELL_TYPE.OPEN_WOUND) {
                        return false;
                    }
                }
            }
        } else {
            // Горизонтальный корабль
            for (int i = ship.y; i < ship.y + ship.size; i++) {
                if (i >= 0 && i < 10) {
                    byte tip = matrix[ship.x][i].getTip();
                    if (tip != CELL_TYPE.OPEN_DEATH && tip != CELL_TYPE.OPEN_WOUND) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void drawSelection(SpriteBatch batch, int selectedRow, int selectedCol) {
        int padding = cellSize / 15;
        int innerSize = cellSize - padding * 2;

        // Используем кешированные позиции для лучшей производительности
        int selectedX = cellPositionsCacheX[selectedRow][selectedCol];
        int selectedY = cellPositionsCacheY[selectedRow][selectedCol];

        batch.setColor(1, 1, 1, 0.25f);

        // Горизонтальная линия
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

        // Вертикальная линия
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

        // Выделение выбранной ячейки
        batch.setColor(0.8f, 0.9f, 1f, 0.4f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE), selectedX + padding, selectedY + padding, innerSize, innerSize);

        batch.setColor(1, 1, 1, 1);

        // Рисуем крестик на выбранной ячейке
        batch.setColor(1, 0, 0, 0.9f);
        int crossSize = innerSize * 6 / 10;
        int crossX = selectedX + padding + (innerSize - crossSize) / 2;
        int crossY = selectedY + padding + (innerSize - crossSize) / 2;
        batch.draw(assetManager.getTexture(AssetManager.SHIP_CELL), crossX, crossY, crossSize, crossSize);
        batch.setColor(1, 1, 1, 1);
    }

    private void drawGrid(int startX, int startY) {
        int gridLineWidth = Math.max(2, cellSize / 30);

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0.3f, 0.3f, 0.5f, 1);

        // Вертикальные линии
        for (int col = 0; col <= 10; col++) {
            int x = startX + col * cellSize;
            shapeRenderer.rect(x - gridLineWidth/2, startY, gridLineWidth, fieldHeight);
        }

        // Горизонтальные линии
        for (int row = 0; row <= 10; row++) {
            int y = startY + row * cellSize;
            shapeRenderer.rect(startX, y - gridLineWidth/2, fieldWidth, gridLineWidth);
        }

        shapeRenderer.end();
    }

    private void drawVictoryAnimations(SpriteBatch batch) {
        int pause = battleScreen.getPause();
        if (pause > 0) {
            // Уменьшаем паузу для анимации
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

            batch.setColor(1, 1, 1, 1);
        }
    }

    private void drawUI(SpriteBatch batch, int km, int kop, boolean playerTurn, boolean aiIsThinking, boolean gameFinished) {
        if (!gameFinished && (aiIsThinking || !playerTurn)) {
            // Индикация что ход противника/AI
            font.setColor(1, 0.5f, 0, 0.7f);
            font.getData().setScale(0.9f);

            String opponentText = "";
            glyphLayout.setText(font, opponentText);
            int textX = VIRTUAL_WIDTH / 2 - (int)glyphLayout.width / 2;
            int textY = playerFieldStartY - 15;

            font.draw(batch, opponentText, textX, textY);
            font.getData().setScale(1.0f);
        }
    }

    public void dispose() {
        // Освобождаем ShapeRenderer
        if (shapeRenderer != null) {
            shapeRenderer.dispose();
        }
    }
}
