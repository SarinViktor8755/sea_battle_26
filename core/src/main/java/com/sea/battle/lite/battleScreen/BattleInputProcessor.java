package com.sea.battle.lite.battleScreen;

import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.math.Vector3;

public class BattleInputProcessor implements InputProcessor {
    private final BattleScreen battleScreen;
    private boolean isSelecting = false;
    private int selectedRow = -1;
    private int selectedCol = -1;

    public BattleInputProcessor(BattleScreen battleScreen) {
        this.battleScreen = battleScreen;
    }

    public void updateSelection(int row, int col, boolean selecting) {
        this.selectedRow = row;
        this.selectedCol = col;
        this.isSelecting = selecting;
    }

    public int getSelectedRow() {
        return selectedRow;
    }

    public int getSelectedCol() {
        return selectedCol;
    }

    public boolean isSelecting() {
        return isSelecting;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        // Конвертируем координаты экрана в координаты игры
        Vector3 worldCoords = battleScreen.getViewport().unproject(new Vector3(screenX, screenY, 0));
        float touchX = worldCoords.x;
        float touchY = worldCoords.y;

        // Проверяем клик по кнопке возврата
        if (battleScreen.getBackButton().contains(touchX, touchY)) {
            battleScreen.returnToMenu();
            return true;
        }

        // Если игра завершена, обрабатываем любой клик как продолжение
        if (battleScreen.isGameFinished()) {
            // Не устанавливаем isSelecting, так как это клик для продолжения
            return true;
        }

        // Проверяем, попали ли в поле противника (только если ход игрока)
        if (battleScreen.isPlayerTurn() && !battleScreen.isAiThinking() &&
                battleScreen.isTouchInOpponentField(touchX, touchY)) {

            int[] cell = battleScreen.getCellFromTouch(touchX, touchY);
            int col = cell[0];
            int row = cell[1];

            if (col >= 0 && col < 10 && row >= 0 && row < 10) {
                selectedRow = row;
                selectedCol = col;
                isSelecting = true;
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        // Если игра завершена, обрабатываем любой клик как продолжение
        if (battleScreen.isGameFinished()) {
            battleScreen.performPlayerAttack(-1, -1); // Специальные координаты для продолжения
            return true;
        }

        // Если игра не завершена и есть выделение
        if (battleScreen.isPlayerTurn() && !battleScreen.isAiThinking() &&
                isSelecting && selectedRow >= 0 && selectedCol >= 0) {

            // Выполняем атаку
            battleScreen.performPlayerAttack(selectedRow, selectedCol);

            // Сбрасываем выделение
            selectedRow = -1;
            selectedCol = -1;
            isSelecting = false;

            return true;
        }

        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer > 0 || !battleScreen.isPlayerTurn() ||
                battleScreen.isAiThinking() || battleScreen.isGameFinished()) return false;

        Vector3 worldCoords = battleScreen.getViewport().unproject(new Vector3(screenX, screenY, 0));
        float touchX = worldCoords.x;
        float touchY = worldCoords.y;

        if (battleScreen.isTouchInOpponentField(touchX, touchY)) {
            int[] cell = battleScreen.getCellFromTouch(touchX, touchY);
            int col = cell[0];
            int row = cell[1];

            // Ограничиваем границы
            col = Math.max(0, Math.min(9, col));
            row = Math.max(0, Math.min(9, row));

            if (col >= 0 && col < 10 && row >= 0 && row < 10 &&
                    (col != selectedCol || row != selectedRow)) {
                selectedRow = row;
                selectedCol = col;
                return true;
            }
        }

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

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        if (isSelecting) {
            selectedRow = -1;
            selectedCol = -1;
            isSelecting = false;
        }
        return false;
    }
}
