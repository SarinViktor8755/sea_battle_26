package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.Screen;
import com.sea.battle.lite.MainGame;
import com.sea.battle.lite.ship_placement.ShipPlacementScreen;


public class MultiplayerShipPlacementScreen extends ShipPlacementScreen {

    private final String matchId;
    private final String opponentName;
    private final int placeSeconds;

    public MultiplayerShipPlacementScreen(MainGame game, String matchId, String opponentName, int placeSeconds) {
        super(game, true);
        this.matchId = (matchId == null) ? "" : matchId;
        this.opponentName = (opponentName == null) ? "" : opponentName;
        this.placeSeconds = Math.max(0, placeSeconds);
    }

    public MultiplayerShipPlacementScreen(MainGame game, String opponentName) {
        this(game, "", opponentName, 60);
    }


    @Override
    protected Screen createBattleScreen() {
        return new MultiplayerShipBattleScreen(getGame(), matchId, true);
    }
}
