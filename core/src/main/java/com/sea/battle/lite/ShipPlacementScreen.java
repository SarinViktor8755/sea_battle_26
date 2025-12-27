package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.battleScreen.BattleScreen;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;

public class ShipPlacementScreen implements Screen {

    private final MainGame game;
    private Viewport viewport;
    private BitmapFont font;
    private BitmapFont titleFont;
    private GlyphLayout layout;
    private ShapeRenderer shapeRenderer;

    // Текстуры из AssetManager
    private Texture waterTexture;
    private Texture shipCellTexture;
    private Texture openFreeTexture;

    // Кнопки
    private SimpleButton backButton;
    private SimpleButton startBattleButton;
    private SimpleButton autoArrangeButton;

    // Поле для расстановки
    private Field placementField;
    private ArrayList<Ship> placedShips;
    private int cellSize = 40;
    private int fieldStartX, fieldStartY, fieldWidth, fieldHeight;

    // Перетаскивание кораблей
    private Ship selectedShip = null;
    private boolean isDragging = false;
    private int dragStartX, dragStartY;
    private float dragOffsetX, dragOffsetY;
    private Vector3 touchPos = new Vector3();
    private Vector3 dragStartWorldPos = new Vector3();

    // Для распознавания коротких кликов (поворот)
    private long touchDownTime = 0;
    private final long CLICK_THRESHOLD = 200;

    // Сообщение статуса
    private String statusMessage = "Place your ships";
    private boolean allShipsPlaced = false;
    private boolean validPlacement = true;
    private String placementError = "";

    // Временные координаты для предпросмотра перетаскивания
    private int previewX = -1;
    private int previewY = -1;
    private boolean previewValid = true;

    // СТАТИЧЕСКАЯ переменная для сохранения последней расстановки
    public static ArrayList<Ship> lastPlacement = null;

    // Флаг для восстановления расстановки
    private boolean shouldRestorePlacement = false;

    // Оптимизация: статические цвета для переиспользования
    private static final Color BUTTON_PRESSED_COLOR = new Color(0.1f, 0.1f, 0.3f, 0.95f);
    private static final Color BUTTON_NORMAL_COLOR = new Color(0.2f, 0.2f, 0.4f, 0.95f);
    private static final Color BUTTON_BORDER_PRESSED = Color.GREEN;
    private static final Color BUTTON_BORDER_NORMAL = Color.CYAN;
    private static final Color FIELD_BG_COLOR = new Color(0.05f, 0.05f, 0.15f, 0.9f);
    private static final Color GRID_COLOR = new Color(0.4f, 0.4f, 0.6f, 1);
    private int grabbedCellIndex = 0;

    // Конструктор с флагом восстановления расстановки
    public ShipPlacementScreen(MainGame game) {
        this(game, true);
    }

    public ShipPlacementScreen(MainGame game, boolean restorePlacement) {
        this.game = game;
        this.shouldRestorePlacement = restorePlacement;
        initialize();
    }

    private void initialize() {
        // Получаем ресурсы из AssetManager
        AssetManager assets = game.getAssetManager();

        // Шрифты
        this.font = assets.getFont("normal");
        this.titleFont = assets.getFont("title");

        // Текстуры
        this.waterTexture = assets.getTexture(AssetManager.WATER);
        this.shipCellTexture = assets.getTexture(AssetManager.SHIP_CELL);
        this.openFreeTexture = assets.getTexture(AssetManager.OPEN_FREE);

        this.layout = new GlyphLayout();
        this.shapeRenderer = new ShapeRenderer();

        // Создание кнопок
        createButtons();

        // Инициализация поля
        initField();

        // Восстанавливаем или создаем новую расстановку
        if (shouldRestorePlacement && lastPlacement != null && !lastPlacement.isEmpty()) {
            restoreLastPlacement();
        } else {
            // Автоматическая расстановка при запуске
            autoArrangeShips();
        }

        // Расчет размеров поля
        calculateFieldDimensions();

        this.viewport = game.getViewport();
    }

    // Сохраняем текущую расстановку в статическую переменную
    private void saveCurrentPlacement() {
        // Создаем глубокую копию кораблей
        lastPlacement = new ArrayList<>();
        for (Ship ship : placedShips) {
            Ship copy = new Ship();
            copy.x = ship.x;
            copy.y = ship.y;
            copy.size = ship.size;
            copy.orientation_horizontal = ship.orientation_horizontal;
            lastPlacement.add(copy);
        }
        System.out.println("Placement saved: " + lastPlacement.size() + " ships");
    }

    // Восстанавливаем сохраненную расстановку
    private void restoreLastPlacement() {
        if (lastPlacement == null || lastPlacement.isEmpty()) {
            System.out.println("No saved placement to restore");
            autoArrangeShips(); // Если нет сохраненной, создаем новую
            return;
        }

        System.out.println("Restoring saved placement...");

        // Очищаем поле
        placementField.clear_field();
        placedShips.clear();

        // Восстанавливаем каждый корабль
        for (Ship savedShip : lastPlacement) {
            Ship newShip = new Ship();
            newShip.x = savedShip.x;
            newShip.y = savedShip.y;
            newShip.size = savedShip.size;
            newShip.orientation_horizontal = savedShip.orientation_horizontal;

            if (placementField.add_ship_on_field(newShip)) {
                placedShips.add(newShip);
                System.out.println("Restored ship: size=" + newShip.size +
                    " at [" + newShip.x + "," + newShip.y +
                    "] horizontal=" + newShip.orientation_horizontal);
            } else {
                System.out.println("Failed to restore ship at [" + savedShip.x + "," + savedShip.y + "]");
            }
        }

        // Проверяем валидность
        checkPlacementValidity();
        statusMessage = "Restored previous placement";

        System.out.println("Placement restored: " + placedShips.size() + " ships");
    }

    // Статический метод для получения сохраненной расстановки
    public static ArrayList<Ship> getLastPlacement() {
        return lastPlacement;
    }

    // Очищаем сохраненную расстановку
    public static void clearSavedPlacement() {
        lastPlacement = null;
        System.out.println("Saved placement cleared");
    }

    // Проверяем есть ли сохраненная расстановка
    public static boolean hasSavedPlacement() {
        return lastPlacement != null && !lastPlacement.isEmpty();
    }

    private void createButtons() {
        // Размеры кнопок
        float buttonWidth = MainGame.VIRTUAL_WIDTH * 0.8f;
        float buttonHeight = 50;
        float buttonSpacing = 15;

        // РАЗМЕЩЕНИЕ КНОПОК НИЖЕ (для удобства на мобильных)
        float bottomMargin = 50; // Отступ от нижнего края
        float totalButtonsHeight = buttonHeight * 3 + buttonSpacing * 2;

        // Позиции кнопок (от нижнего края)
        float backButtonY = bottomMargin;
        float startBattleButtonY = backButtonY + buttonHeight + buttonSpacing;
        float autoArrangeButtonY = startBattleButtonY + buttonHeight + buttonSpacing;

        // Создаем кнопки (снизу вверх)
        backButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2,
            backButtonY,
            buttonWidth, buttonHeight, "BACK TO MENU"
        );

        startBattleButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2,
            startBattleButtonY,
            buttonWidth, buttonHeight, "START BATTLE"
        );

        autoArrangeButton = new SimpleButton(
            MainGame.VIRTUAL_WIDTH / 2 - buttonWidth / 2,
            autoArrangeButtonY,
            buttonWidth, buttonHeight, "AUTO ARRANGE"
        );
    }

    private void initField() {
        placementField = new Field();
        placedShips = new ArrayList<>();
    }

    private void calculateFieldDimensions() {
        // Уменьшаем размер клетки для лучшего размещения на мобильных
        cellSize = 33; // Было 35, уменьшили для мобильных

        fieldWidth = cellSize * 10;
        fieldHeight = fieldWidth;
        fieldStartX = (int)(MainGame.VIRTUAL_WIDTH - fieldWidth) / 2;

        // Позиционируем поле ВЫШЕ кнопок, но НИЖЕ чем было раньше
        float topOfAutoArrangeButton = autoArrangeButton.y + autoArrangeButton.height;
        float spaceAboveButtons = MainGame.VIRTUAL_HEIGHT - topOfAutoArrangeButton;

        // Поле располагается между заголовком и кнопками
        // Увеличиваем отступ сверху, чтобы опустить поле ниже
        float topPadding = 180; // Увеличили для большего пространства

        // Доступная высота для поля
        float availableHeight = spaceAboveButtons - topPadding;

        // Если доступной высоты недостаточно, уменьшаем размер клетки
        if (availableHeight < fieldHeight) {
            float scaleFactor = availableHeight / fieldHeight;
            cellSize = (int)(cellSize * scaleFactor * 0.9f); // Оставляем небольшой зазор
            cellSize = Math.max(25, cellSize); // Минимальный размер клетки
            fieldWidth = cellSize * 10;
            fieldHeight = fieldWidth;
            fieldStartX = (int)(MainGame.VIRTUAL_WIDTH - fieldWidth) / 2;
        }

        // Позиционируем поле: снизу отступаем от верхней кнопки, сверху от заголовка
        float spaceBetweenButtonsAndField = 40; // Расстояние между полем и кнопкой AUTO ARRANGE
        fieldStartY = (int)(topOfAutoArrangeButton + spaceBetweenButtonsAndField);

        System.out.println("Field positioned for mobile:");
        System.out.println("Cell size: " + cellSize);
        System.out.println("Field position: " + fieldStartX + ", " + fieldStartY);
        System.out.println("Field size: " + fieldWidth + "x" + fieldHeight);
    }

    private int[] getGridCoordinates(float worldX, float worldY) {
        if (worldX < fieldStartX || worldX > fieldStartX + fieldWidth ||
            worldY < fieldStartY || worldY > fieldStartY + fieldHeight) {
            return new int[]{-1, -1};
        }

        int col = (int)((worldX - fieldStartX) / cellSize);
        int row = 9 - (int)((worldY - fieldStartY) / cellSize);

        col = Math.max(0, Math.min(9, col));
        row = Math.max(0, Math.min(9, row));

        return new int[]{row, col};
    }

    private Ship getShipAtCell(float worldX, float worldY) {
        // Сначала проверяем попадание в поле
        if (worldX < fieldStartX || worldX > fieldStartX + fieldWidth ||
            worldY < fieldStartY || worldY > fieldStartY + fieldHeight) {
            return null;
        }

        // Перебираем все корабли
        for (Ship ship : placedShips) {
            // Проверяем все клетки корабля
            for (int i = 0; i < ship.size; i++) {
                int cellX, cellY;
                float cellWorldX, cellWorldY;

                if (ship.orientation_horizontal) {
                    // Горизонтальный: клетка [ship.x, ship.y + i]
                    cellWorldX = fieldStartX + (ship.y + i) * cellSize;
                    cellWorldY = fieldStartY + (9 - ship.x) * cellSize;
                } else {
                    // Вертикальный: клетка [ship.x + i, ship.y]
                    cellWorldX = fieldStartX + ship.y * cellSize;
                    cellWorldY = fieldStartY + (9 - (ship.x + i)) * cellSize;
                }

                // Проверяем касание с расширенной областью
                float touchPadding = Math.max(10, cellSize * 0.25f); // 25% от клетки

                if (worldX >= cellWorldX - touchPadding &&
                    worldX <= cellWorldX + cellSize + touchPadding &&
                    worldY >= cellWorldY - touchPadding &&
                    worldY <= cellWorldY + cellSize + touchPadding) {

                    return ship;
                }
            }
        }

        return null;
    }

    private int getGrabbedCellIndex(Ship ship, float worldX, float worldY) {
        // Определяем, за какую клетку корабля схватили
        int grabbedIndex = 0;

        if (ship.orientation_horizontal) {
            // Для горизонтального: определяем колонку
            float relativeX = worldX - (fieldStartX + ship.y * cellSize);
            grabbedIndex = (int)(relativeX / cellSize);
            grabbedIndex = Math.max(0, Math.min(ship.size - 1, grabbedIndex));
        } else {
            // Для вертикального: определяем строку
            // Внимание: координата Y инвертирована!
            float relativeY = (fieldStartY + (9 - ship.x) * cellSize) - worldY;
            grabbedIndex = (int)(relativeY / cellSize);
            grabbedIndex = Math.max(0, Math.min(ship.size - 1, grabbedIndex));
        }

        return grabbedIndex;
    }

    private void autoArrangeShips() {
        placementField.clear_field();
        placementField.auto_ras();
        updateShipsFromField();
        statusMessage = "Ships auto-arranged!";
        checkPlacementValidity();

        // Сохраняем авторасстановку
        saveCurrentPlacement();
    }

    private void updateShipsFromField() {
        placedShips.clear();

        Cell[][] matrix = placementField.getField_matrix();
        boolean[][] visited = new boolean[10][10];

        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                if (!visited[x][y] && matrix[x][y].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                    // Проверяем горизонтальное направление
                    int length = 1;
                    while (y + length < 10 && matrix[x][y + length].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                        length++;
                    }

                    if (length > 1) {
                        // Горизонтальный корабль
                        Ship ship = new Ship();
                        ship.x = (byte) x;
                        ship.y = (byte) y;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = true;
                        placedShips.add(ship);

                        for (int i = 0; i < length; i++) {
                            visited[x][y + i] = true;
                        }
                        continue;
                    }

                    // Проверяем вертикальное направление
                    length = 1;
                    while (x + length < 10 && matrix[x + length][y].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                        length++;
                    }

                    if (length > 1) {
                        // Вертикальный корабль
                        Ship ship = new Ship();
                        ship.x = (byte) x;
                        ship.y = (byte) y;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = false;
                        placedShips.add(ship);

                        for (int i = 0; i < length; i++) {
                            visited[x + i][y] = true;
                        }
                    } else if (length == 1) {
                        // Корабль размером 1
                        Ship ship = new Ship();
                        ship.x = (byte) x;
                        ship.y = (byte) y;
                        ship.size = 1;
                        ship.orientation_horizontal = true;
                        placedShips.add(ship);
                        visited[x][y] = true;
                    }
                }
            }
        }

        // Добавляем недостающие корабли
        while (placedShips.size() < 10) {
            int[] shipSizes = {4, 3, 3, 2, 2, 2, 1, 1, 1, 1};
            Ship ship = new Ship();
            ship.size = (byte) shipSizes[placedShips.size()];
            ship.orientation_horizontal = MathUtils.randomBoolean();
            placedShips.add(ship);
        }
    }

    private void updateFieldFromShips() {
        placementField.clear_field();

        for (Ship ship : placedShips) {
            placementField.add_ship_on_field(ship);
        }

        checkPlacementValidity();
    }

    private void checkPlacementValidity() {
        validPlacement = true;
        placementError = "";

        if (placedShips.size() != 10) {
            validPlacement = false;
            placementError = "Need exactly 10 ships";
            allShipsPlaced = false;
            return;
        }

        int[] shipCounts = new int[5]; // индексы: 0-не используется, 1-4 для размеров кораблей

        for (Ship ship : placedShips) {
            if (ship.size >= 1 && ship.size <= 4) {
                shipCounts[ship.size]++;
            } else {
                validPlacement = false;
                placementError = "Invalid ship size: " + ship.size;
                allShipsPlaced = false;
                return;
            }
        }

        if (shipCounts[4] != 1 || shipCounts[3] != 2 || shipCounts[2] != 3 || shipCounts[1] != 4) {
            validPlacement = false;
            placementError = String.format("Wrong ship composition: 4:%d 3:%d 2:%d 1:%d",
                shipCounts[4], shipCounts[3], shipCounts[2], shipCounts[1]);
            allShipsPlaced = false;
            return;
        }

        // Проверка пересечений и касаний кораблей
        for (int i = 0; i < placedShips.size(); i++) {
            Ship ship1 = placedShips.get(i);

            for (int j = i + 1; j < placedShips.size(); j++) {
                Ship ship2 = placedShips.get(j);

                if (shipsOverlapOrTouch(ship1, ship2)) {
                    validPlacement = false;
                    placementError = "Ships cannot touch each other";
                    allShipsPlaced = false;
                    return;
                }
            }
        }

        // Проверка границ
        for (Ship ship : placedShips) {
            if (ship.orientation_horizontal) {
                if (ship.y < 0 || ship.y + ship.size > 10 || ship.x < 0 || ship.x >= 10) {
                    validPlacement = false;
                    placementError = "Ship out of bounds";
                    allShipsPlaced = false;
                    return;
                }
            } else {
                if (ship.x < 0 || ship.x + ship.size > 10 || ship.y < 0 || ship.y >= 10) {
                    validPlacement = false;
                    placementError = "Ship out of bounds";
                    allShipsPlaced = false;
                    return;
                }
            }
        }

        allShipsPlaced = true;
        statusMessage = validPlacement ? "Ready for battle!" : "Placement error";
    }

    private boolean shipsOverlapOrTouch(Ship ship1, Ship ship2) {
        // Получаем все клетки для обоих кораблей
        ArrayList<int[]> cells1 = getShipCells(ship1);
        ArrayList<int[]> cells2 = getShipCells(ship2);

        // Проверяем пересечение или касание
        for (int[] cell1 : cells1) {
            for (int[] cell2 : cells2) {
                if (Math.abs(cell1[0] - cell2[0]) <= 1 && Math.abs(cell1[1] - cell2[1]) <= 1) {
                    return true;
                }
            }
        }
        return false;
    }

    private ArrayList<int[]> getShipCells(Ship ship) {
        ArrayList<int[]> cells = new ArrayList<>();

        if (ship.orientation_horizontal) {
            for (int i = 0; i < ship.size; i++) {
                cells.add(new int[]{ship.x, ship.y + i});
            }
        } else {
            for (int i = 0; i < ship.size; i++) {
                cells.add(new int[]{ship.x + i, ship.y});
            }
        }

        return cells;
    }

    private void rotateShip(Ship ship) {
        if (ship == null || ship.size == 1) return;

        boolean oldOrientation = ship.orientation_horizontal;
        int oldX = ship.x;
        int oldY = ship.y;

        ship.orientation_horizontal = !oldOrientation;

        // Сначала пробуем на текущем месте
        if (canPlaceShip(ship, ship.x, ship.y)) {
            updateFieldFromShips();
            statusMessage = "Ship rotated";
            return;
        }

        // Создаем список всех возможных позиций для проверки
        ArrayList<int[]> positionsToTry = new ArrayList<>();

        // Расширяем область поиска от 1 до размера корабля
        for (int offset = 1; offset <= ship.size; offset++) {
            // Проверяем все 8 направлений (кроме нулевого смещения)
            for (int dx = -offset; dx <= offset; dx++) {
                for (int dy = -offset; dy <= offset; dy++) {
                    // Пропускаем нулевое смещение (уже проверили)
                    if (dx == 0 && dy == 0) continue;

                    int newX = oldX + dx;
                    int newY = oldY + dy;

                    // Проверяем границы
                    if (ship.orientation_horizontal) {
                        if (newX >= 0 && newX < 10 &&
                            newY >= 0 && newY + ship.size <= 10) {
                            positionsToTry.add(new int[]{newX, newY});
                        }
                    } else {
                        if (newX >= 0 && newX + ship.size <= 10 &&
                            newY >= 0 && newY < 10) {
                            positionsToTry.add(new int[]{newX, newY});
                        }
                    }
                }
            }
        }

        // Сортируем позиции по расстоянию от исходной (ближайшие первыми)
        positionsToTry.sort((a, b) -> {
            int distA = Math.abs(a[0] - oldX) + Math.abs(a[1] - oldY);
            int distB = Math.abs(b[0] - oldX) + Math.abs(b[1] - oldY);
            return Integer.compare(distA, distB);
        });

        // Пробуем каждую позицию
        for (int[] pos : positionsToTry) {
            if (canPlaceShip(ship, pos[0], pos[1])) {
                ship.x = (byte) pos[0];
                ship.y = (byte) pos[1];
                updateFieldFromShips();

                int distance = Math.abs(pos[0] - oldX) + Math.abs(pos[1] - oldY);
                if (distance > 0) {
                    statusMessage = String.format("Ship rotated and moved %d cell(s)", distance);
                } else {
                    statusMessage = "Ship rotated";
                }
                return;
            }
        }

        // Если не нашли подходящую позицию, возвращаем обратно
        ship.orientation_horizontal = oldOrientation;
        ship.x = (byte) oldX;
        ship.y = (byte) oldY;
        statusMessage = "Cannot rotate - blocked by other ships";
    }

    private boolean canPlaceShip(Ship ship, int gridX, int gridY) {
        if (ship.orientation_horizontal) {
            if (gridY < 0 || gridY + ship.size > 10 || gridX < 0 || gridX >= 10) {
                return false;
            }
        } else {
            if (gridX < 0 || gridX + ship.size > 10 || gridY < 0 || gridY >= 10) {
                return false;
            }
        }

        for (Ship otherShip : placedShips) {
            if (otherShip == ship) continue;

            if (shipsOverlapOrTouchAtPosition(ship, gridX, gridY, otherShip)) {
                return false;
            }
        }

        return true;
    }

    private boolean shipsOverlapOrTouchAtPosition(Ship ship, int shipX, int shipY, Ship otherShip) {
        // Получаем клетки для текущего корабля в новой позиции
        ArrayList<int[]> shipCells = new ArrayList<>();
        if (ship.orientation_horizontal) {
            for (int i = 0; i < ship.size; i++) {
                shipCells.add(new int[]{shipX, shipY + i});
            }
        } else {
            for (int i = 0; i < ship.size; i++) {
                shipCells.add(new int[]{shipX + i, shipY});
            }
        }

        // Получаем клетки другого корабля
        ArrayList<int[]> otherCells = getShipCells(otherShip);

        // Проверяем пересечение или касание
        for (int[] cell1 : shipCells) {
            for (int[] cell2 : otherCells) {
                if (Math.abs(cell1[0] - cell2[0]) <= 1 && Math.abs(cell1[1] - cell2[1]) <= 1) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void show() {
        SoundManager.playBackgroundMusic();
        Gdx.input.setInputProcessor(createInputProcessor());
    }

    private com.badlogic.gdx.InputProcessor createInputProcessor() {
        return new com.badlogic.gdx.InputProcessor() {
            // Для отслеживания, за какую клетку корабля схватили
            private int grabbedCellIndex = 0;

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (pointer > 0 || isDragging) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                dragStartWorldPos.set(touchPos);
                touchDownTime = System.currentTimeMillis();

                // 1. Проверяем кнопки
                if (checkButtonTouch(touchPos)) {
                    return true;
                }

                // 2. Проверяем корабли
                Ship ship = getShipAtCell(touchPos.x, touchPos.y);
                if (ship != null) {
                    selectedShip = ship;
                    isDragging = true;

                    // 3. Определяем, за КАКУЮ КЛЕТКУ корабля схватили
                    int grabbedRow = 0;
                    int grabbedCol = 0;

                    if (ship.orientation_horizontal) {
                        // Для горизонтального корабля: определяем, какой колонке соответствует touch
                        grabbedCol = (int)((touchPos.x - (fieldStartX + ship.y * cellSize)) / cellSize);
                        grabbedCol = Math.max(0, Math.min(ship.size - 1, grabbedCol));
                        grabbedRow = 0;
                    } else {
                        // Для вертикального корабля: определяем, какой строке соответствует touch
                        grabbedRow = (int)((touchPos.y - (fieldStartY + (9 - (ship.x + ship.size - 1)) * cellSize)) / cellSize);
                        grabbedRow = Math.max(0, Math.min(ship.size - 1, grabbedRow));
                        grabbedCol = 0;
                    }

                    grabbedCellIndex = ship.orientation_horizontal ? grabbedCol : grabbedRow;

                    // 4. Сохраняем смещение от точки касания до клетки корабля
                    // Вычисляем координаты клетки, за которую схватили
                    float grabbedCellWorldX = fieldStartX + (ship.y + (ship.orientation_horizontal ? grabbedCellIndex : 0)) * cellSize;
                    float grabbedCellWorldY = fieldStartY + (9 - (ship.x + (ship.orientation_horizontal ? 0 : grabbedCellIndex))) * cellSize;

                    dragOffsetX = touchPos.x - grabbedCellWorldX;
                    dragOffsetY = touchPos.y - grabbedCellWorldY;

                    previewX = ship.x;
                    previewY = ship.y;
                    previewValid = true;

                    return true;
                }

                return false;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (pointer > 0) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                // 1. Обработка кнопок
                if (handleButtonRelease(touchPos)) {
                    return true;
                }

                // 2. Обработка корабля
                if (isDragging && selectedShip != null) {
                    handleShipRelease();
                    grabbedCellIndex = 0;
                    return true;
                }

                return false;
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                if (pointer > 0 || !isDragging || selectedShip == null) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                updateDragPreview(touchPos, grabbedCellIndex);
                return true;
            }

            @Override
            public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
                resetButtons();
                isDragging = false;
                selectedShip = null;
                grabbedCellIndex = 0;
                previewX = -1;
                previewY = -1;
                return false;
            }

            @Override
            public boolean keyDown(int keycode) {
                return false;
            }

            @Override
            public boolean keyUp(int keycode) {
                return false;
            }

            @Override
            public boolean keyTyped(char character) {
                return false;
            }

            @Override
            public boolean mouseMoved(int screenX, int screenY) {
                return false;
            }

            @Override
            public boolean scrolled(float amountX, float amountY) {
                return false;
            }
        };
    }

    private boolean checkButtonTouch(Vector3 touchPos) {
        if (autoArrangeButton.contains(touchPos.x, touchPos.y)) {
            autoArrangeButton.isPressed = true;
            return true;
        }

        if (startBattleButton.contains(touchPos.x, touchPos.y)) {
            startBattleButton.isPressed = true;
            return true;
        }

        if (backButton.contains(touchPos.x, touchPos.y)) {
            backButton.isPressed = true;
            return true;
        }

        return false;
    }

    private boolean handleButtonRelease(Vector3 touchPos) {
        if (autoArrangeButton.isPressed) {
            autoArrangeButton.isPressed = false;
            if (autoArrangeButton.contains(touchPos.x, touchPos.y)) {
                SoundManager.playButtonClick();
                autoArrangeShips();
            }
            return true;
        }

        if (startBattleButton.isPressed) {
            startBattleButton.isPressed = false;
            if (startBattleButton.contains(touchPos.x, touchPos.y)) {
                SoundManager.playButtonClick();
                startBattle();
            }
            return true;
        }

        if (backButton.isPressed) {
            backButton.isPressed = false;
            if (backButton.contains(touchPos.x, touchPos.y)) {
                SoundManager.playButtonClick();
                goBackToMenu();
            }
            return true;
        }

        return false;
    }

    private void handleShipRelease() {
        if (selectedShip == null) return;

        long touchDuration = System.currentTimeMillis() - touchDownTime;
        float dragDistance = dragStartWorldPos.dst(touchPos);

        if (touchDuration < CLICK_THRESHOLD && dragDistance < 20) {
            // Быстрый клик - поворот
            rotateShip(selectedShip);
        } else {
            // Перетаскивание
            if (previewValid && previewX >= 0 && previewY >= 0) {
                // Проверяем, не пытаемся ли поставить на то же место
                if (selectedShip.x != previewX || selectedShip.y != previewY) {
                    if (canPlaceShip(selectedShip, previewX, previewY)) {
                        selectedShip.x = (byte) previewX;
                        selectedShip.y = (byte) previewY;
                        updateFieldFromShips();
                        statusMessage = "Ship moved";
                    } else {
                        statusMessage = "Cannot place here";
                    }
                }
            }
        }

        selectedShip = null;
        isDragging = false;
        previewX = -1;
        previewY = -1;
    }

    private void updateDragPreview(Vector3 touchPos, int grabbedCellIndex) {
        if (selectedShip == null) return;

        // 1. Вычисляем координаты клетки, за которую держим
        float grabbedCellWorldX = touchPos.x - dragOffsetX;
        float grabbedCellWorldY = touchPos.y - dragOffsetY;

        // 2. Преобразуем в координаты сетки
        int grabbedCol = (int)((grabbedCellWorldX - fieldStartX) / cellSize);
        int grabbedRow = 9 - (int)((grabbedCellWorldY - fieldStartY) / cellSize);

        // 3. Рассчитываем новую позицию корабля на основе захваченной клетки
        if (selectedShip.orientation_horizontal) {
            // Горизонтальный корабль: grabbedCol - это Y координата захваченной клетки
            previewY = grabbedCol - grabbedCellIndex;
            previewX = grabbedRow;
        } else {
            // Вертикальный корабль: grabbedRow - это X координата захваченной клетки
            previewX = grabbedRow - grabbedCellIndex;
            previewY = grabbedCol;
        }

        // 4. Ограничиваем границы
        if (selectedShip.orientation_horizontal) {
            // Для горизонтального: X фиксирован, Y может меняться
            previewX = Math.max(0, Math.min(9, previewX));
            previewY = Math.max(0, Math.min(9 - (selectedShip.size - 1), previewY));
        } else {
            // Для вертикального: Y фиксирован, X может меняться
            previewX = Math.max(0, Math.min(9 - (selectedShip.size - 1), previewX));
            previewY = Math.max(0, Math.min(9, previewY));
        }

        previewValid = canPlaceShip(selectedShip, previewX, previewY);
    }

    private void resetButtons() {
        autoArrangeButton.isPressed = false;
        startBattleButton.isPressed = false;
        backButton.isPressed = false;
    }

    private void startBattle() {
        checkPlacementValidity();

        if (!validPlacement) {
            statusMessage = "Invalid placement: " + placementError;
            return;
        }

        if (!allShipsPlaced) {
            statusMessage = "Place all ships first!";
            return;
        }

        // Сохраняем текущую расстановку перед переходом
        saveCurrentPlacement();

        System.out.println("Starting battle with saved placement: " + lastPlacement.size() + " ships");

        // Переходим на экран битвы
        // BattleScreen теперь сам возьмет расстановку из lastPlacement
        game.setScreenWithTransition(new BattleScreen(game));
    }

    private void goBackToMenu() {
        // Сохраняем текущую расстановку перед возвратом в меню
        saveCurrentPlacement();
        game.setScreenWithTransition(new BattleScreen(game));
    }

    @Override
    public void render(float delta) {
        // Clear screen
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.2f, 1);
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

        // ✅ ЕДИНСТВЕННЫЙ вызов для частиц
        AshParticleSystem.render(batch);

        // Game title - ПОДНИМАЕМ ЗАГОЛОВОК ВЫШЕ
        drawTitle(batch);

        // Status message - ПОЗИЦИОНИРУЕМ НИЖЕ ЗАГОЛОВКА
        drawStatus(batch);

        // Instructions - ПЕРЕМЕЩАЕМ ВЫШЕ ПОЛЯ
        drawInstructions(batch);

        batch.end();

        // Draw UI elements
        drawButtons();
        drawFieldBackground();
        drawGridAndShips(batch);
        drawButtonText();
        drawCoordinates(batch);

        // ✅ Обновляем частицы
        AshParticleSystem.update(delta);
    }

    private void drawTitle(SpriteBatch batch) {
        titleFont.setColor(Color.CYAN);
        layout.setText(titleFont, "SHIP PLACEMENT");
        float titleX = MainGame.VIRTUAL_WIDTH / 2 - layout.width / 2;
        float titleY = MainGame.VIRTUAL_HEIGHT - 80; // Опускаем заголовок ниже
        titleFont.draw(batch, "SHIP PLACEMENT", titleX, titleY);
    }

    private void drawStatus(SpriteBatch batch) {
        if (validPlacement) {
            font.setColor(allShipsPlaced ? Color.GREEN : Color.YELLOW);
        } else {
            font.setColor(Color.RED);
        }

        layout.setText(font, statusMessage);
        float statusX = MainGame.VIRTUAL_WIDTH / 2 - layout.width / 2;
        float statusY = fieldStartY + fieldHeight + 85; // Увеличиваем расстояние от поля
        font.draw(batch, statusMessage, statusX, statusY);

        if (!validPlacement && !placementError.isEmpty()) {
            font.setColor(Color.RED);
            font.getData().setScale(1.0f);
            layout.setText(font, placementError);
            float errorX = MainGame.VIRTUAL_WIDTH / 2 - layout.width / 2;
            font.draw(batch, placementError, errorX, statusY - 25);
            font.getData().setScale(1.5f);
        }
    }

    private void drawInstructions(SpriteBatch batch) {
        font.setColor(Color.LIGHT_GRAY);
        font.getData().setScale(1.0f);

        String instructions;
        if (selectedShip != null && selectedShip.size > 1) {
            instructions = "Drag to move | Tap to rotate (auto-find position)";
        } else {
            instructions = "Drag to move | Tap to rotate";
        }

        float instructionsY = fieldStartY - 25; // Увеличиваем расстояние от поля
        font.draw(batch, instructions, fieldStartX, instructionsY);
        font.getData().setScale(1.5f);
    }

    private void drawButtons() {
        drawButtonWithDarkBackground(autoArrangeButton);
        drawButtonWithDarkBackground(startBattleButton);
        drawButtonWithDarkBackground(backButton);
    }

    private void drawButtonWithDarkBackground(SimpleButton button) {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        if (button.isPressed) {
            shapeRenderer.setColor(BUTTON_PRESSED_COLOR);
        } else {
            shapeRenderer.setColor(BUTTON_NORMAL_COLOR);
        }

        shapeRenderer.rect(button.x, button.y, button.width, button.height);
        shapeRenderer.end();

        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(button.isPressed ? BUTTON_BORDER_PRESSED : BUTTON_BORDER_NORMAL);
        shapeRenderer.rect(button.x, button.y, button.width, button.height);
        shapeRenderer.end();
    }

    private void drawFieldBackground() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(FIELD_BG_COLOR);
        shapeRenderer.rect(fieldStartX - 5, fieldStartY - 5, fieldWidth + 10, fieldHeight + 10);
        shapeRenderer.end();
    }

    private void drawGridAndShips(SpriteBatch batch) {
        batch.begin();

        // Draw grid cells
        drawGridCells(batch);

        // Draw ships
        drawShips(batch);

        // Draw selected ship or preview
        drawSelectedOrPreviewShip(batch);

        batch.end();

        // Draw grid lines
        drawGridLines();
    }

    private void drawGridCells(SpriteBatch batch) {
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                int x = fieldStartX + col * cellSize;
                int y = fieldStartY + (9 - row) * cellSize;

                // 1. Темный фон ячейки (граница)
                batch.setColor(0.05f, 0.05f, 0.15f, 1);
                batch.draw(openFreeTexture, x, y, cellSize, cellSize);

                // 2. Светлый внутренний фон ячейки
                int padding = cellSize / 15;
                int innerSize = cellSize - padding * 2;
                batch.setColor(0.9f, 0.9f, 0.95f, 1);
                batch.draw(openFreeTexture, x + padding, y + padding, innerSize, innerSize);

                // Вместо воды можно нарисовать легкий голубой оттенок для визуализации воды
                batch.setColor(0.7f, 0.8f, 0.95f, 0.3f); // Очень прозрачный голубой
                batch.draw(openFreeTexture, x + padding, y + padding, innerSize, innerSize);

                batch.setColor(Color.WHITE);
            }
        }
    }

    private void drawShips(SpriteBatch batch) {
        for (Ship ship : placedShips) {
            if (ship != selectedShip) {
                drawShip(batch, ship, false);
            }
        }
    }

    private void drawSelectedOrPreviewShip(SpriteBatch batch) {
        if (isDragging && selectedShip != null) {
            if (previewX >= 0 && previewY >= 0) {
                // Рисуем предпросмотр с учетом того, за какую клетку схватили
                drawShipAtPosition(batch, selectedShip, previewX, previewY, previewValid, true);
            }
        } else if (selectedShip != null) {
            // Просто выделенный корабль
            drawShip(batch, selectedShip, true);
        }
    }

    private void drawShip(SpriteBatch batch, Ship ship, boolean selected) {
        int x = fieldStartX + ship.y * cellSize;
        int y = fieldStartY + (9 - ship.x) * cellSize;

        if (selected) {
            batch.setColor(1.0f, 0.9f, 0.3f, 0.9f);
        } else {
            batch.setColor(0.3f, 0.6f, 0.3f, 0.9f);
        }

        for (int i = 0; i < ship.size; i++) {
            int cellX, cellY;

            if (ship.orientation_horizontal) {
                cellX = x + i * cellSize;
                cellY = y;
            } else {
                cellX = x;
                cellY = y - i * cellSize;
            }

            int padding = cellSize / 15;
            int innerSize = cellSize - padding * 2;

            if (shipCellTexture != null) {
                batch.draw(shipCellTexture, cellX + padding, cellY + padding, innerSize, innerSize);
            }
        }

        batch.setColor(Color.WHITE);
    }

    private void drawShipAtPosition(SpriteBatch batch, Ship ship, int gridX, int gridY, boolean valid, boolean isDragging) {
        int x = fieldStartX + gridY * cellSize;
        int y = fieldStartY + (9 - gridX) * cellSize;

        if (valid) {
            if (isDragging) {
                batch.setColor(0.3f, 0.8f, 0.3f, 0.7f); // Полупрозрачный зеленый при перетаскивании
            } else {
                batch.setColor(0.3f, 0.8f, 0.3f, 1.0f); // Непрозрачный зеленый
            }
        } else {
            batch.setColor(1.0f, 0.3f, 0.3f, isDragging ? 0.7f : 1.0f); // Красный
        }

        for (int i = 0; i < ship.size; i++) {
            int cellX, cellY;

            if (ship.orientation_horizontal) {
                cellX = x + i * cellSize;
                cellY = y;
            } else {
                cellX = x;
                cellY = y - i * cellSize;
            }

            int padding = cellSize / 15;
            int innerSize = cellSize - padding * 2;

            if (shipCellTexture != null) {
                batch.draw(shipCellTexture, cellX + padding, cellY + padding, innerSize, innerSize);
            }
        }

        batch.setColor(Color.WHITE);
    }

    private void drawGridLines() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(GRID_COLOR);

        for (int i = 0; i <= 10; i++) {
            // Vertical lines
            int x = fieldStartX + i * cellSize;
            shapeRenderer.line(x, fieldStartY, x, fieldStartY + fieldHeight);

            // Horizontal lines
            int y = fieldStartY + i * cellSize;
            shapeRenderer.line(fieldStartX, y, fieldStartX + fieldWidth, y);
        }

        shapeRenderer.end();
    }

    private void drawButtonText() {
        SpriteBatch batch = game.getBatch();
        batch.begin();

        font.setColor(Color.WHITE);
        drawSingleButtonText(batch, autoArrangeButton);
        drawSingleButtonText(batch, startBattleButton);
        drawSingleButtonText(batch, backButton);

        batch.end();
    }

    private void drawSingleButtonText(SpriteBatch batch, SimpleButton button) {
        font.setColor(button.isPressed ? Color.GREEN : Color.WHITE);
        layout.setText(font, button.text);
        float textX = button.x + (button.width - layout.width) / 2;
        float textY = button.y + (button.height + layout.height) / 2;
        font.draw(batch, button.text, textX, textY);
        font.setColor(Color.WHITE);
    }

    private void drawCoordinates(SpriteBatch batch) {
        batch.begin();

        font.setColor(Color.LIGHT_GRAY);
        font.getData().setScale(1.0f);

        // Letters (A-J) - размещаем ВЫШЕ поля
        for (int col = 0; col < 10; col++) {
            String letter = String.valueOf((char)('A' + col));
            layout.setText(font, letter);
            float letterX = fieldStartX + col * cellSize + (cellSize - layout.width) / 2;
            font.draw(batch, letter, letterX, fieldStartY + fieldHeight + 25); // Увеличиваем расстояние
        }

        // Numbers (1-10) - размещаем СЛЕВА от поля
        for (int row = 0; row < 10; row++) {
            String number = String.valueOf(row + 1);
            layout.setText(font, number);
            float numberX = fieldStartX - 30; // Увеличиваем отступ
            float numberY = fieldStartY + (9 - row) * cellSize + (cellSize + layout.height) / 2;
            font.draw(batch, number, numberX, numberY);
        }

        font.getData().setScale(1.5f);
        font.setColor(Color.WHITE);

        batch.end();
    }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height);
        this.viewport = game.getViewport(); // Обновляем ссылку
        calculateFieldDimensions();
    }

    @Override
    public void pause() {}

    @Override
    public void resume() {
        Gdx.input.setInputProcessor(null);
        show();
    }

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        // Шрифты и текстуры управляются AssetManager
    }
}
