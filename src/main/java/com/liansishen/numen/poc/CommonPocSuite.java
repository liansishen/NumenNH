package com.liansishen.numen.poc;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.NumenMod;
import com.liansishen.numen.api.NumenPlugins;
import com.liansishen.numen.api.Questions;
import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.library.Shipped;
import com.liansishen.numen.api.agent.loop.Program;
import com.liansishen.numen.api.program.CallObserver;
import com.liansishen.numen.api.program.ClientTransport;
import com.liansishen.numen.api.program.ServerPrograms;
import com.liansishen.numen.api.script.BuiltinModules;
import com.liansishen.numen.api.script.Modules;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.plugins.minecraft.NumenContent;
import com.liansishen.numen.plugins.minecraft.scan.BlockSearch;
import com.liansishen.numen.script.ApiReply;
import com.liansishen.numen.script.ErrorKind;
import com.liansishen.numen.shaded.gson.JsonObject;
import com.liansishen.numen.shaded.gson.JsonParser;

/**
 * 阶段 2.2 插件实机回归套件（在真实 GTNH 2.9 服务端主线程运行）。
 */
final class CommonPocSuite {

    private static final int MAX_SEARCH_TICKS = 40;
    private static final int MAX_LUA_TICKS = 80;
    private static final int MAX_WALK_TICKS = 160;

    private static final List<String> REQUIRED_FUNCTIONS = List.of(
        "minecraft.self",
        "minecraft.find_block",
        "minecraft.walk",
        "minecraft.dig",
        "minecraft.build",
        "minecraft.shape.pattern",
        "minecraft.attack",
        "minecraft.use_block",
        "minecraft.put",
        "minecraft.furnace_input",
        "minecraft.enchant",
        "minecraft.anvil_rename",
        "minecraft.trade_offers",
        "minecraft.beacon_set",
        "minecraft.brewing_bottles",
        "minecraft.items",
        "minecraft.wear",
        "minecraft.conjure",
        "minecraft.wait",
        "minecraft.run_command",
        "minecraft.find_biome");

    private static final List<String> EXCLUDED_FUNCTIONS = List.of(
        "minecraft.stonecutter_cut",
        "minecraft.smithing_forge",
        "minecraft.loom_weave",
        "minecraft.lectern_read",
        "minecraft.crafter_craft",
        "minecraft.grindstone_disenchant",
        "minecraft.cartography_map");

    private CommonPocSuite() {}

    static void verifyRegistryAndBlockSearch(MinecraftServer server, NumenPlayer body) {
        assertTrue(NumenContent.isInstalled(), "NumenContent.isInstalled() is false");
        assertTrue(Questions.BLOCK_TOUCH.answerers().containsKey("vanilla"),
            "Questions.BLOCK_TOUCH missing 'vanilla'");
        assertTrue(BuiltinModules.get("minecraft") != null, "BuiltinModules missing 'minecraft'");
        assertTrue(BuiltinModules.get("minecraft.shape") != null, "BuiltinModules missing 'minecraft.shape'");

        List<String> sources = Shipped.bundles().stream().map(Shipped.Bundle::source).toList();
        assertTrue(sources.contains("numen") && sources.contains("minecraft"),
            "Shipped.bundles missing numen or minecraft: " + sources);

        boolean hasPathVerb = NumenPlugins.pluginCommands().stream().anyMatch(c -> "path".equals(c.name()));
        assertTrue(hasPathVerb, "NumenPlugins.pluginCommands missing 'path' verb");

        Set<String> registered = ApiRegistry.functions().stream()
            .map(ApiFunction::fullName)
            .collect(java.util.stream.Collectors.toSet());
        for (String fn : REQUIRED_FUNCTIONS) {
            assertTrue(registered.contains(fn), "ApiRegistry missing expected function: " + fn);
        }
        for (String fn : EXCLUDED_FUNCTIONS) {
            assertTrue(!registered.contains(fn), "ApiRegistry unexpectedly contains pruned 1.14+ function: " + fn);
        }

        verifyBlockSearchAndMixin(server, body);
        NumenMod.LOG.info("[NUMEN-POC] CommonPocSuite A (registry + 21 tool groups + BlockSearch/Mixin) OK");
    }

    private static void verifyBlockSearchAndMixin(MinecraftServer server, NumenPlayer body) {
        WorldServer world = body.getServerForPlayer();
        BlockPos base = BlockPos.of(body.posX, body.posY, body.posZ);
        BlockPos target = base.offset(4, 0, 0);
        int savedMeta = world.getBlockMetadata(target.x(), target.y(), target.z());
        net.minecraft.block.Block savedBlock = world.getBlock(target.x(), target.y(), target.z());

        try {
            world.setBlock(target.x(), target.y(), target.z(), Blocks.diamond_block, 0, 3);
            List<BlockPos> firstHits = runBlockSearch(server, body.getUniqueID(), world, base, Blocks.diamond_block);
            assertTrue(firstHits.contains(target),
                "BlockSearch did not find placed diamond_block at " + target + ", hits=" + firstHits);

            // 移除方块，验证 ServerLevelBlockChangeMixin 增量刷新缓存后不会误报
            world.setBlockToAir(target.x(), target.y(), target.z());
            List<BlockPos> secondHits = runBlockSearch(server, body.getUniqueID(), world, base, Blocks.diamond_block);
            assertTrue(!secondHits.contains(target),
                "BlockSearch still reported removed diamond_block at " + target + " (mixin listener broken?)");
        } finally {
            world.setBlock(target.x(), target.y(), target.z(), savedBlock, savedMeta, 3);
        }
    }

    private static List<BlockPos> runBlockSearch(MinecraftServer server, UUID id, WorldServer world,
        BlockPos center, net.minecraft.block.Block block) {
        AtomicBoolean done = new AtomicBoolean(false);
        AtomicReference<List<BlockPos>> hits = new AtomicReference<>(List.of());
        BlockSearch.start(id, world, center, 10, 8, Set.of(block), result -> {
            hits.set(result.matches().stream().map(m -> m.pos()).toList());
            done.set(true);
        });
        for (int i = 0; i < MAX_SEARCH_TICKS && !done.get(); i++) {
            BlockSearch.tick(server);
        }
        assertTrue(done.get(), "BlockSearch did not finish within " + MAX_SEARCH_TICKS + " ticks");
        return hits.get();
    }

    static final class LuaE2ECheck {

        private final AtomicReference<String> receipt = new AtomicReference<>();
        private int ticks;

        void start(NumenPlayer body) {
            body.inventory.mainInventory[0] = new ItemStack(Items.iron_shovel);
            body.inventory.currentItem = 0;
            this.receipt.set(null);
            this.ticks = 0;
            String code = """
                local me = minecraft.self()
                assert(me and me.pos and me.hp, "self missing fields")
                local blk = minecraft.block({x = math.floor(me.pos.x), y = math.floor(me.pos.y) - 1, z = math.floor(me.pos.z)})
                assert(blk and blk.name, "block missing name")
                local cube = minecraft.shape.cuboid({x = 0, y = 0, z = 0}, {x = 1, y = 0, z = 1}):set("minecraft:stone")
                assert(#cube == 4, "expected 4 cells, got " .. tostring(#cube))
                local recs = minecraft.recipes("minecraft:stick")
                assert(recs and recs.recipes and #recs.recipes >= 1, "expected at least 1 stick recipe")
                local items = minecraft.items()
                local sawShovel = false
                for _, s in ipairs(items) do
                  if s.item == "minecraft:iron_shovel" then sawShovel = true end
                end
                assert(sawShovel, "missing iron_shovel in minecraft.items()")
                local info = minecraft.item_info("minecraft:iron_shovel")
                assert(info and info.facts and info.facts.item == "minecraft:iron_shovel", "unexpected item_info")
                return "lua_e2e_ok:" .. #cube .. ":" .. #recs.recipes
                """;
            ClientTransport noop = new ClientTransport() {
                @Override
                public void request(Request request, Consumer<String> done) {
                    done.accept(ApiReply.error(ErrorKind.FAILED, "no client in poc", null, null).toString());
                }

                @Override
                public void cancel(String callId) {}
            };
            ServerPrograms.launch(body, "poc-common-lua", code, noop, this.receipt::set);
        }

        boolean step() {
            this.ticks++;
            String r = this.receipt.get();
            if (r != null) {
                JsonObject json = JsonParser.parseString(r).getAsJsonObject();
                boolean ok = json.has("success") && json.get("success").getAsBoolean();
                String msg = json.has("message") ? json.get("message").getAsString() : "";
                assertTrue(ok && msg.contains("lua_e2e_ok:4:"), "CommonPocSuite Lua E2E failed: " + r);
                NumenMod.LOG.info("[NUMEN-POC] CommonPocSuite B (ServerPrograms Lua E2E) OK");
                return true;
            }
            if (this.ticks >= MAX_LUA_TICKS) {
                throw new AssertionError("CommonPocSuite Lua E2E timed out after " + MAX_LUA_TICKS + " ticks");
            }
            return false;
        }
    }

    static final class MoveDetourCheck {

        private final AtomicReference<String> receipt = new AtomicReference<>();
        private BlockPos startCell;
        private BlockPos goalCell;
        private BlockPos wallLow;
        private BlockPos wallHigh;
        private int ticks;
        private double startX;
        private double startZ;

        void start(MinecraftServer server, NumenPlayer body) {
            WorldServer world = body.getServerForPlayer();
            this.receipt.set(null);
            this.startCell = BlockPos.of(body.posX, body.posY, body.posZ);
            int y = this.startCell.y();
            int bx = this.startCell.x();
            int bz = this.startCell.z();

            // 清理一片 7x7 平地，确保地面实心、上方 3 格为空气
            for (int dx = -1; dx <= 5; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    world.setBlock(bx + dx, y - 1, bz + dz, Blocks.stone, 0, 3);
                    for (int dy = 0; dy <= 2; dy++) {
                        world.setBlockToAir(bx + dx, y + dy, bz + dz);
                    }
                }
            }
            // 在正前方第 2 格立 1x2 矮墙，左右两侧均畅通
            this.wallLow = new BlockPos(bx + 2, y, bz);
            this.wallHigh = new BlockPos(bx + 2, y + 1, bz);
            world.setBlock(this.wallLow.x(), this.wallLow.y(), this.wallLow.z(), Blocks.stone, 0, 3);
            world.setBlock(this.wallHigh.x(), this.wallHigh.y(), this.wallHigh.z(), Blocks.stone, 0, 3);

            this.goalCell = new BlockPos(bx + 4, y, bz);
            double spawnX = bx + 0.5D;
            double spawnZ = bz + 0.5D;
            body.playerNetServerHandler.setPlayerLocation(spawnX, y, spawnZ, -90.0F, 0.0F);
            body.posX = spawnX;
            body.posY = y;
            body.posZ = spawnZ;
            body.motionX = 0.0D;
            body.motionY = 0.0D;
            body.motionZ = 0.0D;
            body.onGround = true;
            this.startX = spawnX;
            this.startZ = spawnZ;
            this.ticks = 0;

            // 通过完整 ServerPrograms -> MoveApi.walk -> TaskFactory -> CompanionBrain 链路执行绕墙移动
            String code = "minecraft.walk({x = " + this.goalCell.x() + ", y = " + this.goalCell.y() + ", z = "
                + this.goalCell.z() + "})\nreturn \"walk_ok\"\n";
            ClientTransport noop = new ClientTransport() {
                @Override
                public void request(Request request, Consumer<String> done) {
                    done.accept(ApiReply.error(ErrorKind.FAILED, "no client in poc", null, null).toString());
                }

                @Override
                public void cancel(String callId) {}
            };
            UUID owner = body.getOwnerUuid() != null ? body.getOwnerUuid() : body.getUniqueID();
            ServerPrograms.run(
                body,
                body.getUniqueID(),
                owner,
                new ServerPrograms.Request(
                    Program.newId(),
                    code,
                    "poc-common-walk",
                    Modules.of(body.getUniqueID()),
                    true),
                noop,
                CallObserver.NONE,
                () -> {},
                outcome -> this.receipt.set(outcome.receipt()));
        }

        boolean step(NumenPlayer body) {
            this.ticks++;
            String r = this.receipt.get();
            if (r != null) {
                double distFromStart = Math.hypot(body.posX - this.startX, body.posZ - this.startZ);
                double distToGoal = Math.hypot(body.posX - (this.goalCell.x() + 0.5D), body.posZ - (this.goalCell.z() + 0.5D));
                cleanup(body, false);
                JsonObject json = JsonParser.parseString(r).getAsJsonObject();
                boolean ok = json.has("success") && json.get("success").getAsBoolean();
                String msg = json.has("message") ? json.get("message").getAsString() : "";
                assertTrue(ok && msg.contains("walk_ok"), "MoveTo wall-detour program failed: " + r);
                assertTrue(distFromStart > 2.5D,
                    "MoveTo wall-detour moved too little: " + distFromStart);
                assertTrue(distToGoal <= 1.8D,
                    "MoveTo wall-detour ended too far from goal: " + distToGoal);
                NumenMod.LOG.info(
                    "[NUMEN-POC] CommonPocSuite (21 tool groups + BlockSearch/Mixin + Lua E2E + MoveTo wall-detour) OK (ticks={}, disp={})",
                    this.ticks,
                    String.format("%.2f", distFromStart));
                return true;
            }
            if (this.ticks >= MAX_WALK_TICKS) {
                cleanup(body, true);
                throw new AssertionError(
                    "MoveTo wall-detour timed out after " + MAX_WALK_TICKS + " ticks at ("
                        + body.posX + "," + body.posY + "," + body.posZ + "), goal=" + this.goalCell);
            }
            return false;
        }

        private void cleanup(NumenPlayer body, boolean stopProgram) {
            if (stopProgram) {
                ServerPrograms.stop(body);
            }
            WorldServer world = body.getServerForPlayer();
            if (this.wallLow != null) {
                world.setBlockToAir(this.wallLow.x(), this.wallLow.y(), this.wallLow.z());
            }
            if (this.wallHigh != null) {
                world.setBlockToAir(this.wallHigh.x(), this.wallHigh.y(), this.wallHigh.z());
            }
            body.controls().releaseAll();
        }
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("CommonPocSuite failed: " + msg);
        }
    }
}
