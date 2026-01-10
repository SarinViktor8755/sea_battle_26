package com.sea.battle.lite.ship_placement;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.service.SimpleButton;

public class PlacementRenderer {
    private final MainGame game;
    private final PlacementManager manager;
    private final FitViewport viewport;

    private BitmapFont font;
    private BitmapFont titleFont;
    private GlyphLayout layout;
    private ShapeRenderer shapeRenderer;
    private Texture cellTexture;
    private Texture shipTexture;

    // Цвета
    private Color buttonColor = new Color(0.2f, 0.2f, 0.4f, 0.9f);
    private Color buttonPressedColor = new Color(0.3f, 0.3f, 0.5f, 0.9f);
    private Color buttonBorderColor = new Color(0.4f, 0.4f, 0.8f, 1);
    private Color selectedShipColor = new Color(1.0f, 0.9f, 0.3f, 0.9f);
    private Color normalShipColor = new Color(0.3f, 0.6f, 0.3f, 0.9f);

    public PlacementRenderer(MainGame game, PlacementManager manager, FitViewport viewport) {
        this.game = game;
        this.manager = manager;
        this.viewport = viewport;
    }

    public void initialize() {
        //System.out.println("PlacementRenderer.initialize()");

        // Шрифты
        font = new BitmapFont();
        font.getData().setScale(1.2f);
        font.setColor(Color.WHITE);

        titleFont = new BitmapFont();
        titleFont.getData().setScale(2.0f);
        titleFont.setColor(Color.CYAN);

        layout = new GlyphLayout();
        shapeRenderer = new ShapeRenderer();

        // Загрузка текстур
        try {
            cellTexture = new Texture(Gdx.files.internal("OPEN_FREE.png"));
            shipTexture = new Texture(Gdx.files.internal("a.png"));

            // Настройка фильтров текстур
            cellTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            shipTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        } catch (Exception e) {
            System.out.println("Error loading textures: " + e.getMessage());
            // Используем дефолтные текстуры если загрузка не удалась
        }

        // Рассчитываем размеры
        calculateSizes();
    }

    private void calculateSizes() {
        int virtualWidth = 480;
        int virtualHeight = 800;

        // Размер поля (квадрат 400x400 в центре)
        int cellSize = 40;
        int fieldWidth = cellSize * 10;
        int fieldHeight = fieldWidth;

        // Центрируем поле
        int fieldStartX = (virtualWidth - fieldWidth) / 2;
        int fieldStartY = virtualHeight - 450; // Смещаем вверх для кнопок внизу

//             System.out.println("Field size: " + fieldWidth + "x" + fieldHeight +
//                ", cell: " + cellSize + ", pos: " + fieldStartX + "," + fieldStartY);
    }

    public void render(SpriteBatch batch) {
        // Заголовок
        titleFont.setColor(Color.CYAN);
        layout.setText(titleFont, "PLACE YOUR SHIPS");
        float titleX = (480 - layout.width) / 2;
        float titleY = 800 - 40;
        titleFont.draw(batch, "PLACE YOUR SHIPS", titleX, titleY);




        // Статус
        font.setColor(manager.isAllShipsPlaced() ? Color.GREEN : Color.YELLOW);
        String status = manager.getStatusMessage();
        layout.setText(font, status);
        float statusX = (480 - layout.width) / 2;
        float statusY = manager.getFieldStartY() + manager.getFieldHeight() + 30;
        font.draw(batch, status, statusX, statusY);

        // Инструкции
        font.setColor(Color.LIGHT_GRAY);
      //  font.getData().setScale(0.9f);
        String instructions = "Drag to move | Double-tap to rotate";
        font.draw(batch, instructions, 20, manager.getFieldStartY() - 10);
       // font.getData().setScale(1.2f);

        // Отрисовка поля
        drawField(batch);

        // Текст кнопок
        drawButtonText(batch);
    }

    private void drawField(SpriteBatch batch) {
        int cellSize = manager.getCellSize();
        int fieldStartX = manager.getFieldStartX();
        int fieldStartY = manager.getFieldStartY();
        int fieldWidth = manager.getFieldWidth();
        int fieldHeight = manager.getFieldHeight();

        // Темный фон поля
        batch.setColor(0.05f, 0.05f, 0.15f, 0.8f);
        if (cellTexture != null) {
            batch.draw(cellTexture, fieldStartX - 5, fieldStartY - 5, fieldWidth + 10, fieldHeight + 10);
        }
        batch.setColor(1, 1, 1, 1);

        // Сетка и клетки
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 10; col++) {
                int x = fieldStartX + col * cellSize;
                int y = fieldStartY + (9 - row) * cellSize;

                // Фон клетки
                batch.setColor(0.9f, 0.9f, 0.95f, 1);
                if (cellTexture != null) {
                    batch.draw(cellTexture, x + 2, y + 2, cellSize - 4, cellSize - 4);
                }
                batch.setColor(1, 1, 1, 1);
            }
        }

        // Отрисовка кораблей
        for (com.sea.battle.lite.playing_field.Ship ship : manager.getPlacedShips()) {
            drawShip(batch, ship, ship == manager.getSelectedShip());
        }

        // Координаты
        font.setColor(Color.LIGHT_GRAY);
        font.getData().setScale(1.0f);

        // Буквы сверху (A-J)
        for (int col = 0; col < 10; col++) {
            String letter = String.valueOf((char)('A' + col));
            layout.setText(font, letter);
            float letterX = fieldStartX + col * cellSize + (cellSize - layout.width) / 2;
            font.draw(batch, letter, letterX, fieldStartY + fieldHeight + 15);
        }

        // Цифры слева (1-10)
        for (int row = 0; row < 10; row++) {
            String number = String.valueOf(row + 1);
            layout.setText(font, number);
            float numberX = fieldStartX - 25;
            float numberY = fieldStartY + (9 - row) * cellSize + (cellSize + layout.height) / 2;
            font.draw(batch, number, numberX, numberY);
        }

        font.getData().setScale(1.2f);
        font.setColor(Color.WHITE);
    }

    private void drawShip(SpriteBatch batch, com.sea.battle.lite.playing_field.Ship ship, boolean selected) {
        if (shipTexture == null) return;

        int cellSize = manager.getCellSize();
        int fieldStartX = manager.getFieldStartX();
        int fieldStartY = manager.getFieldStartY();

        int x = fieldStartX + ship.y * cellSize;
        int y = fieldStartY + (9 - ship.x) * cellSize;

        int shipWidth, shipHeight;

        if (ship.orientation_horizontal) {
            shipWidth = cellSize * ship.size;
            shipHeight = cellSize;
        } else {
            shipWidth = cellSize;
            shipHeight = cellSize * ship.size;
        }

        // Цвет корабля
        if (selected) {
            batch.setColor(selectedShipColor);
        } else {
            batch.setColor(normalShipColor);
        }

        // Рисуем корабль
        for (int i = 0; i < ship.size; i++) {
            int cellX, cellY;

            if (ship.orientation_horizontal) {
                cellX = x + i * cellSize;
                cellY = y;
            } else {
                cellX = x;
                cellY = y - i * cellSize;
            }

            batch.draw(shipTexture, cellX + 3, cellY + 3, cellSize - 6, cellSize - 6);
        }

        batch.setColor(1, 1, 1, 1);
    }

    private void drawButtonText(SpriteBatch batch) {
        font.setColor(Color.WHITE);

        // Кнопка AUTO
        if (manager.getAutoArrangeButton() != null) {
            SimpleButton button = manager.getAutoArrangeButton();
            layout.setText(font, button.text);
            float textX = button.x + (button.width - layout.width) / 2;
            float textY = button.y + (button.height + layout.height) / 2;
            font.draw(batch, button.text, textX, textY);
        }

        // Кнопка START
        if (manager.getStartBattleButton() != null) {
            SimpleButton button = manager.getStartBattleButton();
            layout.setText(font, button.text);
            float textX = button.x + (button.width - layout.width) / 2;
            float textY = button.y + (button.height + layout.height) / 2;
            font.draw(batch, button.text, textX, textY);
        }

        // Кнопка BACK
        if (manager.getBackButton() != null) {
            SimpleButton button = manager.getBackButton();
            layout.setText(font, button.text);
            float textX = button.x + (button.width - layout.width) / 2;
            float textY = button.y + (button.height + layout.height) / 2;
            font.draw(batch, button.text, textX, textY);
        }

        font.setColor(Color.WHITE);
    }

    public void drawButtonBackgrounds() {
        shapeRenderer.setProjectionMatrix(viewport.getCamera().combined);

        // Рисуем фон кнопок
        drawButton(manager.getAutoArrangeButton());
        drawButton(manager.getStartBattleButton());
        drawButton(manager.getBackButton());
    }

    private void drawButton(SimpleButton button) {
        if (button == null) return;

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        if (button.isPressed) {
            shapeRenderer.setColor(buttonPressedColor);
        } else {
            shapeRenderer.setColor(buttonColor);
        }

        shapeRenderer.rect(button.x, button.y, button.width, button.height);
        shapeRenderer.end();

        // Контур кнопки
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(buttonBorderColor);
        shapeRenderer.rect(button.x, button.y, button.width, button.height);
        shapeRenderer.end();
    }

    public void drawGrid() {
        int cellSize = manager.getCellSize();
        int fieldStartX = manager.getFieldStartX();
        int fieldStartY = manager.getFieldStartY();
        int fieldWidth = manager.getFieldWidth();
        int fieldHeight = manager.getFieldHeight();

        shapeRenderer.setProjectionMatrix(viewport.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(0.4f, 0.4f, 0.6f, 1);

        for (int i = 0; i <= 10; i++) {
            // Вертикальные линии
            int x = fieldStartX + i * cellSize;
            shapeRenderer.line(x, fieldStartY, x, fieldStartY + fieldHeight);

            // Горизонтальные линии
            int y = fieldStartY + i * cellSize;
            shapeRenderer.line(fieldStartX, y, fieldStartX + fieldWidth, y);
        }

        shapeRenderer.end();
    }

    public void resize(int width, int height) {
        calculateSizes();
    }

    public void dispose() {
        if (font != null) font.dispose();
        if (titleFont != null) titleFont.dispose();
        if (shapeRenderer != null) shapeRenderer.dispose();
        if (cellTexture != null) cellTexture.dispose();
        if (shipTexture != null) shipTexture.dispose();
    }
}
