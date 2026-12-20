package com.liansishen.numen.api.client.agent;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.NumenPaths;
import com.liansishen.numen.api.client.chat.ChatLines;
import com.liansishen.numen.api.compat.client.ClientMc;
import com.liansishen.numen.api.data.ModLanguageData.Keys;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * 她的记忆导出到这台电脑上:先弹系统的保存对话框(独立线程,别冻住主循环),主人选定了位置才向她的大脑要这一份 zip(在她的写车道上读,
 * 刚说的话也在里面),拿到了在后台线程写盘,结果回聊天栏说一句。主人取消对话框就什么也不要。
 *
 * <p>线程:客户端主线程(对话框与写盘在各自的后台线程里,结果回主线程)。
 */
public final class MemoryFiles {

    private MemoryFiles() {}

    /** 点了"导出":1.7.10 无原生保存对话框,默认导出到 {@code config/numen/exports/<name>-memory.zip}。 */
    public static void ask(UUID companion, String name) {
        String suggested = name + "-memory.zip";
        Path target = NumenPaths.config().resolve("exports").resolve(suggested);
        ClientMc.execute(() -> ClientCompanions.getOrCreate(companion).requestExport().whenComplete((zip, failure) -> {
            if (failure != null) {
                ClientMc.execute(() -> failed(name));
                return;
            }
            new Thread(() -> save(target, zip, name), "numen-export-writer").start();
        }));
    }

    /** 在后台线程写盘,结果回主线程说一句。 */
    private static void save(Path file, byte[] zip, String name) {
        IOException error = null;
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.write(file, zip);
        } catch (IOException e) {
            error = e;
        }
        IOException failure = error;
        ClientMc.execute(() -> {
            if (failure == null) {
                ChatLines.notice(name, ClientMc.i18n(Keys.EXPORT_SAVED, file.toString()));
            } else {
                Constants.LOG.warn("[numen-export] cannot write {}: {}", file, failure.toString());
                failed(name);
            }
        });
    }

    private static void failed(String name) {
        ChatLines.notice(name, ClientMc.i18n(Keys.EXPORT_FAILED, name));
    }
}
