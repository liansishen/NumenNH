package com.liansishen.numen.api;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.combat.RangedWeapon;
import com.liansishen.numen.api.entity.CompanionOption;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.gear.GearSource;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.Codec;
import com.liansishen.numen.api.task.TaskFactory;
import com.liansishen.numen.api.task.TaskRecord;

/**
 * 扩展 Numen 的唯一入口门；{@code /numen} 子命令通过 1.7.10 {@link SubCommand} 注册。
 */
public interface NumenApi {

    interface SubCommand {

        String name();

        String usage(ICommandSender sender);

        void execute(MinecraftServer server, ICommandSender sender, String[] args);

        default List<String> tabComplete(MinecraftServer server, ICommandSender sender, String[] args) {
            return List.of();
        }
    }

    <T> void on(CompanionEvent<T> event, Consumer<T> handler);

    void api(Class<?> functions);

    void api(List<ApiFunction> functions);

    void library(String name, String summary, Class<?> functions);

    void library(String name, String summary, List<ApiFunction> functions);

    void guide(String markdown);

    void module(String name, String code);

    <R extends TaskRecord<?>> void taskRunner(Class<R> record, TaskFactory.Runner<R> runner);

    <T> void answer(Question<T> question, String name, T answerer);

    void rangedWeapon(RangedWeapon weapon);

    <T> void codec(Class<T> type, Codec<T> codec);

    void bundleContent(Path root);

    void command(SubCommand verb);

    void onClient(Runnable clientOnly);

    Path configDir();

    void companionOption(CompanionOption option);

    void registerGear(GearSource source);

    void registerEventType(String type, boolean alwaysUrgent);

    void emit(NumenPlayer companion, String type, Map<String, String> attrs, String text, boolean urgent);

    Delivery emit(UUID companion, String type, String text);
}
