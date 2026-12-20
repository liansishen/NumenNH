package com.liansishen.numen.api.client.ui.mc;

import java.lang.reflect.Method;

/**
 * 软桥接 lwjgl3ify 3.x 的 {@code InputEvents.beginTextInput()/endTextInput()}，
 * 让自绘 {@code core/ui} 输入框在 SDL3 后端下正常开启/关闭操作系统 IME 候选框。
 *
 * <p>采用纯反射查找，避免对 lwjgl3ify 产生编译期或单元测试运行期硬依赖。
 */
public final class Lwjgl3ifyIme {

    private static final Method BEGIN_METHOD;
    private static final Method END_METHOD;
    private static final boolean AVAILABLE;

    static {
        Method begin = null;
        Method end = null;
        try {
            Class<?> inputEvents = Class.forName("me.eigenraven.lwjgl3ify.api.InputEvents");
            begin = inputEvents.getMethod("beginTextInput");
            end = inputEvents.getMethod("endTextInput");
        } catch (Throwable ignored) {
            begin = null;
            end = null;
        }
        BEGIN_METHOD = begin;
        END_METHOD = end;
        AVAILABLE = begin != null && end != null;
    }

    private Lwjgl3ifyIme() {}

    public static boolean isAvailable() {
        return AVAILABLE;
    }

    /**
     * 幂等的文本输入会话，防止窗口缩放重调 {@code initGui()} 时重复累加 {@code textInputDepth}。
     */
    public static final class Session {

        private boolean active;

        public boolean begin() {
            if (this.active || !AVAILABLE) {
                return this.active;
            }
            try {
                BEGIN_METHOD.invoke(null);
                this.active = true;
            } catch (Throwable ignored) {
                this.active = false;
            }
            return this.active;
        }

        public void end() {
            if (!this.active) {
                return;
            }
            this.active = false;
            try {
                END_METHOD.invoke(null);
            } catch (Throwable ignored) {}
        }

        public boolean isActive() {
            return this.active;
        }
    }
}
