package com.liansishen.numen.api.permission;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.Constants;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.EntityLabel;

public final class Owners {

    private Owners() {}

    public static List<UUID> of(Entity entity) {
        if (entity == null) {
            return List.of();
        }
        List<UUID> said = new ArrayList<>(1);
        Questions.ENTITY_OWNER.askAround(answerer -> answerer.owner(entity), (name, owner) -> said.add(owner));
        return said.isEmpty() ? List.of() : said;
    }

    public static String toldTo(NumenPlayer her, Entity entity) {
        return toldTo(her, of(entity));
    }

    public static String toldTo(NumenPlayer her, List<UUID> owners) {
        String said = null;
        for (UUID owner : owners) {
            if (owner.equals(her.getUniqueID())) {
                said = said == null ? "you" : said;
            } else if (her.isOwnedByPlayer(owner)) {
                said = "your owner";
            } else {
                return EntityLabel.shown(owner, NumenPlayer.playerName(her.mcServer, owner));
            }
        }
        return said;
    }

    public static Blocks around(WorldServer level, BlockPos center, int chunkRadius) {
        List<BlockOwner.Claims> claims = new ArrayList<>();
        Questions.BLOCK_OWNER.askAround(
            answerer -> answerer.around(level, center, chunkRadius),
            (name, said) -> claims.add(new Guarded(name, said)));
        return claims.isEmpty() ? Blocks.NONE : new Blocks(claims);
    }

    private static List<UUID> added(List<UUID> said, UUID owner) {
        List<UUID> out = said.isEmpty() ? new ArrayList<>(2) : said;
        out.add(owner);
        return out;
    }

    public static final class Blocks {

        public static final Blocks NONE = new Blocks(List.of());

        private final List<BlockOwner.Claims> claims;

        private Blocks(List<BlockOwner.Claims> claims) {
            this.claims = List.copyOf(claims);
        }

        public static Blocks of(List<BlockOwner.Claims> claims) {
            return claims.isEmpty() ? NONE : new Blocks(claims);
        }

        public boolean isEmpty() {
            return this.claims.isEmpty();
        }

        public List<UUID> at(BlockPos pos) {
            List<UUID> said = List.of();
            for (BlockOwner.Claims each : this.claims) {
                UUID owner = each.ownerAt(pos);
                if (owner != null) {
                    said = added(said, owner);
                }
            }
            return said;
        }
    }

    private static final class Guarded implements BlockOwner.Claims {

        private final String answerer;
        private final BlockOwner.Claims claims;
        private volatile boolean failed;

        Guarded(String answerer, BlockOwner.Claims claims) {
            this.answerer = answerer;
            this.claims = claims;
        }

        @Override
        public UUID ownerAt(BlockPos pos) {
            if (this.failed) {
                return null;
            }
            try {
                return this.claims.ownerAt(pos);
            } catch (RuntimeException e) {
                this.failed = true;
                Constants.LOG.error(
                    "[numen] answerer '{}' of question {} failed; what it knows is left out of this snapshot",
                    this.answerer,
                    Questions.BLOCK_OWNER.id(),
                    e);
                return null;
            }
        }
    }
}
