package com.sea.battle.lite.battleScreen;

public class Coordinates {
    byte x, y;

    // Обязательный пустой конструктор (по умолчанию)
    public Coordinates() {
    }

    public byte getX() {
        return x;
    }

    public void setX(byte x) {
        this.x = x;
    }

    public void setY(byte y) {
        this.y = y;
    }

    public byte getY() {
        return y;
    }

    public void setXY(byte x, byte y) {
        this.x = x;
        this.y = y;
    }

    // Удобный метод для копирования (опционально, но полезен)
    public Coordinates copy() {
        Coordinates c = new Coordinates();
        c.setXY(this.x, this.y);
        return c;
    }

    @Override
    public String toString() {
        return "Coordinates{" +
                "x=" + x +
                ", y=" + y +
                '}';
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        Coordinates that = (Coordinates) obj;
        return x == that.x && y == that.y;
    }

    @Override
    public int hashCode() {
        return (x << 8) ^ y;
    }
}