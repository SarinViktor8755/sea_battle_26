package com.sea.battle.lite.playing_field;

import com.badlogic.gdx.math.MathUtils;
import com.sea.battle.lite.playing_field.particles.ShipPlacementStrategy;

import java.util.ArrayList;
import java.util.Iterator;

public class Field {

    private Cell[][] field_matrix;
    public static int size = 0;

    public int blows = 0;
    public int hits = 0;

    private ArrayList<Ship> shipArrayList;



    public Field() {
        shipArrayList = new ArrayList<>();
        create_playing_field();
    }

    private void create_playing_field() {
        field_matrix = new Cell[10][10];
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                Cell cell = new Cell();
                field_matrix[i][j] = cell;
                cell.setTip(CELL_TYPE.UNOPENED);
            }
        }
    }

    public void auto_ras() {
        clear_field();
        shipArrayList.clear();
        blows = 0;
        hits = 0;

        System.out.println("Starting intelligent ship placement...");

        // Используем интеллектуальную стратегию размещения
        ShipPlacementStrategy.placeShipsIntelligently(this);

        System.out.println("Intelligent placement completed. Ships: " + getShipCount());
        printField();
    }

    private void placeShipWithGuarantee(int size) {
        int attempts = 0;
        boolean placed = false;

        while (!placed && attempts < 1000) {
            Ship ship = new Ship();
            ship.x = (byte) MathUtils.random(0, 9);
            ship.y = (byte) MathUtils.random(0, 9);
            ship.size = (byte) size;
            ship.orientation_horizontal = MathUtils.randomBoolean();

            if (checking_setting_of_the_ship(ship)) {
                add_ship_on_field(ship);
                shipArrayList.add(ship); // Добавляем корабль в список
                // System.out.println("Placed ship size " + size + " at [" + ship.x + "," + ship.y +
                //        "] horizontal: " + ship.orientation_horizontal);
                placed = true;
            }
            attempts++;
        }

        // Если случайная расстановка не удалась, используем детерминированную
        if (!placed) {
            //   System.out.println("Random placement failed for size " + size + ", using force placement");
            forcePlaceShip(size);
        }
    }

    public ArrayList<Ship> getShips() {
        return shipArrayList;
    }

    /**
     * Проверка размещения корабля (публичная версия)
     */
    public boolean canPlaceShip(Ship ship) {
        return checking_setting_of_the_ship(ship);
    }

    /**
     * Очистить корабль с поля
     */
    public void removeShip(Ship ship) {
        if (shipArrayList.contains(ship)) {
            shipArrayList.remove(ship);
            // Очищаем клетки корабля
            clearShipCells(ship);
        }
    }

    /**
     * Очистить клетки корабля
     */
    private void clearShipCells(Ship ship) {
        if (ship.orientation_horizontal) {
            for (int i = ship.y; i < ship.y + ship.size; i++) {
                if (i >= 0 && i < 10) {
                    field_matrix[ship.x][i].setTip(CELL_TYPE.UNOPENED);
                }
            }
        } else {
            for (int i = ship.x; i < ship.x + ship.size; i++) {
                if (i >= 0 && i < 10) {
                    field_matrix[i][ship.y].setTip(CELL_TYPE.UNOPENED);
                }
            }
        }
    }

    /**
     * Получить количество кораблей
     */
    public int getShipCount() {
        return shipArrayList.size();
    }



    private void forcePlaceShip(int size) {
        // Детерминированная расстановка - проверяем все возможные позиции
        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                for (boolean horizontal : new boolean[]{true, false}) {
                    Ship ship = new Ship();
                    ship.x = (byte) x;
                    ship.y = (byte) y;
                    ship.size = (byte) size;
                    ship.orientation_horizontal = horizontal;

                    // Проверка границ
                    if (!horizontal && x + size > 10) continue;
                    if (horizontal && y + size > 10) continue;

                    if (checking_setting_of_the_ship(ship)) {
                        add_ship_on_field(ship);
                        shipArrayList.add(ship); // Добавляем корабль в список
                        //   System.out.println("Force placed ship size " + size + " at [" + x + "," + y +
                        //         "] horizontal: " + horizontal);
                        return;
                    }
                }
            }
        }
    }

    public boolean add_ship_on_field(Ship ship) {
        if (!checking_setting_of_the_ship(ship)) return false;

        if (!ship.orientation_horizontal) {
            // Вертикальный корабль
            for (int i = ship.x; i < ship.x + ship.size; i++) {
                if (i >= 0 && i < 10) {
                    field_matrix[i][ship.y].tip = CELL_TYPE.UNOPENED_OCCUPIED;
                }
            }
        } else {
            // Горизонтальный корабль
            for (int i = ship.y; i < ship.y + ship.size; i++) {
                if (i >= 0 && i < 10) {
                    field_matrix[ship.x][i].tip = CELL_TYPE.UNOPENED_OCCUPIED;
                }
            }
        }
        return true;
    }

    private boolean checking_setting_of_the_ship(Ship ship) {
        // Проверка выхода за границы поля
        if (!ship.orientation_horizontal) {
            if (ship.x < 0 || ship.x + ship.size > 10) return false;
        } else {
            if (ship.y < 0 || ship.y + ship.size > 10) return false;
        }

        // Проверка клеток вокруг корабля
        if (!ship.orientation_horizontal) {
            for (int i = ship.x - 1; i <= ship.x + ship.size; i++) {
                for (int j = ship.y - 1; j <= ship.y + 1; j++) {
                    if (i >= 0 && i < 10 && j >= 0 && j < 10) {
                        if (field_matrix[i][j].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                            return false;
                        }
                    }
                }
            }
        } else {
            for (int i = ship.x - 1; i <= ship.x + 1; i++) {
                for (int j = ship.y - 1; j <= ship.y + ship.size; j++) {
                    if (i >= 0 && i < 10 && j >= 0 && j < 10) {
                        if (field_matrix[i][j].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    public Cell getCellmatrix(int x, int y) {
        if (x >= 0 && x < 10 && y >= 0 && y < 10) {
            return this.field_matrix[x][y];
        }
        return null;
    }

    public void clear_field() {
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                field_matrix[i][j].setTip(CELL_TYPE.UNOPENED);
            }
        }
        shipArrayList.clear(); // Очищаем список кораблей
        blows = 0;
        hits = 0;
    }

    public Cell[][] getField_matrix() {
        return field_matrix;
    }

    public boolean isFailure() {
        // Проверяем все клетки кораблей
        boolean hasLiveShips = false;

        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                Cell c = field_matrix[i][j];
                byte tip = c.getTip();

                // Если есть хоть одна целая (не открытая занятая) клетка корабля
                // ИЛИ раненная клетка - значит корабль еще жив
                if (tip == CELL_TYPE.UNOPENED_OCCUPIED) {
                    //   System.out.println("Cell [" + i + "," + j + "] is still intact (UNOPENED_OCCUPIED)");
                    hasLiveShips = true;
                }
                if (tip == CELL_TYPE.OPEN_WOUND) {
                    //  System.out.println("Cell [" + i + "," + j + "] is wounded (OPEN_WOUND)");
                    hasLiveShips = true;
                }
            }
        }

        // Проверяем, что все клетки кораблей уничтожены (OPEN_DEATH)
        int destroyedCells = 0;
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                if (field_matrix[i][j].getTip() == CELL_TYPE.OPEN_DEATH) {
                    destroyedCells++;
                }
            }
        }

//        System.out.println("Total destroyed cells: " + destroyedCells);
//        System.out.println("Has live ships: " + hasLiveShips);
//        System.out.println("Total ships in list: " + shipArrayList.size());

        // Все корабли уничтожены если нет живых клеток
        return !hasLiveShips;
    }

    public void auto_completion_the_card() {
        // Сначала обрабатываем убитые корабли (как и было)
        search_dead_ships();

        // Отмечаем пустые клетки вокруг УБИТЫХ кораблей (как и было)
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                Cell c = field_matrix[i][j];
                if (c.getTip() == CELL_TYPE.OPEN_DEATH) {
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dy = -1; dy <= 1; dy++) {
                            int nx = i + dx;
                            int ny = j + dy;
                            if (nx >= 0 && nx < 10 && ny >= 0 && ny < 10) {
                                Cell neighbor = field_matrix[nx][ny];
                                if (neighbor.getTip() == CELL_TYPE.UNOPENED ||
                                    neighbor.getTip() == CELL_TYPE.UNOPENED_EMPTY) {
                                    neighbor.setTip(CELL_TYPE.OPEN_FREE);
                                }
                            }
                        }
                    }
                }
            }
        }

        // === НОВОЕ: Отметка диагоналей вокруг РАНЕНЫХ клеток ===
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                Cell c = field_matrix[i][j];
                if (c.getTip() == CELL_TYPE.OPEN_WOUND) {
                    // Только диагонали: (-1,-1), (-1,+1), (+1,-1), (+1,+1)
                    int[][] diagonals = {{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
                    for (int[] d : diagonals) {
                        int nx = i + d[0];
                        int ny = j + d[1];
                        if (nx >= 0 && nx < 10 && ny >= 0 && ny < 10) {
                            Cell diag = field_matrix[nx][ny];
                            // Разрешаем отмечать ТОЛЬКО если клетка не занята кораблём
                            if (diag.getTip() == CELL_TYPE.UNOPENED ||
                                diag.getTip() == CELL_TYPE.UNOPENED_EMPTY) {
                                diag.setTip(CELL_TYPE.OPEN_FREE);
                            }
                        }
                    }
                }
            }
        }
    }

    public boolean take_attac(int x, int y) {
        //    System.out.println("\n=== take_attac at [" + x + "," + y + "] ===");

        // Проверка границ
        if (x < 0 || x >= 10 || y < 0 || y >= 10) {
            //     System.out.println("Out of bounds!");
            return false;
        }

        Cell c = field_matrix[x][y];
        byte currentTip = c.getTip();

        //  System.out.println("Current cell tip: " + currentTip + " (UNOPENED_OCCUPIED=" + CELL_TYPE.UNOPENED_OCCUPIED + ")");

        // Проверка, можно ли атаковать эту клетку
        if (currentTip == CELL_TYPE.OPEN_FREE ||
                currentTip == CELL_TYPE.OPEN_WOUND ||
                currentTip == CELL_TYPE.OPEN_DEATH) {
            //  System.out.println("Cell already attacked or opened!");
            return false; // Уже атакована
        }

        blows++;
        //  System.out.println("Blow #" + blows);

        if (currentTip == CELL_TYPE.UNOPENED || currentTip == CELL_TYPE.UNOPENED_EMPTY) {
            c.setTip(CELL_TYPE.OPEN_FREE);
            //  System.out.println("Miss - set to OPEN_FREE");
        } else if (currentTip == CELL_TYPE.UNOPENED_OCCUPIED) {
            c.setTip(CELL_TYPE.OPEN_WOUND);
            hits++;
            //   System.out.println("HIT! - set to OPEN_WOUND, total hits: " + hits);

            // Сразу проверим, не убит ли корабль
            //  System.out.println("Checking if ship is destroyed...");
            search_dead_ships();
        } else {
            //   System.out.println("Unknown cell type: " + currentTip);
        }

        // Всегда вызываем auto_completion_the_card чтобы обновить соседние клетки
        // System.out.println("Auto-completing card...");
        auto_completion_the_card();

        //  System.out.println("=== take_attac finished ===\n");
        return true;
    }

    public void search_dead_ships() {
        // System.out.println("\n=== search_dead_ships() ===");
        // System.out.println("Total ships in list: " + shipArrayList.size());

        if (shipArrayList.isEmpty()) {
            //  System.out.println("WARNING: shipArrayList is empty! Ships won't be marked as destroyed.");
            //  System.out.println("This is likely why player's ships never get marked as OPEN_DEATH.");
            return;
        }

        Iterator<Ship> itr = shipArrayList.iterator();
        int shipIndex = 0;
        int destroyedShips = 0;

        while (itr.hasNext()) {
            Ship s = itr.next();
            shipIndex++;
            boolean allCellsHit = true;

//            System.out.println("Checking ship #" + shipIndex +
//                    " at [" + s.x + "," + s.y +
//                    "] size: " + s.size +
//                    " horizontal: " + s.orientation_horizontal);

            // Проверяем все клетки корабля
            if (!s.orientation_horizontal) {
                // Вертикальный корабль
                for (int m = s.x; m < s.x + s.size; m++) {
                    if (m >= 0 && m < 10) {
                        byte tip = field_matrix[m][s.y].getTip();
                        //    System.out.println("  Cell [" + m + "," + s.y + "] tip: " + tip);
                        // Корабль считается убитым, если ВСЕ его клетки OPEN_WOUND или OPEN_DEATH
                        if (tip != CELL_TYPE.OPEN_WOUND && tip != CELL_TYPE.OPEN_DEATH) {
                            allCellsHit = false;
                            //        System.out.println("  Ship not destroyed - cell not wounded/death");
                            break;
                        }
                    } else {
                        allCellsHit = false;
                        break;
                    }
                }

                // Если корабль полностью ранен/убит
                if (allCellsHit) {
                    //    System.out.println("Ship #" + shipIndex + " is DESTROYED! Marking as OPEN_DEATH");
                    destroyedShips++;
                    // Обновляем все клетки корабля до OPEN_DEATH
                    for (int j = s.x; j < s.x + s.size; j++) {
                        if (j >= 0 && j < 10) {
                            field_matrix[j][s.y].setTip(CELL_TYPE.OPEN_DEATH);
                            //    System.out.println("  Cell [" + j + "," + s.y + "] set to OPEN_DEATH");
                        }
                    }
                }
            } else {
                // Горизонтальный корабль
                for (int i = s.y; i < s.y + s.size; i++) {
                    if (i >= 0 && i < 10) {
                        byte tip = field_matrix[s.x][i].getTip();
                        //  System.out.println("  Cell [" + s.x + "," + i + "] tip: " + tip);
                        // Корабль считается убитым, если ВСЕ его клетки OPEN_WOUND или OPEN_DEATH
                        if (tip != CELL_TYPE.OPEN_WOUND && tip != CELL_TYPE.OPEN_DEATH) {
                            allCellsHit = false;
                            //     System.out.println("  Ship not destroyed - cell not wounded/death");
                            break;
                        }
                    } else {
                        allCellsHit = false;
                        break;
                    }
                }

                // Если корабль полностью ранен/убит
                if (allCellsHit) {
                    //  System.out.println("Ship #" + shipIndex + " is DESTROYED! Marking as OPEN_DEATH");
                    destroyedShips++;
                    // Обновляем все клетки корабля до OPEN_DEATH
                    for (int k = s.y; k < s.y + s.size; k++) {
                        if (k >= 0 && k < 10) {
                            field_matrix[s.x][k].setTip(CELL_TYPE.OPEN_DEATH);
                            //        System.out.println("  Cell [" + s.x + "," + k + "] set to OPEN_DEATH");
                        }
                    }
                }
            }
        }
//        System.out.println("Total destroyed ships: " + destroyedShips + " out of " + shipArrayList.size());
//        System.out.println("=== search_dead_ships() finished ===\n");
    }

    public float average_value() {
        try {
            return (float) hits / (float) blows;
        } catch (ArithmeticException e) {
            return 0;
        }
    }

    // Метод для отладки - показывает текущее состояние поля
    public void printField() {
//        System.out.println("\n=== CURRENT FIELD STATE ===");
//        System.out.println("Blows: " + blows + ", Hits: " + hits);
//        System.out.println("Total ships in list: " + shipArrayList.size());

        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                byte tip = field_matrix[i][j].getTip();
                char symbol = ' ';
                if (tip == CELL_TYPE.UNOPENED) symbol = '.';
                else if (tip == CELL_TYPE.UNOPENED_OCCUPIED) symbol = 'S';
                else if (tip == CELL_TYPE.OPEN_FREE) symbol = 'O';
                else if (tip == CELL_TYPE.OPEN_WOUND) symbol = 'X';
                else if (tip == CELL_TYPE.OPEN_DEATH) symbol = 'D';
                else symbol = '?';
                System.out.print(symbol + " ");
            }
       //     System.out.println("| " + (9 - i));
        }
        System.out.println("0 1 2 3 4 5 6 7 8 9");

        int occupied = countOccupiedCells();
        int wounded = countWoundedCells();
        int destroyed = countDestroyedCells();
//        System.out.println("Intact ship cells: " + occupied);
//        System.out.println("Wounded ship cells: " + wounded);
//        System.out.println("Destroyed ship cells: " + destroyed);
//        System.out.println("Total ship cells: " + (occupied + wounded + destroyed));
//        System.out.println("isFailure(): " + isFailure());
//        System.out.println("===========================\n");
    }

    private int countOccupiedCells() {
        int count = 0;
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                byte tip = field_matrix[i][j].getTip();
                if (tip == CELL_TYPE.UNOPENED_OCCUPIED) {
                    count++;
                }
            }
        }
        return count;
    }

    private int countWoundedCells() {
        int count = 0;
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                if (field_matrix[i][j].getTip() == CELL_TYPE.OPEN_WOUND) {
                    count++;
                }
            }
        }
        return count;
    }

    private int countDestroyedCells() {
        int count = 0;
        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                if (field_matrix[i][j].getTip() == CELL_TYPE.OPEN_DEATH) {
                    count++;
                }
            }
        }
        return count;
    }

    // Добавим геттер для списка кораблей (для отладки)

    public void setCustomShips(ArrayList<Ship> ships) {
        clear_field();
        shipArrayList.clear();

        for (Ship ship : ships) {
            if (add_ship_on_field(ship)) {
                shipArrayList.add(ship);
            }
        }
    }

    // Добавим метод для принудительного добавления корабля (для отладки)
    public void addShipForDebug(Ship ship) {
        if (add_ship_on_field(ship)) {
            shipArrayList.add(ship);
         //   System.out.println("DEBUG: Added ship at [" + ship.x + "," + ship.y +
          //          "] size: " + ship.size);
        }
    }


}
