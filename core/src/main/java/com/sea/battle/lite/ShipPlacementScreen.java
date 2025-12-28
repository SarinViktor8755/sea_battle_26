package com.sea.battle.lite;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.battleScreen.BattleScreen;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;

public class ShipPlacementScreen implements Screen {

    private final MainGame game;
    private Viewport viewport;

    private BitmapFont font;
    private BitmapFont titleFont;
    private GlyphLayout layout;
    private ShapeRenderer shapeRenderer;

    private Texture waterTexture;
    private Texture shipCellTexture;
    private Texture openFreeTexture;

    // ===== Scene2D UI =====
    private Stage stage;
    private Skin skin;
    private Texture uiWhiteTexture;

    private Table root;
    private Label titleLabel;
    private Label statusLabel;
    private Label errorLabel;
    private Label instructionsLabel;

    private TextButton autoArrangeBtn;
    private TextButton startBattleBtn;
    private TextButton backBtn;

    private FieldSlot fieldSlot;
    private final Vector2 tmp = new Vector2();
    private boolean layoutDirty = true;

    // ===== placement field =====
    private Field placementField;
    private ArrayList<Ship> placedShips;

    private int cellSize = 33;
    private int fieldStartX, fieldStartY, fieldWidth, fieldHeight;

    private Ship selectedShip = null;
    private boolean isDragging = false;
    private float dragOffsetX, dragOffsetY;
    private final Vector3 touchPos = new Vector3();
    private final Vector3 dragStartWorldPos = new Vector3();

    private long touchDownTime = 0;
    private final long CLICK_THRESHOLD = 200;

    private String statusMessage = "Place your ships";
    private boolean allShipsPlaced = false;
    private boolean validPlacement = true;
    private String placementError = "";

    private int previewX = -1;
    private int previewY = -1;
    private boolean previewValid = true;

    public static ArrayList<Ship> lastPlacement = null;
    private final boolean shouldRestorePlacement;

    private static final Color FIELD_BG_COLOR = new Color(0.05f, 0.05f, 0.15f, 0.9f);
    private static final Color GRID_COLOR = new Color(0.4f, 0.4f, 0.6f, 1);

    public ShipPlacementScreen(MainGame game) {
        this(game, true);
    }

    public ShipPlacementScreen(MainGame game, boolean restorePlacement) {
        this.game = game;
        this.shouldRestorePlacement = restorePlacement;
        initialize();
    }

    private void initialize() {
        AssetManager assets = game.getAssetManager();

        font = assets.getFont("normal");
        titleFont = assets.getFont("title");

        waterTexture = assets.getTexture(AssetManager.WATER);
        shipCellTexture = assets.getTexture(AssetManager.SHIP_CELL);
        openFreeTexture = assets.getTexture(AssetManager.OPEN_FREE);

        layout = new GlyphLayout();
        shapeRenderer = new ShapeRenderer();

        placementField = new Field();
        placedShips = new ArrayList<>();

        if (shouldRestorePlacement && lastPlacement != null && !lastPlacement.isEmpty()) {
            restoreLastPlacement();
        } else {
            autoArrangeShips();
        }

        viewport = game.getViewport();
        calculateFieldSizeForUi();
    }

    private void calculateFieldSizeForUi() {
        int vw = MainGame.VIRTUAL_WIDTH;
        int vh = MainGame.VIRTUAL_HEIGHT;

        // title сверху, всё остальное снизу => поле должно влезать между ними
        int reservedTop = 90; // заголовок
        int reservedBottom =
            58 * 3 + 12 * 2 + 20 // кнопки+пробелы+отступ
                + 30 + 22            // status + error
                + 26 + 10            // instructions + зазор
                + 30;                // safety

        int availableH = vh - reservedTop - reservedBottom;
        int availableW = vw - 40; // боковые отступы

        int fieldSide = Math.min(availableW, availableH);
        int cs = fieldSide / 10;

        cellSize = MathUtils.clamp(cs, 25, 40);
        fieldWidth = cellSize * 10;
        fieldHeight = fieldWidth;
    }

    // ===== save/restore =====
    private void saveCurrentPlacement() {
        lastPlacement = new ArrayList<>();
        for (Ship ship : placedShips) {
            Ship copy = new Ship();
            copy.x = ship.x;
            copy.y = ship.y;
            copy.size = ship.size;
            copy.orientation_horizontal = ship.orientation_horizontal;
            lastPlacement.add(copy);
        }
    }

    private void restoreLastPlacement() {
        placementField.clear_field();
        placedShips.clear();

        for (Ship savedShip : lastPlacement) {
            Ship s = new Ship();
            s.x = savedShip.x;
            s.y = savedShip.y;
            s.size = savedShip.size;
            s.orientation_horizontal = savedShip.orientation_horizontal;

            if (placementField.add_ship_on_field(s)) {
                placedShips.add(s);
            }
        }

        checkPlacementValidity();
        statusMessage = "Restored previous placement";
    }

    public static boolean hasSavedPlacement() {
        return lastPlacement != null && !lastPlacement.isEmpty();
    }

    private void autoArrangeShips() {
        placementField.clear_field();
        placementField.auto_ras();
        updateShipsFromField();
        statusMessage = "Ships auto-arranged!";
        checkPlacementValidity();
        saveCurrentPlacement();
    }

    private void updateShipsFromField() {
        placedShips.clear();

        Cell[][] matrix = placementField.getField_matrix();
        boolean[][] visited = new boolean[10][10];

        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                if (!visited[x][y] && matrix[x][y].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) {
                    int length = 1;
                    while (y + length < 10 && matrix[x][y + length].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) length++;

                    if (length > 1) {
                        Ship ship = new Ship();
                        ship.x = (byte) x;
                        ship.y = (byte) y;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = true;
                        placedShips.add(ship);
                        for (int i = 0; i < length; i++) visited[x][y + i] = true;
                        continue;
                    }

                    length = 1;
                    while (x + length < 10 && matrix[x + length][y].getTip() == CELL_TYPE.UNOPENED_OCCUPIED) length++;

                    if (length > 1) {
                        Ship ship = new Ship();
                        ship.x = (byte) x;
                        ship.y = (byte) y;
                        ship.size = (byte) length;
                        ship.orientation_horizontal = false;
                        placedShips.add(ship);
                        for (int i = 0; i < length; i++) visited[x + i][y] = true;
                    } else {
                        Ship ship = new Ship();
                        ship.x = (byte) x;
                        ship.y = (byte) y;
                        ship.size = 1;
                        ship.orientation_horizontal = true;
                        placedShips.add(ship);
                        visited[x][y] = true;
                    }
                }
            }
        }
    }

    private void updateFieldFromShips() {
        placementField.clear_field();
        for (Ship ship : placedShips) placementField.add_ship_on_field(ship);
        checkPlacementValidity();
    }

    private void checkPlacementValidity() {
        validPlacement = true;
        placementError = "";

        if (placedShips.size() != 10) {
            validPlacement = false;
            placementError = "Need exactly 10 ships";
            allShipsPlaced = false;
            return;
        }

        int[] shipCounts = new int[5];
        for (Ship ship : placedShips) {
            if (ship.size >= 1 && ship.size <= 4) shipCounts[ship.size]++;
            else {
                validPlacement = false;
                placementError = "Invalid ship size: " + ship.size;
                allShipsPlaced = false;
                return;
            }
        }

        if (shipCounts[4] != 1 || shipCounts[3] != 2 || shipCounts[2] != 3 || shipCounts[1] != 4) {
            validPlacement = false;
            placementError = String.format("Wrong ship composition: 4:%d 3:%d 2:%d 1:%d",
                shipCounts[4], shipCounts[3], shipCounts[2], shipCounts[1]);
            allShipsPlaced = false;
            return;
        }

        allShipsPlaced = true;
        statusMessage = validPlacement ? "Ready for battle!" : "Placement error";
    }

    // ===== UI build =====
    private void buildUi() {
        Pixmap pm = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pm.setColor(Color.WHITE);
        pm.fill();
        uiWhiteTexture = new Texture(pm);
        pm.dispose();

        skin = new Skin();
        skin.add("white", uiWhiteTexture);

        if (font == null) font = new BitmapFont();
        if (titleFont == null) titleFont = font;

        // НЕ кладём font/titleFont в skin!
        Label.LabelStyle titleStyle = new Label.LabelStyle(titleFont, Color.CYAN);
        Label.LabelStyle normalStyle = new Label.LabelStyle(font, Color.WHITE);
        skin.add("title", titleStyle);
        skin.add("normal", normalStyle);

        TextButton.TextButtonStyle btnStyle = new TextButton.TextButtonStyle();
        btnStyle.font = font;
        btnStyle.fontColor = Color.WHITE;
        btnStyle.up = skin.newDrawable("white", new Color(0.2f, 0.2f, 0.4f, 0.95f));
        btnStyle.down = skin.newDrawable("white", new Color(0.1f, 0.1f, 0.3f, 0.95f));
        btnStyle.over = skin.newDrawable("white", new Color(0.25f, 0.25f, 0.5f, 0.95f));
        skin.add("btn", btnStyle);

        stage = new Stage(viewport, game.getBatch());

        root = new Table();
        root.setFillParent(true);
        root.top();
        stage.addActor(root);

        titleLabel = new Label("SHIP PLACEMENT", skin, "title");
        titleLabel.setAlignment(Align.center);

        statusLabel = new Label("", skin, "normal");
        statusLabel.setAlignment(Align.center);

        errorLabel = new Label("", skin, "normal");
        errorLabel.setAlignment(Align.center);

        instructionsLabel = new Label("", skin, "normal");
        instructionsLabel.setAlignment(Align.left);

        autoArrangeBtn = new TextButton("AUTO ARRANGE", skin, "btn");
        startBattleBtn = new TextButton("START BATTLE", skin, "btn");
        backBtn = new TextButton("BACK TO MENU", skin, "btn");

        autoArrangeBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                SoundManager.playButtonClick();
                autoArrangeShips();
            }
        });

        startBattleBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                SoundManager.playButtonClick();
                startBattle();
            }
        });

        backBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                SoundManager.playButtonClick();
                goBackToMenu();
            }
        });

        fieldSlot = new FieldSlot();
        fieldSlot.setSize(fieldWidth, fieldHeight);

        // ===== Layout: заголовок сверху, ВСЁ ОСТАЛЬНОЕ ВНИЗУ =====
        root.add(titleLabel).padTop(20).expandX().fillX().row();

        // Spacer pushing content down
        root.add().expandY().fillY().row();

        Table bottom = new Table();
        bottom.bottom();
        bottom.defaults().expandX().fillX();

        bottom.add(statusLabel).height(30).padBottom(2).row();
        bottom.add(errorLabel).height(22).padBottom(6).row();

        bottom.add(fieldSlot).size(fieldWidth, fieldHeight).center().padBottom(10).row();

        bottom.add(instructionsLabel).height(26).left().padBottom(10).row();

        Table buttons = new Table();
        float bw = MainGame.VIRTUAL_WIDTH * 0.90f;
        float bh = 58;

        buttons.add(autoArrangeBtn).size(bw, bh).row();
        buttons.add().height(12).row();
        buttons.add(startBattleBtn).size(bw, bh).row();
        buttons.add().height(12).row();
        buttons.add(backBtn).size(bw, bh).row();

        bottom.add(buttons).center().padBottom(20).row();

        root.add(bottom).expandX().fillX().padLeft(20).padRight(20).bottom().row();

        layoutDirty = true;
    }

    private void updateLayoutPositionsIfNeeded() {
        if (!layoutDirty) return;

        stage.act(0f);
        stage.draw();

        tmp.set(0, 0);
        fieldSlot.localToStageCoordinates(tmp);
        fieldStartX = Math.round(tmp.x);
        fieldStartY = Math.round(tmp.y);

        layoutDirty = false;
    }

    private void updateUiText() {
        if (validPlacement) {
            statusLabel.setColor(allShipsPlaced ? Color.GREEN : Color.YELLOW);
        } else {
            statusLabel.setColor(Color.RED);
        }
        statusLabel.setText(statusMessage);

        if (!validPlacement && placementError != null && !placementError.isEmpty()) {
            errorLabel.setVisible(true);
            errorLabel.setColor(Color.RED);
            errorLabel.setText(placementError);
        } else {
            errorLabel.setVisible(false);
            errorLabel.setText("");
        }

        String instructions = (selectedShip != null && selectedShip.size > 1)
            ? "Drag to move | Tap to rotate (auto-find position)"
            : "Drag to move | Tap to rotate";

        instructionsLabel.setColor(Color.LIGHT_GRAY);
        instructionsLabel.setText(instructions);
    }

    // ===== Input: только поле/корабли, кнопки обрабатывает Stage =====
    private InputProcessor createPlacementInputProcessor() {
        return new InputProcessor() {

            private int grabbedCellIndex = 0;

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (pointer > 0 || isDragging) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                dragStartWorldPos.set(touchPos);
                touchDownTime = System.currentTimeMillis();

                Ship ship = getShipAtCell(touchPos.x, touchPos.y);
                if (ship != null) {
                    selectedShip = ship;
                    isDragging = true;

                    if (ship.orientation_horizontal) {
                        int grabbedCol = (int)((touchPos.x - (fieldStartX + ship.y * cellSize)) / cellSize);
                        grabbedCellIndex = Math.max(0, Math.min(ship.size - 1, grabbedCol));
                    } else {
                        int grabbedRow = (int)((touchPos.y - (fieldStartY + (9 - (ship.x + ship.size - 1)) * cellSize)) / cellSize);
                        grabbedCellIndex = Math.max(0, Math.min(ship.size - 1, grabbedRow));
                    }

                    float grabbedCellWorldX = fieldStartX + (ship.y + (ship.orientation_horizontal ? grabbedCellIndex : 0)) * cellSize;
                    float grabbedCellWorldY = fieldStartY + (9 - (ship.x + (ship.orientation_horizontal ? 0 : grabbedCellIndex))) * cellSize;

                    dragOffsetX = touchPos.x - grabbedCellWorldX;
                    dragOffsetY = touchPos.y - grabbedCellWorldY;

                    previewX = ship.x;
                    previewY = ship.y;
                    previewValid = true;

                    return true;
                }

                return false;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (pointer > 0) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                if (isDragging && selectedShip != null) {
                    handleShipRelease(grabbedCellIndex);
                    grabbedCellIndex = 0;
                    return true;
                }

                return false;
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                if (pointer > 0 || !isDragging || selectedShip == null) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                updateDragPreview(touchPos, grabbedCellIndex);
                return true;
            }

            @Override public boolean keyDown(int keycode) { return false; }
            @Override public boolean keyUp(int keycode) { return false; }
            @Override public boolean keyTyped(char character) { return false; }
            @Override public boolean mouseMoved(int screenX, int screenY) { return false; }
            @Override public boolean scrolled(float amountX, float amountY) { return false; }

            @Override
            public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
                isDragging = false;
                selectedShip = null;
                previewX = -1;
                previewY = -1;
                return false;
            }
        };
    }

    private Ship getShipAtCell(float worldX, float worldY) {
        if (worldX < fieldStartX || worldX > fieldStartX + fieldWidth ||
            worldY < fieldStartY || worldY > fieldStartY + fieldHeight) {
            return null;
        }

        for (Ship ship : placedShips) {
            for (int i = 0; i < ship.size; i++) {
                float cellWorldX;
                float cellWorldY;

                if (ship.orientation_horizontal) {
                    cellWorldX = fieldStartX + (ship.y + i) * cellSize;
                    cellWorldY = fieldStartY + (9 - ship.x) * cellSize;
                } else {
                    cellWorldX = fieldStartX + ship.y * cellSize;
                    cellWorldY = fieldStartY + (9 - (ship.x + i)) * cellSize;
                }

                float pad = Math.max(10, cellSize * 0.25f);
                if (worldX >= cellWorldX - pad && worldX <= cellWorldX + cellSize + pad &&
                    worldY >= cellWorldY - pad && worldY <= cellWorldY + cellSize + pad) {
                    return ship;
                }
            }
        }
        return null;
    }

    private void handleShipRelease(int grabbedCellIndex) {
        if (selectedShip == null) return;

        long touchDuration = System.currentTimeMillis() - touchDownTime;
        float dragDistance = dragStartWorldPos.dst(touchPos);

        if (touchDuration < CLICK_THRESHOLD && dragDistance < 20) {
            rotateShip(selectedShip);
        } else {
            if (previewValid && previewX >= 0 && previewY >= 0) {
                selectedShip.x = (byte) previewX;
                selectedShip.y = (byte) previewY;
                updateFieldFromShips();
                statusMessage = "Ship moved";
            } else {
                statusMessage = "Cannot place here";
            }
        }

        selectedShip = null;
        isDragging = false;
        previewX = -1;
        previewY = -1;
    }

    private void updateDragPreview(Vector3 touchPos, int grabbedCellIndex) {
        if (selectedShip == null) return;

        float grabbedCellWorldX = touchPos.x - dragOffsetX;
        float grabbedCellWorldY = touchPos.y - dragOffsetY;

        int grabbedCol = (int)((grabbedCellWorldX - fieldStartX) / cellSize);
        int grabbedRow = 9 - (int)((grabbedCellWorldY - fieldStartY) / cellSize);

        if (selectedShip.orientation_horizontal) {
            previewY = grabbedCol - grabbedCellIndex;
            previewX = grabbedRow;
        } else {
            previewX = grabbedRow - grabbedCellIndex;
            previewY = grabbedCol;
        }

        if (selectedShip.orientation_horizontal) {
            previewX = Math.max(0, Math.min(9, previewX));
            previewY = Math.max(0, Math.min(9 - (selectedShip.size - 1), previewY));
        } else {
            previewX = Math.max(0, Math.min(9 - (selectedShip.size - 1), previewX));
            previewY = Math.max(0, Math.min(9, previewY));
        }

        previewValid = true; // если у тебя есть строгая проверка — подключи её сюда
    }

    private void rotateShip(Ship ship) {
        if (ship == null || ship.size == 1) return;
        ship.orientation_horizontal = !ship.orientation_horizontal;
        updateFieldFromShips();
        statusMessage = "Ship rotated";
    }

    private void startBattle() {
        checkPlacementValidity();
        if (!validPlacement) {
            statusMessage = "Invalid placement: " + placementError;
            return;
        }
        if (!allShipsPlaced) {
            statusMessage = "Place all ships first!";
            return;
        }
        saveCurrentPlacement();
        game.setScreenWithTransition(new BattleScreen(game));
    }

    private void goBackToMenu() {
        saveCurrentPlacement();
        game.setScreenWithTransition(new MainMenuScreen(game));
    }

    // ===== Rendering =====
    @Override
    public void show() {
        SoundManager.playBackgroundMusic();
        buildUi();

        InputMultiplexer mux = new InputMultiplexer(stage, createPlacementInputProcessor());
        Gdx.input.setInputProcessor(mux);

        layoutDirty = true;
    }

    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.2f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();

        updateLayoutPositionsIfNeeded();
        updateUiText();

        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();
        Texture background = game.getAssetManager().getTexture(AssetManager.BACKGROUND);
        if (background != null) {
            batch.draw(background, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }
        AshParticleSystem.render(batch);
        batch.end();

        drawFieldBackground();
        drawGridAndShips();
        drawCoordinates();

        stage.act(delta);
        stage.draw();

        AshParticleSystem.update(delta);
    }

    private void drawFieldBackground() {
        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(FIELD_BG_COLOR);
        shapeRenderer.rect(fieldStartX - 5, fieldStartY - 5, fieldWidth + 10, fieldHeight + 10);
        shapeRenderer.end();
    }

    private void drawGridAndShips() {
        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();

        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                int x = fieldStartX + col * cellSize;
                int y = fieldStartY + (9 - row) * cellSize;

                batch.setColor(0.05f, 0.05f, 0.15f, 1);
                batch.draw(openFreeTexture, x, y, cellSize, cellSize);

                int padding = cellSize / 15;
                int innerSize = cellSize - padding * 2;

                batch.setColor(0.9f, 0.9f, 0.95f, 1);
                batch.draw(openFreeTexture, x + padding, y + padding, innerSize, innerSize);

                batch.setColor(0.7f, 0.8f, 0.95f, 0.3f);
                batch.draw(openFreeTexture, x + padding, y + padding, innerSize, innerSize);

                batch.setColor(Color.WHITE);
            }
        }

        for (Ship ship : placedShips) {
            drawShip(batch, ship);
        }

        batch.end();

        shapeRenderer.setProjectionMatrix(game.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(GRID_COLOR);

        for (int i = 0; i <= 10; i++) {
            int x = fieldStartX + i * cellSize;
            shapeRenderer.line(x, fieldStartY, x, fieldStartY + fieldHeight);

            int y = fieldStartY + i * cellSize;
            shapeRenderer.line(fieldStartX, y, fieldStartX + fieldWidth, y);
        }

        shapeRenderer.end();
    }

    private void drawShip(SpriteBatch batch, Ship ship) {
        int x = fieldStartX + ship.y * cellSize;
        int y = fieldStartY + (9 - ship.x) * cellSize;

        batch.setColor(0.3f, 0.6f, 0.3f, 0.9f);

        for (int i = 0; i < ship.size; i++) {
            int cellX, cellY;
            if (ship.orientation_horizontal) {
                cellX = x + i * cellSize;
                cellY = y;
            } else {
                cellX = x;
                cellY = y - i * cellSize;
            }

            int padding = cellSize / 15;
            int innerSize = cellSize - padding * 2;
            if (shipCellTexture != null) {
                batch.draw(shipCellTexture, cellX + padding, cellY + padding, innerSize, innerSize);
            }
        }

        batch.setColor(Color.WHITE);
    }

    private void drawCoordinates() {
        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();
        font.setColor(Color.LIGHT_GRAY);

        for (int col = 0; col < 10; col++) {
            String letter = String.valueOf((char) ('A' + col));
            layout.setText(font, letter);
            float lx = fieldStartX + col * cellSize + (cellSize - layout.width) / 2;
            font.draw(batch, letter, lx, fieldStartY + fieldHeight + 25);
        }

        for (int row = 0; row < 10; row++) {
            String number = String.valueOf(row + 1);
            layout.setText(font, number);
            float nx = fieldStartX - 30;
            float ny = fieldStartY + (9 - row) * cellSize + (cellSize + layout.height) / 2;
            font.draw(batch, number, nx, ny);
        }

        font.setColor(Color.WHITE);
        batch.end();
    }

    @Override
    public void resize(int width, int height) {
        game.getViewport().update(width, height, true);
        viewport = game.getViewport();

        calculateFieldSizeForUi();
        if (fieldSlot != null) fieldSlot.setSize(fieldWidth, fieldHeight);

        layoutDirty = true;
    }

    @Override public void pause() { }
    @Override public void resume() { }
    @Override public void hide() { Gdx.input.setInputProcessor(null); }

    @Override
    public void dispose() {
        if (stage != null) stage.dispose();
        if (skin != null) skin.dispose(); // safe: fonts не лежат в skin
        if (shapeRenderer != null) shapeRenderer.dispose();
    }

    private static class FieldSlot extends Actor { }
}
