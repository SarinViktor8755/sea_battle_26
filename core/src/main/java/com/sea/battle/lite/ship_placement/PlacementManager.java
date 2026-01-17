package com.sea.battle.lite.ship_placement;

import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.multiplayer.MainMenuScreen;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;

import java.util.ArrayList;

public class PlacementManager {
    private final MainGame game;
    private Field placementField;
    private ArrayList<Ship> placedShips;

    // Кнопки
    private SimpleButton autoArrangeButton;
    private SimpleButton backButton;
    private SimpleButton startBattleButton;

    // Выбранный корабль и состояние перетаскивания
    private Ship selectedShip = null;
    private boolean isDragging = false;
    private int dragGridX = -1;
    private int dragGridY = -1;

    // Для обработки быстрых кликов
    private long lastClickTime = 0;

    // Статус
    private String statusMessage = "Place your ships";
    private boolean allShipsPlaced = false;

    // Размеры
    private int cellSize = 40;
    private int fieldStartX = 40;
    private int fieldStartY = 250;
    private int fieldWidth = 400;
    private int fieldHeight = 400;

    // Корабли для расстановки
    private final int[] shipSizes = {4, 3, 3, 2, 2, 2, 1, 1, 1, 1};

    public PlacementManager(MainGame game) {
        this.game = game;
        this.placementField = new Field();
        this.placedShips = new ArrayList<>();
    }

    public void initialize() {
  //      System.out.println("PlacementManager.initialize()");

        // Авторасстановка при старте
        autoArrangeShips();

        // Создаем кнопки
        createButtons();
    }

    private void createButtons() {
        float buttonWidth = 180;
        float buttonHeight = 60;
        float buttonSpacing = 20;
        float startY = 120;

        // Кнопка "Автоматически расставить"
        autoArrangeButton = new SimpleButton(
                20, startY, buttonWidth, buttonHeight, "Auto Arrange"
        );

        // Кнопка "Начать бой"
        startBattleButton = new SimpleButton(
                20, startY + buttonHeight + buttonSpacing,
                buttonWidth, buttonHeight, "Start Battle"
        );

        // Кнопка "Вернуться в меню"
        backButton = new SimpleButton(
                20, startY + (buttonHeight + buttonSpacing) * 2,
                buttonWidth, buttonHeight, "Back to Menu"
        );
    }

    public void autoArrangeShips() {
     //   System.out.println("Auto arranging ships...");

        // Очищаем поле и списки
        placementField.clear_field();
        placedShips.clear();

        // Используем авторасстановку поля
        placementField.auto_ras();

        // Обновляем списки кораблей на основе поля
        updateShipListsFromField();

        // Сбрасываем выделение
        selectedShip = null;
        isDragging = false;

        statusMessage = "Ships auto-arranged!";
        checkAllShipsPlaced();
    }

    private void updateShipListsFromField() {
        placedShips.clear();

        Cell[][] matrix = placementField.getField_matrix();
        boolean[][] visited = new boolean[10][10];

        // Собираем все корабли с поля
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
                        Ship ship = new Ship();
                        ship.x = (byte) i;
                        ship.y = (byte) j;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = true;
                        placedShips.add(ship);

                        // Помечаем клетки как посещенные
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
                        Ship ship = new Ship();
                        ship.x = (byte) i;
                        ship.y = (byte) j;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = false;
                        placedShips.add(ship);

                        // Помечаем клетки как посещенные
                        for (int k = 0; k < length; k++) {
                            visited[i + k][j] = true;
                        }
                    } else if (length == 1) {
                        // Корабль размером 1
                        Ship ship = new Ship();
                        ship.x = (byte) i;
                        ship.y = (byte) j;
                        ship.size = 1;
                        ship.orientation_horizontal = true;
                        placedShips.add(ship);
                        visited[i][j] = true;
                    }
                }
            }
        }

        allShipsPlaced = (placedShips.size() == 10); // Всего 10 кораблей
    }

    private void checkAllShipsPlaced() {
        allShipsPlaced = (placedShips.size() == 10);
        if (allShipsPlaced) {
            statusMessage = "Ready for battle!";
        } else {
            statusMessage = placedShips.size() + "/10 ships placed";
        }
    }

    public Ship getShipAt(float touchX, float touchY) {
        for (Ship ship : placedShips) {
            int shipX = fieldStartX + ship.y * cellSize;
            int shipY = fieldStartY + (9 - ship.x) * cellSize;
            int shipWidth = ship.orientation_horizontal ? cellSize * ship.size : cellSize;
            int shipHeight = ship.orientation_horizontal ? cellSize : cellSize * ship.size;

            if (touchX >= shipX && touchX <= shipX + shipWidth &&
                    touchY >= shipY && touchY <= shipY + shipHeight) {
                return ship;
            }
        }
        return null;
    }

    public void selectShip(Ship ship) {
        selectedShip = ship;
        statusMessage = "Selected ship (size: " + ship.size + ")";
    }

    public void rotateShip(Ship ship) {
        if (ship == null) return;

        boolean oldOrientation = ship.orientation_horizontal;
        ship.orientation_horizontal = !oldOrientation;

        // Проверяем, можно ли повернуть корабль на текущей позиции
        if (!canPlaceShip(ship, ship.x, ship.y)) {
            // Если нельзя, возвращаем обратно
            ship.orientation_horizontal = oldOrientation;
            statusMessage = "Cannot rotate here";
        } else {
            // Обновляем поле
            updateFieldFromShips();
            statusMessage = "Ship rotated";
        }
    }

    public void moveShip(Ship ship, int gridX, int gridY) {
        if (ship == null) return;

        int oldX = ship.x;
        int oldY = ship.y;

        // Проверяем, можно ли разместить корабль на новой позиции
        if (canPlaceShip(ship, gridX, gridY)) {
            ship.x = (byte) gridX;
            ship.y = (byte) gridY;
            updateFieldFromShips();
            statusMessage = "Ship moved";
        } else {
            statusMessage = "Cannot place here";
        }
    }

    public boolean canPlaceShip(Ship ship, int gridX, int gridY) {
        // Проверка границ
        if (ship.orientation_horizontal) {
            if (gridY < 0 || gridY + ship.size > 10 || gridX < 0 || gridX >= 10) {
                return false;
            }
        } else {
            if (gridX < 0 || gridX + ship.size > 10 || gridY < 0 || gridY >= 10) {
                return false;
            }
        }

        // Проверка пересечения с другими кораблями и касания
        for (Ship otherShip : placedShips) {
            if (otherShip == ship) continue;

            // Проверяем все клетки текущего корабля
            for (int i = 0; i < ship.size; i++) {
                int checkX, checkY;

                if (ship.orientation_horizontal) {
                    checkX = gridX;
                    checkY = gridY + i;
                } else {
                    checkX = gridX + i;
                    checkY = gridY;
                }

                // Проверяем пересечение с другим кораблем
                for (int j = 0; j < otherShip.size; j++) {
                    int otherX, otherY;

                    if (otherShip.orientation_horizontal) {
                        otherX = otherShip.x;
                        otherY = otherShip.y + j;
                    } else {
                        otherX = otherShip.x + j;
                        otherY = otherShip.y;
                    }

                    // Если клетки совпадают - пересечение
                    if (checkX == otherX && checkY == otherY) {
                        return false;
                    }

                    // Проверка касания (соседние клетки)
                    if (Math.abs(checkX - otherX) <= 1 && Math.abs(checkY - otherY) <= 1) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    private void updateFieldFromShips() {
        placementField.clear_field();

        for (Ship ship : placedShips) {
            placementField.add_ship_on_field(ship);
        }

        checkAllShipsPlaced();
    }

    public void startBattle() {
        if (!allShipsPlaced) {
            statusMessage = "Place all ships first!";
            return;
        }

        // Переходим к битве
        // Здесь можно передать нашу расстановку в BattleScreen
        game.setScreenWithTransition(new com.sea.battle.lite.battleScreen.BattleScreen(game));
    }

    public void goBackToMenu() {
        game.setScreenWithTransition(new MainMenuScreen(game));
    }

    public void update(float delta) {
        // Обновление логики, если нужно
    }

    // Геттеры и сеттеры
    public Field getPlacementField() { return placementField; }
    public ArrayList<Ship> getPlacedShips() { return placedShips; }
    public Ship getSelectedShip() { return selectedShip; }
    public boolean isDragging() { return isDragging; }
    public void setDragging(boolean dragging) { this.isDragging = dragging; }
    public String getStatusMessage() { return statusMessage; }
    public boolean isAllShipsPlaced() { return allShipsPlaced; }
    public int getCellSize() { return cellSize; }
    public int getFieldStartX() { return fieldStartX; }
    public int getFieldStartY() { return fieldStartY; }
    public int getFieldWidth() { return fieldWidth; }
    public int getFieldHeight() { return fieldHeight; }
    public SimpleButton getAutoArrangeButton() { return autoArrangeButton; }
    public SimpleButton getBackButton() { return backButton; }
    public SimpleButton getStartBattleButton() { return startBattleButton; }
    public long getLastClickTime() { return lastClickTime; }
    public void setLastClickTime(long time) { this.lastClickTime = time; }
    public void setDragPosition(int gridX, int gridY) {
        this.dragGridX = gridX;
        this.dragGridY = gridY;
    }

    public void dispose() {
        // Очистка ресурсов
    }
}
