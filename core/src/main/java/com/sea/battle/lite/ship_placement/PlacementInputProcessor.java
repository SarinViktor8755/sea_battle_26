package com.sea.battle.lite.ship_placement;

import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.playing_field.Ship;

public class PlacementInputProcessor implements InputProcessor {
    private final MainGame game;
    private final PlacementManager manager;
    private final FitViewport viewport;

    public PlacementInputProcessor(MainGame game, PlacementManager manager, FitViewport viewport) {
        this.game = game;
        this.manager = manager;
        this.viewport = viewport;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        viewport.unproject(touchPos);
        float touchX = touchPos.x;
        float touchY = touchPos.y;

        // Проверяем быстрый клик (для поворота)
        long currentTime = System.currentTimeMillis();
        long lastClickTime = manager.getLastClickTime();

        // Проверяем клик по кнопкам
        if (manager.getAutoArrangeButton() != null && manager.getAutoArrangeButton().contains(touchX, touchY)) {
            manager.getAutoArrangeButton().isPressed = true;
            return true;
        }

        if (manager.getStartBattleButton() != null && manager.getStartBattleButton().contains(touchX, touchY)) {
            manager.getStartBattleButton().isPressed = true;
            return true;
        }

        if (manager.getBackButton() != null && manager.getBackButton().contains(touchX, touchY)) {
            manager.getBackButton().isPressed = true;
            return true;
        }

        // Проверяем клик по кораблю (для выбора или поворота)
        Ship ship = manager.getShipAt(touchX, touchY);
        if (ship != null) {
            if (currentTime - lastClickTime < 300) { // Быстрый двойной клик для поворота
                manager.rotateShip(ship);
            } else { // Одиночный клик для выбора
                manager.selectShip(ship);
                manager.setDragging(true);
            }
            manager.setLastClickTime(currentTime);
            return true;
        }

        // Проверяем клик по полю для перемещения выбранного корабля
        if (manager.getSelectedShip() != null &&
                touchX >= manager.getFieldStartX() && touchX <= manager.getFieldStartX() + manager.getFieldWidth() &&
                touchY >= manager.getFieldStartY() && touchY <= manager.getFieldStartY() + manager.getFieldHeight()) {

            manager.setDragging(true);
            return true;
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        viewport.unproject(touchPos);
        float touchX = touchPos.x;
        float touchY = touchPos.y;

        // Проверяем клик по кнопкам
        if (manager.getAutoArrangeButton() != null && manager.getAutoArrangeButton().isPressed) {
            manager.getAutoArrangeButton().isPressed = false;
            if (manager.getAutoArrangeButton().contains(touchX, touchY)) {
                manager.autoArrangeShips();
            }
            return true;
        }

        if (manager.getStartBattleButton() != null && manager.getStartBattleButton().isPressed) {
            manager.getStartBattleButton().isPressed = false;
            if (manager.getStartBattleButton().contains(touchX, touchY)) {
                manager.startBattle();
            }
            return true;
        }

        if (manager.getBackButton() != null && manager.getBackButton().isPressed) {
            manager.getBackButton().isPressed = false;
            if (manager.getBackButton().contains(touchX, touchY)) {
                manager.goBackToMenu();
            }
            return true;
        }

        // Обработка перемещения корабля
        if (manager.isDragging() && manager.getSelectedShip() != null) {
            int gridX = 9 - (int)((touchY - manager.getFieldStartY()) / manager.getCellSize());
            int gridY = (int)((touchX - manager.getFieldStartX()) / manager.getCellSize());

            // Ограничиваем границы
            gridX = Math.max(0, Math.min(9, gridX));
            gridY = Math.max(0, Math.min(9, gridY));

            // Проверяем, можно ли разместить корабль
            Ship selectedShip = manager.getSelectedShip();
            if (manager.canPlaceShip(selectedShip, gridX, gridY)) {
                manager.moveShip(selectedShip, gridX, gridY);
            }

            manager.setDragging(false);
            return true;
        }

        manager.setDragging(false);
        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (pointer > 0 || !manager.isDragging() || manager.getSelectedShip() == null) return false;

        Vector3 touchPos = new Vector3(screenX, screenY, 0);
        viewport.unproject(touchPos);
        float touchX = touchPos.x;
        float touchY = touchPos.y;

        // Обновляем позицию перетаскиваемого корабля
        int gridX = 9 - (int)((touchY - manager.getFieldStartY()) / manager.getCellSize());
        int gridY = (int)((touchX - manager.getFieldStartX()) / manager.getCellSize());

        // Ограничиваем границы
        gridX = Math.max(0, Math.min(9, gridX));
        gridY = Math.max(0, Math.min(9, gridY));

        // Временно обновляем позицию для визуальной обратной связи
        manager.setDragPosition(gridX, gridY);

        return true;
    }

    @Override
    public boolean keyDown(int keycode) { return false; }

    @Override
    public boolean keyUp(int keycode) { return false; }

    @Override
    public boolean keyTyped(char character) { return false; }

    @Override
    public boolean mouseMoved(int screenX, int screenY) { return false; }

    @Override
    public boolean scrolled(float amountX, float amountY) { return false; }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        if (manager.getAutoArrangeButton() != null) manager.getAutoArrangeButton().isPressed = false;
        if (manager.getStartBattleButton() != null) manager.getStartBattleButton().isPressed = false;
        if (manager.getBackButton() != null) manager.getBackButton().isPressed = false;
        manager.setDragging(false);
        return false;
    }
}