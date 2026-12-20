package com.liansishen.numen.api.permission;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.database.LegacySavedData;
import com.liansishen.numen.api.db.Step;
import com.liansishen.numen.permission.PermissionBook;
import com.liansishen.numen.permission.Settings;
import com.liansishen.numen.permission.Tier;
import com.liansishen.numen.permission.Verb;

public final class PermissionLegacy {

    static final String PREFIX = "numen_permissions_";
    private static final String COMPANIONS = "companions";
    private static final String TIERS = "tiers";
    private static final String NAMES = "names";
    private static final List<String> OLD_KEYS = List.of("modes", "deny", "ask", "allow", "hits");

    private PermissionLegacy() {}

    public static Step importFrom(LegacySavedData files) {
        return tx -> {
            for (String name : files.names(PREFIX)) {
                UUID owner;
                try {
                    owner = UUID.fromString(name.substring(PREFIX.length()));
                } catch (IllegalArgumentException e) {
                    Constants.LOG.error(
                        "[numen-permission] the saved data '{}' is not named for an owner id; it is not imported",
                        name);
                    continue;
                }
                files.read(name)
                    .ifPresent(
                        saved -> decode(saved).forEach(
                            (companion, settings) -> PermissionBook
                                .replace(tx, owner.toString(), companion.toString(), settings)));
            }
        };
    }

    @SuppressWarnings("unchecked")
    static Map<UUID, Settings> decode(NBTTagCompound tag) {
        for (String old : OLD_KEYS) {
            if (tag.hasKey(old)) {
                Constants.LOG.error(
                    "[numen-permission] the permission save holds the older rules and modes ('{}'); they are not used and not migrated",
                    old);
                break;
            }
        }
        Map<UUID, Settings> out = new LinkedHashMap<>();
        NBTTagCompound companions = tag.getCompoundTag(COMPANIONS);
        for (String key : (Set<String>) companions.func_150296_c()) {
            UUID companion;
            try {
                companion = UUID.fromString(key);
            } catch (IllegalArgumentException e) {
                Constants.LOG.error(
                    "[numen-permission] the permission save has unreadable content: '{}' is not a companion id",
                    key);
                continue;
            }
            out.put(companion, read(companions.getCompoundTag(key)));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Settings read(NBTTagCompound one) {
        Settings out = Settings.FACTORY;
        NBTTagCompound tiers = one.getCompoundTag(TIERS);
        for (String word : (Set<String>) tiers.func_150296_c()) {
            Verb verb = Verb.byWord(word);
            Tier tier = Tier.byWord(tiers.getString(word));
            if (verb == null || tier == null) {
                Constants.LOG.error(
                    "[numen-permission] the permission save has unreadable content: tier {}={}",
                    word,
                    tiers.getString(word));
                continue;
            }
            out = out.withTier(verb, tier);
        }
        NBTTagCompound names = one.getCompoundTag(NAMES);
        for (String word : (Set<String>) names.func_150296_c()) {
            Verb verb = Verb.byWord(word);
            if (verb == null) {
                Constants.LOG.error(
                    "[numen-permission] the permission save has unreadable content: list of {}",
                    word);
                continue;
            }
            NBTTagList list = names.getTagList(word, 8);
            for (int i = 0; i < list.tagCount(); i++) {
                String value = list.getStringTagAt(i);
                if (value != null && !value.isBlank()) {
                    out = out.withName(verb, value);
                }
            }
        }
        return out;
    }
}
