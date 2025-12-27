package com.sea.battle.lite.battleScreen;

import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;

import java.util.ArrayList;

public class GameStatistics {
    // Статистика игрока
    private int playerShots;
    private int playerHits;
    private int playerMisses;

    // Статистика AI
    private int opponentShots;
    private int opponentHits;
    private int opponentMisses;

    // Статистика кораблей игрока (по типам: 4,3,2,1)
    private int[] playerShipsDestroyed = new int[4];
    private int[] playerInitialShips = new int[4];

    // Статистика кораблей AI (по типам: 4,3,2,1)
    private int[] opponentShipsDestroyed = new int[4];
    private int[] opponentInitialShips = new int[4];

    // Подбитые клетки
    private int playerCellsHit;
    private int opponentCellsHit;

    // Результат игры
    private boolean playerWon;

    public GameStatistics() {
        reset();
    }

    public void reset() {
        playerShots = 0;
        playerHits = 0;
        playerMisses = 0;
        opponentShots = 0;
        opponentHits = 0;
        opponentMisses = 0;
        playerCellsHit = 0;
        opponentCellsHit = 0;

        for (int i = 0; i < 4; i++) {
            playerShipsDestroyed[i] = 0;
            opponentShipsDestroyed[i] = 0;
            playerInitialShips[i] = 0;
            opponentInitialShips[i] = 0;
        }
    }

    public void initializeShips(Field playerField, Field opponentField) {
        // Подсчитываем начальные корабли игрока
        countInitialShips(playerField, playerInitialShips);
        // Подсчитываем начальные корабли противника
        countInitialShips(opponentField, opponentInitialShips);
    }

    private void countInitialShips(Field field, int[] shipCounts) {
        // Обнуляем счетчики
        for (int i = 0; i < 4; i++) {
            shipCounts[i] = 0;
        }

        ArrayList<Ship> ships = field.getShips();
        for (Ship ship : ships) {
            int sizeIndex = ship.size - 1; // 4->3, 3->2, 2->1, 1->0
            if (sizeIndex >= 0 && sizeIndex < 4) {
                shipCounts[sizeIndex]++;
            }
        }

        // Если ships пустой, используем стандартную расстановку
        if (ships.isEmpty()) {
            shipCounts[3] = 4; // 4 катера (1 клетка)
            shipCounts[2] = 3; // 3 эсминца (2 клетки)
            shipCounts[1] = 2; // 2 крейсера (3 клетки)
            shipCounts[0] = 1; // 1 линкор (4 клетки)
        }
    }

    public void recordPlayerShot(boolean hit) {
        playerShots++;
        if (hit) {
            playerHits++;
        } else {
            playerMisses++;
        }
    }

    public void recordOpponentShot(boolean hit) {
        opponentShots++;
        if (hit) {
            opponentHits++;
        } else {
            opponentMisses++;
        }
    }

    public void updatePlayerShipsDestroyed(Field opponentField) {
        updateShipsDestroyed(opponentField, opponentShipsDestroyed);
    }

    public void updateOpponentShipsDestroyed(Field playerField) {
        updateShipsDestroyed(playerField, playerShipsDestroyed);
    }

    private void updateShipsDestroyed(Field field, int[] destroyedShips) {
        Cell[][] matrix = field.getField_matrix();

        // Сбрасываем счетчики
        for (int i = 0; i < 4; i++) {
            destroyedShips[i] = 0;
        }

        ArrayList<Ship> ships = field.getShips();
        for (Ship ship : ships) {
            boolean allDestroyed = true;

            // Проверяем все клетки корабля
            if (!ship.orientation_horizontal) {
                for (int i = ship.x; i < ship.x + ship.size; i++) {
                    if (i >= 0 && i < 10) {
                        byte tip = matrix[i][ship.y].getTip();
                        if (tip != CELL_TYPE.OPEN_DEATH && tip != CELL_TYPE.OPEN_WOUND) {
                            allDestroyed = false;
                            break;
                        }
                    }
                }
            } else {
                for (int i = ship.y; i < ship.y + ship.size; i++) {
                    if (i >= 0 && i < 10) {
                        byte tip = matrix[ship.x][i].getTip();
                        if (tip != CELL_TYPE.OPEN_DEATH && tip != CELL_TYPE.OPEN_WOUND) {
                            allDestroyed = false;
                            break;
                        }
                    }
                }
            }

            // Если корабль полностью уничтожен
            if (allDestroyed) {
                int sizeIndex = ship.size - 1;
                if (sizeIndex >= 0 && sizeIndex < 4) {
                    destroyedShips[sizeIndex]++;
                }
            }
        }
    }

    public void updateFinalStats(Field playerField, Field opponentField) {
        // Подсчитываем подбитые клетки игрока
        playerCellsHit = countCellsHit(playerField);
        // Подсчитываем подбитые клетки противника
        opponentCellsHit = countCellsHit(opponentField);

        // Обновляем статистику уничтоженных кораблей
        updatePlayerShipsDestroyed(opponentField);
        updateOpponentShipsDestroyed(playerField);
    }

    private int countCellsHit(Field field) {
        int hitCells = 0;
        Cell[][] matrix = field.getField_matrix();

        for (int i = 0; i < 10; i++) {
            for (int j = 0; j < 10; j++) {
                byte tip = matrix[i][j].getTip();
                if (tip == CELL_TYPE.OPEN_WOUND || tip == CELL_TYPE.OPEN_DEATH) {
                    hitCells++;
                }
            }
        }

        return hitCells;
    }

    // Геттеры

    public int getPlayerShots() {
        return playerShots;
    }

    public int getPlayerHits() {
        return playerHits;
    }

    public int getPlayerMisses() {
        return playerMisses;
    }

    public float getPlayerAccuracy() {
        return playerShots > 0 ? (float) playerHits / playerShots : 0;
    }

    public int getOpponentShots() {
        return opponentShots;
    }

    public int getOpponentHits() {
        return opponentHits;
    }

    public int getOpponentMisses() {
        return opponentMisses;
    }

    public float getOpponentAccuracy() {
        return opponentShots > 0 ? (float) opponentHits / opponentShots : 0;
    }

    public int[] getPlayerShipStats() {
        return playerShipsDestroyed;
    }

    public int[] getOpponentShipStats() {
        return opponentShipsDestroyed;
    }

    public int getPlayerCellsHit() {
        return playerCellsHit;
    }

    public int getOpponentCellsHit() {
        return opponentCellsHit;
    }

    public void setPlayerWon(boolean won) {
        this.playerWon = won;
    }

    public boolean isPlayerWon() {
        return playerWon;
    }

    public int getPlayerRowsCount() {
        return 6 + 4; // Основная статистика + корабли
    }

    public int getOpponentRowsCount() {
        return 6 + 4; // Основная статистика + корабли
    }
}
