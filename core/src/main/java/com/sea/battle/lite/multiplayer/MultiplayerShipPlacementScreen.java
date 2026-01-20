package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.NetworkManager;

/**
 * Placement screen for friend / multiplayer rooms.
 *
 * Key behavior:
 *  - User places ships and presses "START BATTLE".
 *  - We DO NOT open battle screen immediately.
 *  - We send: PLACEMENT|<base64> to server.
 *  - We show readiness indicator: "You READY" and "Opponent READY".
 *  - When server sends 202|<yourTurn>|<oppNameB64>, we open MultiplayerShipBattleScreen.
 */
public class MultiplayerShipPlacementScreen extends ShipPlacementScreen {

    private final String matchId;
    private final String initialOpponentName;
    private final int placeSeconds;

    private volatile boolean youReady = false;
    private volatile boolean oppReady = false;
    private volatile boolean started = false;

    public MultiplayerShipPlacementScreen(MainGame game, String matchId, String opponentName, int placeSeconds) {
        super(game, true);
        this.matchId = (matchId == null) ? "" : matchId;
        this.initialOpponentName = (opponentName == null) ? "" : opponentName;
        this.placeSeconds = Math.max(0, placeSeconds);
    }

    public MultiplayerShipPlacementScreen(MainGame game, String opponentName) {
        this(game, "", opponentName, 60);
    }

    private boolean isRu() {
        String lang = I18n.lang();
        return lang != null && lang.toLowerCase().startsWith("ru");
    }

    private String readyLine(boolean you, boolean opp) {
        if (isRu()) {
            String a = you ? "Вы: ГОТОВЫ" : "Вы: не готовы";
            String b = opp ? "Соперник: ГОТОВ" : "Соперник: не готов";
            return a + "   |   " + b;
        }
        String a = you ? "You: READY" : "You: not ready";
        String b = opp ? "Opponent: READY" : "Opponent: not ready";
        return a + "   |   " + b;
    }

    private void refreshIndicator() {
        setOpponentLine(readyLine(youReady, oppReady));

        // Disable start button once we have sent placement
        if (getStartBattleButton() != null) {
            getStartBattleButton().setDisabled(youReady);
        }
    }

    @Override
    public void show() {
        super.show();

        youReady = false;
        oppReady = false;
        started = false;

        refreshIndicator();

        // Callbacks from NetworkManager are typically invoked on net thread.
        // Always switch to render thread.
        NetworkManager.setOnPlacementStatus((yr, or, oppName) -> {
            youReady = yr;
            oppReady = or;
            Gdx.app.postRunnable(this::refreshIndicator);
        });

        NetworkManager.setOnMatchStart((yourTurn, oppName) -> {
            if (started) return;
            started = true;

            final String name = (oppName != null && !oppName.trim().isEmpty())
                ? oppName.trim()
                : initialOpponentName;

            Gdx.app.postRunnable(() -> {
                // Start battle ONLY when server says so
                getGame().setScreenWithTransition(new MultiplayerShipBattleScreen(getGame(), name, yourTurn));
            });
        });

        NetworkManager.setOnDisconnected(reason ->
            Gdx.app.postRunnable(() -> getGame().setScreenWithTransition(new MultiplayerScreen(getGame())))
        );

        // Optional: if opponent already ready by the time we open this screen,
        // client may receive 201 immediately; we handle it in callback above.
    }

    @Override
    public void hide() {
        super.hide();
        // Avoid callbacks pointing to disposed screen
        NetworkManager.setOnPlacementStatus(null);
        NetworkManager.setOnMatchStart(null);
        NetworkManager.setOnDisconnected(null);
    }

    @Override
    protected void onStartBattlePressed() {
        // Validate and store placement locally (ShipPlacementScreen.lastPlacement)
        if (!validateAndSavePlacementForNetwork()) {
            return;
        }

        // Encode placement as server expects (30 bytes base64)
        String placementB64;
        try {
            placementB64 = PlacementCodec.encodeToBase64(ShipPlacementScreen.getLastPlacement());
        } catch (Throwable t) {
            // If something is wrong with ships list, show readable status via base logic
            // and do not crash.
            // statusMessage field is private in base class, so we just set indicator line as error hint.
            setOpponentLine(isRu() ? "Ошибка: не удалось кодировать расстановку" : "Error: cannot encode placement");
            return;
        }

        // Send to server; from now on we are READY from client perspective
        NetworkManager.sendPlacement(placementB64);
        youReady = true;
        refreshIndicator();
    }

    @Override
    protected Screen createBattleScreen() {
        // Fallback only; real start is by NetworkManager.setOnMatchStart (202)
        return new MultiplayerShipBattleScreen(getGame(), initialOpponentName, true);
    }
}
