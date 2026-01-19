package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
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
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.battleScreen.Game_match;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SimpleButton;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;

/**
 * Multiplayer battle screen (NO AI).
 *
 * Требования:
 * 1) "Ваш ход(секунд осталось, по умолчанию 10)".
 * 2) "Ходит <ник> • Ваш ход(секунд осталось)".
 * 3) Пока ходит соперник — можно заранее выбрать клетку (крестик менее яркий),
 *    атака отправится автоматически, когда начнётся ваш ход.
 *
 * Сеть:
 * - входящий запрос атаки:  ATACK|row|col  или  ATACK|matchId|row|col
 * - входящий результат:     ATACK|row|col|MISS/HIT/DEATH  (или OPEN_FREE/OPEN_WOUND/OPEN_DEATH, или 4/5/6)
 *
 * Отправка:
 * - ваша атака:             ATACK|matchId|row|col
 * - ответ на атаку врага:   ATACK|matchId|row|col|MISS/HIT/DEATH
 */
public class MultiplayerShipBattleScreen implements Screen, InputProcessor {

    private static final int DEFAULT_TURN_SECONDS = 10;

    private final MainGame game;
    private final String matchId;
    private final String opponentName;

    private final SpriteBatch batch;
    private final BitmapFont font;
    private final GlyphLayout layout = new GlyphLayout();
    private final ShapeRenderer shapes = new ShapeRenderer();

    private final Texture bgTex;
    private final Texture openFreeTex;
    private final Texture waterTex;
    private final Texture shipCellTex;
    private final Texture openDeathTex;

    private final Game_match gameMatch;
    private final Field playerField;
    private final Field opponentField;

    // Layout
    private int cellSize;
    private int fieldSize;
    private int playerX, playerY;
    private int opponentX, opponentY;

    // Turn state
    private boolean myTurn;
    private int secondsLeft = DEFAULT_TURN_SECONDS;
    private float secAcc = 0f;

    // Selecting / Pending (opponent turn)
    private boolean selecting = false;     // during my turn: bright cross on touchDown
    private int selRow = -1, selCol = -1;

    private boolean hasPending = false;    // during opponent turn: dim cross
    private int pendingRow = -1, pendingCol = -1;

    // Awaiting server result for my last shot
    private boolean awaitingResult = false;
    private int lastShotRow = -1, lastShotCol = -1;

    // Simple score by hits (victory at 20 hits)
    private int opponentCellsHit = 0;

    private boolean gameFinished = false;
    private boolean playerWon = false;

    private final SimpleButton backBtn;

    private final Vector3 touch = new Vector3();

    public MultiplayerShipBattleScreen(MainGame game, String matchId, String opponentName, boolean iStartFirst) {
        this.game = game;
        this.matchId = (matchId == null) ? "" : matchId;
        this.opponentName = (opponentName == null) ? "" : opponentName;

        this.batch = game.getBatch();
        this.font = game.getAssetManager().getFont("normal");

        this.bgTex = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        this.openFreeTex = game.getAssetManager().getTexture(AssetManager.OPEN_FREE);
        this.waterTex = game.getAssetManager().getTexture(AssetManager.WATER);
        this.shipCellTex = game.getAssetManager().getTexture(AssetManager.SHIP_CELL);
        this.openDeathTex = game.getAssetManager().getTexture(AssetManager.OPEN_DEATH);

        this.gameMatch = new Game_match();
        this.playerField = gameMatch.getPlayerField();
        this.opponentField = gameMatch.getOpponentField();

        initFieldsFromPlacement();

        this.myTurn = iStartFirst;

        // Back button
        float bw = Math.min(380f, MainGame.VIRTUAL_WIDTH * 0.92f);
        float bh = 70f;
        this.backBtn = new SimpleButton((MainGame.VIRTUAL_WIDTH - bw) / 2f, 14f, bw, bh, I18n.t("common.back_to_menu"));

        computeLayout();
    }

    private void initFieldsFromPlacement() {
        playerField.clear_field();
        opponentField.clear_field();

        ArrayList<Ship> ships = ShipPlacementScreen.getLastPlacement();
        if (ships != null) {
            for (Ship s : ships) {
                Ship copy = new Ship();
                copy.x = s.x;
                copy.y = s.y;
                copy.size = s.size;
                copy.orientation_horizontal = s.orientation_horizontal;
                playerField.add_ship_on_field(copy);
            }
        }
    }

    private void computeLayout() {
        // Two fields stacked vertically: player on top, opponent below
        int w = MainGame.VIRTUAL_WIDTH;
        int h = MainGame.VIRTUAL_HEIGHT;

        int marginX = 30;
        int topReserved = 80;   // turn label
        int bottomReserved = 110; // back button

        int availableH = h - topReserved - bottomReserved;
        int maxFieldSide = Math.min(w - marginX * 2, availableH / 2 - 30);

        cellSize = MathUtils.clamp(maxFieldSide / 10, 24, 40);
        fieldSize = cellSize * 10;

        playerX = (w - fieldSize) / 2;
        opponentX = playerX;

        playerY = h - topReserved - fieldSize;
        opponentY = playerY - fieldSize - 30;
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);
        MultiplayerScreen.setSharedStatusMessage(""); // очистить “последнюю строку”, чтобы не обработать старое
    }

    // =========================
    // Network polling
    // =========================
    private void pollNetwork() {
        String line = MultiplayerScreen.getSharedStatusMessage();
        if (line == null) return;

        line = line.trim();
        if (line.isEmpty()) return;

        if (!line.startsWith("ATACK")) return;

        // Забираем сообщение и чистим, чтобы не обработать повторно
        MultiplayerScreen.setSharedStatusMessage("");

        AttackPacket p = AttackPacket.parse(line);
        if (p == null) return;

        // Если это результат нашей атаки
        if (p.hasResult) {
            onAttackResult(p.row, p.col, p.result);
            return;
        }

        // Иначе это атака соперника по нам
        onOpponentAttack(p.row, p.col);
    }

    private void onOpponentAttack(int row, int col) {
        if (gameFinished) return;

        // Apply attack to player field
        boolean applied = playerField.take_attac(row, col);
        if (!applied) {
            // уже атаковано — ничего не делаем
            return;
        }

        // Determine result by resulting cell type
        Cell c = playerField.getField_matrix()[row][col];
        AttackResult res = AttackResult.fromCellType(c.getTip());

        // server reply (optional, but обычно нужно)
        // ATACK|matchId|row|col|RESULT
        MultiplayerScreen.sendCommand("ATACK|" + matchId + "|" + row + "|" + col + "|" + res.name());

        // Turn rule: miss -> my turn, hit/death -> opponent continues
        if (res == AttackResult.MISS) {
            setMyTurn(true);
        } else {
            setMyTurn(false);
        }

        // Check defeat
        if (playerField.isFailure()) {
            gameFinished = true;
            playerWon = false;
        }
    }

    private void onAttackResult(int row, int col, AttackResult res) {
        if (gameFinished) return;

        // accept result only if it matches our last shot (safety)
        // (если сервер может присылать иначе — это можно ослабить)
        awaitingResult = false;

        // update opponent field cell state
        Cell[][] m = opponentField.getField_matrix();
        Cell cell = m[row][col];
        cell.setTip(res.toCellType());

        if (res == AttackResult.HIT || res == AttackResult.DEATH) {
            opponentCellsHit++;
        }

        // Turn rule: miss -> opponent turn, hit/death -> still my turn
        if (res == AttackResult.MISS) {
            setMyTurn(false);
        } else {
            setMyTurn(true);
        }

        // Victory by 20 hits
        if (opponentCellsHit >= 20) {
            gameFinished = true;
            playerWon = true;
        }

        // If my turn begins and we have pending — send automatically
        trySendPendingIfMyTurn();
    }

    private void setMyTurn(boolean value) {
        boolean changed = (myTurn != value);
        myTurn = value;
        if (changed) {
            secondsLeft = DEFAULT_TURN_SECONDS;
            secAcc = 0f;
        }
        if (myTurn) {
            // when my turn starts, I can immediately send pending shot
            trySendPendingIfMyTurn();
        }
    }

    private void trySendPendingIfMyTurn() {
        if (!myTurn) return;
        if (gameFinished) return;
        if (awaitingResult) return;
        if (!hasPending) return;

        int r = pendingRow;
        int c = pendingCol;

        // verify cell not already opened
        byte tip = opponentField.getField_matrix()[r][c].getTip();
        if (tip == CELL_TYPE.OPEN_FREE || tip == CELL_TYPE.OPEN_WOUND || tip == CELL_TYPE.OPEN_DEATH) {
            hasPending = false;
            pendingRow = pendingCol = -1;
            return;
        }

        // send
        sendMyAttack(r, c);

        // clear pending marker
        hasPending = false;
        pendingRow = pendingCol = -1;
    }

    private void sendMyAttack(int row, int col) {
        if (gameFinished) return;
        if (!myTurn) return;
        if (awaitingResult) return;

        lastShotRow = row;
        lastShotCol = col;
        awaitingResult = true;

        // ATACK|matchId|row|col
        MultiplayerScreen.sendCommand("ATACK|" + matchId + "|" + row + "|" + col);
    }

    // =========================
    // Render
    // =========================
    @Override
    public void render(float delta) {
        pollNetwork();

        // timer
        secAcc += delta;
        if (secAcc >= 1f) {
            int ticks = (int) secAcc;
            secAcc -= ticks;
            secondsLeft = Math.max(0, secondsLeft - ticks);
        }

        Gdx.gl.glClearColor(0.08f, 0.08f, 0.14f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        batch.setProjectionMatrix(game.getCamera().combined);
        batch.begin();

        if (bgTex != null) {
            batch.draw(bgTex, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // turn label
        drawTurnLabel();

        // fields
        drawField(playerField, playerX, playerY, true);
        drawField(opponentField, opponentX, opponentY, false);

        // selecting cross (my turn)
        if (!gameFinished && selecting && selRow >= 0 && selCol >= 0) {
            drawSelectionCross(selRow, selCol, 0.92f);
        }

        // pending (opponent turn)
        if (!gameFinished && hasPending && pendingRow >= 0 && pendingCol >= 0) {
            drawSelectionCross(pendingRow, pendingCol, 0.35f);
        }

        // back button
        drawButton(backBtn);

        // game over overlay
        if (gameFinished) {
            String msg = playerWon ? I18n.t("battle.result.victory_ex") : I18n.t("battle.result.defeat_ex");
            font.getData().setScale(1.35f);
            font.setColor(Color.WHITE);
            layout.setText(font, msg);
            font.draw(batch, msg, (MainGame.VIRTUAL_WIDTH - layout.width) / 2f, MainGame.VIRTUAL_HEIGHT * 0.58f);
            font.getData().setScale(1.0f);
        }

        batch.end();
    }

    private void drawTurnLabel() {
        String secText = formatSeconds(secondsLeft);

        String turnText;
        if (myTurn) {
            turnText = I18n.t("battle.turn.you") + " (" + secText + ")";
        } else {
            // "Ходит <ник> • Ваш ход(10 сек)"
            String opp = I18n.t("battle.turn.opponent");
            String you = I18n.t("battle.turn.you");
            turnText = opp + " " + opponentName + "  •  " + you + " (" + secText + ")";
        }

        font.getData().setScale(1.05f);
        font.setColor(Color.WHITE);
        layout.setText(font, turnText);
        font.draw(batch, turnText, (MainGame.VIRTUAL_WIDTH - layout.width) / 2f, MainGame.VIRTUAL_HEIGHT - 18f);
        font.getData().setScale(1.0f);
    }

    private String formatSeconds(int sec) {
        String lang = I18n.lang();
        if (lang != null && lang.toLowerCase().startsWith("ru")) {
            return sec + " сек";
        }
        return sec + "s";
    }

    private void drawField(Field field, int startX, int startY, boolean showShips) {
        Cell[][] m = field.getField_matrix();

        // base grid cells
        for (int r = 0; r < 10; r++) {
            for (int c = 0; c < 10; c++) {
                int x = startX + c * cellSize;
                int y = startY + (9 - r) * cellSize;

                // base
                if (openFreeTex != null) {
                    batch.setColor(1f, 1f, 1f, 0.95f);
                    batch.draw(openFreeTex, x, y, cellSize, cellSize);
                }

                byte tip = m[r][c].getTip();

                // ships only on player field (unopened occupied)
                if (showShips && tip == CELL_TYPE.UNOPENED_OCCUPIED && shipCellTex != null) {
                    batch.setColor(0.30f, 0.70f, 0.35f, 0.90f);
                    batch.draw(shipCellTex, x + 2, y + 2, cellSize - 4, cellSize - 4);
                }

                // overlays for opened states
                if (tip == CELL_TYPE.OPEN_FREE && waterTex != null) {
                    batch.setColor(1f, 1f, 1f, 0.95f);
                    batch.draw(waterTex, x, y, cellSize, cellSize);
                } else if (tip == CELL_TYPE.OPEN_WOUND) {
                    if (shipCellTex != null) {
                        batch.setColor(0.95f, 0.35f, 0.35f, 0.95f);
                        batch.draw(shipCellTex, x + 2, y + 2, cellSize - 4, cellSize - 4);
                    }
                } else if (tip == CELL_TYPE.OPEN_DEATH && openDeathTex != null) {
                    batch.setColor(1f, 1f, 1f, 0.95f);
                    batch.draw(openDeathTex, x, y, cellSize, cellSize);
                }

                batch.setColor(Color.WHITE);
            }
        }

        // grid lines
        batch.end();
        shapes.setProjectionMatrix(game.getCamera().combined);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(0.42f, 0.42f, 0.62f, 1f);

        for (int i = 0; i <= 10; i++) {
            shapes.line(startX + i * cellSize, startY, startX + i * cellSize, startY + fieldSize);
            shapes.line(startX, startY + i * cellSize, startX + fieldSize, startY + i * cellSize);
        }

        shapes.end();
        batch.begin();
    }

    private void drawSelectionCross(int row, int col, float alpha) {
        int x = opponentX + col * cellSize;
        int y = opponentY + (9 - row) * cellSize;

        batch.end();
        shapes.setProjectionMatrix(game.getCamera().combined);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(1f, 1f, 1f, alpha);
        shapes.line(x + 4, y + 4, x + cellSize - 4, y + cellSize - 4);
        shapes.line(x + 4, y + cellSize - 4, x + cellSize - 4, y + 4);
        shapes.end();
        batch.begin();
    }

    private void drawButton(SimpleButton b) {
        // простая отрисовка кнопки текстом (фон уже есть в SimpleButton через scale)
        // Чтобы не тянуть TextButton/Scene2D — рисуем минимально.
        batch.setColor(0.12f, 0.12f, 0.22f, 0.85f);
        if (openFreeTex != null) {
            batch.draw(openFreeTex, b.x, b.y, b.width, b.height);
        }
        batch.setColor(Color.WHITE);

        font.getData().setScale(1.05f);
        layout.setText(font, b.text);
        float tx = b.x + (b.width - layout.width) / 2f;
        float ty = b.y + (b.height + layout.height) / 2f + 3f;
        font.draw(batch, b.text, tx, ty);
        font.getData().setScale(1.0f);
    }

    // =========================
    // Input
    // =========================
    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        touch.set(screenX, screenY, 0);
        game.getViewport().unproject(touch);

        // back button
        if (backBtn.contains(touch.x, touch.y)) {
            backBtn.isPressed = true;
            return true;
        }

        // click on opponent field
        if (isInsideOpponentField(touch.x, touch.y)) {
            int col = (int) ((touch.x - opponentX) / cellSize);
            int row = 9 - (int) ((touch.y - opponentY) / cellSize);
            if (row < 0 || row > 9 || col < 0 || col > 9) return false;

            if (gameFinished) return true;

            if (myTurn && !awaitingResult) {
                selecting = true;
                selRow = row;
                selCol = col;
            } else {
                // opponent turn -> pending
                hasPending = true;
                pendingRow = row;
                pendingCol = col;
            }
            return true;
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (pointer > 0) return false;

        touch.set(screenX, screenY, 0);
        game.getViewport().unproject(touch);

        // back button release
        if (backBtn.isPressed) {
            backBtn.isPressed = false;
            if (backBtn.contains(touch.x, touch.y)) {
                SoundManager.playButtonClick();
                game.setScreenWithTransition(new MultiplayerScreen(game));
            }
            return true;
        }

        // if selecting and still in opponent field -> send immediately
        if (selecting && myTurn && !awaitingResult && isInsideOpponentField(touch.x, touch.y)) {
            selecting = false;

            int col = (int) ((touch.x - opponentX) / cellSize);
            int row = 9 - (int) ((touch.y - opponentY) / cellSize);
            if (row < 0 || row > 9 || col < 0 || col > 9) return true;

            // avoid sending to already opened cell
            byte tip = opponentField.getField_matrix()[row][col].getTip();
            if (tip == CELL_TYPE.OPEN_FREE || tip == CELL_TYPE.OPEN_WOUND || tip == CELL_TYPE.OPEN_DEATH) {
                return true;
            }

            SoundManager.playButtonClick();
            sendMyAttack(row, col);
            return true;
        }

        selecting = false;
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        return false;
    }

    private boolean isInsideOpponentField(float x, float y) {
        return x >= opponentX && x <= opponentX + fieldSize
            && y >= opponentY && y <= opponentY + fieldSize;
    }

    @Override public boolean touchDragged(int screenX, int screenY, int pointer) { return false; }
    @Override public boolean mouseMoved(int screenX, int screenY) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }
    @Override public boolean keyDown(int keycode) { return false; }
    @Override public boolean keyUp(int keycode) { return false; }
    @Override public boolean keyTyped(char character) { return false; }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height, true);
        computeLayout();
    }

    @Override public void pause() {}
    @Override public void resume() {}

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void dispose() {
        shapes.dispose();
    }

    // =========================
    // Packet parsing helpers
    // =========================
    private enum AttackResult {
        MISS, HIT, DEATH;

        static AttackResult fromCellType(byte tip) {
            if (tip == CELL_TYPE.OPEN_FREE) return MISS;
            if (tip == CELL_TYPE.OPEN_WOUND) return HIT;
            if (tip == CELL_TYPE.OPEN_DEATH) return DEATH;
            // fallback
            return MISS;
        }

        byte toCellType() {
            if (this == MISS) return CELL_TYPE.OPEN_FREE;
            if (this == HIT) return CELL_TYPE.OPEN_WOUND;
            return CELL_TYPE.OPEN_DEATH;
        }

        static AttackResult parseToken(String t) {
            if (t == null) return null;
            t = t.trim().toUpperCase();

            // common words
            if (t.equals("MISS")) return MISS;
            if (t.equals("HIT")) return HIT;
            if (t.equals("DEATH") || t.equals("KILL") || t.equals("SUNK")) return DEATH;

            // cell types
            if (t.equals("OPEN_FREE")) return MISS;
            if (t.equals("OPEN_WOUND")) return HIT;
            if (t.equals("OPEN_DEATH")) return DEATH;

            // numeric
            try {
                int v = Integer.parseInt(t);
                if (v == CELL_TYPE.OPEN_FREE) return MISS;
                if (v == CELL_TYPE.OPEN_WOUND) return HIT;
                if (v == CELL_TYPE.OPEN_DEATH) return DEATH;
            } catch (Exception ignored) {}

            return null;
        }
    }

    private static class AttackPacket {
        final int row;
        final int col;
        final boolean hasResult;
        final AttackResult result;

        AttackPacket(int row, int col, boolean hasResult, AttackResult result) {
            this.row = row;
            this.col = col;
            this.hasResult = hasResult;
            this.result = result;
        }

        static AttackPacket parse(String line) {
            // ATACK|...
            String[] p = line.split("\\|");
            if (p.length < 3) return null;

            // find last two ints = row,col (or row,col,result)
            Integer row = null, col = null;
            AttackResult res = null;

            // Try parse from tail:
            // [..|row|col] or [..|row|col|result]
            for (int i = p.length - 1; i >= 0; i--) {
                if (row == null && col == null && i - 1 >= 0) {
                    Integer a = tryParseInt(p[i - 1]);
                    Integer b = tryParseInt(p[i]);
                    if (a != null && b != null && a >= 0 && a <= 9 && b >= 0 && b <= 9) {
                        row = a;
                        col = b;
                        // maybe result after them
                        if (i + 1 < p.length) {
                            res = AttackResult.parseToken(p[i + 1]);
                        }
                        break;
                    }
                }
            }

            if (row == null || col == null) return null;

            boolean hasResult = (res != null);
            return new AttackPacket(row, col, hasResult, res);
        }

        private static Integer tryParseInt(String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (Exception e) {
                return null;
            }
        }
    }
}
