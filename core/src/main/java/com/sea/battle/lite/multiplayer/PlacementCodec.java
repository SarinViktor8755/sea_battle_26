package com.sea.battle.lite.multiplayer;

import com.badlogic.gdx.utils.Base64Coder;
import com.sea.battle.lite.playing_field.Ship;

import java.util.ArrayList;
import java.util.Comparator;

public final class PlacementCodec {

    private PlacementCodec() {}

    /**
     * Сервер ждёт 30 bytes:
     * 10 записей по 3 байта:
     *  b0: (len in 0..2 bits) | (ori<<3), ori: 0=H,1=V
     *  b1: x (колонка 0..9)
     *  b2: y (строка  0..9)
     *
     * В вашем клиенте Ship: ship.x = row, ship.y = col
     * Поэтому:
     *  x(col) = ship.y
     *  y(row) = ship.x
     *  ori    = ship.orientation_horizontal ? 0 : 1
     */
    public static String encodeToBase64(ArrayList<Ship> ships) {
        if (ships == null || ships.size() != 10) {
            throw new IllegalArgumentException("Need exactly 10 ships");
        }

        // Стабильный порядок — чтобы проще отлаживать (не обязателен)
        ships.sort(Comparator.comparingInt((Ship s) -> s.size).reversed()
            .thenComparingInt(s -> s.x)
            .thenComparingInt(s -> s.y));

        byte[] buf = new byte[30];
        int idx = 0;

        for (Ship s : ships) {
            int len = s.size; // 1..4
            int ori = s.orientation_horizontal ? 0 : 1;

            int colX = s.y;
            int rowY = s.x;

            int b0 = (len & 0x07) | ((ori & 0x01) << 3);
            buf[idx++] = (byte) b0;
            buf[idx++] = (byte) (colX & 0xFF);
            buf[idx++] = (byte) (rowY & 0xFF);
        }

        return new String(Base64Coder.encode(buf));
    }
}
