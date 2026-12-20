package com.liansishen.numen.api.entity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.database.LegacySavedData;
import com.liansishen.numen.api.db.Step;
import com.liansishen.numen.api.entity.Attendance.Outside;
import com.liansishen.numen.api.entity.Attendance.Why;
import com.liansishen.numen.api.records.RosterBook;

/**
 * 兼容旧版 {@code numen_companions.dat} NBT 名册读取（GTNH 新装世界通常无此文件）。
 */
public final class RosterLegacy {

    public static final String DATA_NAME = "numen_companions";

    public record Old(CompanionRegistry.Entry entry, UUID conversation) {}

    public record Saved(Map<UUID, Old> companions, String worldId) {}

    private RosterLegacy() {}

    public static Step importFrom(LegacySavedData files) {
        return tx -> files.read(DATA_NAME).ifPresent(tag -> {
            Saved saved = decode(tag);
            for (Map.Entry<UUID, Old> companion : saved.companions().entrySet()) {
                RosterBook.put(tx, CompanionRegistry.row(companion.getKey(), companion.getValue().entry()));
            }
            if (!saved.worldId().isBlank()) {
                RosterBook.setWorldId(tx, saved.worldId());
            }
        });
    }

    public static Saved decode(NBTTagCompound saved) {
        Map<UUID, Old> companions = new LinkedHashMap<>();
        if (saved.hasKey("companions", 10)) {
            NBTTagCompound table = saved.getCompoundTag("companions");
            for (Object rawKey : table.func_150296_c()) {
                String idStr = String.valueOf(rawKey);
                NBTTagCompound row = table.getCompoundTag(idStr);
                UUID id = UUID.fromString(idStr);
                String name = row.getString("name");
                UUID owner = UUID.fromString(row.getString("owner"));
                String dim = row.hasKey("dimension", 8) ? row.getString("dimension") : "minecraft:overworld";
                BlockPos pos = decodePos(row);
                String skinValue = row.getString("skinValue");
                String skinSig = row.getString("skinSig");
                String skinRef = row.getString("skinRef");
                String removedFor = row.getString("removedFor");
                Outside outside = removedFor != null && !removedFor.isEmpty() ? Outside.byServer(removedFor)
                    : decodeOutside(row);
                long leftAt = row.hasKey("leftAt") ? row.getLong("leftAt") : -1L;
                UUID conversation = row.hasKey("conversation", 8) ? UUID.fromString(row.getString("conversation"))
                    : null;
                companions.put(
                    id,
                    new Old(
                        new CompanionRegistry.Entry(name, owner, dim, pos, skinValue, skinSig, skinRef, outside, leftAt),
                        conversation));
            }
        }
        String worldId = saved.getString("worldId");
        return new Saved(companions, worldId == null ? "" : worldId);
    }

    private static BlockPos decodePos(NBTTagCompound row) {
        if (row.hasKey("pos", 11)) {
            int[] arr = row.getIntArray("pos");
            if (arr.length >= 3) {
                return new BlockPos(arr[0], arr[1], arr[2]);
            }
        }
        if (row.hasKey("pos", 4)) {
            return BlockPos.of(row.getLong("pos"));
        }
        return BlockPos.ZERO;
    }

    private static Outside decodeOutside(NBTTagCompound row) {
        if (!row.hasKey("outside", 10)) {
            return Outside.NONE;
        }
        NBTTagCompound out = row.getCompoundTag("outside");
        String whyName = out.getString("why");
        for (Why why : Why.values()) {
            if (why.name().equalsIgnoreCase(whyName)) {
                return new Outside(why, out.getString("reason"));
            }
        }
        return Outside.NONE;
    }
}
