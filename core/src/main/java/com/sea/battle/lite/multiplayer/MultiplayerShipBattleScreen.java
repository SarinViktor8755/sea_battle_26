package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ScreenUtils;

import com.sea.battle.lite.MainGame;

import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.NetworkManager;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;

import java.util.ArrayList;

public class MultiplayerShipBattleScreen extends ScreenAdapter {

    private final MainGame game;
    private final String opponentName;

    private final Field myField = new Field();
    private final Field oppField = new Field();

    private boolean myTurn;

    // layout
    private int cellSize = 38;
    private int fieldW = cellSize * 10;

    private int oppX, oppY;
    private int myX, myY;

    private Texture texWater, texOpenFree, texOpenDeath, texShipCell;
    private BitmapFont font;
    private final GlyphLayout layout = new GlyphLayout();

    public MultiplayerShipBattleScreen(MainGame game, String opponentName, boolean startMyTurn) {
        this.game = game;
        this.opponentName = (opponentName == null) ? "" : opponentName;
        this.myTurn = startMyTurn;

        initFieldsFromPlacement();

        AssetManager am = game.getAssetManager();
        texWater = am.getTexture(AssetManager.WATER);
        texOpenFree = am.getTexture(AssetManager.OPEN_FREE);
        texOpenDeath = am.getTexture(AssetManager.OPEN_DEATH);
        texShipCell = am.getTexture(AssetManager.SHIP_CELL);

        font = am.getFont("normal");

        // receive shot results
        NetworkManager.setOnShotResult((youAreShooter, colX, rowY, result, shipLen, yourTurnNow) -> {
            // FIX: обновляем поле, а не "локальную переменную" конструктора
            this.myTurn = yourTurnNow;

            if (youAreShooter) {
                // update opponent field at [row][col]
                applyResultToField(oppField, rowY, colX, result);
            } else {
                // defender: update my field at [row][col]
                applyResultToField(myField, rowY, colX, result);
            }
        });

        NetworkManager.setOnGameOver((youWin, opp) -> {
            // Rematch: back to placement screen in the same room / том же цикле
            game.setScreenWithTransition(new MultiplayerShipPlacementScreen(game, opponentName));
        });

        NetworkManager.setOnDisconnected(reason -> {
            game.setScreenWithTransition(new MultiplayerScreen(game));
        });
    }

    private void initFieldsFromPlacement() {
        ArrayList<Ship> ships = ShipPlacementScreen.getLastPlacement();
        Cell[][] m = myField.getField_matrix();

        // mark ship cells
        for (Ship s : ships) {
            int row = s.x;
            int col = s.y;

            for (int k = 0; k < s.size; k++) {
                int r = row + (s.orientation_horizontal ? 0 : k);
                int c = col + (s.orientation_horizontal ? k : 0);
                if (r >= 0 && r < 10 && c >= 0 && c < 10) {
                    m[r][c].setTip(CELL_TYPE.UNOPENED_OCCUPIED);
                }
            }
        }
    }

    @Override
    public void show() {
        // positions
        float w = game.getViewport().getWorldWidth();
        float h = game.getViewport().getWorldHeight();

        oppX = (int) ((w - fieldW) / 2f);
        oppY = (int) (h * 0.55f);

        myX = oppX;
        myY = (int) (h * 0.10f);

        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (!myTurn) return false;

                Vector2 v = game.getViewport().unproject(new Vector2(screenX, screenY));
                int col = (int) ((v.x - oppX) / cellSize);
                int row = 9 - (int) ((v.y - oppY) / cellSize);

                if (col < 0 || col >= 10 || row < 0 || row >= 10) return false;

                Cell cell = oppField.getField_matrix()[row][col];
                byte t = cell.getTip();
                // если уже открывали — не стреляем
                if (t == CELL_TYPE.OPEN_FREE || t == CELL_TYPE.OPEN_WOUND || t == CELL_TYPE.OPEN_DEATH) return false;

                // IMPORTANT: сервер ожидает x=col, y=row
                NetworkManager.sendShot(col, row);

                // пока ждём ответ — запрещаем повторный тап
                myTurn = false;
                return true;
            }
        });
    }

    @Override
    public void render(float delta) {
        ScreenUtils.clear(0.02f, 0.02f, 0.06f, 1);

        game.getViewport().apply();
        game.getBatch().setProjectionMatrix(game.getViewport().getCamera().combined);

        game.getBatch().begin();

        // header
        String header = I18n.t("mp.battle.opponent") + " " + opponentName + " | " +
            (myTurn ? I18n.t("mp.battle.your_turn") : I18n.t("mp.battle.wait_turn"));
        font.setColor(Color.WHITE);
        layout.setText(font, header);
        font.draw(game.getBatch(), header,
            (game.getViewport().getWorldWidth() - layout.width) / 2f,
            game.getViewport().getWorldHeight() - 12);

        drawGrid(oppField, oppX, oppY, false);
        drawGrid(myField, myX, myY, true);

        game.getBatch().end();
    }

    private void drawGrid(Field field, int startX, int startY, boolean isPlayerField) {
        Cell[][] m = field.getField_matrix();
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                int x = startX + col * cellSize;
                int y = startY + (9 - row) * cellSize;
                drawCell(m[row][col], x, y, isPlayerField);
            }
        }
    }

    private void drawCell(Cell cell, int x, int y, boolean isPlayerField) {
        byte cellType = cell.getTip();

        int padding = cellSize / 15;
        int innerSize = cellSize - padding * 2;

        // base frame
        game.getBatch().setColor(0.05f, 0.05f, 0.15f, 1);
        game.getBatch().draw(texOpenFree, x, y, cellSize, cellSize);

        game.getBatch().setColor(0.9f, 0.9f, 0.95f, 1);
        game.getBatch().draw(texOpenFree, x + padding, y + padding, innerSize, innerSize);
        game.getBatch().setColor(Color.WHITE);

        if (cellType == CELL_TYPE.OPEN_FREE) {
            game.getBatch().draw(texWater, x + padding, y + padding, innerSize, innerSize);
        } else if (cellType == CELL_TYPE.OPEN_WOUND) {
            game.getBatch().draw(texShipCell, x + padding, y + padding, innerSize, innerSize);
            game.getBatch().draw(texWater, x + padding, y + padding, innerSize, innerSize);
        } else if (cellType == CELL_TYPE.OPEN_DEATH) {
            game.getBatch().draw(texOpenDeath, x + padding, y + padding, innerSize, innerSize);
            game.getBatch().draw(texWater, x + padding, y + padding, innerSize, innerSize);
        } else if (cellType == CELL_TYPE.UNOPENED_OCCUPIED && isPlayerField) {
            game.getBatch().setColor(0.0f, 0.192f, 0.533f, 1.0f);
            game.getBatch().draw(texOpenFree, x + padding, y + padding, innerSize, innerSize);
            game.getBatch().setColor(Color.WHITE);
        }
    }

    private void applyResultToField(Field field, int row, int col, String result) {
        Cell[][] m = field.getField_matrix();
        if (row < 0 || row >= 10 || col < 0 || col >= 10) return;

        if ("miss".equalsIgnoreCase(result)) {
            m[row][col].setTip(CELL_TYPE.OPEN_FREE);
        } else if ("hit".equalsIgnoreCase(result)
            || "sunk".equalsIgnoreCase(result)
            || "win".equalsIgnoreCase(result)
            || "lose".equalsIgnoreCase(result)) {

            if ("sunk".equalsIgnoreCase(result)
                || "win".equalsIgnoreCase(result)
                || "lose".equalsIgnoreCase(result)) {
                m[row][col].setTip(CELL_TYPE.OPEN_DEATH);
            } else {
                m[row][col].setTip(CELL_TYPE.OPEN_WOUND);
            }
        }
    }
}
