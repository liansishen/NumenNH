package com.liansishen.numen.api.entity;

import net.minecraft.entity.Entity;
import net.minecraft.item.Item;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.compat.BlockState17;

/**
 * 节点 1.2 动作权限解耦钩子：供 {@link Mouse} 与 {@link BlockWriter} 在动手前询问，
 * 默认放行，节点 1.3 接入完整 {@code permission} 层时通过 {@link #install(ActionGate)} 注入真实裁决器。
 */
@FunctionalInterface
public interface ActionGate {

    enum ActionKind {
        BREAK_BLOCK,
        PLACE_BLOCK,
        USE_BLOCK,
        USE_ITEM,
        ATTACK_ENTITY,
        USE_ENTITY
    }

    record Request(ActionKind kind, BlockPos pos, BlockState17 state, Item item, Entity entity) {

        public static Request breakBlock(BlockPos pos, BlockState17 state) {
            return new Request(ActionKind.BREAK_BLOCK, pos, state, null, null);
        }

        public static Request placeBlock(BlockPos pos, BlockState17 standing, Item item) {
            return new Request(ActionKind.PLACE_BLOCK, pos, standing, item, null);
        }

        public static Request useBlock(BlockPos pos, BlockState17 state) {
            return new Request(ActionKind.USE_BLOCK, pos, state, null, null);
        }

        public static Request useItem(Item item, BlockPos pos) {
            return new Request(ActionKind.USE_ITEM, pos, null, item, null);
        }

        public static Request attackEntity(Entity entity, BlockPos pos) {
            return new Request(ActionKind.ATTACK_ENTITY, pos, null, null, entity);
        }

        public static Request useEntity(Entity entity, BlockPos pos) {
            return new Request(ActionKind.USE_ENTITY, pos, null, null, entity);
        }
    }

    sealed interface Decision {

        record Allow() implements Decision {}

        record Deny(String reason, Object verdict) implements Decision {}

        record Ask(String reason, Object verdict, Object consentItem) implements Decision {}

        Decision ALLOW = new Allow();
    }

    Decision check(NumenPlayer companion, WorldServer world, Request request);

    final class Holder {

        private static volatile ActionGate current = (companion, world, request) -> Decision.ALLOW;

        private Holder() {}
    }

    static ActionGate current() {
        return Holder.current;
    }

    static void install(ActionGate gate) {
        Holder.current = gate != null ? gate : (companion, world, request) -> Decision.ALLOW;
    }
}
