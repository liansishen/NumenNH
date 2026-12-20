package com.liansishen.numen.api;

import java.nio.file.Path;

import net.minecraft.server.MinecraftServer;

import com.liansishen.numen.api.agent.tool.ApiSearchTool;
import com.liansishen.numen.api.agent.tool.AskUserQuestionTool;
import com.liansishen.numen.api.agent.tool.ContactTools;
import com.liansishen.numen.api.agent.tool.MemoryTool;
import com.liansishen.numen.api.agent.tool.ScriptTool;
import com.liansishen.numen.api.agent.tool.SkillTool;
import com.liansishen.numen.api.agent.tool.TodoTool;
import com.liansishen.numen.api.agent.tool.ToolRegistry;
import com.liansishen.numen.api.compat.ServerMainThread;
import com.liansishen.numen.api.config.ConfigMigrations;
import com.liansishen.numen.api.database.WorldDatabase;
import com.liansishen.numen.api.entity.CompanionRegistry;
import com.liansishen.numen.api.entity.NumenCommands;
import com.liansishen.numen.api.permission.PermissionApi;
import com.liansishen.numen.api.permission.PermissionStore;
import com.liansishen.numen.api.platform.ServerLifecycle;
import com.liansishen.numen.api.platform.Services;
import com.liansishen.numen.api.plugin.Registrations;
import com.liansishen.numen.api.seat.ServerSeats;
import com.liansishen.numen.api.task.CompanionTickDispatcher;
import com.liansishen.numen.api.task.TaskApi;
import com.liansishen.numen.api.task.Timers;
import com.liansishen.numen.api.task.chain.FloatChain;
import com.liansishen.numen.api.task.chain.SpeakingLookChain;
import com.liansishen.numen.api.task.reflex.ReflexRegistry;

/**
 * 与加载器无关的统一初始化入口（带幂等守卫，避免重复注册工具或内置模块）。
 */
public class CommonClass {

    private static volatile boolean initialized;
    private static volatile boolean toolsRegistered;

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        Constants.LOG.info(
            "[numen] common init on {} ({})",
            Services.platform().getPlatformName(),
            Services.platform().getEnvironmentName());

        Path numenDir = NumenPaths.config();
        ConfigMigrations.run(numenDir);

        registerTools();
        registerApi();
        registerBundledContent(Services.platform().modResource(Constants.MOD_ID, "numen"));
        wireTaskMachine();
        wireRegistrationChanges();

        WorldDatabase.register();
        // 严格排在 WorldDatabase.register() 之后：先开库再加载名册、权限、定时与座位。
        CompanionRegistry.register();
        PermissionStore.register();
        Timers.register();
        ServerSeats.register();
    }

    private static void wireTaskMachine() {
        NumenPlugins.registerHost(numen -> {
            numen.on(CompanionEvent.DEATH, CompanionTickDispatcher::clearActiveTask);
            numen.on(CompanionEvent.REMOVE, CompanionTickDispatcher::onCompanionRemoved);
        });
        ReflexRegistry.register(new SpeakingLookChain());
        ReflexRegistry.register(new FloatChain());
    }

    private static void wireRegistrationChanges() {
        Registrations.onChanged(() -> {
            MinecraftServer server = ServerLifecycle.running();
            if (server != null) {
                ServerMainThread.execute(server, () -> NumenCommands.resend(server));
            }
        });
    }

    public static synchronized void registerTools() {
        if (toolsRegistered) {
            return;
        }
        toolsRegistered = true;
        ToolRegistry.register(new ScriptTool());
        ToolRegistry.register(new SkillTool());
        ToolRegistry.register(new TodoTool());
        ToolRegistry.register(new MemoryTool());
        ToolRegistry.register(new ApiSearchTool());
        ToolRegistry.register(new AskUserQuestionTool());
        ToolRegistry.register(new ContactTools.ListContacts());
        ToolRegistry.register(new ContactTools.ReadMessages());
        ToolRegistry.register(new ContactTools.SendMessage());
        Constants.LOG.info("[numen] registered {} tool(s)", ToolRegistry.size());
    }

    public static void registerBundledContent(Path root) {
        if (root == null) {
            throw new IllegalStateException("[numen] no bundled numen/ dir found in the engine jar");
        }
        NumenPlugins.registerHost(numen -> numen.bundleContent(root));
    }

    public static void registerApi() {
        NumenPlugins.registerHost(numen -> {
            numen.api(PermissionApi.class);
            numen.api(TaskApi.class);
        });
    }
}
