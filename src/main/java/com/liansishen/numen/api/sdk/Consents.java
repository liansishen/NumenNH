package com.liansishen.numen.api.sdk;

import java.util.ArrayList;
import java.util.List;

import com.liansishen.numen.api.Internal;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.permission.ConsentAnswer;
import com.liansishen.numen.api.permission.ConsentDesk;
import com.liansishen.numen.api.permission.ConsentItem;
import com.liansishen.numen.api.task.TaskRecord;

@Internal
public final class Consents {

    private static final class Waiting {

        final String what;
        final List<ConsentItem> items;
        final Pending<Void> answer = Pending.create();
        ConsentDesk.Ticket ticket;

        Waiting(String what, List<ConsentItem> items) {
            this.what = what;
            this.items = items;
        }
    }

    private final NumenPlayer her;
    private final List<Waiting> waiting = new ArrayList<>();

    private Consents(NumenPlayer her) {
        this.her = her;
    }

    static Consents of(NumenPlayer her) {
        return her.state(Consents.class, () -> new Consents(her));
    }

    Pending<Void> await(String what, List<ConsentItem> items) {
        Waiting w = new Waiting(what, items);
        w.ticket = ConsentDesk.of(this.her).ask(w, items);
        this.waiting.add(w);
        return w.answer;
    }

    public static void tick(NumenPlayer her) {
        Consents pending = of(her);
        if (pending.waiting.isEmpty()) {
            return;
        }
        for (Waiting w : List.copyOf(pending.waiting)) {
            ConsentAnswer answer = w.ticket.poll();
            if (answer == null) {
                continue;
            }
            pending.waiting.remove(w);
            ConsentDesk.of(her).release(w, ConsentDesk.Withdrawal.UNNEEDED);
            if (answer.allowed()) {
                w.answer.report(answer.allowance(w.items) + ".");
                w.answer.complete(null);
            } else {
                w.answer.fail(ServerCall.refused(w.what, answer.refusal(w.items)));
            }
        }
    }

    public static void stop(NumenPlayer her, TaskRecord.StopCause cause) {
        for (Waiting w : of(her).drain(cause.withdrawal())) {
            w.answer.interrupt(cause.words() + " — " + w.what + " did not run");
        }
    }

    public static void drop(NumenPlayer her) {
        of(her).drain(ConsentDesk.Withdrawal.DIED);
    }

    private List<Waiting> drain(ConsentDesk.Withdrawal why) {
        List<Waiting> all = List.copyOf(this.waiting);
        this.waiting.clear();
        for (Waiting w : all) {
            ConsentDesk.of(this.her).release(w, why);
        }
        return all;
    }
}
