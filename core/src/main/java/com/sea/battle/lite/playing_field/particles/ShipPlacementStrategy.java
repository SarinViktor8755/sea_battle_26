package com.sea.battle.lite.playing_field.particles;

import com.badlogic.gdx.math.MathUtils;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;

import java.util.ArrayList;

/**
 * Стратегия интеллектуального размещения кораблей
 */
public class ShipPlacementStrategy {

    // Константы стратегии

    private static final float SMALL_SHIP_CLUSTER_PROBABILITY = 0.4f;

    private static final int MAX_ATTEMPTS = 500;

    // Типы размещения кораблей
    public enum PlacementType {
        EDGE,       // У края поля
        CENTRAL,    // В центре поля
        STRATEGIC,  // Стратегическое (смешанное)
        DECEPTIVE,  // Обманное (неожиданное)
        CLUSTER     // В кластере с другими
    }

    // Типы размеров кораблей
    public enum ShipSizeType {
        LARGE,      // 3-4 клетки
        MEDIUM,     // 2 клетки
        SMALL       // 1 клетка
    }

    /**
     * План размещения корабля
     */
    private static class ShipPlan {
        int size;
        ShipSizeType sizeType;
        PlacementType placementType;
        int index;

        ShipPlan(int size, ShipSizeType sizeType, PlacementType placementType, int index) {
            this.size = size;
            this.sizeType = sizeType;
            this.placementType = placementType;
            this.index = index;
        }
    }

    /**
     * Стратегический план размещения всех кораблей
     */
    private static class StrategicPlan {
        ArrayList<ShipPlan> shipPlans = new ArrayList<>();

        void addShipPlan(int size, ShipSizeType sizeType, PlacementType placementType, int index) {
            shipPlans.add(new ShipPlan(size, sizeType, placementType, index));
        }
    }

    /**
     * Интеллектуальное размещение кораблей на поле
     */
    public static void placeShipsIntelligently(Field field) {
        field.clear_field();

        // Создаем стратегический план размещения
        StrategicPlan plan = createStrategicPlan();

        // Размещаем корабли согласно плану
        for (ShipPlan shipPlan : plan.shipPlans) {
            placeShipByPlan(field, shipPlan);
        }

        // Оптимизируем расстановку
        optimizePlacement(field);

        // Отладочная информация
        System.out.println("Intelligent placement completed. Ships: " + field.getShipCount());
    }

    /**
     * Создает стратегический план размещения
     */
    private static StrategicPlan createStrategicPlan() {
        StrategicPlan plan = new StrategicPlan();

        // Линкор (4) - всегда к краю
        plan.addShipPlan(4, ShipSizeType.LARGE, PlacementType.EDGE, 0);

        // Крейсеры (3, 3) - к краю, но разным краям
        plan.addShipPlan(3, ShipSizeType.LARGE, PlacementType.EDGE, 1);
        plan.addShipPlan(3, ShipSizeType.LARGE, PlacementType.EDGE, 2);

        // Эсминцы (2, 2, 2) - смешанная стратегия
        plan.addShipPlan(2, ShipSizeType.MEDIUM, PlacementType.STRATEGIC, 0);
        plan.addShipPlan(2, ShipSizeType.MEDIUM, PlacementType.CENTRAL, 1);
        plan.addShipPlan(2, ShipSizeType.MEDIUM, PlacementType.DECEPTIVE, 2);

        // Катера (1, 1, 1, 1) - обманная тактика
        plan.addShipPlan(1, ShipSizeType.SMALL, PlacementType.DECEPTIVE, 0);
        plan.addShipPlan(1, ShipSizeType.SMALL, PlacementType.CLUSTER, 1);
        plan.addShipPlan(1, ShipSizeType.SMALL, PlacementType.DECEPTIVE, 2);
        plan.addShipPlan(1, ShipSizeType.SMALL, PlacementType.CLUSTER, 3);

        return plan;
    }

    /**
     * Размещает корабль согласно плану
     */
    private static void placeShipByPlan(Field field, ShipPlan shipPlan) {
        int attempts = 0;
        boolean placed = false;

        while (!placed && attempts < MAX_ATTEMPTS) {
            Ship ship = createShipByPlan(shipPlan, field);

            if (ship != null && field.canPlaceShip(ship) &&
                checkShipIsolation(ship, field)) {

                field.add_ship_on_field(ship);
                field.getShips().add(ship);
                placed = true;
            }

            attempts++;
        }

        // Если не удалось разместить по плану, используем форсированное размещение
        if (!placed) {
            forcePlaceShip(field, shipPlan.size);
        }
    }

    /**
     * Создает корабль согласно стратегическому плану
     */
    private static Ship createShipByPlan(ShipPlan plan, Field field) {
        Ship ship = new Ship();
        ship.size = (byte) plan.size;

        // Определяем ориентацию в зависимости от типа размещения
        ship.orientation_horizontal = determineOrientation(plan);

        // Получаем позицию согласно стратегии
        int[] position = getStrategicPosition(plan, field);
        ship.x = (byte) position[0];
        ship.y = (byte) position[1];

        return ship;
    }

    /**
     * Определяет оптимальную ориентацию корабля
     */
    private static boolean determineOrientation(ShipPlan plan) {
        switch (plan.placementType) {
            case EDGE:
                return MathUtils.randomBoolean(0.7f);
            case CENTRAL:
                return MathUtils.randomBoolean();
            case STRATEGIC:
                return plan.size >= 3 ? MathUtils.randomBoolean(0.6f) : MathUtils.randomBoolean();
            case DECEPTIVE:
                return MathUtils.randomBoolean(0.3f);
            case CLUSTER:
                return MathUtils.randomBoolean(0.4f);
            default:
                return MathUtils.randomBoolean();
        }
    }

    /**
     * Получает стратегическую позицию для корабля
     */
    private static int[] getStrategicPosition(ShipPlan plan, Field field) {
        switch (plan.placementType) {
            case EDGE:
                return getEdgePosition(plan.size, plan.index % 4);
            case CENTRAL:
                return getCentralPosition(plan.size);
            case STRATEGIC:
                return getStrategicPosition(plan.size, field);
            case DECEPTIVE:
                return getDeceptivePosition(plan.size, plan.index, field);
            case CLUSTER:
                return getClusterPosition(plan.size, plan.index, field);
            default:
                return new int[]{MathUtils.random(0, 9), MathUtils.random(0, 9)};
        }
    }

    /**
     * Позиция у края поля
     */
    private static int[] getEdgePosition(int size, int edgeIndex) {
        int x = 0, y = 0;
        boolean horizontal = MathUtils.randomBoolean(0.7f);

        // edgeIndex: 0=верх, 1=право, 2=низ, 3=лево
        switch (edgeIndex) {
            case 0: // Верх
                x = MathUtils.random(0, 2);
                y = MathUtils.random(0, 9 - size);
                horizontal = true;
                break;
            case 1: // Право
                y = MathUtils.random(8, 9);
                if (y + size > 10) y = 10 - size;
                x = MathUtils.random(0, 9);
                horizontal = false;
                break;
            case 2: // Низ
                x = MathUtils.random(8, 9);
                y = MathUtils.random(0, 9 - size);
                horizontal = true;
                break;
            case 3: // Лево
                y = MathUtils.random(0, 2);
                x = MathUtils.random(0, 9);
                horizontal = false;
                break;
        }

        // Корректируем если не влезает
        if (!horizontal && x + size > 10) {
            horizontal = true;
            if (y + size > 10) y = 10 - size;
        }

        return new int[]{x, y};
    }

    /**
     * Центральная позиция
     */
    private static int[] getCentralPosition(int size) {
        int centerMin = 3;
        int centerMax = 7 - size;

        int x = MathUtils.random(centerMin, centerMax);
        int y = MathUtils.random(centerMin, centerMax);

        return new int[]{x, y};
    }

    /**
     * Стратегическая позиция (смешанная)
     */
    private static int[] getStrategicPosition(int size, Field field) {
        if (MathUtils.randomBoolean(0.6f)) {
            int margin = MathUtils.random(1, 3);
            int edge = MathUtils.random(0, 3);

            switch (edge) {
                case 0: // Верх с отступом
                    return new int[]{margin, MathUtils.random(margin, 9 - size - margin)};
                case 1: // Право с отступом
                    return new int[]{MathUtils.random(margin, 9 - margin), 9 - margin};
                case 2: // Низ с отступом
                    return new int[]{9 - margin, MathUtils.random(margin, 9 - size - margin)};
                case 3: // Лево с отступом
                    return new int[]{MathUtils.random(margin, 9 - margin), margin};
            }
        }

        return getCentralPosition(size);
    }

    /**
     * Обманная позиция (неожиданная)
     */
    private static int[] getDeceptivePosition(int size, int index, Field field) {
        ArrayList<int[]> deceptivePositions = new ArrayList<>();

        // 1. Углы
        deceptivePositions.add(new int[]{0, 0});
        deceptivePositions.add(new int[]{0, 9});
        deceptivePositions.add(new int[]{9, 0});
        deceptivePositions.add(new int[]{9, 9});

        // 2. Рядом с существующими крупными кораблями
        for (Ship ship : field.getShips()) {
            if (ship.size >= 3) {
                deceptivePositions.add(new int[]{MathUtils.clamp(ship.x + 1, 0, 9),
                    MathUtils.clamp(ship.y - 1, 0, 9)});
                deceptivePositions.add(new int[]{MathUtils.clamp(ship.x - 1, 0, 9),
                    MathUtils.clamp(ship.y + 1, 0, 9)});
            }
        }

        // 3. Диагональные паттерны
        deceptivePositions.add(new int[]{index * 2 % 10, (index * 2 + 1) % 10});
        deceptivePositions.add(new int[]{(index * 3) % 10, (index * 4) % 10});

        // Выбираем позицию
        int[] pos = deceptivePositions.get(MathUtils.random(0, deceptivePositions.size() - 1));

        // Корректируем размер
        if (pos[0] + size > 10) pos[0] = 10 - size;
        if (pos[1] + size > 10) pos[1] = 10 - size;

        return pos;
    }

    /**
     * Позиция в кластере
     */
    private static int[] getClusterPosition(int size, int index, Field field) {
        // Ищем существующие маленькие корабли для создания кластера
        ArrayList<Ship> smallShips = new ArrayList<>();
        for (Ship ship : field.getShips()) {
            if (ship.size == size) {
                smallShips.add(ship);
            }
        }

        if (smallShips.size() >= 2 && MathUtils.randomBoolean(SMALL_SHIP_CLUSTER_PROBABILITY)) {
            Ship s1 = smallShips.get(MathUtils.random(0, smallShips.size() - 1));
            Ship s2 = smallShips.get(MathUtils.random(0, smallShips.size() - 1));

            int centerX = (s1.x + s2.x) / 2;
            int centerY = (s1.y + s2.y) / 2;

            // Ищем свободную позицию вокруг центра кластера
            for (int radius = 1; radius <= 3; radius++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    for (int dy = -radius; dy <= radius; dy++) {
                        if (Math.abs(dx) == radius || Math.abs(dy) == radius) {
                            int x = MathUtils.clamp(centerX + dx, 0, 9);
                            int y = MathUtils.clamp(centerY + dy, 0, 9);

                            Ship testShip = new Ship();
                            testShip.x = (byte) x;
                            testShip.y = (byte) y;
                            testShip.size = (byte) size;
                            testShip.orientation_horizontal = true;

                            if (field.canPlaceShip(testShip)) {
                                return new int[]{x, y};
                            }
                        }
                    }
                }
            }
        }

        return getDeceptivePosition(size, index, field);
    }

    /**
     * Проверяет изоляцию корабля (правило "одной клетки")
     */
    private static boolean checkShipIsolation(Ship ship, Field field) {
        int startX = Math.max(0, ship.x - 1);
        int endX = Math.min(9, ship.orientation_horizontal ? ship.x + 1 : ship.x + ship.size);
        int startY = Math.max(0, ship.y - 1);
        int endY = Math.min(9, ship.orientation_horizontal ? ship.y + ship.size : ship.y + 1);

        for (int x = startX; x <= endX; x++) {
            for (int y = startY; y <= endY; y++) {
                // Пропускаем клетки самого корабля
                boolean isShipCell = false;
                if (ship.orientation_horizontal) {
                    if (x == ship.x && y >= ship.y && y < ship.y + ship.size) {
                        isShipCell = true;
                    }
                } else {
                    if (y == ship.y && x >= ship.x && x < ship.x + ship.size) {
                        isShipCell = true;
                    }
                }

                if (!isShipCell) {
                    Cell cell = field.getCellmatrix(x, y);
                    if (cell != null && cell.getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Оптимизирует расстановку кораблей
     */
    private static void optimizePlacement(Field field) {
        fixDenseClusters(field);
        improveLargeShipProtection(field);
        balanceDistribution(field);
    }

    /**
     * Исправляет слишком плотные кластеры
     */
    private static void fixDenseClusters(Field field) {
        ArrayList<Ship> ships = field.getShips();

        for (int i = 0; i < ships.size(); i++) {
            Ship ship1 = ships.get(i);

            for (int j = i + 1; j < ships.size(); j++) {
                Ship ship2 = ships.get(j);

                int minDistance = calculateMinDistance(ship1, ship2);

                if (minDistance < 2) {
                    Ship shipToMove = ship1.size <= ship2.size ? ship1 : ship2;
                    if (tryMoveShipAway(shipToMove, field, 2)) {
                        System.out.println("Fixed dense cluster between ships size " +
                            ship1.size + " and " + ship2.size);
                    }
                }
            }
        }
    }

    /**
     * Улучшает защиту крупных кораблей
     */
    private static void improveLargeShipProtection(Field field) {
        for (Ship ship : field.getShips()) {
            if (ship.size >= 3) {
                addDecoyNearLargeShip(ship, field);
            }
        }
    }

    /**
     * Балансирует распределение кораблей по полю
     */
    private static void balanceDistribution(Field field) {
        int[] quadrantCount = new int[4];

        for (Ship ship : field.getShips()) {
            int quadrant = getShipQuadrant(ship);
            quadrantCount[quadrant]++;
        }

        int maxQuadrant = 0;
        for (int i = 1; i < 4; i++) {
            if (quadrantCount[i] > quadrantCount[maxQuadrant]) {
                maxQuadrant = i;
            }
        }

        if (quadrantCount[maxQuadrant] > 3) {
            for (Ship ship : field.getShips()) {
                if (getShipQuadrant(ship) == maxQuadrant && ship.size <= 2) {
                    if (tryMoveToEmptyQuadrant(ship, field, maxQuadrant)) {
                        break;
                    }
                }
            }
        }
    }

    /**
     * Добавляет "приманку" рядом с крупным кораблем
     */
    private static void addDecoyNearLargeShip(Ship largeShip, Field field) {
        boolean hasDecoyNearby = false;
        for (Ship ship : field.getShips()) {
            if (ship.size == 1) {
                int distance = calculateMinDistance(largeShip, ship);
                if (distance <= 2) {
                    hasDecoyNearby = true;
                    break;
                }
            }
        }

        // Можно добавить логику пометки клеток как "приманка"
    }

    /**
     * Вычисляет минимальное расстояние между кораблями
     */
    private static int calculateMinDistance(Ship ship1, Ship ship2) {
        int minDistance = Integer.MAX_VALUE;

        ArrayList<int[]> cells1 = getShipCells(ship1);
        ArrayList<int[]> cells2 = getShipCells(ship2);

        for (int[] cell1 : cells1) {
            for (int[] cell2 : cells2) {
                int distance = Math.max(Math.abs(cell1[0] - cell2[0]),
                    Math.abs(cell1[1] - cell2[1]));
                minDistance = Math.min(minDistance, distance);
            }
        }

        return minDistance;
    }

    /**
     * Получает все клетки корабля
     */
    private static ArrayList<int[]> getShipCells(Ship ship) {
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

    /**
     * Определяет квадрант корабля
     */
    private static int getShipQuadrant(Ship ship) {
        int centerX = ship.orientation_horizontal ? ship.x : ship.x + ship.size / 2;
        int centerY = ship.orientation_horizontal ? ship.y + ship.size / 2 : ship.y;

        if (centerX < 5) {
            return centerY < 5 ? 0 : 2;
        } else {
            return centerY < 5 ? 1 : 3;
        }
    }

    /**
     * Пытается переместить корабль в пустой квадрант
     */
    private static boolean tryMoveToEmptyQuadrant(Ship ship, Field field, int avoidQuadrant) {
        int[] quadrantCount = new int[4];
        for (Ship s : field.getShips()) {
            if (s != ship) {
                quadrantCount[getShipQuadrant(s)]++;
            }
        }

        int targetQuadrant = 0;
        for (int i = 1; i < 4; i++) {
            if (quadrantCount[i] < quadrantCount[targetQuadrant] && i != avoidQuadrant) {
                targetQuadrant = i;
            }
        }

        int[][] quadrantBounds = {
            {0, 0, 4, 4},
            {5, 0, 9, 4},
            {0, 5, 4, 9},
            {5, 5, 9, 9}
        };

        int[] bounds = quadrantBounds[targetQuadrant];

        for (int attempt = 0; attempt < 50; attempt++) {
            int x = MathUtils.random(bounds[0], bounds[2]);
            int y = MathUtils.random(bounds[1], bounds[3]);

            if (!ship.orientation_horizontal && x + ship.size > bounds[2]) continue;
            if (ship.orientation_horizontal && y + ship.size > bounds[3]) continue;

            Ship testShip = new Ship();
            testShip.x = (byte) x;
            testShip.y = (byte) y;
            testShip.size = ship.size;
            testShip.orientation_horizontal = ship.orientation_horizontal;

            if (field.canPlaceShip(testShip) && checkShipIsolation(testShip, field)) {
                field.removeShip(ship);
                field.add_ship_on_field(testShip);
                field.getShips().add(testShip);
                return true;
            }
        }

        return false;
    }

    /**
     * Пытается отодвинуть корабль
     */
    private static boolean tryMoveShipAway(Ship ship, Field field, int minDistance) {
        int originalX = ship.x;
        int originalY = ship.y;
        boolean originalOrientation = ship.orientation_horizontal;

        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        for (int[] dir : directions) {
            for (int distance = 1; distance <= 3; distance++) {
                int newX = originalX + dir[0] * distance;
                int newY = originalY + dir[1] * distance;

                if (newX < 0 || newX >= 10 || newY < 0 || newY >= 10) continue;
                if (!ship.orientation_horizontal && newX + ship.size > 10) continue;
                if (ship.orientation_horizontal && newY + ship.size > 10) continue;

                ship.x = (byte) newX;
                ship.y = (byte) newY;

                if (field.canPlaceShip(ship) &&
                    checkShipIsolation(ship, field) &&
                    checkMinDistanceFromOthers(ship, field, minDistance)) {

                    field.removeShip(ship);
                    field.add_ship_on_field(ship);
                    return true;
                }
            }
        }

        ship.x = (byte) originalX;
        ship.y = (byte) originalY;
        ship.orientation_horizontal = originalOrientation;

        return false;
    }

    /**
     * Проверяет минимальное расстояние до других кораблей
     */
    private static boolean checkMinDistanceFromOthers(Ship ship, Field field, int minDistance) {
        for (Ship other : field.getShips()) {
            if (other != ship) {
                int distance = calculateMinDistance(ship, other);
                if (distance < minDistance) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Форсированное размещение корабля
     */
    private static void forcePlaceShip(Field field, int size) {
        Ship ship = new Ship();
        ship.size = (byte) size;

        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                for (boolean horizontal : new boolean[]{true, false}) {
                    ship.x = (byte) x;
                    ship.y = (byte) y;
                    ship.orientation_horizontal = horizontal;

                    if (!horizontal && x + size > 10) continue;
                    if (horizontal && y + size > 10) continue;

                    if (field.canPlaceShip(ship)) {
                        field.add_ship_on_field(ship);
                        field.getShips().add(ship);
                        return;
                    }
                }
            }
        }
    }

    /**
     * Простая стратегия размещения (для быстрой игры)
     */
    public static void placeShipsSimple(Field field) {
        field.clear_field();

        // Размещаем корабли по классической схеме
        placeShipWithGuarantee(field, 4);
        placeShipWithGuarantee(field, 3);
        placeShipWithGuarantee(field, 3);
        placeShipWithGuarantee(field, 2);
        placeShipWithGuarantee(field, 2);
        placeShipWithGuarantee(field, 2);
        placeShipWithGuarantee(field, 1);
        placeShipWithGuarantee(field, 1);
        placeShipWithGuarantee(field, 1);
        placeShipWithGuarantee(field, 1);
    }

    /**
     * Размещает корабль с гарантией (старый метод)
     */
    private static void placeShipWithGuarantee(Field field, int size) {
        int attempts = 0;
        boolean placed = false;

        while (!placed && attempts < 1000) {
            Ship ship = new Ship();
            ship.x = (byte) MathUtils.random(0, 9);
            ship.y = (byte) MathUtils.random(0, 9);
            ship.size = (byte) size;
            ship.orientation_horizontal = MathUtils.randomBoolean();

            if (field.canPlaceShip(ship)) {
                field.add_ship_on_field(ship);
                field.getShips().add(ship);
                placed = true;
            }
            attempts++;
        }

        if (!placed) {
            forcePlaceShip(field, size);
        }
    }
}
