package com.liansishen.numen.api.client.command;

import com.liansishen.numen.api.data.ModLanguageData.Keys;
import com.liansishen.numen.api.client.agent.CompanionView;

/**
 * {@code /compact [关注点]} —— 整理记忆;带了关注点,摘要就特别留意它。
 *
 * <p>可用性问 {@link CompanionView#compactProblem()},那是唯一的判据。补全行会把
 * 理由原样显示出来——从前那颗按钮只会灰着,不说为什么。
 */
final class CompactCommand implements ChatCommand {

    @Override
    public String name() {
        return "compact";
    }

    @Override
    public String description() {
        return com.liansishen.numen.api.compat.client.ClientMc.i18n(Keys.LOOP_COMPACT);
    }

    @Override
    public String argHint() {
        return com.liansishen.numen.api.compat.client.ClientMc.i18n(Keys.CMD_COMPACT_ARGS);
    }

    @Override
    public boolean touchesContext() {
        return true;
    }

    @Override
    public String unavailable(CompanionView loop) {
        return loop == null || loop.compactProblem() == null ? null : com.liansishen.numen.api.compat.client.ClientMc.i18n(loop.compactProblem());
    }

    @Override
    public String run(CompanionView loop, String args) {
        String refused = loop.requestCompact(args);
        if (refused != null) {
            return com.liansishen.numen.api.compat.client.ClientMc.i18n(refused);
        }
        // 空闲时进队列就当场走掉了,忙的时候才真排着——照实说哪一种。
        return loop.status().phase() == com.liansishen.numen.api.agent.loop.Phase.COMPACT
                ? com.liansishen.numen.api.compat.client.ClientMc.i18n(Keys.CMD_COMPACT_STARTED) : com.liansishen.numen.api.compat.client.ClientMc.i18n(Keys.CMD_COMPACT_QUEUED);
    }
}
