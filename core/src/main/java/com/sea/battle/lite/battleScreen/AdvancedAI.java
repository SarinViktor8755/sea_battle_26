package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Array;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;

public class AdvancedAI {
    // AI states
    private enum AIState {
        RANDOM_SEARCH,
        HUNTING,
        DESTROYING,
        FINISHING
    }

    // Difficulty levels
    public enum Difficulty {
        EASY(0.3f, "Easy"),
        MEDIUM(0.5f, "Medium"),
        HARD(0.7f, "Hard"),
        EXPERT(0.9f, "Expert");

        public final float value;
        public final String name;

        Difficulty(float value, String name) {
            this.value = value;
            this.name = name;
        }
    }

    private AIState currentState = AIState.RANDOM_SEARCH;
    private Array<Coordinates> hitCells = new Array<>();
    private Array<Coordinates> triedCells = new Array<>();
    private Coordinates lastHit;
    private boolean destroyDirectionFound = false;
    private int[] destroyDirection = {0, 0};

    // Difficulty
    private Difficulty difficulty = Difficulty.MEDIUM;
    private float adaptiveDifficulty = 0.5f;

    // Statistics
    private int playerHits = 0;
    private int aiHits = 0;
    private int movesCount = 0;
    private int successfulHits = 0;
    private int totalShots = 0;
    private int shipsDestroyed = 0;

    // Новые поля для управления адаптивной логикой
    private boolean adaptiveLogicEnabled = true;

    public AdvancedAI() {
        System.out.println("AdvancedAI created. Difficulty: " + difficulty.name);
    }

    public Coordinates makeMove(Cell[][] field) {
        movesCount++;
        updateAdaptiveDifficulty();
        Coordinates target = null;
        switch (currentState) {
            case RANDOM_SEARCH:
                target = randomSearch(field);
                break;
            case HUNTING:
                target = hunting(field);
                break;
            case DESTROYING:
                target = destroying(field);
                break;
            case FINISHING:
                target = finishing(field);
                break;
        }
        if (target != null) {
            target = validateAndAdjustTarget(target, field);
            if (target != null) {
                // Копируем координаты, так как конструктор Coordinates(byte, byte) не существует
                Coordinates copy = new Coordinates();
                copy.setXY(target.getX(), target.getY());
                triedCells.add(copy);
            }
        }
        return target;
    }



    private Coordinates randomSearch(Cell[][] field) {
        int attempts = 0;
        while (attempts < 100) {
            int x = MathUtils.random(0, 9);
            int y = MathUtils.random(0, 9);
            Coordinates coord = new Coordinates();
            coord.setXY((byte) x, (byte) y);
            if (isValidTarget(coord, field)) {
                Cell cell = field[x][y];
                float chance = MathUtils.random();
                // Prefer occupied cells on higher difficulty
                if ((cell.getTip() == CELL_TYPE.UNOPENED_OCCUPIED && chance < adaptiveDifficulty) ||
                    (cell.getTip() == CELL_TYPE.UNOPENED && chance >= (1 - adaptiveDifficulty))) {
                    return coord;
                }
            }
            attempts++;
        }
        return findAnyValidTarget(field);
    }

    private Coordinates hunting(Cell[][] field) {
        if (lastHit == null) {
            currentState = AIState.RANDOM_SEARCH;
            return randomSearch(field);
        }
        Coordinates target = searchAround(lastHit, field);
        if (target != null) {
            return target;
        }
        currentState = AIState.RANDOM_SEARCH;
        hitCells.clear();
        return randomSearch(field);
    }

    private Coordinates destroying(Cell[][] field) {
        if (!destroyDirectionFound) {
            determineDestroyDirection();
        }
        Coordinates nextTarget = new Coordinates();
        nextTarget.setXY((byte) (lastHit.getX() + destroyDirection[0]),
            (byte) (lastHit.getY() + destroyDirection[1]));
        if (isValidTarget(nextTarget, field)) {
            return nextTarget;
        }
        nextTarget.setXY((byte) (hitCells.first().getX() - destroyDirection[0]),
            (byte) (hitCells.first().getY() - destroyDirection[1]));
        if (isValidTarget(nextTarget, field)) {
            return nextTarget;
        }
        currentState = AIState.FINISHING;
        return finishing(field);
    }

    private Coordinates finishing(Cell[][] field) {
        for (Coordinates hit : hitCells) {
            Coordinates target = findFinishTargetAround(hit, field);
            if (target != null) {
                return target;
            }
        }
        currentState = AIState.RANDOM_SEARCH;
        hitCells.clear();
        lastHit = null;
        destroyDirectionFound = false;
        shipsDestroyed++;
        return randomSearch(field);
    }

    private Coordinates searchAround(Coordinates center, Cell[][] field) {
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        // Shuffle directions
        for (int i = 0; i < 4; i++) {
            int swapIndex = MathUtils.random(i, 3);
            int[] temp = directions[i];
            directions[i] = directions[swapIndex];
            directions[swapIndex] = temp;
        }
        for (int[] dir : directions) {
            int x = center.getX() + dir[0];
            int y = center.getY() + dir[1];
            if (x >= 0 && x < 10 && y >= 0 && y < 10) {
                Coordinates coord = new Coordinates();
                coord.setXY((byte) x, (byte) y);
                if (isValidTarget(coord, field)) {
                    return coord;
                }
            }
        }
        return null;
    }

    private Coordinates findFinishTargetAround(Coordinates center, Cell[][] field) {
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] dir : directions) {
            int x = center.getX() + dir[0];
            int y = center.getY() + dir[1];
            if (x >= 0 && x < 10 && y >= 0 && y < 10) {
                Coordinates coord = new Coordinates();
                coord.setXY((byte) x, (byte) y);
                if (isValidTarget(coord, field)) {
                    return coord;
                }
            }
        }
        return null;
    }

    private void determineDestroyDirection() {
        if (hitCells.size < 2) {
            return;
        }
        Coordinates first = hitCells.first();
        Coordinates second = hitCells.get(1);
        destroyDirection[0] = (byte) (second.getX() - first.getX());
        destroyDirection[1] = (byte) (second.getY() - first.getY());
        if (destroyDirection[0] != 0) {
            destroyDirection[0] = destroyDirection[0] > 0 ? 1 : -1;
        }
        if (destroyDirection[1] != 0) {
            destroyDirection[1] = destroyDirection[1] > 0 ? 1 : -1;
        }
        destroyDirectionFound = true;
    }

    private Coordinates findAnyValidTarget(Cell[][] field) {
        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                Coordinates coord = new Coordinates();
                coord.setXY((byte) x, (byte) y);
                if (isValidTarget(coord, field)) {
                    return coord;
                }
            }
        }
        return null;
    }

    private boolean isValidTarget(Coordinates coord, Cell[][] field) {
        if (coord == null) return false;
        int x = coord.getX();
        int y = coord.getY();
        if (x < 0 || x > 9 || y < 0 || y > 9) {
            return false;
        }
        for (Coordinates tried : triedCells) {
            if (tried.getX() == x && tried.getY() == y) {
                return false;
            }
        }
        Cell cell = field[x][y];
        return cell.getTip() == CELL_TYPE.UNOPENED ||
            cell.getTip() == CELL_TYPE.UNOPENED_OCCUPIED;
    }

    private Coordinates validateAndAdjustTarget(Coordinates target, Cell[][] field) {
        if (target == null || isValidTarget(target, field)) {
            return target;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                int x = target.getX() + dx;
                int y = target.getY() + dy;
                if (x >= 0 && x < 10 && y >= 0 && y < 10) {
                    Coordinates adjusted = new Coordinates();
                    adjusted.setXY((byte) x, (byte) y);
                    if (isValidTarget(adjusted, field)) {
                        return adjusted;
                    }
                }
            }
        }
        return null;
    }

    // Модифицированный метод updateAdaptiveDifficulty с поддержкой отключения адаптивной логики
    private void updateAdaptiveDifficulty() {
        // Если адаптивная логика отключена, сохраняем максимальную сложность
        if (!adaptiveLogicEnabled) {
            adaptiveDifficulty = 0.95f; // Фиксированный максимум
            return;
        }

        // Оригинальная логика адаптации
        float gameProgress = Math.min(1.0f, movesCount / 50.0f);
        float scoreDifference = (playerHits - aiHits) / 10.0f;
        adaptiveDifficulty = difficulty.value;
        adaptiveDifficulty += scoreDifference * -0.1f;

        if (gameProgress > 0.3f && gameProgress < 0.7f) {
            adaptiveDifficulty += 0.15f;
        }
        if (gameProgress > 0.8f) {
            adaptiveDifficulty -= 0.1f;
        }
        adaptiveDifficulty = MathUtils.clamp(adaptiveDifficulty, 0.1f, 0.9f);

        if (movesCount % 15 == 0) {
            System.out.println("Move " + movesCount +
                " | Difficulty: " + difficulty.name +
                " (" + String.format("%.0f", adaptiveDifficulty * 100) + "%)" +
                (adaptiveLogicEnabled ? "" : " [ADAPTIVE DISABLED]"));
        }
    }

    public void updateHitResult(int x, int y, Cell[][] field, boolean wasHit) {
        totalShots++;
        if (wasHit) {
            successfulHits++;
            aiHits++;
            Coordinates hitCoord = new Coordinates();
            hitCoord.setXY((byte) x, (byte) y);
            hitCells.add(hitCoord);
            lastHit = hitCoord;
            Cell cell = field[x][y];
            if (cell.getTip() == CELL_TYPE.OPEN_WOUND) {
                if (currentState == AIState.RANDOM_SEARCH) {
                    currentState = AIState.HUNTING;
                } else if (currentState == AIState.HUNTING && hitCells.size >= 2) {
                    currentState = AIState.DESTROYING;
                }
            } else if (cell.getTip() == CELL_TYPE.OPEN_DEATH) {
                currentState = AIState.FINISHING;
            }
        } else {
            System.out.println("Miss");
        }
    }

    public void updatePlayerHit() {
        playerHits++;
    }

    public void setDifficulty(Difficulty difficulty) {
        this.difficulty = difficulty;
        this.adaptiveDifficulty = difficulty.value;
        System.out.println("Difficulty set to: " + difficulty.name);
    }

    public Difficulty getDifficulty() {
        return difficulty;
    }

    public float getAdaptiveDifficulty() {
        return adaptiveDifficulty;
    }

    public void reset() {
        currentState = AIState.RANDOM_SEARCH;
        hitCells.clear();
        triedCells.clear();
        lastHit = null;
        destroyDirectionFound = false;
        destroyDirection[0] = 0;
        destroyDirection[1] = 0;
        movesCount = 0;
        playerHits = 0;
        aiHits = 0;
        successfulHits = 0;
        totalShots = 0;
        shipsDestroyed = 0;
        // Восстанавливаем адаптивную логику по умолчанию
        adaptiveLogicEnabled = true;
        System.out.println("AI reset (adaptive logic enabled by default)");
    }

    // Smart ship placement
    public void placeShipsSmartly(Field field) {
        field.clear_field();
        placeShipOfSize(field, 4);
        placeShipOfSize(field, 3);
        placeShipOfSize(field, 3);
        placeShipOfSize(field, 2);
        placeShipOfSize(field, 2);
        placeShipOfSize(field, 2);
        placeShipOfSize(field, 1);
        placeShipOfSize(field, 1);
        placeShipOfSize(field, 1);
        placeShipOfSize(field, 1);
    }

    private void placeShipOfSize(Field field, int size) {
        int attempts = 0;
        boolean placed = false;
        while (!placed && attempts < 100) {
            Ship ship = new Ship();
            ship.x = (byte) MathUtils.random(0, 9);
            ship.y = (byte) MathUtils.random(0, 9);
            ship.size = (byte) size;
            ship.orientation_horizontal = MathUtils.randomBoolean();
            if (field.add_ship_on_field(ship)) {
                placed = true;
            }
            attempts++;
        }
        if (!placed) {
            System.out.println("Failed to place ship size " + size);
        }
    }

    public String getStateDescription() {
        switch (currentState) {
            case RANDOM_SEARCH: return "Searching";
            case HUNTING: return "Hunting";
            case DESTROYING: return "Destroying";
            case FINISHING: return "Finishing";
            default: return "Unknown";
        }
    }

    public int getHitStreak() {
        return successfulHits;
    }

    public float getAccuracy() {
        return totalShots > 0 ? (float) aiHits / totalShots : 0;
    }

    // Новые методы для управления адаптивной логикой

    /**
     * Отключает адаптивную логику - AI будет играть на фиксированной максимальной сложности
     */
    public void disableAdaptiveLogic() {
        adaptiveLogicEnabled = false;
        adaptiveDifficulty = 0.95f; // Фиксируем на максимуме
        System.out.println("AI adaptive logic DISABLED - playing at fixed maximum difficulty (95%)");
    }

    /**
     * Включает адаптивную логику - AI будет адаптироваться по ходу игры
     */
    public void enableAdaptiveLogic() {
        adaptiveLogicEnabled = true;
        System.out.println("AI adaptive logic ENABLED");
    }

    /**
     * Принудительно устанавливает уровень сложности (0.0 - 1.0)
     * @param value уровень сложности от 0.0 (очень легко) до 1.0 (очень сложно)
     */
    public void setAdaptiveDifficulty(float value) {
        this.adaptiveDifficulty = MathUtils.clamp(value, 0.1f, 1.0f);
        System.out.println("AI adaptive difficulty set to: " + String.format("%.0f", adaptiveDifficulty * 100) + "%");
    }

    /**
     * Проверяет, включена ли адаптивная логика
     * @return true если адаптивная логика включена
     */
    public boolean isAdaptiveLogicEnabled() {
        return adaptiveLogicEnabled;
    }
}
