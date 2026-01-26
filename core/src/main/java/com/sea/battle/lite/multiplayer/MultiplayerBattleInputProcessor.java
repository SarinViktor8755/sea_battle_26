package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.math.Vector3;

public class MultiplayerBattleInputProcessor implements InputProcessor {

    private final MultiplayerShipBattleScreen battleScreen;

    private boolean isSelecting = false;
    private int selectedRow = -1;
    private int selectedCol = -1;

    public MultiplayerBattleInputProcessor(MultiplayerShipBattleScreen battleScreen) {
        this.battleScreen = battleScreen;
    }

    public void updateSelection(int row, int col, boolean selecting) {
        this.selectedRow = row;
        this.selectedCol = col;
        this.isSelecting = selecting;
    }

    public int getSelectedRow() { return selectedRow; }
    public int getSelectedCol() { return selectedCol; }
    public boolean isSelecting() { return isSelecting; }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        // Game finished: any touch continues (handled on touchUp)
        if (battleScreen.isGameFinished()) return false;

        Vector3 worldCoords = battleScreen.getViewport().unproject(new Vector3(screenX, screenY, 0));
        float touchX = worldCoords.x;
        float touchY = worldCoords.y;

        // Only opponent field is interactive (opponent is bottom field)
        if (battleScreen.isPlayerTurn()
            && !battleScreen.isAiThinking()
            && battleScreen.isTouchInOpponentField(touchX, touchY)) {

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

        if (battleScreen.isGameFinished()) {
            // Special continue click
            battleScreen.performPlayerAttack(-1, -1);
            return true;
        }

        if (battleScreen.isPlayerTurn()
            && !battleScreen.isAiThinking()
            && isSelecting
            && selectedRow >= 0
            && selectedCol >= 0) {

            battleScreen.performPlayerAttack(selectedRow, selectedCol);

            selectedRow = -1;
            selectedCol = -1;
            isSelecting = false;
            return true;
        }

        // If touchUp occurs elsewhere, clear selection
        if (isSelecting) {
            selectedRow = -1;
            selectedCol = -1;
            isSelecting = false;
        }

        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer > 0
            || !battleScreen.isPlayerTurn()
            || battleScreen.isAiThinking()
            || battleScreen.isGameFinished()) return false;

        Vector3 worldCoords = battleScreen.getViewport().unproject(new Vector3(screenX, screenY, 0));
        float touchX = worldCoords.x;
        float touchY = worldCoords.y;

        if (battleScreen.isTouchInOpponentField(touchX, touchY)) {
            int[] cell = battleScreen.getCellFromTouch(touchX, touchY);
            int col = Math.max(0, Math.min(9, cell[0]));
            int row = Math.max(0, Math.min(9, cell[1]));

            if (col != selectedCol || row != selectedRow) {
                selectedRow = row;
                selectedCol = col;
                isSelecting = true;
                return true;
            }
        }
        return false;
    }

    @Override public boolean keyDown(int keycode) { return false; }
    @Override public boolean keyUp(int keycode) { return false; }
    @Override public boolean keyTyped(char character) { return false; }
    @Override public boolean mouseMoved(int screenX, int screenY) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }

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
 