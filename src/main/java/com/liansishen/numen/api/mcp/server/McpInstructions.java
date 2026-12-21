package com.liansishen.numen.api.mcp.server;

import com.liansishen.numen.api.agent.tool.ApiSearchTool;
import com.liansishen.numen.api.agent.tool.MemoryTool;
import com.liansishen.numen.api.agent.tool.SkillTool;
import com.liansishen.numen.api.agent.tool.TodoTool;
import com.liansishen.numen.script.ScriptEngine;

/**
 * 外接大脑连上时读到的说明(MCP 的 {@code instructions}):只放外接这一侧特有的——怎么经这个端点驾驶、事件与状态怎么来、话用
 * {@code say} 说——并让它开始前先取一次 {@code guide}。操作核心、API 索引、人设、技能表与各种规矩不在这里:它们在内置大脑的
 * 系统提示里({@code SystemPromptComposer},每只同伴不同),{@code guide} 工具把同一份原样交出来。
 *
 * <p>长度压在 {@value #MAX_LENGTH} 字符以内:Claude Code 等客户端把服务器说明截在 4096 字符,超出的会被丢掉。
 */
final class McpInstructions {

    /** 客户端截说明的长度;单测守着不超。 */
    static final int MAX_LENGTH = 4096;

    private McpInstructions() {}

    static String build() {
        return """
                Numen companions are AI-controlled, player-like characters inside a live Minecraft game. Through this \
                server you are the brain of one (or several) of them: while you are connected its built-in AI stands \
                aside, and even the owner's in-game chat reaches you (via get_events) instead of it.

                Start here: call %s(skill="<name>") to load the relevant mod workflow skill (e.g. tconstruct-guide, cropsnh-breeding, \
                forestry-beekeeping, thaumcraft-basics, thaumcraft-research-and-infusion, gt5u-automation, nei-recipes), \
                and call guide once if you need the concise index of skills and rules. Then look up exact signatures \
                with %s("ns.fn") (or comma-separated names; full namespace guide with "select:<ns>", full class fields \
                with "select:Stack").

                How this server works:
                - Tools: list_companions lists live companions (create_companion / delete_companion manage them). \
                Every other tool accepts 'companion' (name or id); when only one companion is live, 'companion' may be \
                omitted (and guide / %s / %s always allow omitting it).
                - Acting: %s runs a program calling the companion's API ('description' is optional). %s loads skills, \
                %s manages your plan, %s keeps memories, and %s reads API docs.
                - State: <runtime_state> (compact <inventory>, state, nearby) is appended to action/perception calls \
                (%s, Look) and get_events — not to read-only metadata calls (%s, %s, %s, %s). For full bee/seed/wand \
                NBT and traits, call minecraft.items() or the mod's inspect/list API.
                - Events: get_events waits up to %d seconds (or returns immediately on news); events during programs \
                arrive with the receipt. Speak in-game with say(companion, text).
                - Permissions go through the owner's approval layer. Keep your own conversation history.""".formatted(
                SkillTool.NAME, ApiSearchTool.NAME, ApiSearchTool.NAME, SkillTool.NAME,
                ScriptEngine.IN_USE.toolName(), SkillTool.NAME, TodoTool.NAME, MemoryTool.NAME, ApiSearchTool.NAME,
                ScriptEngine.IN_USE.toolName(), ApiSearchTool.NAME, SkillTool.NAME, TodoTool.NAME, MemoryTool.NAME,
                ExternalBrain.MAX_WAIT_SECONDS);
    }
}
