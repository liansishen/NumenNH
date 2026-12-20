package com.liansishen.numen.api.skin;

import java.util.List;

import net.minecraft.util.IChatComponent;

import com.liansishen.numen.api.compat.McText;

public final class SkinError extends IllegalStateException {

    public static final String HTTP = "http";
    public static final String RATE_LIMITED = "rate_limited";
    public static final String REPLY_BAD = "reply_bad";
    public static final String REPLY_MISSING = "reply_missing";
    public static final String NETWORK = "network";
    public static final String INTERRUPTED = "interrupted";
    public static final String BAD_IMAGE = "bad_image";
    public static final String NOT_SIGNED = "not_signed";
    public static final String SIGNATURE_REJECTED = "signature_rejected";
    public static final String BAD_REF = "bad_ref";
    public static final String NOT_YOURS = "not_yours";
    public static final String GONE = "gone";
    public static final String UNKNOWN = "unknown";

    private final String code;
    private final List<String> args;

    private SkinError(String code, List<String> args, Throwable cause) {
        super(code + (args.isEmpty() ? "" : " " + args), cause);
        this.code = code;
        this.args = args;
    }

    public static SkinError of(String code, String... args) {
        return new SkinError(code, norm(args), null);
    }

    public static SkinError of(Throwable cause, String code, String... args) {
        return new SkinError(code, norm(args), cause);
    }

    public static SkinError http(String service, int status, String reply) {
        return of(HTTP, service, String.valueOf(status), reply);
    }

    public static SkinError rateLimited(String service, int retryAfterSeconds) {
        return of(RATE_LIMITED, service, retryAfterSeconds > 0 ? String.valueOf(retryAfterSeconds) : "");
    }

    public static SkinError ofCode(String code) {
        return new SkinError(code, List.of(), null);
    }

    public static SkinError of(String code, List<String> args) {
        return new SkinError(code, List.copyOf(args), null);
    }

    public static SkinError fromError(Throwable error) {
        Throwable cur = error;
        while (cur != null) {
            if (cur instanceof SkinError se) {
                return se;
            }
            if (cur.getCause() == null || cur.getCause() == cur) {
                break;
            }
            cur = cur.getCause();
        }
        return of(UNKNOWN, cur == null ? "null" : cur.getClass().getSimpleName(), cur == null ? "" : cur.getMessage());
    }

    public String code() {
        return code;
    }

    public List<String> args() {
        return args;
    }

    public int retryAfterSeconds() {
        try {
            return code.equals(RATE_LIMITED) ? Math.max(0, Integer.parseInt(arg(1))) : 0;
        } catch (NumberFormatException none) {
            return 0;
        }
    }

    public IChatComponent message() {
        IChatComponent base = McText.translatable("numen.skin.error." + code, arg(0), arg(1));
        String reply = code.equals(HTTP) ? arg(2) : "";
        return reply.isBlank() ? base : McText.translatable("numen.skin.error.detail", base, reply);
    }

    public String arg(int i) {
        return i < args.size() ? args.get(i) : "";
    }

    private static List<String> norm(String[] args) {
        String[] out = new String[args.length];
        for (int i = 0; i < args.length; i++) {
            out[i] = args[i] == null ? "" : args[i];
        }
        return List.of(out);
    }
}
