package com.liansishen.numen.api.permission;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.entity.player.EntityPlayerMP;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.network.payload.ConsentRequestPayload;
import com.liansishen.numen.api.owner.OwnerPresence;
import com.liansishen.numen.api.owner.Replies;
import com.liansishen.numen.permission.Settings;

/**
 * 一只同伴的征询登记处：发起、答复、超时与任务期授权。
 */
public final class ConsentDesk {

    public static final long TIMEOUT_TICKS = 2 * 60 * 20;

    public static final String OWNER_SAID_NO = "the owner refused";
    public static final String OWNER_ABSENT = "the owner is not present, so consent cannot be asked";
    public static final String SUPERSEDED = "superseded by a newer request";

    public enum Withdrawal {
        OWNER_ABSENT,
        SUPERSEDED,
        UNNEEDED,
        TASK_ENDED,
        OWNER_STOPPED,
        BODY_LEFT,
        DIED;

        public String key() {
            return "numen.consent.gone." + name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Reply {
        ANSWERED,
        NOT_OWNER,
        NOT_PENDING
    }

    interface Line {

        String name();

        long gameTime();

        boolean ownerPresent();

        void show(ConsentRequest request);

        void clear(long id, Withdrawal why);

        void answered(long id);

        void remember(List<Settings.Entry> entries);
    }

    private static final AtomicLong IDS = new AtomicLong();

    private final UUID companion;
    private final Line line;
    private Ticket pending;
    private final Map<Object, List<ConsentItem>> grants = new IdentityHashMap<>();
    private List<ConsentItem> granted = List.of();

    ConsentDesk(UUID companion, Line line) {
        this.companion = companion;
        this.line = line;
    }

    public static ConsentDesk of(NumenPlayer companion) {
        return companion.state(ConsentDesk.class, () -> new ConsentDesk(companion.getUniqueID(), new BodyLine(companion)));
    }

    public Ticket ask(Object scope, List<ConsentItem> items) {
        if (items.isEmpty()) {
            throw new IllegalArgumentException("a consent request needs at least one item");
        }
        Ticket ticket = new Ticket(
            scope,
            new ConsentRequest(IDS.incrementAndGet(), this.companion, items, this.line.gameTime() + TIMEOUT_TICKS));
        if (this.pending != null) {
            settle(this.pending, new ConsentAnswer(ConsentAnswer.Decision.DENY, SUPERSEDED));
        }
        if (!this.line.ownerPresent()) {
            ticket.answer = new ConsentAnswer(ConsentAnswer.Decision.DENY, OWNER_ABSENT);
            this.line.clear(ticket.request.id(), Withdrawal.OWNER_ABSENT);
            Constants.LOG.info("[numen-consent] {} ask #{} refused at once: no owner present", this.companion,
                ticket.request.id());
            return ticket;
        }
        this.pending = ticket;
        this.line.show(ticket.request);
        Constants.LOG.info(
            "[numen-consent] {} ask #{}: {}",
            this.companion,
            ticket.request.id(),
            ConsentItem.listingText(items));
        return ticket;
    }

    public static Reply reply(EntityPlayerMP from, NumenPlayer companion, long requestId,
        ConsentAnswer.Decision decision, String note) {
        return reply(from.getUniqueID(), companion, requestId, decision, note);
    }

    public static Reply reply(UUID from, NumenPlayer companion, long requestId, ConsentAnswer.Decision decision,
        String note) {
        if (!companion.isOwnedByPlayer(from)) {
            return Reply.NOT_OWNER;
        }
        return of(companion).answer(requestId, decision, note) ? Reply.ANSWERED : Reply.NOT_PENDING;
    }

    public static void resendTo(EntityPlayerMP owner) {
        if (owner == null || owner.mcServer == null) {
            return;
        }
        for (EntityPlayerMP player : owner.mcServer.getConfigurationManager().playerEntityList) {
            if (player instanceof NumenPlayer companion && companion.isOwnedByPlayer(owner.getUniqueID())) {
                of(companion).resend(owner);
            }
        }
    }

    private void resend(EntityPlayerMP owner) {
        if (this.pending != null) {
            Replies.consent(owner, this.line.name(), ConsentRequestPayload.of(this.pending.request));
        }
    }

    public boolean answer(long requestId, ConsentAnswer.Decision decision, String note) {
        String said = note == null ? "" : note.strip();
        if (this.pending == null || this.pending.request.id() != requestId) {
            return false;
        }
        Ticket ticket = this.pending;
        ConsentAnswer answer;
        if (decision == ConsentAnswer.Decision.DENY) {
            answer = new ConsentAnswer(decision, said.isEmpty() ? OWNER_SAID_NO : said);
        } else {
            this.grants.computeIfAbsent(ticket.scope, k -> new ArrayList<>()).addAll(ticket.request.items());
            rebuildGranted();
            if (decision == ConsentAnswer.Decision.ALLOW_REMEMBER) {
                this.line.remember(ConsentItem.rememberedEntries(ticket.request.items()));
            }
            answer = new ConsentAnswer(decision, said);
        }
        settle(ticket, answer);
        this.line.answered(requestId);
        Constants.LOG.info(
            "[numen-consent] {} #{} answered {}{}",
            this.companion,
            requestId,
            decision,
            said.isEmpty() ? "" : " (with a " + said.length() + "-char remark)");
        return true;
    }

    public void tick() {
        if (this.pending == null) {
            return;
        }
        if (!this.line.ownerPresent() || this.line.gameTime() >= this.pending.request.expiresAtGameTime()) {
            Constants.LOG.info("[numen-consent] {} #{} expired: {}", this.companion, this.pending.request.id(),
                OWNER_ABSENT);
            long id = this.pending.request.id();
            settle(this.pending, new ConsentAnswer(ConsentAnswer.Decision.DENY, OWNER_ABSENT));
            this.line.clear(id, Withdrawal.OWNER_ABSENT);
        }
    }

    public void withdraw(Ticket ticket) {
        if (this.pending == ticket) {
            withdrawPending(Withdrawal.UNNEEDED);
        }
    }

    public void release(Object scope, Withdrawal why) {
        if (this.grants.remove(scope) != null) {
            rebuildGranted();
        }
        if (this.pending != null && this.pending.scope == scope) {
            withdrawPending(why);
        }
    }

    private void withdrawPending(Withdrawal why) {
        long id = this.pending.request.id();
        settle(this.pending, new ConsentAnswer(ConsentAnswer.Decision.DENY, ""));
        this.line.clear(id, why);
    }

    public List<ConsentItem> granted() {
        return this.granted;
    }

    public ConsentRequest pending() {
        return this.pending == null ? null : this.pending.request;
    }

    private void settle(Ticket ticket, ConsentAnswer answer) {
        ticket.answer = answer;
        if (this.pending == ticket) {
            this.pending = null;
        }
    }

    private void rebuildGranted() {
        List<ConsentItem> all = new ArrayList<>();
        this.grants.values().forEach(all::addAll);
        this.granted = List.copyOf(all);
    }

    public static final class Ticket {

        private final Object scope;
        private final ConsentRequest request;
        private ConsentAnswer answer;

        private Ticket(Object scope, ConsentRequest request) {
            this.scope = scope;
            this.request = request;
        }

        public ConsentRequest request() {
            return this.request;
        }

        public ConsentAnswer poll() {
            return this.answer;
        }
    }

    private record BodyLine(NumenPlayer body) implements Line {

        @Override
        public String name() {
            return this.body.getCommandSenderName();
        }

        @Override
        public long gameTime() {
            return this.body.worldObj.getTotalWorldTime();
        }

        @Override
        public boolean ownerPresent() {
            return OwnerPresence.present(this.body.getUniqueID());
        }

        @Override
        public void show(ConsentRequest request) {
            send(ConsentRequestPayload.of(request));
        }

        @Override
        public void clear(long id, Withdrawal why) {
            send(ConsentRequestPayload.none(this.body.getUniqueID(), why));
        }

        @Override
        public void answered(long id) {
            send(ConsentRequestPayload.none(this.body.getUniqueID(), null));
        }

        private void send(ConsentRequestPayload payload) {
            EntityPlayerMP owner = this.body.resolveOwnerPlayer();
            if (owner != null) {
                Replies.consent(owner, this.body.getCommandSenderName(), payload);
            }
        }

        @Override
        public void remember(List<Settings.Entry> entries) {
            PermissionStore.of(this.body.mcServer, this.body.getOwnerUuid()).remember(this.body.getUniqueID(), entries);
        }
    }
}
