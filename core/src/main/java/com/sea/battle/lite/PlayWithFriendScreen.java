
package com.sea.battle.lite;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Base64Coder;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.sea.battle.lite.multiplayer.InvitationPopup;
import com.sea.battle.lite.multiplayer.MultiplayerScreen;
import com.sea.battle.lite.multiplayer.MultiplayerShipPlacementScreen;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.multiplayer.MultiplayerShipBattleScreen;
import com.sea.battle.lite.service.AssetManager;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.RendererPool;
import com.sea.battle.lite.service.SimpleButton;

public class PlayWithFriendScreen implements Screen, InputProcessor {

    private static final int CODE_LEN = 6;

    private static final String PREFS_NAME = "sea_battle_prefs";
    private static final String PREF_LAST_FRIEND_CODE = "pwf_last_friend_code";

    private void loadSavedFriendCode() {
        try {
            Preferences p = Gdx.app.getPreferences(PREFS_NAME);
            String s = p.getString(PREF_LAST_FRIEND_CODE, "");
            if (s == null) s = "";
            // Accept either exact 6 chars (with '_' placeholders) or a shorter pure-digit string
            for (int i = 0; i < CODE_LEN; i++) digits[i] = '\0';

            if (s.length() == CODE_LEN) {
                for (int i = 0; i < CODE_LEN; i++) {
                    char c = s.charAt(i);
                    if (c >= '0' && c <= '9') digits[i] = c;
                }
            } else {
                int n = Math.min(s.length(), CODE_LEN);
                for (int i = 0; i < n; i++) {
                    char c = s.charAt(i);
                    if (c >= '0' && c <= '9') digits[i] = c;
                    else break;
                }
            }

            cursor = 0;
            while (cursor < CODE_LEN && digits[cursor] != '\0') cursor++;
            if (cursor >= CODE_LEN) cursor = CODE_LEN - 1;
        } catch (Throwable ignored) {
        }
    }

    private void saveFriendCode() {
        try {
            Preferences p = Gdx.app.getPreferences(PREFS_NAME);
            StringBuilder sb = new StringBuilder(CODE_LEN);
            for (int i = 0; i < CODE_LEN; i++) {
                char c = digits[i];
                sb.append((c >= '0' && c <= '9') ? c : '_');
            }
            p.putString(PREF_LAST_FRIEND_CODE, sb.toString());
            p.flush();
        } catch (Throwable ignored) {
        }
    }


    // Colors
    private static final Color GREEN = new Color(0.20f, 1.00f, 0.25f, 1f);
    private static final Color RED = new Color(1.00f, 0.25f, 0.25f, 1f);

    private static final Color BOX_BLUE = new Color(0.10f, 0.25f, 0.85f, 0.95f);
    private static final Color BOX_BLUE_ACTIVE = new Color(0.14f, 0.34f, 0.98f, 0.98f);
    private static final Color BOX_BORDER = new Color(0.95f, 0.95f, 0.98f, 0.95f);

    // Scales
    private static final float TITLE_SCALE = 1.20f;
    private static final float LABEL_SCALE = 1.05f;
    private static final float STATUS_OK_SCALE  = 1.00f;
    private static final float STATUS_ERR_SCALE = 1.25f;

    private final MainGame game;
    private final Viewport viewport;

    private final AssetManager assets;
    private final BitmapFont titleFont;
    private final BitmapFont font;
    private final GlyphLayout glyph = new GlyphLayout();

    private ShapeRenderer shapes; // НЕ final, потому что может быть переинициализирован
    private final Vector3 touch = new Vector3();

    private final Texture bgTex;
    private final Texture buttonTex;

    private SimpleButton connectBtn;
    private SimpleButton backBtn;

    private final char[] digits = new char[CODE_LEN];
    private int cursor = 0;

    private String myRoomCode = "";
    private String lastLang = "";

    // NEW: last room we attempted to join (friend room)
    private String lastJoinRoom = "";

    // Status override (error) shown over "connected"
    private String statusOverrideKey = "";   // i18n key: mp.friend.status.*
    private long statusOverrideUntilMs = 0L;

    private boolean hadConnected = false;
    private boolean returningToMp = false;

    // Layout for 6 boxes
    private float boxW = 62f;
    private float boxH = 78f;
    private float boxGap = 14f;
    private float boxStartX;
    private float boxY;

    // Status line above connect button
    private float statusY;

    // Popup modal sync flag
    private boolean popupWasVisible = false;


    // Friend lobby / readiness state (for test server / friend rooms)
    private boolean joinPending = false;       // JOIN sent, waiting for 106/201
    private boolean inFriendRoom = false;      // confirmed in room (106/201)
    private boolean youReadyToFight = false;   // from 201 (your placement sent)
    private boolean opponentReadyToFight = false; // from 201 or 800
    private boolean opponentLeft = false;      // from 802
    private boolean battleStartedHere = false; // received 202 while still on this screen

    private String joinedRoomCode = "";        // room we are in (from 106 or entered code)
    private String currentOpponentName = "";   // decoded opponent name

    // Флаг для отслеживания инициализации
    private boolean initialized = false;

    public PlayWithFriendScreen(MainGame game) {
        this.game = game;
        this.viewport = game.getViewport();

        this.assets = game.getAssetManager();
        this.titleFont = assets.getFont("title");
        this.font = assets.getFont("normal");

        this.bgTex = assets.getTexture(AssetManager.BACKGROUND);
        this.buttonTex = assets.getTexture(AssetManager.MENU_BUTTON_BG);

        for (int i = 0; i < CODE_LEN; i++) digits[i] = '\0';

        buildLayout();
        updateLocalizedTexts();
        lastLang = I18n.lang();

        // Create room (server returns: 104|XXXXXX)
        // NOTE: If connection is not ready yet, command may fail; we'll try again in show().
        MultiplayerScreen.sendCommand("12");

        // shapes init is deferred to show()
    }

    private void ensureShapesInitialized() {
        if (shapes == null) {
            shapes = RendererPool.getShapeRendererSafe();
        }
    }

    private boolean isRu() {
        String lang = I18n.lang();
        return lang != null && lang.toLowerCase().startsWith("ru");
    }

    private static String tOr(String key, String fallback) {
        String v = I18n.t(key);
        if (v == null) return fallback;
        v = v.trim();
        if (v.isEmpty() || v.equals(key)) return fallback;
        return v;
    }

    private void buildLayout() {
        float btnW = Math.min(380f, MainGame.VIRTUAL_WIDTH * 0.86f);
        float btnH = 90f;
        float gap = 18f;
        float bottom = 55f;

        float x = MainGame.VIRTUAL_WIDTH / 2f - btnW / 2f;

        backBtn = new SimpleButton(x, bottom, btnW, btnH, "");
        connectBtn = new SimpleButton(x, bottom + btnH + gap, btnW, btnH, "");

        // Boxes centered
        float total = CODE_LEN * boxW + (CODE_LEN - 1) * boxGap;
        boxStartX = MainGame.VIRTUAL_WIDTH / 2f - total / 2f;

        // Boxes under "Your room" line
        float yRoomLine = MainGame.VIRTUAL_HEIGHT - 210f;

        // хотим boxes сразу под "Ваш номер комнаты"
        float desiredBoxY = yRoomLine - boxH - 90f; // 90f подбери под вкус (отступ вниз)

// но boxes не должны наехать на кнопку CONNECT
        float minBoxY = connectBtn.y + connectBtn.height + 80f;

        boxY = Math.max(minBoxY, desiredBoxY);


        // Status line above connect button
        statusY = connectBtn.y + connectBtn.height + 35f;
    }

    private void updateLocalizedTexts() {
        if (inFriendRoom && !opponentLeft) {
            connectBtn.text = tOr("mp.friend.ready_btn", isRu() ? "ГОТОВ К БОЮ" : "READY TO FIGHT");
        } else {
            connectBtn.text = tOr("mp.friend.connect", isRu() ? "ПОДКЛЮЧИТЬСЯ" : "CONNECT");
        }

        String backText = I18n.t("mp.btn.back_to_mp");
        if (backText == null || backText.trim().isEmpty() || backText.trim().equals("mp.btn.back_to_mp")) {
            backText = I18n.t("common.back_to_menu");
        }
        if (backText == null || backText.trim().isEmpty() || backText.trim().equals("common.back_to_menu")) {
            backText = isRu() ? "НАЗАД" : "BACK";
        }
        backBtn.text = backText;
    }

    /**
     * Ensure InvitationPopup is truly modal:
     * - drawn last (overlay over everything)
     * - input routed to the popup while visible
     * - underlying buttons don't animate/hover while popup is open
     */
    private void syncPopupModal(InvitationPopup popup) {
        boolean vis = popup != null && popup.isVisible();

        // Keep correct InputProcessor every frame (popup may appear asynchronously)
        if (vis) {
            if (Gdx.input.getInputProcessor() != popup) {
                Gdx.input.setInputProcessor(popup);
            }
            // Prevent "hover/press" visuals under the overlay
            if (connectBtn != null) { connectBtn.isPressed = false; connectBtn.isHovered = false; }
            if (backBtn != null) { backBtn.isPressed = false; backBtn.isHovered = false; }
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
        } else {
            // If popup just closed and it didn't restore the processor (or restored to popup), force back to screen
            if (Gdx.input.getInputProcessor() == popup) {
                Gdx.input.setInputProcessor(this);
            }
        }

        popupWasVisible = vis;
    }

    private boolean isPopupVisible() {
        InvitationPopup popup = InvitationPopup.getInstance(game);
        return popup != null && popup.isVisible();
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(this);

        loadSavedFriendCode();

        // If popup already visible — keep it modal
        InvitationPopup popup = InvitationPopup.getInstance(game);
        popupWasVisible = popup != null && popup.isVisible();
        if (popupWasVisible) {
            Gdx.input.setInputProcessor(popup);
        }

        MultiplayerScreen.setSharedStatusMessage("");

        lastLang = I18n.lang();
        updateLocalizedTexts();

        MultiplayerScreen.ConnectionState st = MultiplayerScreen.getSharedConnectionState();
        hadConnected = (st != null && "CONNECTED".equals(st.name()));
        returningToMp = false;

        // Ensure shapes ready
        ensureShapesInitialized();

        // Request (or create) room code only if we still don't have it and connection is ready.
        if (myRoomCode == null || myRoomCode.trim().isEmpty()) {
            MultiplayerScreen.ConnectionState st2 = MultiplayerScreen.getSharedConnectionState();
            if (st2 != null && "CONNECTED".equals(st2.name())) {
                MultiplayerScreen.sendCommand("12");
            }
        }

        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            // Show keyboard only when popup is not visible
            Gdx.input.setOnscreenKeyboardVisible(!popupWasVisible);
        }

        initialized = true;
    }

    @Override
    public void render(float delta) {
        ensureShapesInitialized();

        pollNetwork();
        checkConnectionLostAndReturn();
        if (returningToMp) return;

        if (!I18n.lang().equals(lastLang)) {
            lastLang = I18n.lang();
            updateLocalizedTexts();
        }

        // Update popup first (may change visible state via internal animations)
        InvitationPopup popup = InvitationPopup.getInstance(game);
        if (popup != null) popup.update(delta);

        // Keep popup modal while visible
        syncPopupModal(popup);
        boolean popupVisible = (popup != null && popup.isVisible());

        // Update buttons ONLY when popup is not visible
        if (!popupVisible) {
            connectBtn.update(delta);
            backBtn.update(delta);
        }

        Gdx.gl.glClearColor(0.05f, 0.05f, 0.10f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();
        game.getBatch().setProjectionMatrix(game.getCamera().combined);

        if (shapes != null) {
            shapes.setProjectionMatrix(game.getCamera().combined);
        }

        // ===== Layer 1: background + texts + buttons (under popup) =====
        game.getBatch().begin();

        if (bgTex != null) {
            game.getBatch().draw(bgTex, 0, 0, MainGame.VIRTUAL_WIDTH, MainGame.VIRTUAL_HEIGHT);
        }

        // Your room line
        String yourLabel = tOr("mp.friend.your_room_label", isRu() ? "Ваш номер комнаты:" : "Your room code:");
        String codeToShow = (myRoomCode == null || myRoomCode.trim().isEmpty())
                ? tOr("mp.friend.your_room_wait", "...")
                : myRoomCode.trim();
        String yourLine = yourLabel + " " + codeToShow;
        float yRoomLine = MainGame.VIRTUAL_HEIGHT - 210f;
        drawCenteredFitWidthColored(titleFont, yourLine, yRoomLine, TITLE_SCALE, GREEN, MainGame.VIRTUAL_WIDTH * 0.92f);

        // Label above boxes
        String friendLabel = tOr("mp.friend.friend_room_label",
                isRu() ? "КОД КОМНАТЫ ДРУГА" : "FRIEND ROOM CODE");
        float yFriend = boxY + boxH + 40f;
        drawCenteredFitWidthColored(titleFont, friendLabel, yFriend, LABEL_SCALE, GREEN, MainGame.VIRTUAL_WIDTH * 0.92f);

        // Status above connect button
        StatusLine st = resolveStatusLine();
        if (st.text != null && !st.text.isEmpty()) {
            float scale = st.isError ? STATUS_ERR_SCALE : STATUS_OK_SCALE;
            drawCenteredFitWidthColored(font, st.text, statusY, scale, st.color, MainGame.VIRTUAL_WIDTH * 0.92f);
        }


        // Friend readiness / opponent state (lobby-like feedback for test server)
        if (System.currentTimeMillis() >= statusOverrideUntilMs) {
            if (joinPending || inFriendRoom || opponentLeft) {
                float y1 = statusY + 80f;
                float y2 = statusY + 40f;

                String youTxt = youReadyToFight
                        ? tOr("mp.friend.you_ready", isRu() ? "ГОТОВ К БОЮ" : "READY TO FIGHT")
                        : tOr("mp.friend.you_not_ready", isRu() ? "НЕ ГОТОВ" : "NOT READY");

                drawCenteredFitWidthColored(font, youTxt, y1, STATUS_OK_SCALE,
                        youReadyToFight ? GREEN : Color.LIGHT_GRAY, MainGame.VIRTUAL_WIDTH * 0.92f);

                String oppTxt;
                if (opponentLeft) {
                    oppTxt = tOr("mp.friend.opp_left", isRu() ? "Соперник отключился" : "OPPONENT DISCONNECTED");
                } else if (opponentReadyToFight) {
                    oppTxt = tOr("mp.friend.opp_ready", isRu() ? "Соперник готов" : "OPPONENT READY");
                } else {
                    oppTxt = tOr("mp.friend.opp_preparing", isRu() ? "Соперник готовится" : "OPPONENT PREPARING");
                }

                Color oc = opponentLeft ? RED : (opponentReadyToFight ? GREEN : Color.LIGHT_GRAY);
                drawCenteredFitWidthColored(font, oppTxt, y2, STATUS_OK_SCALE, oc, MainGame.VIRTUAL_WIDTH * 0.92f);
            }
        }
        // Buttons (under popup)
        drawTexturedButton(connectBtn);
        drawTexturedButton(backBtn);
        drawButtonText(connectBtn, 1.35f);
        drawButtonText(backBtn, 1.35f);

        game.getBatch().end();

        // ===== Layer 2: boxes (under popup) =====
        if (shapes != null) {
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            for (int i = 0; i < CODE_LEN; i++) {
                float x = boxStartX + i * (boxW + boxGap);
                shapes.setColor(i == cursor ? BOX_BLUE_ACTIVE : BOX_BLUE);
                shapes.rect(x, boxY, boxW, boxH);
            }
            shapes.end();

            shapes.begin(ShapeRenderer.ShapeType.Line);
            shapes.setColor(BOX_BORDER);
            for (int i = 0; i < CODE_LEN; i++) {
                float x = boxStartX + i * (boxW + boxGap);
                shapes.rect(x, boxY, boxW, boxH);
            }
            shapes.end();
        }

        // ===== Layer 3: digits + popup ALWAYS LAST =====
        game.getBatch().begin();
        drawDigits();

        if (popupVisible) {
            // IMPORTANT: draw popup last so it covers everything (including menu buttons)
            popup.render(game.getBatch());
        }

        game.getBatch().end();
    }

    // -------------------- Status logic --------------------

    private static final class StatusLine {
        final String text;
        final Color color;
        final boolean isError;
        StatusLine(String text, Color color, boolean isError) {
            this.text = text;
            this.color = color;
            this.isError = isError;
        }
    }

    private StatusLine resolveStatusLine() {
        long now = System.currentTimeMillis();

        if (now < statusOverrideUntilMs && statusOverrideKey != null && !statusOverrideKey.isEmpty()) {
            String txt = I18n.t(statusOverrideKey);
            if (txt == null || txt.trim().isEmpty() || txt.equals(statusOverrideKey)) txt = "ERROR";
            return new StatusLine(txt, RED, true);
        }

        MultiplayerScreen.ConnectionState st = MultiplayerScreen.getSharedConnectionState();
        String name = (st == null) ? "" : st.name();
        if ("CONNECTED".equals(name)) {
            return new StatusLine(tOr("mp.friend.status.connected",
                    isRu() ? "Подключено к серверу" : "CONNECTED TO SERVER"), GREEN, false);
        }

        return new StatusLine("", Color.WHITE, false);
    }

    private void showStatusOverride(String key, long ms) {
        statusOverrideKey = key;
        statusOverrideUntilMs = System.currentTimeMillis() + ms;
    }

    private void checkConnectionLostAndReturn() {
        MultiplayerScreen.ConnectionState st = MultiplayerScreen.getSharedConnectionState();
        String name = (st == null) ? "" : st.name();

        if ("CONNECTED".equals(name)) {
            hadConnected = true;
            return;
        }
        if (!hadConnected) return;

        if ("DISCONNECTED".equals(name) || "ERROR".equals(name)) {
            returningToMp = true;
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
            game.setScreenWithTransition(new MultiplayerScreen(game));
        }
    }

    // -------------------- Drawing helpers --------------------

    private void drawCenteredFitWidthColored(BitmapFont f, String text, float y, float baseScale, Color color, float maxWidth) {
        if (text == null) text = "";

        float oldX = f.getData().scaleX;
        float oldY = f.getData().scaleY;
        Color oldColor = new Color(f.getColor());

        f.getData().setScale(baseScale);
        glyph.setText(f, text);

        if (glyph.width > maxWidth && glyph.width > 0.001f) {
            float k = maxWidth / glyph.width;
            f.getData().setScale(baseScale * k);
            glyph.setText(f, text);
        }

        float x = (MainGame.VIRTUAL_WIDTH - glyph.width) / 2f;

        f.setColor(0f, 0f, 0f, 0.70f);
        f.draw(game.getBatch(), glyph, x + 2f, y - 2f);

        f.setColor(color);
        f.draw(game.getBatch(), glyph, x, y);

        f.getData().setScale(oldX, oldY);
        f.setColor(oldColor);
    }

    private void drawDigits() {
        float oldX = titleFont.getData().scaleX;
        float oldY = titleFont.getData().scaleY;
        titleFont.getData().setScale(1.10f);

        for (int i = 0; i < CODE_LEN; i++) {
            char c = digits[i];
            String s = (c == '\0') ? "" : String.valueOf(c);
            glyph.setText(titleFont, s);

            float x = boxStartX + i * (boxW + boxGap) + (boxW - glyph.width) / 2f;
            float y = boxY + (boxH + glyph.height) / 2f;

            titleFont.setColor(0f, 0f, 0f, 0.65f);
            titleFont.draw(game.getBatch(), glyph, x + 2f, y - 2f);
            titleFont.setColor(Color.WHITE);
            titleFont.draw(game.getBatch(), glyph, x, y);
        }

        titleFont.getData().setScale(oldX, oldY);
        titleFont.setColor(Color.WHITE);
    }

    private void drawTexturedButton(SimpleButton b) {
        if (b == null || buttonTex == null) return;

        float x = b.x + b.getOffsetX();
        float y = b.y + b.getOffsetY();
        float w = b.getScaledWidth();
        float h = b.getScaledHeight();

        float alpha = b.isPressed ? 0.80f : (b.isHovered ? 1.00f : 0.95f);
        game.getBatch().setColor(1f, 1f, 1f, alpha);
        game.getBatch().draw(buttonTex, x, y, w, h);
        game.getBatch().setColor(Color.WHITE);
    }

    private void drawButtonText(SimpleButton b, float targetScale) {
        if (b == null) return;
        String text = (b.text == null) ? "" : b.text;

        float oldX = font.getData().scaleX;
        float oldY = font.getData().scaleY;

        float x = b.x + b.getOffsetX();
        float y = b.y + b.getOffsetY();
        float w = b.getScaledWidth();
        float h = b.getScaledHeight();

        float maxW = Math.max(10f, w - 44f);

        font.getData().setScale(targetScale);
        glyph.setText(font, text);
        if (glyph.width > maxW && glyph.width > 0.001f) {
            float k = maxW / glyph.width;
            font.getData().setScale(targetScale * k);
            glyph.setText(font, text);
        }

        float tx = x + (w - glyph.width) / 2f;
        float ty = y + (h + glyph.height) / 2f;

        font.setColor(0f, 0f, 0f, 0.65f);
        font.draw(game.getBatch(), text, tx + 2f, ty - 2f);
        font.setColor(Color.WHITE);
        font.draw(game.getBatch(), text, tx, ty);

        font.getData().setScale(oldX, oldY);
        font.setColor(Color.WHITE);
    }

    // -------------------- Network polling --------------------

    private void pollNetwork() {
        String line = MultiplayerScreen.getSharedStatusMessage();
        if (line == null) return;
        line = line.trim();
        if (line.isEmpty()) return;

        // 104|XXXXXX -> your room code
        if (line.startsWith("104|")) {
            String[] p = line.split("\\|");
            if (p.length >= 2) myRoomCode = p[1].trim();
            MultiplayerScreen.setSharedStatusMessage("");
            return;
        }

        // 900|error_code -> show warning (red)
        if (line.startsWith("900|")) {
            String[] p = line.split("\\|");
            String code = (p.length >= 2) ? p[1].trim().toLowerCase() : "invalid_code";

            if (code.contains("room_offline")) showStatusOverride("mp.friend.status.room_offline", 4000L);
            else if (code.contains("cannot_join_self")) showStatusOverride("mp.friend.status.cannot_join_self", 4000L);
            else if (code.contains("room_full")) showStatusOverride("mp.friend.status.room_full", 4000L);
            else showStatusOverride("mp.friend.status.invalid", 3000L);

            // Reset lobby state on JOIN error
            joinPending = false;
            inFriendRoom = false;
            opponentLeft = false;
            opponentReadyToFight = false;
            youReadyToFight = false;
            battleStartedHere = false;
            updateLocalizedTexts();

            MultiplayerScreen.setSharedStatusMessage("");
            return;
        }

        // 201|yourReady|oppReady|b64OppName  — readiness status (placement)
        if (line.startsWith("201|")) {
            String[] p = line.split("\\|");
            // expected: 201|0|1|QUk=
            if (p.length >= 4) {
                youReadyToFight = safeParseInt(p[1], 0) == 1;
                opponentReadyToFight = safeParseInt(p[2], 0) == 1;
                String oppB64 = p[3].trim();

                try { currentOpponentName = Base64Coder.decodeString(oppB64); }
                catch (Exception ignored) { /* keep previous */ }

                if (currentOpponentName == null) currentOpponentName = "";
                if (joinedRoomCode == null || joinedRoomCode.trim().isEmpty()) {
                    joinedRoomCode = (lastJoinRoom == null) ? "" : lastJoinRoom.trim();
                }

                joinPending = false;
                inFriendRoom = true;
                opponentLeft = false;

                updateLocalizedTexts();

                // Requirement: after successful JOIN, immediately proceed to ship placement screen.
                openPlacementScreen();
                MultiplayerScreen.setSharedStatusMessage("");
                return;
            }
        }

        // 800|b64(oppName) — opponent finished placement (some servers use this)
        if (line.startsWith("800|")) {
            String[] p = line.split("\\|");
            if (p.length >= 2) {
                try { currentOpponentName = Base64Coder.decodeString(p[1].trim()); }
                catch (Exception ignored) {}
                opponentReadyToFight = true;
                joinPending = false;
                inFriendRoom = true;
                opponentLeft = false;
                updateLocalizedTexts();

                // Requirement: after successful JOIN, immediately proceed to ship placement screen.
                openPlacementScreen();
                MultiplayerScreen.setSharedStatusMessage("");
                return;
            }
        }

        // 802|b64(oppName) — opponent disconnected
        if (line.startsWith("802|")) {
            String[] p = line.split("\\|");
            if (p.length >= 2) {
                try { currentOpponentName = Base64Coder.decodeString(p[1].trim()); }
                catch (Exception ignored) {}
            }
            opponentLeft = true;
            opponentReadyToFight = false;
            youReadyToFight = false;
            battleStartedHere = false;
            joinPending = false;
            inFriendRoom = false;

            updateLocalizedTexts();
            MultiplayerScreen.setSharedStatusMessage("");
            return;
        }

        // 202|yourTurn|b64(oppName) — battle started (may arrive while still on this screen)
        if (line.startsWith("202|")) {
            String[] p = line.split("\\|");
            boolean yourTurn = (p.length >= 2) && "1".equals(p[1].trim());
            if (p.length >= 3) {
                try { currentOpponentName = Base64Coder.decodeString(p[2].trim()); }
                catch (Exception ignored) {}
            }

            joinPending = false;
            inFriendRoom = true;
            opponentLeft = false;
            battleStartedHere = true;

            MultiplayerScreen.setSharedStatusMessage("");

            // Start battle ONLY if we have a saved placement; otherwise go to placement screen.
            try {
                if (ShipPlacementScreen.hasSavedPlacement()) {
                    String name = (currentOpponentName == null || currentOpponentName.trim().isEmpty())
                            ? "Opponent"
                            : currentOpponentName.trim();
                    game.setScreenWithTransition(new MultiplayerShipBattleScreen(game, name, yourTurn));
                } else {
                    // No placement yet - open placement screen so user can arrange ships
                    openPlacementScreen();
                }
            } catch (Throwable t) {
                // fallback - safest: go to placement screen
                openPlacementScreen();
            }
            return;
        }

        // 106|b64Name|ROOM -> paired / joined room
        if (line.startsWith("106|")) {
            String[] p = line.split("\\|");
            if (p.length >= 3) {
                String oppNameB64 = p[1].trim();
                String room = p[2].trim();

                try { currentOpponentName = Base64Coder.decodeString(oppNameB64); }
                catch (Exception ignored) { /* keep previous */ }

                joinedRoomCode = room;
                joinPending = false;
                inFriendRoom = true;
                opponentLeft = false;

                updateLocalizedTexts();

                // Requirement: if room exists and pairing succeeded, go directly to placement.
                openPlacementScreen();
                MultiplayerScreen.setSharedStatusMessage("");
                return;
            }
        }

        // Fallback: raw text error tokens
        String low = line.toLowerCase();
        if (low.contains("room_offline")) showStatusOverride("mp.friend.status.room_offline", 4000L);
        else if (low.contains("cannot_join_self")) showStatusOverride("mp.friend.status.cannot_join_self", 4000L);
        else if (low.contains("room_full")) showStatusOverride("mp.friend.status.room_full", 4000L);
        else if (low.contains("invalid") || low.contains("wrong") || low.contains("error"))
            showStatusOverride("mp.friend.status.invalid", 3000L);

        MultiplayerScreen.setSharedStatusMessage("");
    }

    private int safeParseInt(String s, int def) {
        try { return Integer.parseInt(s.trim()); }
        catch (Exception e) { return def; }
    }

    // -------------------- Input helpers --------------------

    private boolean isComplete() {
        for (int i = 0; i < CODE_LEN; i++) if (digits[i] == '\0') return false;
        return true;
    }

    private String getEnteredCode() {
        StringBuilder sb = new StringBuilder(CODE_LEN);
        for (int i = 0; i < CODE_LEN; i++) sb.append(digits[i]);
        return sb.toString();
    }

    private void connectByCode() {
        if (!isComplete()) {
            showStatusOverride("mp.friend.status.invalid", 3000L);
            return;
        }

        String room = getEnteredCode();
        lastJoinRoom = room;
        saveFriendCode();

        // Reset friend lobby state
        joinedRoomCode = room;
        currentOpponentName = "";
        youReadyToFight = false;
        opponentReadyToFight = false;
        opponentLeft = false;
        battleStartedHere = false;

        // We sent JOIN and are waiting for 106/201
        inFriendRoom = false;
        joinPending = true;
        updateLocalizedTexts();

        MultiplayerScreen.sendCommand("JOIN|" + room);

        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(false);
        }
    }

    private void openPlacementScreen() {
        String room = (joinedRoomCode == null) ? "" : joinedRoomCode.trim();
        if (room.isEmpty()) room = (lastJoinRoom == null) ? "" : lastJoinRoom.trim();
        if (room.isEmpty()) room = (myRoomCode == null) ? "" : myRoomCode.trim();

        String opp = (currentOpponentName == null) ? "" : currentOpponentName.trim();
        if (opp.isEmpty()) opp = "Opponent";

        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(false);
        }

        game.setScreenWithTransition(new MultiplayerShipPlacementScreen(game, room, opp, 60));
    }

    private void inputDigit(char d) {
        if (d < '0' || d > '9') return;
        digits[cursor] = d;
        saveFriendCode();

        int i = Math.min(cursor + 1, CODE_LEN - 1);
        while (i < CODE_LEN && digits[i] != '\0') i++;
        cursor = Math.min(i, CODE_LEN - 1);
    }

    private void backspace() {
        if (digits[cursor] == '\0') {
            int i = cursor - 1;
            while (i >= 0 && digits[i] == '\0') i--;
            if (i >= 0) cursor = i;
        }
        digits[cursor] = '\0';
        saveFriendCode();
    }

    private boolean hitBoxes(float x, float y) {
        float totalW = CODE_LEN * boxW + (CODE_LEN - 1) * boxGap;
        return x >= boxStartX && x <= boxStartX + totalW && y >= boxY && y <= boxY + boxH;
    }

    private void setCursorByTouch(float x) {
        int best = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < CODE_LEN; i++) {
            float bx = boxStartX + i * (boxW + boxGap);
            float cx = bx + boxW / 2f;
            float dist = Math.abs(x - cx);
            if (dist < bestDist) { bestDist = dist; best = i; }
        }
        cursor = best;
    }

    // -------------------- InputProcessor --------------------

    @Override
    public boolean keyDown(int keycode) {
        if (isPopupVisible()) return false;

        if (keycode == Input.Keys.BACKSPACE || keycode == Input.Keys.DEL) {
            backspace();
            return true;
        }
        if (keycode == Input.Keys.ENTER) {
            if (inFriendRoom && !opponentLeft) {
                openPlacementScreen();
            } else {
                connectByCode();
            }
            return true;
        }
        if (keycode == Input.Keys.ESCAPE || keycode == Input.Keys.BACK) {
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }
        return false;
    }

    @Override public boolean keyUp(int keycode) { return false; }

    @Override
    public boolean keyTyped(char character) {
        if (isPopupVisible()) return false;

        if (character >= '0' && character <= '9') {
            inputDigit(character);
            return true;
        }
        if (character == '\b') {
            backspace();
            return true;
        }
        return false;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (isPopupVisible()) return false;
        if (pointer > 0) return false;

        touch.set(screenX, screenY, 0);
        viewport.unproject(touch);

        if (connectBtn.contains(touch.x, touch.y)) { connectBtn.isPressed = true; return true; }
        if (backBtn.contains(touch.x, touch.y)) { backBtn.isPressed = true; return true; }

        if (hitBoxes(touch.x, touch.y)) {
            setCursorByTouch(touch.x);
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(true);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        if (isPopupVisible()) return false;
        if (pointer > 0) return false;

        touch.set(screenX, screenY, 0);
        viewport.unproject(touch);

        if (connectBtn.isPressed && connectBtn.contains(touch.x, touch.y)) {
            connectBtn.isPressed = false;

            if (inFriendRoom && !opponentLeft) {
                openPlacementScreen();
            } else {
                connectByCode();
            }
            return true;
        }

        if (backBtn.isPressed && backBtn.contains(touch.x, touch.y)) {
            backBtn.isPressed = false;
            if (Gdx.app.getType() == Application.ApplicationType.Android) {
                Gdx.input.setOnscreenKeyboardVisible(false);
            }
            game.setScreenWithTransition(new MultiplayerScreen(game));
            return true;
        }

        connectBtn.isPressed = false;
        backBtn.isPressed = false;
        return false;
    }

    @Override public boolean touchDragged(int screenX, int screenY, int pointer) { return false; }
    @Override public boolean mouseMoved(int screenX, int screenY) { return false; }
    @Override public boolean scrolled(float amountX, float amountY) { return false; }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        connectBtn.isPressed = false;
        backBtn.isPressed = false;
        return false;
    }

    // -------------------- Screen --------------------

    @Override public void resize(int width, int height) { viewport.update(width, height, true); }
    @Override public void pause() {}
    @Override public void resume() {}

    @Override
    public void hide() {
        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(false);
        }
    }

    @Override
    public void dispose() {
        // НЕ очищаем shapes здесь, очищаем только в RendererPool.dispose()
        shapes = null;
        initialized = false;

        if (Gdx.app.getType() == Application.ApplicationType.Android) {
            Gdx.input.setOnscreenKeyboardVisible(false);
        }
    }
}
