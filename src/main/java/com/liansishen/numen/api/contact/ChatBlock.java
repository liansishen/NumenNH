package com.liansishen.numen.api.contact;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.liansishen.numen.api.event.NumenEvents;
import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.social.Chat;
import com.liansishen.numen.api.social.Member;
import com.liansishen.numen.api.social.Message;
import com.liansishen.numen.api.social.Party;

public final class ChatBlock {

    public static final int WAKE_LINES = 24;
    public static final String FOOTER = "Only SendMessage reaches this chat; what you say directly is seen by your owner alone.";

    private static final Pattern BLOCK = Pattern.compile(
        "<chat id=\"([^\"]*)\" name=\"([^\"]*)\"[^>]*>\n(.*?)</chat>",
        Pattern.DOTALL);
    private static final Pattern SAID = Pattern.compile(
        "^(?:#\\d+ )?\\[(.+?)(?:, (?:your owner|a person|a companion))?\\] (.*)$");
    private static final Pattern NAMED = Pattern.compile("^.*\\((.*)\\)$");

    private ChatBlock() {}

    public record Heard(String id, String name, String author, String text, int earlier) {}

    public static List<Heard> heard(String content) {
        List<Heard> out = new ArrayList<>();
        if (content == null || !content.contains("<chat ")) {
            return out;
        }
        Matcher block = BLOCK.matcher(content);
        while (block.find()) {
            String author = null;
            String text = null;
            int said = 0;
            for (String line : block.group(3).split("\n")) {
                Matcher one = SAID.matcher(line);
                if (!one.matches() || one.group(1).equals("you")) {
                    continue;
                }
                said++;
                String who = NumenEvents.unescape(one.group(1));
                Matcher named = NAMED.matcher(who);
                author = named.matches() ? named.group(1) : who;
                text = NumenEvents.unescape(one.group(2));
            }
            if (said > 0) {
                out.add(new Heard(
                    NumenEvents.unescape(block.group(1)),
                    NumenEvents.unescape(block.group(2)),
                    author,
                    text,
                    said - 1));
            }
        }
        return out;
    }

    public static String render(Roster roster, Party viewer, Chat chat, List<Member> members, List<Message> lines,
        boolean numbered, String before, String after) {
        StringBuilder out = new StringBuilder("<chat id=\"").append(NumenEvents.escape(id(chat, members, viewer)))
            .append("\" name=\"").append(NumenEvents.escape(name(roster, chat, members, viewer))).append('"');
        if (chat.shape() == Chat.Shape.GROUP) {
            out.append(" members=\"").append(NumenEvents.escape(members.stream()
                .map(member -> member(roster, viewer, member.party()))
                .collect(Collectors.joining(", ")))).append('"');
        }
        out.append(">\n");
        if (before != null) {
            out.append(before).append('\n');
        }
        for (Message line : lines) {
            if (numbered) {
                out.append('#').append(line.seq()).append(' ');
            }
            out.append(line(roster, viewer, line)).append('\n');
        }
        if (after != null) {
            out.append(after).append('\n');
        }
        return out.append("</chat>\n").append(FOOTER).toString();
    }

    public static String id(Chat chat, List<Member> members, Party viewer) {
        return chat.shape() == Chat.Shape.GROUP ? Roster.groupId(chat.id()) : Roster.id(other(members, viewer));
    }

    public static String name(Roster roster, Chat chat, List<Member> members, Party viewer) {
        return chat.shape() == Chat.Shape.GROUP ? chat.name() : roster.name(other(members, viewer));
    }

    public static Party other(List<Member> members, Party viewer) {
        return members.stream().map(Member::party).filter(party -> !party.equals(viewer)).findFirst().orElseThrow();
    }

    public static String member(Roster roster, Party viewer, Party party) {
        if (party.equals(viewer)) {
            return "you";
        }
        String role = party.isCompanion() ? "a companion"
            : roster.ownerOf(viewer.id()).equals(party.id()) ? "your owner" : null;
        if (role == null) {
            return roster.shown(party);
        }
        String name = roster.name(party);
        return EntityLabel.shown(UUID.fromString(party.id()), name.isEmpty() ? role : name + ", " + role);
    }

    private static String role(Roster roster, Party viewer, Party speaker) {
        return speaker.isCompanion() ? "a companion"
            : roster.ownerOf(viewer.id()).equals(speaker.id()) ? "your owner" : "a person";
    }

    private static String line(Roster roster, Party viewer, Message message) {
        return switch (message) {
            case Message.Said said -> (said.author().equals(viewer) ? "[you]"
                : "[" + NumenEvents.escape(roster.shown(said.author())) + ", " + role(roster, viewer, said.author()) + "]")
                + ' ' + NumenEvents.escape(said.text());
            case Message.Event event -> {
                List<String> who = new ArrayList<>();
                for (Party party : event.parties()) {
                    String name = roster.name(party);
                    who.add(party.equals(viewer) ? "you" : NumenEvents.escape(name.isEmpty() ? Roster.id(party) : name));
                }
                yield "(" + String.join(", ", who) + ' ' + switch (event.code()) {
                    case JOINED -> "joined";
                    case LEFT -> "left";
                    case REMOVED -> "was removed from the group";
                    case OWNER_CHANGED -> "is now the owner of the group";
                } + ')';
            }
        };
    }
}
