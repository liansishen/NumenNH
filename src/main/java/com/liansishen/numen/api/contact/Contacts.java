package com.liansishen.numen.api.contact;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.agent.conversation.Mentions;
import com.liansishen.numen.api.db.Database;
import com.liansishen.numen.api.db.Reads;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.records.PeopleBook;
import com.liansishen.numen.api.social.Action;
import com.liansishen.numen.api.social.Addressing;
import com.liansishen.numen.api.social.Chat;
import com.liansishen.numen.api.social.Chats;
import com.liansishen.numen.api.social.Consent;
import com.liansishen.numen.api.social.Directory;
import com.liansishen.numen.api.social.Groups;
import com.liansishen.numen.api.social.Member;
import com.liansishen.numen.api.social.Message;
import com.liansishen.numen.api.social.MessageRef;
import com.liansishen.numen.api.social.Messages;
import com.liansishen.numen.api.social.Party;
import com.liansishen.numen.api.social.Reason;
import com.liansishen.numen.api.social.Refusal;
import com.liansishen.numen.api.social.Requests;
import com.liansishen.numen.api.social.Responder;
import com.liansishen.numen.api.social.Social;
import com.liansishen.numen.api.social.Summary;

public final class Contacts {

    public static final int MAX_READ = 50;
    public static final int DEFAULT_READ = 24;

    private Contacts() {}

    public static String newId() {
        return UUID.randomUUID().toString();
    }

    public static CompletableFuture<String> list(Database database, Roster roster, Party actor) {
        return database.read(reads -> {
            List<Summary> mine = Chats.summaries(reads, actor);
            if (mine.isEmpty()) {
                return "You have no contacts yet. Only your owner adds contacts and puts you in groups.";
            }
            return String.join("\n", mine.stream().map(summary -> listed(roster, actor, summary)).toList());
        });
    }

    public static CompletableFuture<String> read(Database database, Roster roster, Notice.Sink notices, Party actor,
        String contact, Long before, int limit) {
        return database.write(tx -> {
            Summary target = resolve(Chats.summaries(tx, actor), actor, contact);
            Chat chat = target.chat();
            String id = ChatBlock.id(chat, target.members(), actor);
            long readSeq = target.members().stream().filter(member -> member.party().equals(actor)).findFirst()
                .orElseThrow().readSeq();
            List<Message> lines = before == null ? Messages.from(tx, chat.id(), readSeq + 1, limit)
                : Messages.before(tx, chat.id(), before, limit);
            if (lines.isEmpty()) {
                return before == null ? "No unread messages in " + id + "."
                    : "No messages before #" + before + " in " + id + ".";
            }
            long last = lines.get(lines.size() - 1).seq();
            markRead(tx, notices, chat.id(), actor, last);
            long more = before == null ? chat.lastSeq() - last : 0;
            return ChatBlock.render(
                roster,
                actor,
                chat,
                target.members(),
                lines,
                true,
                null,
                more > 0 ? "(" + more + (more == 1 ? " more message follows" : " more messages follow")
                    + "; call ReadMessages again to read on.)" : null);
        });
    }

    public static CompletableFuture<String> send(Database database, Roster roster, Notice.Sink notices, Party actor,
        MessageRef origin, String to, String text, boolean everyone, Mail mail) {
        CompletableFuture<String> sent = database.write(tx -> {
            Summary target = resolve(Chats.summaries(tx, actor), actor, to);
            Chat chat = target.chat();
            requireGroupForEveryone(chat, everyone);
            Addressing addressing = chat.shape() == Chat.Shape.GROUP
                ? addressing(roster, actor, target.members(), text, everyone)
                : Addressing.NONE;
            Chats.Posted posted = post(
                tx,
                notices,
                mail,
                chat,
                actor,
                text,
                addressing,
                stillThere(tx, actor, origin) ? origin : null);
            return confirmation(roster, actor, target, posted.wake(), everyone || !addressing.mentions().isEmpty());
        });
        sent.whenComplete((done, failed) -> {
            if (failed != null && Refusals.in(failed)
                .map(refusal -> refusal.reason() == Reason.RELAY_LIMIT_REACHED).orElse(false)) {
                Constants.LOG.warn(
                    "[numen-contacts] {} tried to send to {} after a long exchange between companions without a person; refused",
                    actor.id(),
                    to);
            }
        });
        return sent;
    }

    public static CompletableFuture<Optional<Requests.Request>> request(Database database, Roster roster,
        Notice.Sink notices, String initiator, Action action) {
        return database.write(tx -> {
            String id = newId();
            return changing(
                tx,
                roster,
                notices,
                touched(id, action),
                () -> Requests.open(tx, roster, id, initiator, action, now()));
        });
    }

    public static CompletableFuture<Optional<Requests.Request>> accept(Database database, Roster roster,
        Notice.Sink notices, String request, String person) {
        return database.write(tx -> changing(
            tx,
            roster,
            notices,
            Requests.get(tx, request).map(found -> touched(request, found.action())).orElse(List.of(request)),
            () -> Requests.accept(tx, roster, request, person, now())));
    }

    public static CompletableFuture<Void> decline(Database database, Roster roster, Notice.Sink notices, String request,
        String person) {
        return database.write(tx -> changing(tx, roster, notices, List.of(), () -> {
            Requests.decline(tx, roster, request, person);
            return null;
        }));
    }

    public static CompletableFuture<Void> cancel(Database database, Roster roster, Notice.Sink notices, String request,
        String person) {
        return database.write(tx -> changing(tx, roster, notices, List.of(), () -> {
            Requests.cancel(tx, request, person);
            return null;
        }));
    }

    public static CompletableFuture<String> createGroup(Database database, Roster roster, Notice.Sink notices,
        String owner, String name) {
        return database.write(tx -> {
            String id = newId();
            return changing(tx, roster, notices, List.of(id), () -> {
                Groups.create(tx, id, name, owner, now());
                return id;
            });
        });
    }

    public static CompletableFuture<Void> leave(Database database, Roster roster, Notice.Sink notices, String chat,
        String person) {
        return database.write(tx -> changing(tx, roster, notices, List.of(chat), () -> {
            Groups.leave(tx, roster, chat, person, now());
            return null;
        }));
    }

    public static CompletableFuture<Void> remove(Database database, Roster roster, Notice.Sink notices, String chat,
        String by, Party target) {
        return database.write(tx -> changing(tx, roster, notices, List.of(chat), () -> {
            Groups.remove(tx, roster, chat, by, target, now());
            return null;
        }));
    }

    public static CompletableFuture<Void> transfer(Database database, Roster roster, Notice.Sink notices, String chat,
        String by, String to) {
        return database.write(tx -> changing(tx, roster, notices, List.of(chat), () -> {
            Groups.transfer(tx, chat, by, to, now());
            return null;
        }));
    }

    public static CompletableFuture<Void> settings(Database database, Roster roster, Notice.Sink notices, String chat,
        String by, String name, Responder responder, Boolean approval) {
        return database.write(tx -> changing(tx, roster, notices, List.of(chat), () -> {
            if (name != null) {
                Groups.rename(tx, chat, by, name);
            }
            if (responder != null) {
                Groups.setResponder(tx, chat, by, responder);
            }
            if (approval != null) {
                Groups.setApproval(tx, roster, chat, by, approval, now());
            }
            return null;
        }));
    }

    public static CompletableFuture<Void> dissolve(Database database, Roster roster, Notice.Sink notices, String chat,
        String by) {
        return database.write(tx -> changing(tx, roster, notices, List.of(chat), () -> {
            Groups.dissolve(tx, chat, by);
            return null;
        }));
    }

    public static CompletableFuture<Void> removeContact(Database database, Roster roster, Notice.Sink notices,
        String chat, String person) {
        return database.write(tx -> changing(tx, roster, notices, List.of(chat), () -> {
            Chats.removeContact(tx, roster, chat, person);
            return null;
        }));
    }

    public record Listed(Chat chat, List<Member> members, long unread, boolean member, List<String> through) {

        public Listed {
            members = List.copyOf(members);
            through = List.copyOf(through);
        }
    }

    public record Page(List<Message> messages, boolean more) {

        public Page {
            messages = List.copyOf(messages);
        }
    }

    public record Pending(List<Requests.Request> awaiting, List<Requests.Request> started, Map<String, String> groups) {

        public Pending {
            groups = Map.copyOf(groups);
        }
    }

    public static CompletableFuture<List<Listed>> chatsOf(Database database, Roster roster, String person) {
        return database.read(reads -> {
            Map<String, Summary> found = new TreeMap<>();
            Map<String, List<String>> through = new HashMap<>();
            Set<String> mine = new HashSet<>();
            Chats.summaries(reads, Party.person(person)).forEach(summary -> {
                found.put(summary.chat().id(), summary);
                mine.add(summary.chat().id());
            });
            roster.owners().entrySet().stream()
                .filter(entry -> entry.getValue().toString().equals(person))
                .map(entry -> entry.getKey().toString())
                .sorted()
                .forEach(companion -> {
                    for (Summary summary : Chats.summaries(reads, Party.companion(companion))) {
                        found.putIfAbsent(summary.chat().id(), summary);
                        through.computeIfAbsent(summary.chat().id(), id -> new ArrayList<>()).add(companion);
                    }
                });
            return found.values().stream()
                .map(summary -> new Listed(
                    summary.chat(),
                    summary.members(),
                    mine.contains(summary.chat().id()) ? summary.unread() : 0,
                    mine.contains(summary.chat().id()),
                    through.getOrDefault(summary.chat().id(), List.of())))
                .toList();
        });
    }

    public static CompletableFuture<Page> page(Database database, Roster roster, String person, String chat,
        Long before, int limit) {
        return database.read(reads -> {
            Chats.require(reads, chat);
            requireCanSee(reads, roster, person, chat);
            int size = Math.max(1, Math.min(limit, MAX_READ));
            List<Message> got = Messages.before(reads, chat, before == null ? Long.MAX_VALUE : before, size + 1);
            boolean more = got.size() > size;
            return new Page(more ? got.subList(1, got.size()) : got, more);
        });
    }

    public static CompletableFuture<Long> say(Database database, Notice.Sink notices, Mail mail, String person,
        String chat, String text, boolean everyone, List<Party> mentions) {
        return database.write(tx -> {
            Chat found = Chats.require(tx, chat);
            requireGroupForEveryone(found, everyone);
            return post(tx, notices, mail, found, Party.person(person), text, new Addressing(everyone, mentions), null)
                .message().seq();
        });
    }

    public static CompletableFuture<Long> readUpTo(Database database, Notice.Sink notices, String person, String chat,
        long seq) {
        return database.write(tx -> markRead(tx, notices, chat, Party.person(person), seq));
    }

    public static CompletableFuture<Pending> requestsOf(Database database, Roster roster, String person) {
        return database.read(reads -> {
            List<Requests.Request> awaiting = Requests.awaiting(reads, roster, person);
            List<Requests.Request> started = Requests.initiatedBy(reads, person);
            Map<String, String> groups = new HashMap<>();
            for (List<Requests.Request> some : List.of(awaiting, started)) {
                for (Requests.Request request : some) {
                    String chat = request.action().chat();
                    if (chat != null && !groups.containsKey(chat)) {
                        Chats.find(reads, chat).ifPresent(found -> groups.put(chat, found.name()));
                    }
                }
            }
            return new Pending(awaiting, started, groups);
        });
    }

    public static long markRead(Tx tx, Notice.Sink notices, String chat, Party party, long seq) {
        Optional<Member> me = Chats.members(tx, chat).stream().filter(member -> member.party().equals(party))
            .findFirst();
        long read = Chats.markRead(tx, chat, party, seq);
        if (read > me.orElseThrow().readSeq()) {
            announce(tx, notices, new Notice.ReadMoved(chat, party, read, parties(Chats.members(tx, chat))));
        }
        return read;
    }

    private static Chats.Posted post(Tx tx, Notice.Sink notices, Mail mail, Chat chat, Party author, String text,
        Addressing addressing, MessageRef origin) {
        Chats.Posted posted = Chats.post(tx, chat.id(), author, text, addressing, origin, now());
        MessageRef sent = new MessageRef(chat.id(), posted.message().seq());
        for (Party woken : posted.wake()) {
            mail.point(tx, UUID.fromString(woken.id()), sent);
        }
        announce(tx, notices, new Notice.Posted(chat.id(), posted.message(), parties(Chats.members(tx, chat.id()))));
        return posted;
    }

    private static void announce(Tx tx, Notice.Sink notices, Notice notice) {
        tx.afterCommit(() -> notices.accept(notice));
    }

    private static void requireGroupForEveryone(Chat chat, boolean everyone) {
        if (everyone && chat.shape() != Chat.Shape.GROUP) {
            throw new Refusal(Reason.NOT_A_GROUP, "chat '" + chat.id() + "' is not a group");
        }
    }

    private static void requireCanSee(Reads reads, Roster roster, String person, String chat) {
        if (!Chats.canSee(reads, roster, person, chat)) {
            throw new Refusal(
                Reason.NOT_A_MEMBER,
                "person '" + person + "' is not a party of chat '" + chat + "' nor owns one");
        }
    }

    private static Set<Party> parties(List<Member> members) {
        return members.stream().map(Member::party).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    private static List<String> touched(String request, Action action) {
        return action.chat() == null ? List.of(request) : List.of(request, action.chat());
    }

    private record State(Chat chat, Set<Party> members, long last) {

        static State of(Reads reads, String id) {
            Optional<Chat> found = Chats.find(reads, id);
            return found.map(chat -> new State(
                new Chat(chat.id(), chat.shape(), chat.name(), chat.owner(), chat.responder(), chat.approval(), 0),
                parties(Chats.members(reads, id)),
                chat.lastSeq())).orElse(new State(null, Set.of(), 0));
        }

        boolean sameAs(State other) {
            return Objects.equals(chat, other.chat) && members.equals(other.members);
        }
    }

    private record Waiting(Requests.Request request, Set<Party> people) {}

    private static Map<String, Waiting> waiting(Reads reads, Directory directory) {
        Map<String, Waiting> all = new LinkedHashMap<>();
        for (Requests.Request request : Requests.all(reads)) {
            Set<Party> people = new LinkedHashSet<>(List.of(Party.person(request.initiator())));
            request.remaining().forEach(side -> people.add(Party.person(Consent.decider(reads, directory, side))));
            all.put(request.id(), new Waiting(request, people));
        }
        return all;
    }

    private static Set<Party> viewing(Set<Party> members, Directory directory) {
        return Chats.viewers(members, directory).stream().map(Party::person)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public static void forgetCompanion(Tx tx, Directory directory, Notice.Sink notices, String companion) {
        List<String> chats = Chats.summaries(tx, Party.companion(companion)).stream()
            .map(summary -> summary.chat().id()).toList();
        changing(tx, directory, notices, chats, () -> {
            Social.forgetCompanion(tx, companion, now());
            return null;
        });
    }

    private static <T> T changing(Tx tx, Directory directory, Notice.Sink notices, Collection<String> chats,
        Supplier<T> operation) {
        Map<String, State> was = new LinkedHashMap<>();
        chats.forEach(chat -> was.put(chat, State.of(tx, chat)));
        Map<String, Waiting> waitedFor = waiting(tx, directory);
        T result = operation.get();
        for (Map.Entry<String, State> entry : was.entrySet()) {
            String chat = entry.getKey();
            State before = entry.getValue();
            State after = State.of(tx, chat);
            if (!before.sameAs(after)) {
                Set<Party> concerned = new LinkedHashSet<>(before.members());
                concerned.addAll(after.members());
                announce(tx, notices, new Notice.ChatChanged(chat, viewing(concerned, directory)));
            }
            if (after.chat() != null && after.last() > before.last()) {
                for (Message message : Messages.from(tx, chat, before.last() + 1, (int) (after.last() - before.last()))) {
                    announce(tx, notices, new Notice.Posted(chat, message, viewing(after.members(), directory)));
                }
            }
        }
        Map<String, Waiting> waitingNow = waiting(tx, directory);
        Set<Party> concerned = new LinkedHashSet<>();
        Set<String> ids = new LinkedHashSet<>(waitedFor.keySet());
        ids.addAll(waitingNow.keySet());
        for (String id : ids) {
            Waiting before = waitedFor.get(id);
            Waiting after = waitingNow.get(id);
            if (before == null || after == null || !before.request().equals(after.request())) {
                if (before != null) {
                    concerned.addAll(before.people());
                }
                if (after != null) {
                    concerned.addAll(after.people());
                }
            }
        }
        if (!concerned.isEmpty()) {
            announce(tx, notices, new Notice.RequestsChanged(concerned));
        }
        return result;
    }

    public record Unfolded(String text, String chatName, String author) {}

    public static Unfolded unfold(Reads reads, Roster roster, Party viewer, MessageRef pointer, Long floor) {
        Optional<Chat> found = Chats.find(reads, pointer.chat());
        List<Member> members = found.isPresent() ? Chats.members(reads, pointer.chat()) : List.of();
        Optional<Member> me = members.stream().filter(member -> member.party().equals(viewer)).findFirst();
        if (me.isEmpty()) {
            return new Unfolded(
                "(a message arrived, but that chat no longer exists or you are no longer in it)",
                "",
                "");
        }
        Chat chat = found.get();
        long from = floor == null ? me.get().readSeq() : Math.max(floor, me.get().readSeq());
        long unseen = Math.max(0, pointer.seq() - from);
        long first = Math.max(from, pointer.seq() - ChatBlock.WAKE_LINES);
        List<Message> lines = unseen == 0 ? List.of()
            : Messages.from(reads, chat.id(), first + 1, (int) (pointer.seq() - first));
        long hidden = unseen - lines.size();
        String before = hidden == 0 ? null
            : "(" + hidden + (hidden == 1 ? " earlier unread message is" : " earlier unread messages are")
                + " not shown; ReadMessages with before=" + (first + 1) + " shows them.)";
        String author = lines.stream()
            .filter(line -> line.seq() == pointer.seq())
            .findFirst()
            .filter(Message.Said.class::isInstance)
            .map(line -> roster.name(((Message.Said) line).author()))
            .orElse("");
        return new Unfolded(
            ChatBlock.render(roster, viewer, chat, members, lines, false, before, null),
            ChatBlock.name(roster, chat, members, viewer),
            author);
    }

    public static Set<UUID> people(Reads reads, Party viewer) {
        return Chats.summaries(reads, viewer).stream()
            .flatMap(summary -> summary.members().stream())
            .map(Member::party)
            .filter(party -> !party.isCompanion())
            .map(party -> UUID.fromString(party.id()))
            .collect(Collectors.toSet());
    }

    public static Set<UUID> peopleIn(Reads reads, String chat) {
        return Chats.members(reads, chat).stream()
            .map(Member::party)
            .filter(party -> !party.isCompanion())
            .map(party -> UUID.fromString(party.id()))
            .collect(Collectors.toSet());
    }

    public static Map<UUID, String> namesOf(Reads reads, Collection<UUID> people) {
        Map<UUID, String> names = new HashMap<>();
        PeopleBook.names(reads, people.stream().map(UUID::toString).toList())
            .forEach((person, name) -> names.put(UUID.fromString(person), name));
        return names;
    }

    public static int unreadChats(Reads reads, Party viewer, Collection<String> waiting) {
        return (int) Chats.summaries(reads, viewer).stream()
            .filter(summary -> summary.unread() > 0 && !waiting.contains(summary.chat().id()))
            .count();
    }

    private static String listed(Roster roster, Party actor, Summary summary) {
        Chat chat = summary.chat();
        String name = ChatBlock.name(roster, chat, summary.members(), actor);
        String kind = chat.shape() == Chat.Shape.GROUP ? "group"
            : ChatBlock.other(summary.members(), actor).isCompanion() ? "companion" : "person";
        StringBuilder line = new StringBuilder(ChatBlock.id(chat, summary.members(), actor)).append(": ").append(kind);
        if (!name.isEmpty()) {
            line.append(" \"").append(name).append('"');
        }
        if (chat.shape() == Chat.Shape.GROUP) {
            line.append(", members ").append(String.join(
                ", ",
                summary.members().stream().map(member -> ChatBlock.member(roster, actor, member.party())).toList()));
        }
        return line.append(", ").append(summary.unread()).append(" unread").toString();
    }

    private static Summary resolve(List<Summary> mine, Party actor, String typed) {
        String id = typed == null ? "" : typed.strip().toLowerCase(Locale.ROOT);
        List<Summary> hits = mine.stream()
            .filter(summary -> ChatBlock.id(summary.chat(), summary.members(), actor).equals(id))
            .toList();
        if (hits.isEmpty()) {
            throw new Refusal(Reason.UNKNOWN_CHAT, "'" + typed + "' is none of the contacts of " + actor.id());
        }
        if (hits.size() > 1) {
            throw new Refusal(Reason.INVALID_TARGET, "'" + typed + "' matches " + hits.size() + " contacts of " + actor.id());
        }
        return hits.get(0);
    }

    private static Addressing addressing(Roster roster, Party actor, List<Member> members, String text, boolean everyone) {
        List<Party> others = members.stream().map(Member::party).filter(party -> !party.equals(actor)).toList();
        List<UUID> hit = Mentions.mentioned(
            text,
            others.stream()
                .filter(party -> !roster.name(party).isEmpty())
                .map(party -> new Mentions.Member(UUID.fromString(party.id()), roster.name(party)))
                .toList());
        return new Addressing(everyone, others.stream().filter(party -> hit.contains(UUID.fromString(party.id()))).toList());
    }

    private static boolean stillThere(Reads reads, Party actor, MessageRef origin) {
        return origin != null && Chats.isMember(reads, origin.chat(), actor)
            && Messages.from(reads, origin.chat(), origin.seq(), 1).stream()
                .anyMatch(message -> message.seq() == origin.seq() && message instanceof Message.Said);
    }

    private static String confirmation(Roster roster, Party actor, Summary target, List<Party> woken, boolean addressed) {
        Chat chat = target.chat();
        String where = chat.shape() == Chat.Shape.GROUP
            ? ChatBlock.id(chat, target.members(), actor) + " \"" + chat.name() + "\""
            : roster.shown(ChatBlock.other(target.members(), actor));
        if (!woken.isEmpty()) {
            return "Sent to " + where + ". Waking " + String.join(", ", woken.stream().map(roster::shown).toList()) + ".";
        }
        return chat.shape() == Chat.Shape.GROUP && !addressed
            ? "Sent to " + where + ". No companion was woken: write @Name in a group to address a companion."
            : "Sent to " + where + ".";
    }
}
