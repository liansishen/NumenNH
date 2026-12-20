package com.liansishen.numen.api.client.ui.mc;

import net.minecraft.client.gui.GuiScreen;

import com.liansishen.numen.api.client.ui.KeyCodes;

import org.lwjgl.input.Keyboard;

/**
 * LWJGL2（MC 1.7.10）键码到 GLFW（{@link KeyCodes}）键码与修饰键掩码的双向适配。
 */
public final class LwjglKeyMap {

    private LwjglKeyMap() {}

    public static int toGlfw(int lwjglKeyCode) {
        return switch (lwjglKeyCode) {
            case Keyboard.KEY_ESCAPE -> KeyCodes.ESCAPE;
            case Keyboard.KEY_RETURN -> KeyCodes.ENTER;
            case Keyboard.KEY_NUMPADENTER -> KeyCodes.KP_ENTER;
            case Keyboard.KEY_TAB -> KeyCodes.TAB;
            case Keyboard.KEY_BACK -> KeyCodes.BACKSPACE;
            case Keyboard.KEY_DELETE -> KeyCodes.DELETE;
            case Keyboard.KEY_RIGHT -> KeyCodes.RIGHT;
            case Keyboard.KEY_LEFT -> KeyCodes.LEFT;
            case Keyboard.KEY_DOWN -> KeyCodes.DOWN;
            case Keyboard.KEY_UP -> KeyCodes.UP;
            case Keyboard.KEY_HOME -> KeyCodes.HOME;
            case Keyboard.KEY_END -> KeyCodes.END;
            case Keyboard.KEY_SPACE -> 32;
            case Keyboard.KEY_A -> KeyCodes.KEY_A;
            case Keyboard.KEY_B -> 66;
            case Keyboard.KEY_C -> KeyCodes.KEY_C;
            case Keyboard.KEY_D -> 68;
            case Keyboard.KEY_E -> 69;
            case Keyboard.KEY_F -> KeyCodes.KEY_F;
            case Keyboard.KEY_G -> 71;
            case Keyboard.KEY_H -> 72;
            case Keyboard.KEY_I -> 73;
            case Keyboard.KEY_J -> 74;
            case Keyboard.KEY_K -> 75;
            case Keyboard.KEY_L -> 76;
            case Keyboard.KEY_M -> 77;
            case Keyboard.KEY_N -> 78;
            case Keyboard.KEY_O -> 79;
            case Keyboard.KEY_P -> 80;
            case Keyboard.KEY_Q -> 81;
            case Keyboard.KEY_R -> 82;
            case Keyboard.KEY_S -> 83;
            case Keyboard.KEY_T -> 84;
            case Keyboard.KEY_U -> 85;
            case Keyboard.KEY_V -> KeyCodes.KEY_V;
            case Keyboard.KEY_W -> 87;
            case Keyboard.KEY_X -> KeyCodes.KEY_X;
            case Keyboard.KEY_Y -> 89;
            case Keyboard.KEY_Z -> 90;
            case Keyboard.KEY_0 -> 48;
            case Keyboard.KEY_1 -> 49;
            case Keyboard.KEY_2 -> 50;
            case Keyboard.KEY_3 -> 51;
            case Keyboard.KEY_4 -> 52;
            case Keyboard.KEY_5 -> 53;
            case Keyboard.KEY_6 -> 54;
            case Keyboard.KEY_7 -> 55;
            case Keyboard.KEY_8 -> 56;
            case Keyboard.KEY_9 -> 57;
            case Keyboard.KEY_NUMPAD0 -> 320;
            case Keyboard.KEY_NUMPAD1 -> 321;
            case Keyboard.KEY_NUMPAD2 -> 322;
            case Keyboard.KEY_NUMPAD3 -> 323;
            case Keyboard.KEY_NUMPAD4 -> 324;
            case Keyboard.KEY_NUMPAD5 -> 325;
            case Keyboard.KEY_NUMPAD6 -> 326;
            case Keyboard.KEY_NUMPAD7 -> 327;
            case Keyboard.KEY_NUMPAD8 -> 328;
            case Keyboard.KEY_NUMPAD9 -> 329;
            case Keyboard.KEY_PRIOR -> 266; // Page Up
            case Keyboard.KEY_NEXT -> 267;  // Page Down
            case Keyboard.KEY_INSERT -> 260;
            default -> lwjglKeyCode;
        };
    }

    public static int canonicalFromLwjgl(int lwjglKeyCode) {
        return KeyCodes.canonical(toGlfw(lwjglKeyCode));
    }

    public static int currentModifiers() {
        int mods = 0;
        try {
            if (GuiScreen.isShiftKeyDown()) {
                mods |= KeyCodes.MOD_SHIFT;
            }
            if (GuiScreen.isCtrlKeyDown()) {
                mods |= KeyCodes.MOD_CTRL;
            }
            if (Keyboard.isCreated()
                && (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU))) {
                mods |= KeyCodes.MOD_ALT;
            }
        } catch (Throwable ignored) {
        }
        return mods;
    }
}
