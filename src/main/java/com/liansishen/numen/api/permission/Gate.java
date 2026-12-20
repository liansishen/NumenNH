package com.liansishen.numen.api.permission;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.IBlockAccess;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.Question;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.McText;
import com.liansishen.numen.api.data.ModLanguageData;
import com.liansishen.numen.permission.Merge;
import com.liansishen.numen.permission.Say;
import com.liansishen.numen.permission.Settings;
import com.liansishen.numen.permission.Tier;

public final class Gate {

    private final Actor actor;
    private final Settings settings;
    private final Owners.Blocks owners;
    private final List<ConsentItem> granted;
    private final Map<String, Answerer> answerers;

    public Gate(Actor actor, Settings settings, Owners.Blocks owners, List<ConsentItem> granted) {
        this(actor, settings, owners, granted, Questions.PERMIT.answerers());
    }

    public Gate(Actor actor, Settings settings, Owners.Blocks owners, List<ConsentItem> granted,
        Map<String, Answerer> answerers) {
        this.actor = actor;
        this.settings = settings;
        this.owners = owners;
        this.granted = List.copyOf(granted);
        this.answerers = new LinkedHashMap<>(answerers);
    }

    public Settings settings() {
        return this.settings;
    }

    public Verdict judge(Action action, IBlockAccess view) {
        return decide(action, new Facts(view, null, this.actor, this.owners));
    }

    public Verdict judgeLive(Action action, WorldServer level) {
        return decide(action, new Facts(level, level, this.actor, this.owners));
    }

    public ConsentItem consentItem(Action action, Verdict verdict) {
        return ConsentItem.of(action, verdict);
    }

    private record Voice(Say say, Answer answer) {}

    private Verdict decide(Action action, Facts facts) {
        List<Voice> voices = new ArrayList<>(2);
        Question.askAround(
            Questions.PERMIT.id(),
            this.answerers,
            answerer -> answerer.answer(action, facts),
            (name, answer) -> {
                if (answer.say() != Say.ABSTAIN) {
                    voices.add(new Voice(answer.say(), answer));
                }
            });
        Tier tier = this.settings.tier(action.kind());
        boolean listed = action.names().stream().anyMatch(name -> this.settings.listed(action.kind(), name));
        Merge.Result<Voice> result = Merge.merge(tier, listed, voices, Voice::say);
        Verdict verdict = switch (result.outcome()) {
            case ALLOW -> Verdict.allow(result.step());
            case DENY -> result.by() != null
                ? new Verdict(Tier.DENY, result.step(), result.by().answer().reason(), result.by().answer().shown())
                : new Verdict(
                    Tier.DENY,
                    result.step(),
                    "the owner's setting for " + action.kind().word() + " is deny",
                    McText.translatable(ModLanguageData.Keys.PERMISSION_TIER_DENY));
            case ASK -> result.by() != null
                ? new Verdict(Tier.ASK, result.step(), result.by().answer().reason(), result.by().answer().shown())
                : new Verdict(
                    Tier.ASK,
                    result.step(),
                    "the owner's setting for " + action.kind().word() + " is ask",
                    McText.translatable(ModLanguageData.Keys.PERMISSION_TIER_ASK));
        };
        if (verdict.asks() && this.granted.stream().anyMatch(g -> g.covers(action))) {
            return Verdict.allow();
        }
        return verdict;
    }
}
