package com.liansishen.numen.api.entity;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 服务端对她说的话（系统聊天与动作栏）折叠与去重逻辑。
 */
public final class ServerMessages {

    public static final int WINDOW_TICKS = 30 * 20;

    public interface Sink {

        void tell(String text, boolean overlay, int repeats);
    }

    private final Sink sink;
    private final Map<String, Heard> chat = new LinkedHashMap<>();

    private String barPending;
    private String barTold;
    private long barToldAt = -WINDOW_TICKS;
    private long barHeardAt = -WINDOW_TICKS;

    public ServerMessages(Sink sink) {
        this.sink = sink;
    }

    public void heard(String text, boolean overlay, long now) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (overlay) {
            heardOnBar(text, now);
        } else {
            heardInChat(text, now);
        }
    }

    private void heardInChat(String text, long now) {
        Heard same = this.chat.get(text);
        if (same != null) {
            same.repeats++;
            return;
        }
        this.chat.put(text, new Heard(text, now));
        this.sink.tell(text, false, 0);
    }

    private void heardOnBar(String text, long now) {
        boolean stillUp = text.equals(this.barTold) && now - this.barHeardAt < WINDOW_TICKS;
        this.barHeardAt = now;
        this.barPending = stillUp ? null : text;
        tellBar(now);
    }

    private void tellBar(long now) {
        if (this.barPending == null || now - this.barToldAt < WINDOW_TICKS) {
            return;
        }
        this.sink.tell(this.barPending, true, 0);
        this.barTold = this.barPending;
        this.barToldAt = now;
        this.barPending = null;
    }

    public void tick(long now) {
        tellBar(now);
        for (Iterator<Heard> it = this.chat.values().iterator(); it.hasNext();) {
            Heard h = it.next();
            if (now - h.since < WINDOW_TICKS) {
                continue;
            }
            if (h.repeats == 0) {
                it.remove();
                continue;
            }
            this.sink.tell(h.text, false, h.repeats);
            h.repeats = 0;
            h.since = now;
        }
    }

    private static final class Heard {

        final String text;
        long since;
        int repeats;

        Heard(String text, long since) {
            this.text = text;
            this.since = since;
        }
    }
}
