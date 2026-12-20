package com.liansishen.numen.api.permission;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.liansishen.numen.api.entity.NumenPlayer;

public final class GatedAct {

    public enum PermitState {
        ALLOWED,
        WAITING,
        REFUSED
    }

    public record Permit(PermitState state, String refusal) {

        static final Permit ALLOWED = new Permit(PermitState.ALLOWED, "");
        static final Permit WAITING = new Permit(PermitState.WAITING, "");

        static Permit refused(String why) {
            return new Permit(PermitState.REFUSED, why);
        }
    }

    public record Judgement(List<Permit> permits, List<ConsentItem> asks, List<Integer> askedAt) {}

    public static Judgement judge(NumenPlayer player, List<Action> actions) {
        Gate gate = Permission.gateFor(player);
        List<Permit> permits = new ArrayList<>(actions.size());
        List<ConsentItem> asks = new ArrayList<>();
        List<Integer> askedAt = new ArrayList<>();
        for (Action action : actions) {
            Verdict verdict = gate.judgeLive(action, player.getServerForPlayer());
            switch (verdict.tier()) {
                case ALLOW -> permits.add(Permit.ALLOWED);
                case DENY -> permits.add(Permit.refused(verdict.reason()));
                case ASK -> {
                    askedAt.add(permits.size());
                    asks.add(gate.consentItem(action, verdict));
                    permits.add(Permit.WAITING);
                }
            }
        }
        return new Judgement(permits, asks, askedAt);
    }

    private final NumenPlayer player;
    private final Supplier<Object> scope;
    private ConsentDesk.Ticket consent;
    private final List<String> allowances = new ArrayList<>();

    public GatedAct(NumenPlayer player, Supplier<Object> scope) {
        this.player = player;
        this.scope = scope;
    }

    public Permit permit(Action action) {
        return permitAll(List.of(action)).get(0);
    }

    public List<Permit> permitAll(List<Action> actions) {
        Judgement judged = judge(this.player, actions);
        List<Permit> out = new ArrayList<>(judged.permits());
        List<ConsentItem> asks = judged.asks();
        if (asks.isEmpty()) {
            settle();
            return out;
        }
        ConsentAnswer answer = consult(asks);
        if (answer != null) {
            Permit settled = answer.allowed() ? Permit.ALLOWED : Permit.refused(answer.refusal(asks));
            for (int i : judged.askedAt()) {
                out.set(i, settled);
            }
        }
        return out;
    }

    public ConsentAnswer consult(List<ConsentItem> items) {
        if (this.consent != null && !this.consent.request().items().equals(items)) {
            this.consent = null;
        }
        if (this.consent == null) {
            this.consent = ConsentDesk.of(this.player).ask(this.scope.get(), items);
        }
        ConsentAnswer answer = this.consent.poll();
        if (answer == null) {
            return null;
        }
        this.consent = null;
        if (answer.allowed()) {
            this.allowances.add(answer.allowance(items));
        }
        return answer;
    }

    public boolean waiting() {
        return this.consent != null;
    }

    private void settle() {
        if (this.consent == null) {
            return;
        }
        ConsentAnswer answer = this.consent.poll();
        if (answer == null) {
            ConsentDesk.of(this.player).withdraw(this.consent);
        } else if (answer.allowed()) {
            this.allowances.add(answer.allowance(this.consent.request().items()));
        }
        this.consent = null;
    }

    public String allowanceNote() {
        return this.allowances.isEmpty() ? "" : " " + String.join("; ", this.allowances) + ".";
    }

    public void absorb(GatedAct child) {
        this.allowances.addAll(child.allowances);
    }
}
