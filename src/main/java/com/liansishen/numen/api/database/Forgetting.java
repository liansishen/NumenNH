package com.liansishen.numen.api.database;

import java.util.Collection;
import java.util.UUID;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.contact.Contacts;
import com.liansishen.numen.api.contact.Notice;
import com.liansishen.numen.api.db.Tx;
import com.liansishen.numen.api.records.MemoryBook;
import com.liansishen.numen.api.records.QueueBook;
import com.liansishen.numen.api.records.RosterBook;
import com.liansishen.numen.api.records.StreamBook;
import com.liansishen.numen.api.records.TimerBook;
import com.liansishen.numen.api.social.Directory;
import com.liansishen.numen.permission.PermissionBook;

/**
 * 遣散同伴在数据库里的原子清理清单：一个事务内清掉 7 本账中与她有关的一切。
 */
public final class Forgetting {

    private Forgetting() {}

    public static void companion(Tx tx, Directory directory, Notice.Sink notices, UUID companion) {
        String who = companion.toString();
        RosterBook.remove(tx, who);
        StreamBook.forget(tx, who);
        MemoryBook.forget(tx, who);
        QueueBook.forget(tx, who);
        TimerBook.forget(tx, who);
        PermissionBook.forgetCompanion(tx, who);
        Contacts.forgetCompanion(tx, directory, notices, who);
    }

    public static void companions(MinecraftServer server, Directory directory, Notice.Sink notices,
        Collection<UUID> companions) {
        WorldDatabase.of(server).write(tx -> {
            companions.forEach(companion -> companion(tx, directory, notices, companion));
            return null;
        }).whenComplete((done, failed) -> {
            if (failed != null) {
                Constants.LOG.error(
                    "[numen-db] cannot forget the dismissed companion(s) {}; their rows stay in the database",
                    companions,
                    failed);
            }
        });
    }
}
