package com.liansishen.numen.api.entity;

/**
 * 同伴此刻该不该在世界里的纯判定函数。
 */
public final class Attendance {

    private Attendance() {}

    public enum Why {
        NONE,
        OWNER,
        SERVER
    }

    public record Outside(Why why, String reason) {

        public static final Outside NONE = new Outside(Why.NONE, "");

        public static Outside byOwner() {
            return new Outside(Why.OWNER, "");
        }

        public static Outside byServer(String reason) {
            return new Outside(Why.SERVER, reason == null ? "" : reason);
        }

        public boolean isOutside() {
            return this.why != Why.NONE;
        }

        public boolean server() {
            return this.why == Why.SERVER;
        }
    }

    public enum Move {
        STAY,
        BRING,
        LOG_OUT
    }

    public static Move move(Outside outside, boolean ownerPresent, boolean inWorld) {
        boolean shouldBeOnline = ownerPresent && !outside.isOutside();
        if (shouldBeOnline == inWorld) {
            return Move.STAY;
        }
        return shouldBeOnline ? Move.BRING : Move.LOG_OUT;
    }
}
