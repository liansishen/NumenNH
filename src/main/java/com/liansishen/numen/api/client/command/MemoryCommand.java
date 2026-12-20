package com.liansishen.numen.api.client.command;

import com.liansishen.numen.api.data.ModLanguageData.Keys;

/** {@code /memory} —— 资料面板翻到她的记忆那一组:看全部记忆,新增、修改、删除。 */
final class MemoryCommand implements PageCommand {

    @Override
    public String name() {
        return "memory";
    }

    @Override
    public String description() {
        return com.liansishen.numen.api.compat.client.ClientMc.i18n(Keys.CMD_MEMORY);
    }

    @Override
    public boolean touchesContext() {
        return true;
    }

    @Override
    public Page page() {
        return Page.MEMORY;
    }
}
