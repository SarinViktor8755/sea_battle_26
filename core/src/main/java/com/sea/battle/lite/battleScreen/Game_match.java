package com.sea.battle.lite.battleScreen;

import com.sea.battle.lite.playing_field.Field;
import com.sea.battle.lite.playing_field.particles.MainParticles;

public class Game_match {
    private Field player_playin_field;
    private Field opponent_playing_field;
    private MainParticles mainParticles;

    public Game_match() {
        mainParticles = new MainParticles();
        player_playin_field = new Field();
        opponent_playing_field = new Field();

        // Обычная расстановка для игрока
        player_playin_field.auto_ras();
    }

    // ПУБЛИЧНЫЕ геттеры для доступа из других пакетов
    public Field getPlayerField() {
        return player_playin_field;
    }

    public Field getOpponentField() {
        return opponent_playing_field;
    }

    public MainParticles getMainParticles() {
        return mainParticles;
    }
}
