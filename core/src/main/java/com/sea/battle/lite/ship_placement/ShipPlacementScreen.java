package com.sea.battle.lite.ship_placement;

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
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.battleScreen.BattleScreen;
import com.sea.battle.lite.MainMenuScreen;
import com.sea.battle.lite.playing_field.CELL_TYPE;
import com.sea.battle.lite.playing_field.Cell;
import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.Ship;
import com.sea.battle.lite.service.AshParticleSystem;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.SoundManager;

import java.util.ArrayList;
import java.util.Comparator;

public class ShipPlacementScreen implements Screen {

   // private static int iFBO = 0;

    private static final boolean DEBUG_UI = false;

    // IMPORTANT: keep accessible for subclasses if needed
    protected final MainGame game;

    private Viewport viewport;

    private BitmapFont font;
    private BitmapFont titleFont;
    private final GlyphLayout layout = new GlyphLayout();
    private ShapeRenderer shapeRenderer;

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

    // NEW: multiplayer readiness indicator (shown in multiplayer)
    protected Label opponentReadyLabel;
    // buttons requested
    private TextButton autoArrangeBtn;
    private TextButton startBattleBtn;
    private TextButton backBtn;

    private FieldSlot fieldSlot;
    private final Vector2 tmp2 = new Vector2();
    private boolean layoutDirty = true;

    // ===== placement field =====
    private Field placementField;
    private ArrayList<Ship> placedShips;

    private int cellSize = 33;
    private int fieldStartX, fieldStartY, fieldWidth, fieldHeight;

    // Drag state
    private Ship selectedShip = null;
    private boolean isDragging = false;

    private float dragOffsetX, dragOffsetY;
    private final Vector3 touchPos = new Vector3();
    private final Vector3 dragStartWorldPos = new Vector3();

    private long touchDownTime = 0;
    private static final long CLICK_THRESHOLD_MS = 200;
    private static final float DRAG_DISTANCE_THRESHOLD = 20f;

    private int previewX = -1;
    private int previewY = -1;
    private boolean previewValid = true;

    private int originalShipX = -1;
    private int originalShipY = -1;
    private boolean originalShipOrientation = true;

    // Messages
    private String statusMessage = "";
    private boolean allShipsPlaced = false;
    private boolean validPlacement = true;
    private String placementError = "";

    // ===== Saved placement API (BattleScreen relies on these) =====
    public static ArrayList<Ship> lastPlacement = null;
    private final boolean shouldRestorePlacement;

    private static final Color FIELD_BG_COLOR = new Color(0.05f, 0.05f, 0.15f, 0.9f);
    private static final Color GRID_COLOR = new Color(0.4f, 0.4f, 0.6f, 1f);

    // language tracking (so we don't rewrite UI every frame)
    private String lastLang = null;

    // === FBO cache ===
    private FrameBuffer fieldFbo;
    private TextureRegion fieldRegion;
    private int fboW = -1, fboH = -1;
    private long fieldSignature = Long.MIN_VALUE;
    private boolean fboDirty = true;
    private final Matrix4 fboProjection = new Matrix4();
    private static final int FBO_PADDING = 10; // отступ вокруг поля

    public ShipPlacementScreen(MainGame game) {
        this(game, true);
    }

    // BattleScreen calls new ShipPlacementScreen(game, true)
    public ShipPlacementScreen(MainGame game, boolean restorePlacement) {
        this.game = game;
        this.shouldRestorePlacement = restorePlacement;
        initialize();
    }

    public MainGame getGame() {
        return game;
    }

    private void initialize() {
        AssetManager assets = game.getAssetManager();

        font = assets.getFont("normal");
        titleFont = assets.getFont("title");

        shipCellTexture = assets.getTexture(AssetManager.SHIP_CELL);
        openFreeTexture = assets.getTexture(AssetManager.OPEN_FREE);

        shapeRenderer = new ShapeRenderer();

        placementField = new Field();
        placedShips = new ArrayList<>();

        viewport = game.getViewport();

        // Size field for UI
        calculateFieldSizeForUi();

        // Placement
        if (shouldRestorePlacement && hasSavedPlacement()) {
            restoreLastPlacement();
        } else {
            autoArrangeShips();
        }

        // init localized text
        updateLocalizedTexts();
        lastLang = I18n.lang();
    }

    // =========================
    // Saved placement API
    // =========================
    public static boolean hasSavedPlacement() {
        return lastPlacement != null && !lastPlacement.isEmpty();
    }

    public static ArrayList<Ship> getLastPlacement() {
        return lastPlacement;
    }

    public static void clearSavedPlacement() {
        lastPlacement = null;
    }

    protected void saveCurrentPlacement() {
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

        for (Ship saved : lastPlacement) {
            Ship s = new Ship();
            s.x = saved.x;
            s.y = saved.y;
            s.size = saved.size;
            s.orientation_horizontal = saved.orientation_horizontal;
            placedShips.add(s);
        }

        updateFieldFromShips();
        statusMessage = I18n.t("placement.status.restored");
        checkPlacementValidity();
        markFieldDirty(); // Помечаем что поле изменилось
    }

    // =========================
    // Localization
    // =========================
    private void updateLocalizedTexts() {
        // ВАЖНО: НЕ затираем statusMessage каждый кадр — он выставляется логикой (READY, AUTO DONE и т.д.)
        if (statusMessage == null || statusMessage.isEmpty()) {
            statusMessage = I18n.t("placement.status.place_ships");
        }

        if (titleLabel != null) titleLabel.setText(I18n.t("placement.title"));
        if (statusLabel != null) statusLabel.setText(statusMessage);

        if (autoArrangeBtn != null) autoArrangeBtn.setText(I18n.t("placement.btn.auto_arrange"));
        if (startBattleBtn != null) startBattleBtn.setText(I18n.t("placement.btn.start_battle"));
        if (backBtn != null) backBtn.setText(I18n.t("common.back_to_menu"));

        if (instructionsLabel != null) updateInstructionsText();
    }

    private void updateInstructionsText() {
        String instructions = (selectedShip != null && selectedShip.size > 1)
            ? I18n.t("placement.hint.drag_tap_autofind")
            : I18n.t("placement.hint.drag_tap");
        instructionsLabel.setText(instructions);
    }

    // =========================
    // Layout sizing
    // =========================
    private void calculateFieldSizeForUi() {
        int vw = MainGame.VIRTUAL_WIDTH;
        int vh = MainGame.VIRTUAL_HEIGHT;

        int reservedTop = 90; // title
        int reservedBottom =
            90 * 3 + 12 * 2 + 20
                + 30 + 22
                + 26 + 10
                + 30;         // safety

        int availableH = vh - reservedTop - reservedBottom;
        int availableW = vw - 40;

        int fieldSide = Math.min(availableW, availableH);
        int cs = fieldSide / 10;

        cellSize = MathUtils.clamp(cs, 25, 40);
        fieldWidth = cellSize * 10;
        fieldHeight = fieldWidth;
    }

    // =========================
    // Auto arrange / field sync
    // =========================
    private void autoArrangeShips() {
        placementField.clear_field();
        placementField.auto_ras();
        updateShipsFromField();
        statusMessage = I18n.t("placement.status.auto_done");
        checkPlacementValidity();
        saveCurrentPlacement();
        markFieldDirty(); // Помечаем что поле изменилось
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

        boolean ok = true;
        for (Ship ship : placedShips) {
            if (!placementField.add_ship_on_field(ship)) ok = false;
        }

        checkPlacementValidity();

        if (!ok) {
            validPlacement = false;
            placementError = I18n.t("placement.error.internal");
            allShipsPlaced = false;
        }

        markFieldDirty(); // Помечаем что поле изменилось
    }

    // =========================
    // Strict rules (no overlap, no touching)
    // =========================
    private boolean isInBounds(Ship ship, int gx, int gy, boolean horizontal) {
        if (horizontal) {
            return gx >= 0 && gx < 10 && gy >= 0 && (gy + ship.size) <= 10;
        } else {
            return gy >= 0 && gy < 10 && gx >= 0 && (gx + ship.size) <= 10;
        }
    }

    private boolean shipsOverlapOrTouchAt(Ship a, int ax, int ay, boolean aHoriz, Ship b) {
        for (int i = 0; i < a.size; i++) {
            int ar = aHoriz ? ax : ax + i;
            int ac = aHoriz ? ay + i : ay;

            for (int j = 0; j < b.size; j++) {
                int br = b.orientation_horizontal ? b.x : b.x + j;
                int bc = b.orientation_horizontal ? b.y + j : b.y;

                if (Math.abs(ar - br) <= 1 && Math.abs(ac - bc) <= 1) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean canPlaceShipStrict(Ship ship, int gx, int gy, boolean horizontal) {
        if (!isInBounds(ship, gx, gy, horizontal)) return false;

        for (Ship other : placedShips) {
            if (other == ship) continue;
            if (shipsOverlapOrTouchAt(ship, gx, gy, horizontal, other)) return false;
        }
        return true;
    }

    private void checkPlacementValidity() {
        validPlacement = true;
        placementError = "";

        if (placedShips.size() != 10) {
            validPlacement = false;
            placementError = I18n.t("placement.error.need_exactly_10");
            allShipsPlaced = false;
            return;
        }

        int[] shipCounts = new int[5];
        for (Ship ship : placedShips) {
            if (ship.size < 1 || ship.size > 4) {
                validPlacement = false;
                placementError = String.format(I18n.t("placement.error.invalid_ship_size"), ship.size);
                allShipsPlaced = false;
                return;
            }
            shipCounts[ship.size]++;
        }

        if (shipCounts[4] != 1 || shipCounts[3] != 2 || shipCounts[2] != 3 || shipCounts[1] != 4) {
            validPlacement = false;
            placementError = String.format(I18n.t("placement.error.wrong_composition"),
                shipCounts[4], shipCounts[3], shipCounts[2], shipCounts[1]);
            allShipsPlaced = false;
            return;
        }

        for (Ship ship : placedShips) {
            if (!isInBounds(ship, ship.x, ship.y, ship.orientation_horizontal)) {
                validPlacement = false;
                placementError = I18n.t("placement.status.out_of_bounds");
                allShipsPlaced = false;
                return;
            }
        }

        for (int i = 0; i < placedShips.size(); i++) {
            Ship a = placedShips.get(i);
            for (int j = i + 1; j < placedShips.size(); j++) {
                Ship b = placedShips.get(j);
                if (shipsOverlapOrTouchAt(a, a.x, a.y, a.orientation_horizontal, b)) {
                    validPlacement = false;
                    placementError = I18n.t("placement.error.ships_cannot_touch");
                    allShipsPlaced = false;
                    return;
                }
            }
        }

        allShipsPlaced = true;
        statusMessage = I18n.t("placement.status.ready");
    }

    // =========================
    // UI build (Scene2D)
    // =========================
    private void buildUi() {
        // 1x1 white (for fallback drawables)
        Pixmap pm = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pm.setColor(Color.WHITE);
        pm.fill();
        uiWhiteTexture = new Texture(pm);
        pm.dispose();

        skin = new Skin();
        skin.add("white", uiWhiteTexture);

        if (font == null) font = new BitmapFont();
        if (titleFont == null) titleFont = font;

        // Label styles
        skin.add("title", new Label.LabelStyle(titleFont, Color.TAN));
        skin.add("normal", new Label.LabelStyle(font, Color.WHITE));

        // ===== IMPORTANT FIX: register TextButton style with name "btn" =====
        TextButton.TextButtonStyle btnStyle = new TextButton.TextButtonStyle();
        btnStyle.font = font;
        btnStyle.fontColor = Color.WHITE;
        btnStyle.disabledFontColor = new Color(1f, 1f, 1f, 0.6f);

        // Use same background as MainMenuScreen (button.png)
        Texture btnTex = game.getAssetManager().getTexture(AssetManager.MENU_BUTTON_BG);

        if (btnTex != null) {
            TextureRegion region = new TextureRegion(btnTex);

            Drawable up = new TextureRegionDrawable(region);
            Drawable over = new TextureRegionDrawable(region).tint(new Color(1f, 1f, 1f, 1f));
            Drawable down = new TextureRegionDrawable(region).tint(new Color(1f, 1f, 1f, 0.85f));
            Drawable disabled = new TextureRegionDrawable(region).tint(new Color(1f, 1f, 1f, 0.55f));

            btnStyle.up = up;
            btnStyle.over = over;
            btnStyle.down = down;
            btnStyle.disabled = disabled;
        } else {
            // fallback if texture not loaded
            btnStyle.up = skin.newDrawable("white", new Color(0.20f, 0.20f, 0.40f, 0.95f));
            btnStyle.over = skin.newDrawable("white", new Color(0.25f, 0.25f, 0.50f, 0.95f));
            btnStyle.down = skin.newDrawable("white", new Color(0.12f, 0.12f, 0.30f, 0.95f));
            btnStyle.disabled = skin.newDrawable("white", new Color(0.20f, 0.20f, 0.40f, 0.55f));
        }

        // Register under BOTH names (safe)
        skin.add("btn", btnStyle);
        skin.add("menuBtn", btnStyle);

        stage = new Stage(viewport, game.getBatch());

        root = new Table();
        root.setFillParent(true);
        root.top();
        stage.addActor(root);

        stage.setDebugAll(DEBUG_UI);
        if (DEBUG_UI) root.debugAll();

        titleLabel = new Label("", skin, "title");
        titleLabel.setAlignment(Align.center);
        titleLabel.setFontScale(1.2f);

        statusLabel = new Label("", skin, "title");
        statusLabel.setAlignment(Align.center);
        statusLabel.setFontScale(1.5f);

        errorLabel = new Label("", skin, "normal");
        errorLabel.setAlignment(Align.center);

        instructionsLabel = new Label("", skin, "normal");
        instructionsLabel.setAlignment(Align.center);
        instructionsLabel.setFontScale(0.8f);

        autoArrangeBtn = new TextButton("", skin, "btn");
        startBattleBtn = new TextButton("", skin, "btn");
        backBtn = new TextButton("", skin, "btn");

        // Button label scales (optional, keeps readable like main menu)
        autoArrangeBtn.getLabel().setFontScale(1.15f);
        startBattleBtn.getLabel().setFontScale(1.15f);
        backBtn.getLabel().setFontScale(1.15f);

        attachScaledClick(autoArrangeBtn, this::autoArrangeShips);
        attachScaledClick(startBattleBtn, this::onStartBattlePressed);
        attachScaledClick(backBtn, this::goBackToMenu);

        fieldSlot = new FieldSlot();
        fieldSlot.setTouchable(Touchable.disabled);
        fieldSlot.setSize(fieldWidth, fieldHeight);

        // Layout
        root.add(titleLabel).padTop(100).expandX().fillX().height(100).row();
        root.add().expandY().fillY().row();

        Table bottom = new Table();
        bottom.bottom();
        bottom.defaults().expandX().fillX();

        bottom.add(statusLabel).height(30).padBottom(2).row();
        bottom.add(errorLabel).height(22).padBottom(6).row();

        // NEW: opponent readiness (blank for single player)
        opponentReadyLabel = new Label("", skin, "normal");
        opponentReadyLabel.setAlignment(Align.center);
        opponentReadyLabel.setFontScale(0.95f);
        bottom.add(opponentReadyLabel).height(22).center().padBottom(6).row();
        bottom.add(fieldSlot).size(fieldWidth, fieldHeight).center().padBottom(10).row();

        bottom.add(instructionsLabel).height(26).center().padBottom(10).row();

        Table buttons = new Table();
        float bw = Math.min(380f, MainGame.VIRTUAL_WIDTH * 0.92f);
        float bh = 70f;

        buttons.add(autoArrangeBtn).size(bw, bh).row();
        buttons.add().height(12).row();
        buttons.add(startBattleBtn).size(bw, bh).row();
        buttons.add().height(12).row();
        buttons.add(backBtn).size(bw, bh).row();

        bottom.add(buttons).center().padBottom(20).row();

        root.add(bottom).expandX().fillX().padLeft(20).padRight(20).bottom().row();

        layoutDirty = true;

        updateLocalizedTexts();
    }

    private void updateLayoutPositionsIfNeeded() {
        if (!layoutDirty) return;

        root.invalidateHierarchy();
        root.validate();

        tmp2.set(0, 0);
        fieldSlot.localToStageCoordinates(tmp2);
        fieldStartX = Math.round(tmp2.x);
        fieldStartY = Math.round(tmp2.y);

        layoutDirty = false;
    }

    private void attachScaledClick(TextButton btn, Runnable action) {
        btn.setTransform(true);
        btn.setOrigin(Align.center);

        final float normal = 1.0f;
        final float pressed = 0.96f;
        final float dur = 0.08f;

        btn.addListener(new ClickListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                boolean ok = super.touchDown(event, x, y, pointer, button);
                if (ok) {
                    btn.clearActions();
                    btn.addAction(Actions.scaleTo(pressed, pressed, dur, Interpolation.pow2Out));
                }
                return ok;
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                super.touchUp(event, x, y, pointer, button);
                btn.clearActions();
                btn.addAction(Actions.scaleTo(normal, normal, dur, Interpolation.pow2Out));
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                super.exit(event, x, y, pointer, toActor);
                btn.clearActions();
                btn.addAction(Actions.scaleTo(normal, normal, dur, Interpolation.pow2Out));
            }

            @Override
            public void clicked(InputEvent event, float x, float y) {
                SoundManager.playButtonClick();
                action.run();
            }
        });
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

        updateInstructionsText();
    }

    // =========================
    // Input (stage handles buttons; we handle only ships/field)
    // =========================
    private InputProcessor createPlacementInputProcessor() {
        return new InputProcessor() {

            private int grabbedCellIndex = 0;

            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (pointer > 0 || isDragging) return false;

                touchPos.set(screenX, screenY, 0);
                viewport.unproject(touchPos);

                if (!isInsideField(touchPos.x, touchPos.y)) return false;

                dragStartWorldPos.set(touchPos);
                touchDownTime = System.currentTimeMillis();

                Ship ship = getShipAtCell(touchPos.x, touchPos.y);
                if (ship != null) {
                    selectedShip = ship;
                    isDragging = true;

                    originalShipX = ship.x;
                    originalShipY = ship.y;
                    originalShipOrientation = ship.orientation_horizontal;

                    if (ship.orientation_horizontal) {
                        int grabbedCol = (int) ((touchPos.x - (fieldStartX + ship.y * cellSize)) / cellSize);
                        grabbedCellIndex = Math.max(0, Math.min(ship.size - 1, grabbedCol));
                    } else {
                        int grabbedRow = (int) ((touchPos.y - (fieldStartY + (9 - (ship.x + ship.size - 1)) * cellSize)) / cellSize);
                        grabbedCellIndex = Math.max(0, Math.min(ship.size - 1, grabbedRow));
                    }

                    float grabbedCellWorldX = fieldStartX + (ship.y + (ship.orientation_horizontal ? grabbedCellIndex : 0)) * cellSize;
                    float grabbedCellWorldY = fieldStartY + (9 - (ship.x + (ship.orientation_horizontal ? 0 : grabbedCellIndex))) * cellSize;

                    dragOffsetX = touchPos.x - grabbedCellWorldX;
                    dragOffsetY = touchPos.y - grabbedCellWorldY;

                    previewX = ship.x;
                    previewY = ship.y;
                    previewValid = true;

                    updateInstructionsText();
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
                cancelDrag();
                return false;
            }
        };
    }

    private boolean isInsideField(float worldX, float worldY) {
        return !(worldX < fieldStartX || worldX > fieldStartX + fieldWidth
            || worldY < fieldStartY || worldY > fieldStartY + fieldHeight);
    }

    // фабрика экрана боя (мультиплеер переопределяет)
    protected Screen createBattleScreen() {
        return new BattleScreen(game);
    }

    private Ship getShipAtCell(float worldX, float worldY) {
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
                if (worldX >= cellWorldX - pad && worldX <= cellWorldX + cellSize + pad
                    && worldY >= cellWorldY - pad && worldY <= cellWorldY + cellSize + pad) {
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

        boolean isClick = (touchDuration < CLICK_THRESHOLD_MS && dragDistance < DRAG_DISTANCE_THRESHOLD);

        if (isClick) {
            rotateShipSmart(selectedShip);
        } else {
            if (previewValid && previewX >= 0 && previewY >= 0) {
                selectedShip.x = (byte) previewX;
                selectedShip.y = (byte) previewY;
                updateFieldFromShips(); // ← Здесь помечается fieldDirty
                statusMessage = I18n.t("placement.status.ship_moved");
            } else {
                selectedShip.x = (byte) originalShipX;
                selectedShip.y = (byte) originalShipY;
                selectedShip.orientation_horizontal = originalShipOrientation;
                updateFieldFromShips(); // ← Здесь помечается fieldDirty
                statusMessage = I18n.t("placement.status.cannot_place");
            }
        }

        selectedShip = null;
        isDragging = false;
        previewX = -1;
        previewY = -1;

        updateInstructionsText();
    }

    private void cancelDrag() {
        if (selectedShip != null) {
            selectedShip.x = (byte) originalShipX;
            selectedShip.y = (byte) originalShipY;
            selectedShip.orientation_horizontal = originalShipOrientation;
            updateFieldFromShips(); // ← Здесь помечается fieldDirty
        }
        selectedShip = null;
        isDragging = false;
        previewX = -1;
        previewY = -1;

        updateInstructionsText();
    }

    private void updateDragPreview(Vector3 worldTouch, int grabbedCellIndex) {
        if (selectedShip == null) return;

        float grabbedCellWorldX = worldTouch.x - dragOffsetX;
        float grabbedCellWorldY = worldTouch.y - dragOffsetY;

        int grabbedCol = (int) ((grabbedCellWorldX - fieldStartX) / cellSize);
        int grabbedRow = 9 - (int) ((grabbedCellWorldY - fieldStartY) / cellSize);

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

        previewValid = canPlaceShipStrict(selectedShip, previewX, previewY, selectedShip.orientation_horizontal);
        // НЕ вызываем markFieldDirty() здесь!
    }

    private void rotateShipSmart(Ship ship) {
        if (ship == null || ship.size <= 1) return;

        boolean oldOrient = ship.orientation_horizontal;
        int oldX = ship.x;
        int oldY = ship.y;

        boolean newOrient = !oldOrient;

        if (canPlaceShipStrict(ship, oldX, oldY, newOrient)) {
            ship.orientation_horizontal = newOrient;
            updateFieldFromShips(); // ← Здесь помечается fieldDirty
            statusMessage = I18n.t("placement.status.ship_rotated");
            return;
        }

        ArrayList<int[]> candidates = new ArrayList<>();
        int maxOffset = ship.size + 2;

        for (int dx = -maxOffset; dx <= maxOffset; dx++) {
            for (int dy = -maxOffset; dy <= maxOffset; dy++) {
                int nx = oldX + dx;
                int ny = oldY + dy;

                if (!isInBounds(ship, nx, ny, newOrient)) continue;
                if (canPlaceShipStrict(ship, nx, ny, newOrient)) {
                    candidates.add(new int[]{nx, ny});
                }
            }
        }

        if (!candidates.isEmpty()) {
            candidates.sort(Comparator.comparingInt(a -> Math.abs(a[0] - oldX) + Math.abs(a[1] - oldY)));
            int[] best = candidates.get(0);

            ship.orientation_horizontal = newOrient;
            ship.x = (byte) best[0];
            ship.y = (byte) best[1];

            updateFieldFromShips(); // ← Здесь помечается fieldDirty
            statusMessage = I18n.t("placement.status.ship_rotated");
            return;
        }

        ship.orientation_horizontal = oldOrient;
        ship.x = (byte) oldX;
        ship.y = (byte) oldY;
        updateFieldFromShips(); // ← Здесь помечается fieldDirty
        statusMessage = I18n.t("placement.status.cannot_rotate_blocked");
    }

    private void startBattle() {
        checkPlacementValidity();

        if (!validPlacement) {
            statusMessage = String.format(I18n.t("placement.error.invalid_placement"), placementError);
            return;
        }
        if (!allShipsPlaced) {
            statusMessage = I18n.t("placement.error.place_all_first");
            return;
        }

        saveCurrentPlacement();

        // ВАЖНО: мультиплеер запускает свой экран через override createBattleScreen()
        game.setScreenWithTransition(createBattleScreen());
    }

    private void goBackToMenu() {
        saveCurrentPlacement();
        game.setScreenWithTransition(new MainMenuScreen(game));
    }

    // =========================
    // FBO Methods
    // =========================
    private void ensureFieldFbo() {
        int pad = FBO_PADDING;
        int w = fieldWidth + pad * 2;
        int h = fieldHeight + pad * 2;

        if (w <= 0 || h <= 0) return;

        // СОЗДАНИЕ FBO: только если его нет или изменились размеры
        if (fieldFbo == null || fboW != w || fboH != h) {
            if (fieldFbo != null) fieldFbo.dispose();
            fieldFbo = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
            fboW = w;
            fboH = h;
            fieldRegion = new TextureRegion(fieldFbo.getColorBufferTexture());
            fieldRegion.flip(false, true);
            fboDirty = true;
            fieldSignature = Long.MIN_VALUE;
            System.out.println("FBO created: " + w + "x" + h);
        }
    }

    /**
     * Вычисляем сигнатуру ТОЛЬКО для статического поля (без учета перетаскиваемого корабля)
     */
    private long computeStaticFieldSignature() {
        long hash = 1469598103934665603L;

        for (Ship ship : placedShips) {
            // Пропускаем перетаскиваемый корабль при вычислении сигнатуры статического поля
            if (isDragging && ship == selectedShip) continue;

            hash ^= (ship.x & 0xFF);
            hash *= 1099511628211L;
            hash ^= (ship.y & 0xFF);
            hash *= 1099511628211L;
            hash ^= (ship.size & 0xFF);
            hash *= 1099511628211L;
            hash ^= (ship.orientation_horizontal ? 1 : 0);
            hash *= 1099511628211L;
        }

        return hash;
    }

    private void renderFieldToFbo() {
        if (fieldFbo == null) return;

        int pad = FBO_PADDING;

       // iFBO++;
        //System.out.println("FBO: " + iFBO);
        fieldFbo.begin();
        Gdx.gl.glClearColor(0f, 0f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        fboProjection.setToOrtho2D(0, 0, fboW, fboH);
        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(fboProjection);

        batch.begin();

        // Фон вокруг поля
        batch.setColor(FIELD_BG_COLOR);
        batch.draw(openFreeTexture, 0, 0, fboW, fboH);

        // Клетки поля
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                int x = pad + col * cellSize;
                int y = pad + (9 - row) * cellSize;

                // Фон клетки
                batch.setColor(0.05f, 0.05f, 0.15f, 1);
                batch.draw(openFreeTexture, x, y, cellSize, cellSize);

                int padding = cellSize / 15;
                int innerSize = cellSize - padding * 2;

                batch.setColor(0.9f, 0.9f, 0.95f, 1);
                batch.draw(openFreeTexture, x + padding, y + padding, innerSize, innerSize);

                batch.setColor(0.7f, 0.8f, 0.95f, 0.3f);
                batch.draw(openFreeTexture, x + padding, y + padding, innerSize, innerSize);
            }
        }

        // Рисуем ВСЕ корабли (включая перетаскиваемый, но в его исходной позиции)
        for (Ship ship : placedShips) {
            drawShipToFbo(batch, ship, pad, 0.3f, 0.6f, 0.3f, 0.90f);
        }

        batch.setColor(Color.WHITE);
        batch.end();

        fieldFbo.end();

        // Восстанавливаем проекцию для основного рендера
        viewport.apply();
        game.getCamera().update();
        batch.setProjectionMatrix(game.getCamera().combined);

        fboDirty = false;
        System.out.println("FBO re-rendered");
    }

    // Вспомогательный метод для отрисовки корабля в FBO
    private void drawShipToFbo(SpriteBatch batch, Ship ship, int pad, float r, float g, float b, float a) {
        int baseX = pad + ship.y * cellSize;
        int baseY = pad + (9 - ship.x) * cellSize;

        batch.setColor(r, g, b, a);

        for (int i = 0; i < ship.size; i++) {
            int cellX, cellY;
            if (ship.orientation_horizontal) {
                cellX = baseX + i * cellSize;
                cellY = baseY;
            } else {
                cellX = baseX;
                cellY = baseY - i * cellSize;
            }

            int padding = cellSize / 15;
            int innerSize = cellSize - padding * 2;

            batch.draw(shipCellTexture, cellX + padding, cellY + padding, innerSize, innerSize);
        }
    }

    private void markFieldDirty() {
        fboDirty = true;
        System.out.println("Field marked dirty");
    }

    // =========================
    // Screen lifecycle
    // =========================
    @Override
    public void show() {
        SoundManager.playBackgroundMusic();
        buildUi();

        InputMultiplexer mux = new InputMultiplexer(stage, createPlacementInputProcessor());
        Gdx.input.setInputProcessor(mux);

        layoutDirty = true;

        // refresh UI texts once on show
        updateLocalizedTexts();
        lastLang = I18n.lang();

        markFieldDirty(); // При показе экрана поле точно нужно перерисовать
    }

    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.1f, 0.1f, 0.2f, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();

        // only if language changed while on this screen
        String lang = I18n.lang();
        if (lastLang == null || !lastLang.equals(lang)) {
            lastLang = lang;
            updateLocalizedTexts();
        }

        updateLayoutPositionsIfNeeded();
        updateUiText();

        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);
        batch.setColor(Color.WHITE);
        batch.setShader(null);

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
        int pad = FBO_PADDING;
        ensureFieldFbo(); // Проверяем/создаем FBO если нужно

        // Вычисляем сигнатуру ТОЛЬКО для статических кораблей
        long currentSig = computeStaticFieldSignature();

        // Перерисовываем FBO только если изменилось статическое поле
        if (fboDirty || currentSig != fieldSignature) {
            renderFieldToFbo();
            fieldSignature = currentSig;
            fboDirty = false;
        }

        SpriteBatch batch = game.getBatch();
        batch.setProjectionMatrix(game.getCamera().combined);

        batch.begin();

        // Рисуем кэшированное поле из FBO
        if (fieldRegion != null) {
            batch.setColor(Color.WHITE);
            batch.draw(fieldRegion, fieldStartX - pad, fieldStartY - pad, fboW, fboH);
        }

        // Если есть перетаскиваемый корабль, рисуем его поверх FBO
        if (isDragging && selectedShip != null) {
            // Рисуем "призрак" на превью позиции
            if (previewX >= 0 && previewY >= 0) {
                if (previewValid) {
                    drawShipAtPosition(batch, selectedShip, previewX, previewY, 0.2f, 0.9f, 0.2f, 0.85f);
                } else {
                    drawShipAtPosition(batch, selectedShip, previewX, previewY, 0.95f, 0.2f, 0.2f, 0.85f);
                }
            }

            // Затемняем исходную позицию корабля (чтобы показать что он убирается)
            if (originalShipX >= 0 && originalShipY >= 0) {
                // Рисуем полупрозрачную маску поверх исходной позиции
                batch.setColor(1f, 1f, 1f, 0.3f);
                for (int i = 0; i < selectedShip.size; i++) {
                    int cellX, cellY;
                    if (selectedShip.orientation_horizontal) {
                        cellX = fieldStartX + (originalShipY + i) * cellSize;
                        cellY = fieldStartY + (9 - originalShipX) * cellSize;
                    } else {
                        cellX = fieldStartX + originalShipY * cellSize;
                        cellY = fieldStartY + (9 - (originalShipX + i)) * cellSize;
                    }
                    int padding = cellSize / 15;
                    int innerSize = cellSize - padding * 2;
                    batch.draw(openFreeTexture, cellX + padding, cellY + padding, innerSize, innerSize);
                }
            }
        }

        batch.setColor(Color.WHITE);
        batch.end();

        // Рисуем сетку поверх всего (она не кэшируется в FBO)
        drawGridOnly();
    }

    private void drawGridOnly() {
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

    private void drawShipAtPosition(SpriteBatch batch, Ship ship, int gx, int gy, float r, float g, float b, float a) {
        int baseX = fieldStartX + gy * cellSize;
        int baseY = fieldStartY + (9 - gx) * cellSize;

        batch.setColor(r, g, b, a);

        for (int i = 0; i < ship.size; i++) {
            int cellX, cellY;
            if (ship.orientation_horizontal) {
                cellX = baseX + i * cellSize;
                cellY = baseY;
            } else {
                cellX = baseX;
                cellY = baseY - i * cellSize;
            }

            int padding = cellSize / 15;
            int innerSize = cellSize - padding * 2;
            batch.draw(shipCellTexture, cellX + padding, cellY + padding, innerSize, innerSize);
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
            float lx = fieldStartX + col * cellSize + (cellSize - layout.width) / 2f;
            font.draw(batch, letter, lx, fieldStartY + fieldHeight + 25);
        }

        for (int row = 0; row < 10; row++) {
            String number = String.valueOf(row + 1);
            layout.setText(font, number);
            float nx = fieldStartX - 30;
            float ny = fieldStartY + (9 - row) * cellSize + (cellSize + layout.height) / 2f;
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

        // При изменении размера нужно пересоздать FBO
        if (fieldFbo != null) {
            fieldFbo.dispose();
            fieldFbo = null;
            fboW = -1;
            fboH = -1;
            fboDirty = true;
            System.out.println("FBO disposed due to resize");
        }
    }

    @Override public void pause() {}
    @Override public void resume() {}

    @Override
    public void hide() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void dispose() {
        if (fieldFbo != null) {
            fieldFbo.dispose();
            fieldFbo = null;
            System.out.println("FBO disposed");
        }
        if (stage != null) { stage.dispose(); stage = null; }

        // IMPORTANT: Skin will dispose uiWhiteTexture because we added it into skin.
        if (skin != null) { skin.dispose(); skin = null; }
        uiWhiteTexture = null;

        if (shapeRenderer != null) { shapeRenderer.dispose(); shapeRenderer = null; }
    }

    private static class FieldSlot extends Actor { }

    // =========================
    // Multiplayer extension points
    // =========================

    /** Called by START BATTLE button. Multiplayer screen overrides this to send placement instead of instantly starting battle. */
    protected void onStartBattlePressed() {
        startBattle();
    }

    /** Set opponent readiness line (multiplayer only). */
    protected void setOpponentLine(String text) {
        if (opponentReadyLabel != null) opponentReadyLabel.setText(text == null ? "" : text);
    }

    /** Get START BATTLE button (multiplayer may disable it). */
    protected TextButton getStartBattleButton() {
        return startBattleBtn;
    }

    /**
     * Validate current placement, set statusMessage if invalid, and save current placement into ShipPlacementScreen.lastPlacement.
     * Returns true if placement is ready to be sent to server.
     */
    protected boolean validateAndSavePlacementForNetwork() {
        checkPlacementValidity();

        if (!validPlacement) {
            statusMessage = String.format(I18n.t("placement.error.invalid_placement"), placementError);
            if (statusLabel != null) statusLabel.setText(statusMessage);
            return false;
        }
        if (!allShipsPlaced) {
            statusMessage = I18n.t("placement.error.place_all_first");
            if (statusLabel != null) statusLabel.setText(statusMessage);
            return false;
        }

        saveCurrentPlacement();
        return true;
    }

    // =========================
    // Multiplayer helpers (used by MultiplayerShipPlacementScreen)
    // =========================
    public void mpForceAutoArrange() { autoArrangeShips(); }
    public void mpForceStartBattle() { startBattle(); }
    public boolean mpIsAllShipsPlaced() { return allShipsPlaced; }
    public boolean mpIsPlacementValid() { return validPlacement; }
}
