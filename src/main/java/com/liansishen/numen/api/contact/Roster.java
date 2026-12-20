package com.liansishen.numen.api.contact;

import java.util.Map;
import java.util.UUID;

import com.liansishen.numen.api.sdk.EntityLabel;
import com.liansishen.numen.api.social.Directory;
import com.liansishen.numen.api.social.Party;
import com.liansishen.numen.api.social.Reason;
import com.liansishen.numen.api.social.Refusal;

public record Roster(Map<UUID, UUID> owners, Map<UUID, String> names) implements Directory {

    public Roster {
        owners = Map.copyOf(owners);
        names = Map.copyOf(names);
    }

    @Override
    public String ownerOf(String companion) {
        UUID owner = owners.get(UUID.fromString(companion));
        if (owner == null) {
            throw new Refusal(Reason.UNKNOWN_COMPANION, "no companion '" + companion + "'");
        }
        return owner.toString();
    }

    public String name(Party party) {
        return names.getOrDefault(UUID.fromString(party.id()), "");
    }

    public String shown(Party party) {
        return EntityLabel.shown(UUID.fromString(party.id()), name(party));
    }

    public static String id(Party party) {
        return EntityLabel.shown(UUID.fromString(party.id()), null);
    }

    public static String groupId(String chat) {
        return "group@" + EntityLabel.code(UUID.fromString(chat));
    }
}
