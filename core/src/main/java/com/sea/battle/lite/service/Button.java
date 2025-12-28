package com.sea.battle.lite.service;


public class Button {
    public float x;
    public float y;
    public float width;
    public float height;
    public String text;

    public Button(float x, float y, float width, float height, String text) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.text = text;
    }

    public boolean contains(float touchX, float touchY) {
        return touchX >= x && touchX <= x + width &&
                touchY >= y && touchY <= y + height;
    }



}
