package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.AssetManager;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.MainMenuScreen;
import com.sea.battle.lite.ShipPlacementScreen;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.Button;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;

public class BattleScreen implements Screen {
    private final MainGame game;
    private Game_match game_match;
    private SpriteBatch batch;
    // СТАТИСТИЧЕСКИЕ поля для глобального счета
    private static int playerScore = 0;
    private static int opponentScore = 0;
    // Статистика игры
    private GameStatistics stats;
    private AdvancedAI advancedAI = new AdvancedAI();
    private boolean playerTurn = true;
    // Обработчик ввода
    private BattleInputProcessor inputProcessor;
    // Для адаптивного отображения
    private OrthographicCamera camera;
    private Viewport viewport;
    // Базовые размеры виртуального экрана
    private static final int VIRTUAL_WIDTH = 480;
    private static final int VIRTUAL_HEIGHT = 1000;
    // Размеры полей и ячеек
    private int cellSize;
    private int fieldWidth;
    private int fieldHeight;
    private int playerFieldStartX, playerFieldStartY;
    private int opponentFieldStartX, opponentFieldStartY;
    private int centerX;
    // Кнопка возврата в меню
    private Button backButton;
    // Для анимации атаки противника
    private int lastOpponentAttackRow = -1;
    private int lastOpponentAttackCol = -1;
    private float opponentAttackTimer = 0;
    private boolean showOpponentAttack = false;
    // Флаги для оптимизации
    private boolean needsProcessLogic = false;
    private boolean aiIsThinking = false;
    private float aiThinkingDelay = 0.2f;
    private float aiThinkingTimer = 0;
    // Флаги состояния игры
    private boolean gameFinished = false;
    private String gameResultMessage = "";
    private boolean showContinuePrompt = false;
    private boolean showStatistics = false;
    private float gameOverTimer = 0;
    private static final float GAME_OVER_DELAY = 1.5f;
    private static final float CONTINUE_PROMPT_DELAY = 0.5f;
    // Флаги для звуков
    private boolean victorySoundPlayed = false;
    private boolean defeatSoundPlayed = false;
    // Рендерер
    private BattleRenderer renderer;
    // AssetManager
    private AssetManager assetManager;
    // Переменная для паузы
    private int pause = 0;
    // Пулы для оптимизации (reuse объектов)
    private ArrayList<int[]> tempShipCellsPool = new ArrayList<>();
    // Шрифты для статистики
    private BitmapFont statsFont;
    private BitmapFont statsTitleFont;
    private GlyphLayout statsLayout;

    private String opponentShipsString = "4:1 | 3:2 | 2:3 | 1:4";

    // Конструктор
    public BattleScreen(MainGame game) {
        this.game = game;
        this.assetManager = AssetManager.getInstance();
        this.stats = new GameStatistics();
    }

    @Override
    public void show() {
        SoundManager.stopBackgroundMusic();
        System.out.println("BattleScreen.show() called");
        // Сброс статистики для новой игры
        stats.reset();
        // Проверяем наличие сохраненной расстановки
        if (ShipPlacementScreen.hasSavedPlacement()) {
            System.out.println("Using saved placement from ShipPlacementScreen: " +
                ShipPlacementScreen.lastPlacement.size() + " ships");
        } else {
            System.out.println("No saved placement found, using auto arrangement");
        }
        System.out.println("Current score: " + playerScore + ":" + opponentScore);
        // Сбрасываем флаги звуков
        victorySoundPlayed = false;
        defeatSoundPlayed = false;
        pause = 0;
        // Настройка камеры и viewport
        camera = new OrthographicCamera();
        viewport = new FitViewport(VIRTUAL_WIDTH, VIRTUAL_HEIGHT, camera);
        int screenWidth = Gdx.graphics.getWidth();
        int screenHeight = Gdx.graphics.getHeight();
        viewport.update(screenWidth, screenHeight, true);
        camera.position.set(VIRTUAL_WIDTH / 2, VIRTUAL_HEIGHT / 2, 0);
        camera.update();
        // Инициализация игры
        batch = game.getBatch();
        game_match = new Game_match();
        // Инициализация шрифтов статистики
        initStatsFonts();
        // Установка расстановки кораблей
        setupPlayerShips();
        // Инициализация статистики кораблей
        stats.initializeShips(game_match.getPlayerField(), game_match.getOpponentField());
        // Противник всегда использует авторасстановку
        game_match.getOpponentField().auto_ras();
        // Вычисляем размеры элементов
        calculateSizes();
        // Создаем кнопку возврата
        backButton = new Button(
            VIRTUAL_WIDTH - 90 - 5,
            VIRTUAL_HEIGHT - 35 - 5,
            90,
            35,
            "MENU"
        );
        // Инициализация обработчика ввода
        inputProcessor = new BattleInputProcessor(this);
        Gdx.input.setInputProcessor(inputProcessor);
        // Инициализация рендерера
        renderer = new BattleRenderer(this, game);
        renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
            playerFieldStartX, playerFieldStartY,
            opponentFieldStartX, opponentFieldStartY,
            centerX);
        // Инициализируем флаги
        needsProcessLogic = false;
        aiIsThinking = false;
        gameFinished = false;
        showContinuePrompt = false;
        showStatistics = false;
        gameOverTimer = 0;
        pause = 0;
        playerTurn = true;
        inputProcessor.updateSelection(-1, -1, false);
        aiIsThinking = false;
        advancedAI.reset();
        System.out.println("BattleScreen initialization complete");
    }

    private void initStatsFonts() {
        statsFont = assetManager.getFont("normal");
        statsTitleFont = assetManager.getFont("large");
        statsLayout = new GlyphLayout();
        if (statsFont == null) {
            statsFont = new BitmapFont();
            statsFont.getData().setScale(1.0f);
        }
        if (statsTitleFont == null) {
            statsTitleFont = new BitmapFont();
            statsTitleFont.getData().setScale(1.5f);
        }
    }

    // Новый метод для установки кораблей игрока
    private void setupPlayerShips() {
        System.out.println("Setting up player ships...");
        // Очищаем поле игрока
        game_match.getPlayerField().clear_field();
        // Проверяем наличие сохраненной расстановки
        if (ShipPlacementScreen.hasSavedPlacement()) {
            ArrayList<Ship> savedShips = ShipPlacementScreen.lastPlacement;
            System.out.println("Found saved placement with " + savedShips.size() + " ships");
            // Используем setCustomShips с исправленной логикой
            game_match.getPlayerField().setCustomShips(savedShips);
            // Проверяем, что корабли действительно добавлены
            System.out.println("Player field ship count: " + game_match.getPlayerField().getShipCount());
            // Обновляем состояние поля
            game_match.getPlayerField().search_dead_ships();
            game_match.getPlayerField().auto_completion_the_card();
            // Выводим отладочную информацию
            game_match.getPlayerField().printField();
        } else {
            // Если нет сохраненной расстановки, используем авторасстановку
            System.out.println("No saved placement found, using auto arrangement");
            game_match.getPlayerField().auto_ras();
        }
    }

    // ============== ГЕТТЕРЫ ==============
    public int getPlayerScore() {
        return playerScore;
    }

    public int getOpponentScore() {
        return opponentScore;
    }

    public int getPause() {
        return pause;
    }

    public boolean isGameFinished() {
        return gameFinished;
    }

    public boolean isAiThinking() {
        return aiIsThinking;
    }

    public boolean isPlayerTurn() {
        return playerTurn && !gameFinished;
    }

    public Viewport getViewport() {
        return viewport;
    }

    public Button getBackButton() {
        return backButton;
    }

    public BattleInputProcessor getInputProcessor() {
        return inputProcessor;
    }

    public Game_match getGameMatch() {
        return game_match;
    }

    public GameStatistics getStats() {
        return stats;
    }

    public void returnToMenu() {
        SoundManager.playButtonClick();
        game.setScreenWithTransition(new MainMenuScreen(game));
    }

    public boolean isTouchInOpponentField(float touchX, float touchY) {
        return touchX >= opponentFieldStartX && touchX <= opponentFieldStartX + fieldWidth &&
            touchY >= opponentFieldStartY && touchY <= opponentFieldStartY + fieldHeight;
    }

    public int[] getCellFromTouch(float touchX, float touchY) {
        int col = (int) ((touchX - opponentFieldStartX) / cellSize);
        int row = 9 - (int) ((touchY - opponentFieldStartY) / cellSize);
        col = Math.max(0, Math.min(9, col));
        row = Math.max(0, Math.min(9, row));
        return new int[]{col, row};
    }

    // ============== ОСНОВНЫЕ МЕТОДЫ ==============
    private void calculateSizes() {
        // Размеры виртуального экрана
        int virtualWidth = VIRTUAL_WIDTH;
        int virtualHeight = VIRTUAL_HEIGHT;

        // Отступы - увеличиваем нижний отступ, чтобы опустить поля
        int topMargin = 30; // Уменьшаем верхний отступ
        int bottomMargin = 0; // Увеличиваем нижний отступ для большего пространства снизу
        int sideMargin = 20;

        // Доступная высота для обоих полей с учетом новых отступов
        int availableHeight = virtualHeight - topMargin - bottomMargin;

        // Высота одного поля (увеличиваем долю для больших полей)
        int fieldHeightPerField = (int)(availableHeight * 0.48f); // Оставляем пространство между полями

        // Доступная ширина для полей
        int availableWidth = virtualWidth - (sideMargin * 2);

        // Определяем размер ячейки на основе доступного пространства
        // Увеличиваем максимальную высоту поля
        int maxFieldHeight = (int)(fieldHeightPerField * 0.95f);
        int maxFieldWidth = (int)(availableWidth * 0.95f);

        // Размер ячейки определяем по наименьшему измерению
        int cellSizeByHeight = maxFieldHeight / 10;
        int cellSizeByWidth = maxFieldWidth / 10;
        cellSize = Math.min(cellSizeByHeight, cellSizeByWidth);

        // УВЕЛИЧИВАЕМ размер ячейки в 1.5 раза для большего размера полей
        cellSize = (int)(cellSize * 1.5f);

        // Ограничиваем максимальный размер ячейки
        cellSize = Math.max(30, Math.min(45, cellSize)); // 30-45 пикселей для крупных полей

        fieldWidth = cellSize * 10;
        fieldHeight = fieldWidth; // Поле квадратное

        // Центрируем поля по горизонтали
        int fieldCenterX = virtualWidth / 2;

        // РАСПОЛОЖЕНИЕ ПОЛЕЙ - оба поля ниже, ближе к центру/низу экрана
        // Поле игрока (ВЕРХНЕЕ поле) - опускаем ниже
        playerFieldStartX = fieldCenterX - fieldWidth / 2;
        playerFieldStartY = virtualHeight - topMargin - fieldHeight - 40; // Опускаем на 40 пикселей

        // Поле противника (НИЖНЕЕ поле) - опускаем еще ниже
        opponentFieldStartX = fieldCenterX - fieldWidth / 2;
        opponentFieldStartY = bottomMargin + 70; // Поднимаем немного от самого низа

        // Центр для других элементов
        centerX = virtualWidth / 2;

        // Рассчитываем пространство между полями
        int spaceBetweenFields = playerFieldStartY - (opponentFieldStartY + fieldHeight);

        // Если поля слишком близко, корректируем
        if (spaceBetweenFields < 80) {
            // Уменьшаем немного размер полей чтобы было место для надписи
            cellSize = (int)(cellSize * 0.9f);
            fieldWidth = cellSize * 10;
            fieldHeight = fieldWidth;

            playerFieldStartX = fieldCenterX - fieldWidth / 2;
            playerFieldStartY = virtualHeight - topMargin - fieldHeight - 40;
            opponentFieldStartX = fieldCenterX - fieldWidth / 2;
            opponentFieldStartY = bottomMargin + 70;
        }

        // Обновляем рендерер
        if (renderer != null) {
            renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
                playerFieldStartX, playerFieldStartY,
                opponentFieldStartX, opponentFieldStartY,
                centerX);
        }

        System.out.println("Field sizes calculated (LOWER LARGER layout):");
        System.out.println("Cell size: " + cellSize + " (increased 1.5x)");
        System.out.println("Field size: " + fieldWidth + "x" + fieldHeight);
        System.out.println("Player field (TOP) at: " + playerFieldStartX + "," + playerFieldStartY);
        System.out.println("Opponent field (BOTTOM) at: " + opponentFieldStartX + "," + opponentFieldStartY);
        System.out.println("Vertical space between fields: " + (playerFieldStartY - (opponentFieldStartY + fieldHeight)));
    }

    @Override
    public void render(float delta) {
        //System.out.println(ShipPlacementScreen.lastPlacement.);

        Gdx.gl.glClearColor(0.1f, 0.1f, 0.2f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        viewport.apply();
        camera.update();
        // Обновляем таймер атаки противника
        if (showOpponentAttack) {
            opponentAttackTimer -= Gdx.graphics.getDeltaTime();
            if (opponentAttackTimer <= 0) {
                showOpponentAttack = false;
            }
        }
        // Обновляем таймер завершения игры
        if (gameFinished) {
            gameOverTimer += delta;
            if (gameOverTimer >= GAME_OVER_DELAY && !showContinuePrompt) {
                showContinuePrompt = true;
            }
        }
        // Обработка задержки хода ИИ
        if (aiIsThinking && !gameFinished) {
            aiThinkingTimer -= delta;
            if (aiThinkingTimer <= 0) {
                aiIsThinking = false;
                needsProcessLogic = true;
            }
        }
        if (!showStatistics) {
            // Отрисовка основной игры
            renderer.render(batch, game_match.getPlayerField(), game_match.getOpponentField(),
                playerScore, opponentScore, playerTurn, aiIsThinking,
                gameFinished, gameResultMessage, showContinuePrompt);
            // Вызываем логику ТОЛЬКО когда нужно и если игра не завершена
            if (needsProcessLogic && !gameFinished) {
                processGameLogic();
                needsProcessLogic = false;
            }
        } else {
            // Отрисовка статистики
            renderStatistics();
        }
    }

    private void renderStatistics() {
        batch.begin();
        // Полупрозрачный черный фон
        batch.setColor(0, 0, 0, 0.85f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE),
            0, 0, VIRTUAL_WIDTH, VIRTUAL_HEIGHT);
        batch.setColor(1, 1, 1, 1);
        // Заголовок статистики
        statsTitleFont.setColor(Color.YELLOW);
        statsTitleFont.getData().setScale(2.0f);
        statsLayout.setText(statsTitleFont, "BATTLE STATISTICS");
        float titleX = (VIRTUAL_WIDTH - statsLayout.width) / 2;
        float titleY = VIRTUAL_HEIGHT - 40;
        statsTitleFont.draw(batch, "BATTLE STATISTICS", titleX, titleY);
        // Результат
        statsFont.setColor(gameResultMessage.contains("WIN") ? Color.GREEN : Color.RED);
        statsFont.getData().setScale(1.8f);
        statsLayout.setText(statsFont, gameResultMessage);
        float resultX = (VIRTUAL_WIDTH - statsLayout.width) / 2;
        float resultY = titleY - 50;
        statsFont.draw(batch, gameResultMessage, resultX, resultY);
        // Общий счет
        statsFont.setColor(Color.CYAN);
        statsFont.getData().setScale(1.5f);
        String scoreText = "SCORE: " + playerScore + " : " + opponentScore;
        statsLayout.setText(statsFont, scoreText);
        float scoreX = (VIRTUAL_WIDTH - statsLayout.width) / 2;
        float scoreY = resultY - 40;
        statsFont.draw(batch, scoreText, scoreX, scoreY);
        // Разделитель
        float lineY = scoreY - 20;
        statsFont.setColor(Color.WHITE);
        statsFont.getData().setScale(1.0f);
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE),
            50, lineY, VIRTUAL_WIDTH - 100, 2);
        // Статистика игрока
        float playerY = lineY - 30;
        renderPlayerStatistics(batch, playerY);
        // Разделитель
        lineY = playerY - stats.getPlayerRowsCount() * 25 - 20;
        batch.draw(assetManager.getTexture(AssetManager.OPEN_FREE),
            50, lineY, VIRTUAL_WIDTH - 100, 2);
        // Статистика противника
        float opponentY = lineY - 30;
        renderOpponentStatistics(batch, opponentY);



        // Инструкция для продолжения
        float continueY = opponentY - stats.getOpponentRowsCount() * 25 - 30;
        statsFont.setColor(Color.LIGHT_GRAY);
        statsFont.getData().setScale(1.2f);
        String continueText = "Tap to continue";
        statsLayout.setText(statsFont, continueText);
        float continueX = (VIRTUAL_WIDTH - statsLayout.width) / 2;
        // Мигающий текст
        float alpha = (float) (Math.sin(System.currentTimeMillis() * 0.005) * 0.5 + 0.5);
        statsFont.setColor(1, 1, 1, alpha);
        statsFont.draw(batch, continueText, continueX, continueY);
        batch.end();
    }

    public String getOpponentShipsString() {
        return opponentShipsString;
    }

    private void renderPlayerStatistics(SpriteBatch batch, float startY) {
        statsFont.setColor(Color.CYAN);
        statsFont.getData().setScale(1.3f);
        statsLayout.setText(statsFont, "PLAYER STATISTICS");
        float headerX = 50;
        statsFont.draw(batch, "PLAYER STATISTICS", headerX, startY);
        statsFont.setColor(Color.WHITE);
        statsFont.getData().setScale(1.0f);
        float y = startY - 25;
        // Основная статистика
        statsFont.draw(batch, "Shots fired: " + stats.getPlayerShots(), 50, y);
        y -= 20;
        statsFont.draw(batch, "Hits: " + stats.getPlayerHits(), 50, y);
        y -= 20;
        statsFont.draw(batch, "Misses: " + stats.getPlayerMisses(), 50, y);
        y -= 20;
        // Точность
        float accuracy = stats.getPlayerAccuracy();
        Color accuracyColor = getAccuracyColor(accuracy);
        statsFont.setColor(accuracyColor);
        statsFont.draw(batch, String.format("Accuracy: %.1f%%", accuracy * 100), 50, y);
        y -= 20;
        // Подбитые клетки
        statsFont.setColor(Color.WHITE);
        statsFont.draw(batch, "Cells hit: " + stats.getPlayerCellsHit() + "/50", 50, y);
        y -= 20;
        // Разделитель для кораблей
        y -= 10;
        statsFont.setColor(Color.LIGHT_GRAY);
        statsFont.draw(batch, "Destroyed ships:", 50, y);
        y -= 20;
        // Статистика по типам кораблей
        int[] playerShipStats = stats.getPlayerShipStats();
        String[] shipTypes = {"Battleship (4)", "Cruiser (3)", "Destroyer (2)", "Boat (1)"};
        statsFont.setColor(Color.WHITE);
        for (int i = 0; i < 4; i++) {
            int total = (i == 0 ? 1 : (i == 1 ? 2 : (i == 2 ? 3 : 4)));
            statsFont.draw(batch, String.format("%s: %d/%d",
                shipTypes[i], playerShipStats[i], total), 70, y);
            y -= 20;
        }
    }

    private void renderOpponentStatistics(SpriteBatch batch, float startY) {
        statsFont.setColor(Color.RED);
        statsFont.getData().setScale(1.3f);
        statsLayout.setText(statsFont, "OPPONENT STATISTICS");
        float headerX = 50;
        statsFont.draw(batch, "OPPONENT STATISTICS", headerX, startY);
        statsFont.setColor(Color.WHITE);
        statsFont.getData().setScale(1.0f);
        float y = startY - 25;
        // Основная статистика
        statsFont.draw(batch, "Shots fired: " + stats.getOpponentShots(), 50, y);
        y -= 20;
        statsFont.draw(batch, "Hits: " + stats.getOpponentHits(), 50, y);
        y -= 20;
        statsFont.draw(batch, "Misses: " + stats.getOpponentMisses(), 50, y);
        y -= 20;
        // Точность
        float accuracy = stats.getOpponentAccuracy();
        Color accuracyColor = getAccuracyColor(accuracy);
        statsFont.setColor(accuracyColor);
        statsFont.draw(batch, String.format("Accuracy: %.1f%%", accuracy * 100), 50, y);
        y -= 20;
        // Подбитые клетки
        statsFont.setColor(Color.WHITE);
        statsFont.draw(batch, "Cells hit: " + stats.getOpponentCellsHit() + "/50", 50, y);
        y -= 20;
        // Разделитель для кораблей
        y -= 10;
        statsFont.setColor(Color.LIGHT_GRAY);
        statsFont.draw(batch, "Destroyed ships:", 50, y);
        y -= 20;
        // Статистика по типам кораблей
        int[] opponentShipStats = stats.getOpponentShipStats();
        String[] shipTypes = {"Battleship (4)", "Cruiser (3)", "Destroyer (2)", "Boat (1)"};
        statsFont.setColor(Color.WHITE);
        for (int i = 0; i < 4; i++) {
            int total = (i == 0 ? 1 : (i == 1 ? 2 : (i == 2 ? 3 : 4)));
            statsFont.draw(batch, String.format("%s: %d/%d",
                shipTypes[i], opponentShipStats[i], total), 70, y);
            y -= 20;
        }
    }

    // Метод для пересчета оставшихся кораблей противника
    private void recalculateOpponentShips() {
        // Получаем поле противника
        Field opponentField = game_match.getOpponentField();

        if (opponentField == null) {
            opponentShipsString = "4:1|3:2|2:3|1:4";
            return;
        }

        // Получаем ВСЕ корабли противника из поля
        ArrayList<Ship> allShips = opponentField.getShips();

        // Считаем корабли по размерам
        int total4 = 0, total3 = 0, total2 = 0, total1 = 0;
        int destroyed4 = 0, destroyed3 = 0, destroyed2 = 0, destroyed1 = 0;

        for (Ship ship : allShips) {
            boolean isDestroyed = true;

            // Проверяем, уничтожен ли корабль
            Cell[][] matrix = opponentField.getField_matrix();
            if (!ship.orientation_horizontal) {
                // Вертикальный корабль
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
                // Горизонтальный корабль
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

            // Учет корабля по размеру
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

        // Если корабли не были загружены (авторасстановка), используем стандартные значения
        if (total4 == 0 && total3 == 0 && total2 == 0 && total1 == 0) {
            total4 = 1;
            total3 = 2;
            total2 = 3;
            total1 = 4;
        }

        // Вычисляем оставшиеся
        int remaining4 = Math.max(0, total4 - destroyed4);
        int remaining3 = Math.max(0, total3 - destroyed3);
        int remaining2 = Math.max(0, total2 - destroyed2);
        int remaining1 = Math.max(0, total1 - destroyed1);

        // Форматируем строку
        opponentShipsString = String.format("4:%d | 3:%d | 2:%d | 1:%d",
            remaining4, remaining3, remaining2, remaining1);

        System.out.println("Обновлена строка кораблей: " + opponentShipsString +
            " (уничтожено: 4:" + destroyed4 + " 3:" + destroyed3 + " 2:" + destroyed2 + " 1:" + destroyed1 + ")");
    }

    private Color getAccuracyColor(float accuracy) {
        if (accuracy >= 0.6f) return Color.GREEN;
        if (accuracy >= 0.4f) return Color.YELLOW;
        return Color.RED;
    }

    private void processGameLogic() {
        boolean attackSuccess = false;
        int attempts = 0;
        Coordinates aiTarget = null;
        do {
            aiTarget = advancedAI.makeMove(game_match.getPlayerField().getField_matrix());
            if (aiTarget != null) {
                int opponentRow = aiTarget.getX();
                int opponentCol = aiTarget.getY();
                Cell originalCell = game_match.getPlayerField().getCellmatrix(opponentRow, opponentCol);
                if (originalCell.getTip() != CELL_TYPE.UNOPENED &&
                    originalCell.getTip() != CELL_TYPE.UNOPENED_OCCUPIED) {
                    attempts++;
                    continue;
                }
                boolean wasShip = (originalCell.getTip() == CELL_TYPE.UNOPENED_OCCUPIED);
                attackSuccess = game_match.getPlayerField().take_attac(opponentRow, opponentCol);
                if (attackSuccess) {
                    game_match.getPlayerField().search_dead_ships();
                    game_match.getPlayerField().auto_completion_the_card();
                    Cell updatedCell = game_match.getPlayerField().getCellmatrix(opponentRow, opponentCol);
                    byte resultType = updatedCell.getTip();
                    // Обновляем статистику для AI
                    boolean wasHit = (resultType == CELL_TYPE.OPEN_WOUND || resultType == CELL_TYPE.OPEN_DEATH);
                    stats.recordOpponentShot(wasHit);
                    // Обновляем статистику уничтоженных кораблей
                    if (resultType == CELL_TYPE.OPEN_DEATH) {
                        stats.updateOpponentShipsDestroyed(game_match.getPlayerField());
                    }
                    int particleX = playerFieldStartX + opponentCol * cellSize + cellSize / 2;
                    int particleY = playerFieldStartY + (9 - opponentRow) * cellSize + cellSize / 2;
                    // === ЗВУКИ ИИ ===
                    if (resultType == CELL_TYPE.OPEN_FREE) {
                        SoundManager.playWaterHit(); // промах ИИ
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
            int particleX, particleY;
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
            if (!containsCell(output, row, startCol)) {
                output.add(new int[]{row, startCol});
            }
            row++;
        }
        row = startRow - 1;
        while (row >= 0 && (matrix[row][startCol].getTip() == CELL_TYPE.OPEN_DEATH ||
            matrix[row][startCol].getTip() == CELL_TYPE.OPEN_WOUND)) {
            if (!containsCell(output, row, startCol)) {
                output.add(new int[]{row, startCol});
            }
            row--;
        }
    }

    private boolean containsCell(ArrayList<int[]> cells, int row, int col) {
        for (int[] cell : cells) {
            if (cell[0] == row && cell[1] == col) {
                return true;
            }
        }
        return false;
    }

    public void performPlayerAttack(int row, int col) {
        if (gameFinished) {
            if (showContinuePrompt && !showStatistics) {
                // Показываем статистику при первом тапе после завершения
                showStatistics = true;
                return;
            } else if (showStatistics) {
                // Возвращаем в меню при втором тапе
                handleContinueClick();
                return;
            }
        }
        if (row >= 0 && col >= 0 && playerTurn && !aiIsThinking && !gameFinished) {
            // Сохраняем исходный тип ДО атаки (для проверки, был ли корабль)
            Cell targetCell = game_match.getOpponentField().getCellmatrix(row, col);
            if (targetCell.getTip() != CELL_TYPE.UNOPENED &&
                targetCell.getTip() != CELL_TYPE.UNOPENED_OCCUPIED) {
                return; // уже атакована
            }
            // Выполняем атаку
            boolean attackSuccess = game_match.getOpponentField().take_attac(row, col);
            if (!attackSuccess) return;
            // Обновляем поле после атаки
            game_match.getOpponentField().search_dead_ships();
            game_match.getOpponentField().auto_completion_the_card();
            // Получаем обновлённую клетку
            Cell updatedCell = game_match.getOpponentField().getCellmatrix(row, col);
            byte resultType = updatedCell.getTip();
            // Обновляем статистику для игрока
            boolean wasHit = (resultType == CELL_TYPE.OPEN_WOUND || resultType == CELL_TYPE.OPEN_DEATH);
            stats.recordPlayerShot(wasHit);
            // Обновляем статистику уничтоженных кораблей
            if (resultType == CELL_TYPE.OPEN_DEATH) {
                stats.updatePlayerShipsDestroyed(game_match.getOpponentField());
            }
            // Координаты частиц
            int particleX = opponentFieldStartX + col * cellSize + cellSize / 2;
            int particleY = opponentFieldStartY + (9 - row) * cellSize + cellSize / 2;
            // === ВОСПРОИЗВОДИМ ЗВУКИ НА ОСНОВЕ ОБНОВЛЁННОГО ТИПА ===
            if (resultType == CELL_TYPE.OPEN_FREE) {
                // Промах
                SoundManager.playWaterHit();
                game_match.getMainParticles().addWaterParticles(particleX, particleY, 17);
                playerTurn = false;
                aiIsThinking = true;
                aiThinkingTimer = aiThinkingDelay;
            } else if (resultType == CELL_TYPE.OPEN_WOUND) {
                // Ранение
                SoundManager.playShipHit();
                game_match.getMainParticles().addFireParticles(particleX, particleY, 29);
                playerTurn = true; // продолжаем ход
            } else if (resultType == CELL_TYPE.OPEN_DEATH) {
                // Убийство
                SoundManager.playShipDestroy();
                game_match.getMainParticles().addFireParticles(particleX, particleY, 46);
                addExplosionFromShipCells(row, col, game_match.getOpponentField());
                playerTurn = true; // продолжаем ход
                recalculateOpponentShips();
            }
            checkGameEnd();
            inputProcessor.updateSelection(-1, -1, false);
        }
    }

    private void handleContinueClick() {
        SoundManager.playButtonClick();
        restart();
        game.setScreen(new ShipPlacementScreen(game, true));
    }

    private void checkGameEnd() {
        if (gameFinished) return;
        game_match.getPlayerField().search_dead_ships();
        game_match.getOpponentField().search_dead_ships();
        game_match.getPlayerField().auto_completion_the_card();
        game_match.getOpponentField().auto_completion_the_card();
        boolean opponentLost = game_match.getOpponentField().isFailure();
        boolean playerLost = game_match.getPlayerField().isFailure();
        if ((opponentLost || playerLost) && !gameFinished) {
            if (opponentLost) {
                playerScore++;
                gameResultMessage = "YOU WIN!";
                stats.setPlayerWon(true);
            } else if (playerLost) {
                opponentScore++;
                gameResultMessage = "YOU LOSE!";
                stats.setPlayerWon(false);
            }
            // Обновляем финальную статистику
            stats.updateFinalStats(game_match.getPlayerField(), game_match.getOpponentField());
            gameFinished = true;
            gameOverTimer = 0;
            showContinuePrompt = false;
            showStatistics = false;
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

    public void restart() {
        System.out.println("=== RESTARTING GAME ===");
        System.out.println("Score before restart: " + playerScore + ":" + opponentScore);
        victorySoundPlayed = false;
        defeatSoundPlayed = false;
        game_match.getOpponentField().clear_field();
        game_match.getOpponentField().auto_ras();
        game_match.getPlayerField().clear_field();
        // Сброс статистики
        stats.reset();
        // При рестарте используем сохраненную расстановку если она есть
        setupPlayerShips();
        // Инициализация статистики кораблей
        stats.initializeShips(game_match.getPlayerField(), game_match.getOpponentField());
        gameFinished = false;
        gameResultMessage = "";
        showContinuePrompt = false;
        showStatistics = false;
        gameOverTimer = 0;
        pause = 0;
        playerTurn = true;
        inputProcessor.updateSelection(-1, -1, false);
        aiIsThinking = false;
        needsProcessLogic = false;
        advancedAI.reset();
        System.out.println("=== GAME RESTARTED ===");
    }

    public static void resetScores() {
        playerScore = 0;
        opponentScore = 0;
        System.out.println("Scores reset to 0:0");
    }

    public static String getScoreString() {
        return playerScore + ":" + opponentScore;
    }

    @Override
    public void resize(int width, int height) {
        System.out.println("BattleScreen.resize(" + width + ", " + height + ")");
        viewport.update(width, height, true);
        camera.position.set(VIRTUAL_WIDTH / 2, VIRTUAL_HEIGHT / 2, 0);
        camera.update();
        calculateSizes();
        if (renderer != null) {
            renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
                playerFieldStartX, playerFieldStartY,
                opponentFieldStartX, opponentFieldStartY,
                centerX);
        }
    }

    @Override
    public void pause() {
        System.out.println("BattleScreen.pause()");
    }

    @Override
    public void resume() {
        System.out.println("BattleScreen.resume()");
        int screenWidth = Gdx.graphics.getWidth();
        int screenHeight = Gdx.graphics.getHeight();
        viewport.update(screenWidth, screenHeight, true);
        camera.position.set(VIRTUAL_WIDTH / 2, VIRTUAL_HEIGHT / 2, 0);
        camera.update();
        calculateSizes();
        if (renderer != null) {
            renderer.setFieldPositions(cellSize, fieldWidth, fieldHeight,
                playerFieldStartX, playerFieldStartY,
                opponentFieldStartX, opponentFieldStartY,
                centerX);
        }
    }

    public void decrementPause() {
        if (pause > 0) {
            pause--;
        }
    }

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void dispose() {
        System.out.println("BattleScreen.dispose()");
        if (renderer != null) renderer.dispose();
        tempShipCellsPool.clear();
    }

    // ============== ДОПОЛНИТЕЛЬНЫЕ ГЕТТЕРЫ ДЛЯ РЕНДЕРЕРА ==============
    public int getCellSize() {
        return cellSize;
    }

    public int getFieldWidth() {
        return fieldWidth;
    }

    public int getFieldHeight() {
        return fieldHeight;
    }

    public int getPlayerFieldStartX() {
        return playerFieldStartX;
    }

    public int getPlayerFieldStartY() {
        return playerFieldStartY;
    }

    public int getOpponentFieldStartX() {
        return opponentFieldStartX;
    }

    public int getOpponentFieldStartY() {
        return opponentFieldStartY;
    }
}
