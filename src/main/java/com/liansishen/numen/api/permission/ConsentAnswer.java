package com.liansishen.numen.api.permission;

import java.util.List;

public record ConsentAnswer(Decision decision, String words) {

    public enum Decision {
        ALLOW_ONCE,
        ALLOW_REMEMBER,
        DENY
    }

    public ConsentAnswer {
        words = words == null ? "" : words;
    }

    public boolean allowed() {
        return this.decision != Decision.DENY;
    }

    public String refusal(List<ConsentItem> asked) {
        return "refused by the owner: " + this.words + " (asked: " + ConsentItem.listingText(asked) + ")";
    }

    public String allowance(List<ConsentItem> asked) {
        StringBuilder sb = new StringBuilder("the owner allowed: ").append(ConsentItem.listingText(asked));
        if (!this.words.isEmpty()) {
            sb.append(", saying: ").append(this.words);
        }
        if (this.decision == Decision.ALLOW_REMEMBER && !ConsentItem.rememberedRows(asked).isEmpty()) {
            sb.append("; and remembered it, so these will not be asked again (added to the owner's lists): ")
                .append(String.join("; ", ConsentItem.rememberedRows(asked)));
        }
        return sb.toString();
    }
}
