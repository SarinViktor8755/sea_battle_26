package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;
import com.sea.battle.lite.service.I18n;
import com.sea.battle.lite.service.NetworkManager;

/**
 * Placement screen for multiplayer room.
 * - Player places ships and presses "START BATTLE".
 * - Client sends PLACEMENT|<base64> to server and waits.
 * - Screen shows readiness indicator: "<OppName>: READY/not ready".
 * - When server sends match start (202), open MultiplayerShipBattleScreen.
 */
public class MultiplayerShipPlacementScreen extends ShipPlacementScreen {

    private final String matchId;
    private final String initialOpponentName;
    private final int placeSeconds;

    private volatile boolean youReady = false;
    private volatile boolean oppReady = false;
    private volatile boolean started = false;

    private volatile String currentOpponentName = "";

    public MultiplayerShipPlacementScreen(MainGame game, String matchId, String opponentName, int placeSeconds) {
        super(game, true);
        this.matchId = (matchId == null) ? "" : matchId;
        this.initialOpponentName = (opponentName == null) ? "" : opponentName;
        this.placeSeconds = Math.max(0, placeSeconds);
        this.currentOpponentName = this.initialOpponentName;
    }

    public MultiplayerShipPlacementScreen(MainGame game, String opponentName) {
        this(game, "", opponentName, 60);
    }

    private static boolean containsCyrillic(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0400' && c <= '\u04FF') return true;
        }
        return false;
    }

    private String readyText(boolean ready) {
        // Use current localization heuristically
        String probe = I18n.t("battle.turn.you");
        boolean ru = containsCyrillic(probe);
        if (ru) return ready ? "ГОТОВ" : "не готов";
        return ready ? "READY" : "not ready";
    }

    private void refreshIndicator() {
        String name = currentOpponentName;
        if (name == null || name.trim().isEmpty()) {
            name = NetworkManager.getOpponentName();
        }
        if (name == null || name.trim().isEmpty()) name = containsCyrillic(I18n.t("battle.turn.you")) ? "Соперник" : "Opponent";

        // We show only opponent readiness as requested
        setOpponentLine(name + ": " + readyText(oppReady));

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

        currentOpponentName = initialOpponentName;
        refreshIndicator();

        // Receive ready-status updates (201)
        NetworkManager.setOnPlacementStatus((yr, or, oppName) -> {
            youReady = yr;
            oppReady = or;
            if (oppName != null && !oppName.trim().isEmpty()) {
                currentOpponentName = oppName.trim();
            }
            Gdx.app.postRunnable(this::refreshIndicator);
        });

        // Start match (202)
        NetworkManager.setOnMatchStart((yourTurn, oppName) -> {
            if (started) return;
            started = true;

            if (oppName != null && !oppName.trim().isEmpty()) {
                currentOpponentName = oppName.trim();
            }

            final String name = (currentOpponentName != null) ? currentOpponentName : initialOpponentName;

            Gdx.app.postRunnable(() ->
                getGame().setScreenWithTransition(new MultiplayerShipBattleScreen(getGame(), name, yourTurn))
            );
        });

        // Opponent/server disconnected
        NetworkManager.setOnDisconnected(reason ->
            Gdx.app.postRunnable(() -> getGame().setScreenWithTransition(new MultiplayerScreen(getGame())))
        );
    }

    @Override
    public void hide() {
        super.hide();
        NetworkManager.setOnPlacementStatus(null);
        NetworkManager.setOnMatchStart(null);
        NetworkManager.setOnDisconnected(null);
    }

    @Override
    protected void onStartBattlePressed() {
        if (!validateAndSavePlacementForNetwork()) return;

        String placementB64;
        try {
            placementB64 = PlacementCodec.encodeToBase64(ShipPlacementScreen.getLastPlacement());
        } catch (Throwable t) {
            boolean ru = containsCyrillic(I18n.t("battle.turn.you"));
            setOpponentLine(ru ? "Ошибка: не удалось кодировать расстановку" : "Error: cannot encode placement");
            return;
        }

        NetworkManager.sendPlacement(placementB64);
        youReady = true;
        refreshIndicator();
    }

    @Override
    protected Screen createBattleScreen() {
        return new MultiplayerShipBattleScreen(getGame(), initialOpponentName, true);
    }
}
