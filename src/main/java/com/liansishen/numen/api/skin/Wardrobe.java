package com.liansishen.numen.api.skin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class Wardrobe {

    public interface Dress {

        void wear(UUID companion, SkinRef ref, SkinProfile skin, Consumer<String> answer);

        void takeOff(UUID companion, Consumer<String> answer);
    }

    private final SkinSigning signing;
    private final SkinCache cache;

    public Wardrobe(SkinSigning signing, SkinCache cache) {
        this.signing = signing;
        this.cache = cache;
    }

    public long wear(UUID companion, String name, byte[] png, String variant, Dress dress,
        SkinSigning.Listener progress) {
        SkinImage.check(png);
        SkinRef ref = SkinRef.of(png, variant != null ? variant : SkinVariants.infer(png));
        SkinProfile known = cache.find(ref);
        if (known != null) {
            hand(companion, ref, known, dress, progress);
            return 0;
        }
        return signing.submit(new SkinSigning.Request(name, variant, png), new SkinSigning.Listener() {

            @Override
            public void queued(int position) {
                progress.queued(position);
            }

            @Override
            public void waiting(int seconds) {
                progress.waiting(seconds);
            }

            @Override
            public void done(SkinSigning.Outcome outcome) {
                if (outcome.ok()) {
                    hand(companion, outcome.ref(), outcome.skin(), dress, progress);
                } else {
                    progress.done(outcome);
                }
            }
        });
    }

    private static void hand(UUID companion, SkinRef ref, SkinProfile skin, Dress dress, SkinSigning.Listener progress) {
        dress.wear(
            companion,
            ref,
            skin,
            problem -> progress.done(
                problem == null ? new SkinSigning.Outcome(ref, skin, null)
                    : new SkinSigning.Outcome(null, null, SkinError.ofCode(problem))));
    }

    public List<SkinSigning.Pending> pending() {
        return signing.pending();
    }
}
