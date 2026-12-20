package com.liansishen.numen.api.seat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.database.LegacySavedData;
import com.liansishen.numen.api.db.Step;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.entity.RosterLegacy;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParseException;
import com.liansishen.numen.shaded.gson.JsonParser;

public final class LegacyConversations implements Step {

    private static final String DIRECTORY = "conversations";

    private final LegacySavedData saved;
    private final Path conversations;

    public LegacyConversations(LegacySavedData saved, Path numenDir) {
        this.saved = saved;
        this.conversations = numenDir.resolve(DIRECTORY);
    }

    @Override
    public void apply(Tx tx) {
        saved.read(RosterLegacy.DATA_NAME).ifPresent(roster -> {
            for (Map.Entry<UUID, RosterLegacy.Old> companion : RosterLegacy.decode(roster).companions().entrySet()) {
                UUID session = companion.getValue().conversation();
                if (session != null) {
                    importSession(tx, companion.getKey().toString(), session.toString());
                }
            }
        });
    }

    private void importSession(Tx tx, String companion, String session) {
        if (StreamBook.current(tx, companion).isPresent()) {
            return;
        }
        StreamBook.begin(tx, companion, session, System.currentTimeMillis());
        Path file = conversations.resolve(session + ".jsonl");
        if (!Files.isRegularFile(file)) {
            return;
        }
        List<StreamBook.NewRow> rows = new ArrayList<>();
        int skipped = 0;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    if (JsonParser.parseString(line) instanceof JsonObject row) {
                        rows.add(HerRecord.newRow(row));
                        continue;
                    }
                } catch (JsonParseException unreadable) {
                    // 跳过无法解析的行
                }
                skipped++;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the conversation " + file, e);
        }
        if (skipped > 0) {
            Constants.LOG.warn("[numen-convo] skipped {} unreadable line(s) importing {}", skipped, file.getFileName());
        }
        if (!rows.isEmpty()) {
            StreamBook.append(tx, session, rows);
        }
        Constants.LOG.info("[numen-convo] imported {} row(s) of {} for {}", rows.size(), session, companion);
    }
}
