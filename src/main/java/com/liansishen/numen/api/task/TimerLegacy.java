package com.liansishen.numen.api.task;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.database.LegacySavedData;
import com.liansishen.numen.api.db.Step;
import com.liansishen.numen.api.records.TimerBook;

/**
 * 旧版 {@code numen_timers} SavedData 迁移导入（1.7.10 无 DFU Codec，改为手写 NBT 解析）。
 */
public final class TimerLegacy {

    static final String DATA_NAME = "numen_timers";
    private static final String TIMERS = "timers";
    private static final int TAG_STRING = 8;
    private static final int TAG_NUMBER = 99;
    private static final int TAG_COMPOUND = 10;

    record Old(String id, UUID companion, long due, String reason) {}

    private TimerLegacy() {}

    public static Step importFrom(LegacySavedData files) {
        return tx -> files.read(DATA_NAME).ifPresent(saved -> {
            for (Old old : decode(saved)) {
                TimerBook.put(
                    tx,
                    old.companion().toString(),
                    new TimerBook.Timer(old.id(), old.due(), OptionalLong.empty(), old.reason(), Timers.BY_HER));
            }
        });
    }

    static List<Old> decode(NBTTagCompound tag) {
        List<Old> out = new ArrayList<>();
        NBTTagList list = tag.getTagList(TIMERS, TAG_COMPOUND);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            if (!entry.hasKey("id", TAG_STRING)) {
                Constants.LOG.error("[numen-task] the timer save has unreadable content: missing string 'id' at {}", i);
                continue;
            }
            if (!entry.hasKey("companion", TAG_STRING)) {
                Constants.LOG
                    .error("[numen-task] the timer save has unreadable content: missing string 'companion' at {}", i);
                continue;
            }
            if (!entry.hasKey("due", TAG_NUMBER)) {
                Constants.LOG
                    .error("[numen-task] the timer save has unreadable content: missing number 'due' at {}", i);
                continue;
            }
            if (!entry.hasKey("reason", TAG_STRING)) {
                Constants.LOG
                    .error("[numen-task] the timer save has unreadable content: missing string 'reason' at {}", i);
                continue;
            }
            String id = entry.getString("id");
            String rawCompanion = entry.getString("companion");
            UUID companion;
            try {
                companion = UUID.fromString(rawCompanion);
            } catch (IllegalArgumentException e) {
                Constants.LOG.error(
                    "[numen-task] the timer save has unreadable content: invalid UUID '{}' at {}",
                    rawCompanion,
                    i);
                continue;
            }
            long due = entry.getLong("due");
            String reason = entry.getString("reason");
            out.add(new Old(id, companion, due, reason));
        }
        return out;
    }
}
