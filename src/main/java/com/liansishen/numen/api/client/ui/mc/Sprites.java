package com.liansishen.numen.api.client.ui.mc;

import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.compat.client.GuiGraphics;

/**
 * 矢量图标名字常量与快捷绘制入口（1.7.10）。
 */
public final class Sprites {

    private Sprites() {}

    public static final int SIZE = 12;

    public static final String COPY = "copy";
    public static final String REFRESH = "refresh";
    public static final String EDIT = "edit";
    public static final String DELETE = "trash";
    public static final String MIC = "mic";
    public static final String SEND = "up";
    public static final String STOP = "stop";
    public static final String MORE = "more";
    public static final String USER = "person";
    public static final String USERS = "users";
    public static final String USER_PLUS = "user-plus";
    public static final String SETTINGS = "gear";
    public static final String MOON = "moon";
    public static final String SUN = "sun";
    public static final String SEARCH = "search";
    public static final String CPU = "cpu";
    public static final String PLUG = "plug";
    public static final String ROBOT = "robot";
    public static final String BOOK = "book";
    public static final String PERSONA = "person";
    public static final String VOLUME = "wave";
    public static final String BRUSH = "brush";
    public static final String MAP_PIN = "map-pin";
    public static final String BACKPACK = "backpack";
    public static final String MESSAGE = "chat";
    public static final String REPLY = "reply";
    public static final String IMAGE = "image";
    public static final String PIN = "pin";
    public static final String READ = "read";
    public static final String USER_X = "user-x";
    public static final String MENU = "menu";
    public static final String BACK = "left";
    public static final String FLAG = "flag";
    public static final String FOLDER = "folder";
    public static final String FOLDER_PLUS = "folder-plus";
    public static final String CHECK = "check";
    public static final String CANCEL = "x";
    public static final String CHEVRON_UP = "chevron-up";
    public static final String CHEVRON_DOWN = "down";
    public static final int CHEVRON_W = 11;
    public static final int CHEVRON_H = 6;

    public static void drawCentered(GuiGraphics g, String icon, int x, int y, int w, int h, int argb) {
        draw(g, icon, x + (w - SIZE) / 2, y + (h - SIZE) / 2, SIZE, argb);
    }

    public static void draw(GuiGraphics g, String icon, int x, int y, int size, int argb) {
        new McDrawSurface(g, ClientMc.font()).drawIcon(icon, x, y, size, argb);
    }
}
