package com.liansishen.numen.api.agent.request;

import com.liansishen.numen.api.agent.prompt.NumenPrompts;
import com.liansishen.numen.api.seat.Catalog;
import com.liansishen.numen.api.task.reflex.ReflexRegistry;
import com.liansishen.numen.script.ScriptEngine;
import com.liansishen.numen.script.ScriptLimits;

import java.util.ArrayList;
import java.util.List;

/**
 * 系统提示:只放会话内稳定的那几层,好让它成为字节级稳定的缓存前缀。固定的部分在前(所有同伴一字不差),按情况拼的在后,按这个顺序:
 * 记忆的规矩、场面的规矩、人设(绑了才有)、技能表(有才有)、Lua API 的名字空间一行(有才有)、本能(有才有)。引擎只说通用的事,
 * 不点名任何插件的函数:有哪些插件只列名字,要用时她经 {@code ApiSearch} 读。会变的东西不在这里:背包、效果、当前任务挂在每一轮的
 * {@link RuntimeState} 里,她一写就变的记忆索引随注入的 user 消息进历史。
 *
 * <p>不碰客户端类:主人客户端上的大脑与评测组装的是同一份。
 */
public final class SystemPromptComposer {

    private SystemPromptComposer() {}

    /**
     * @param personaText 这只同伴绑定的人设正文;没绑或条目没了为 {@code null},这一节整段不出现
     * @param catalog     服务端的目录:Lua API 的名字空间、本能名册
     * @param skillList   她能用的技能的表({@code SkillRegistry#formatList});没有是空串
     */
    public static String compose(String personaText, Catalog catalog, String skillList) {
        List<String> sections = new ArrayList<>();
        sections.add(NumenPrompts.FIXED);
        sections.add(NumenPrompts.MEMORY);
        sections.add(NumenPrompts.CONTACTS);
        if (personaText != null && !personaText.isBlank()) {
            sections.add(NumenPrompts.PERSONA_HEADING + "\n" + personaText.strip());
        }
        if (!skillList.isEmpty()) {
            sections.add(skillList);
        }
        if (!catalog.namespaces().isEmpty()) {
            sections.add("Lua API: " + String.join(", ", catalog.namespaces()) + ". Read one with " + ScriptEngine.DOCS_TOOL
                    + " before you use it.");
        }
        String instincts = ReflexRegistry.overview(catalog.instincts());
        if (!instincts.isEmpty()) {
            sections.add(instincts);
        }
        return String.join("\n\n", sections);
    }

    /**
     * 面向外部 MCP 编排代理的精简操作指南（省去内置大脑专用的口语/记忆/联系人长文，避免客户端落盘）。
     */
    public static String composeExternal(String personaText, Catalog catalog, String skillList) {
        List<String> sections = new ArrayList<>();
        sections.add("""
                # External MCP Guide
                - Workflow: for mod tasks, call `Skill(skill="...")` first to load the matching mod workflow guide, then query exact signatures with `%s("ns.fn")` (or comma-separated names; full mod guide via `select:<ns>`, full class fields via `select:Stack`/`select:Block`).
                - Execution: drive the companion with `%s` (up to %d API calls per run). Keep long polling loops in 60-80s chunks and return concise summaries.
                - Arguments: positions are tables `{x = ..., y = ..., z = ...}`; item refs accept `"mod:item@meta"`, `"mod:item:meta"`, or an entry from `minecraft.items()`.
                - Inventory: `<inventory>` shows compact summaries (bees, seeds, wands, no scan aspect lists). Call `minecraft.items()` or the mod's list/inspect API for full NBT/traits.
                - Read-only metadata tools (`%s`, `Skill`, `Todo`, `Memory`) omit `<runtime_state>` to keep responses small. If only one companion is live, `companion` may be omitted (and `guide` / `%s` / `Skill` always allow omitting it)."""
                .formatted(
                    ScriptEngine.DOCS_TOOL,
                    ScriptEngine.IN_USE.toolName(),
                    ScriptLimits.COMMANDS,
                    ScriptEngine.DOCS_TOOL,
                    ScriptEngine.DOCS_TOOL));
        if (!skillList.isEmpty()) {
            sections.add(skillList);
        }
        if (!catalog.namespaces().isEmpty()) {
            sections.add("Lua API: " + String.join(", ", catalog.namespaces()) + ".");
        }
        String instincts = ReflexRegistry.overview(catalog.instincts());
        if (!instincts.isEmpty()) {
            sections.add(instincts);
        }
        return String.join("\n\n", sections);
    }
}
