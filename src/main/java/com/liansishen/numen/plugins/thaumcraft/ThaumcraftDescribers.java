package com.liansishen.numen.plugins.thaumcraft;

import java.util.Map;
import java.util.Optional;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.describe.Describer;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Doc;

import thaumcraft.api.IGoggles;
import thaumcraft.api.IScribeTools;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.nodes.INode;
import thaumcraft.api.nodes.IRevealer;
import thaumcraft.common.blocks.ItemJarFilled;
import thaumcraft.common.items.ItemEssence;
import thaumcraft.common.items.ItemResearchNotes;
import thaumcraft.common.items.relics.ItemThaumometer;
import thaumcraft.common.items.wands.ItemWandCasting;
import thaumcraft.common.lib.research.ResearchManager;
import thaumcraft.common.lib.research.ResearchNoteData;
import thaumcraft.common.tiles.TileAlchemyFurnace;
import thaumcraft.common.tiles.TileAlembic;
import thaumcraft.common.tiles.TileArcaneWorkbench;
import thaumcraft.common.tiles.TileCrucible;
import thaumcraft.common.tiles.TileEssentiaReservoir;
import thaumcraft.common.tiles.TileInfusionMatrix;
import thaumcraft.common.tiles.TileJarFillable;
import thaumcraft.common.tiles.TilePedestal;
import thaumcraft.common.tiles.TileResearchTable;
import thaumcraft.common.tiles.TileTube;
import thaumcraft.common.tiles.TileTubeFilter;
import thaumcraft.common.tiles.TileTubeValve;

/**
 * 神秘时代（Thaumcraft 4）物品与方块感知摘要回答者。
 *
 * <p>严格执行脱敏与视野约束：
 * <ul>
 *   <li>未扫描物品绝不暴露 {@code tcAspects}；</li>
 *   <li>未佩戴 {@link IRevealer} 且未手持 {@link ItemThaumometer} 时彻底隐藏灵气节点；</li>
 *   <li>未佩戴 {@link IGoggles} 时隐藏灵气节点精确要素、坩埚要素与储罐/蒸馏器精确数量；</li>
 *   <li>零硬依赖识别 {@code ThaumicTinkerer} 的共享研究书（仅按类全名与 {@code player} NBT）。</li>
 * </ul>
 */
final class ThaumcraftDescribers {

    private static final String SHARE_BOOK_CLASS = "thaumic.tinkerer.common.item.ItemShareBook";

    private ThaumcraftDescribers() {}

    static Describer<ItemStack> itemDescriber() {
        return Describer.of(NumenThaumcraft.NAMESPACE, ThaumcraftItemSummary.class, ThaumcraftDescribers::describeItem);
    }

    static Describer<BlockPos> blockDescriber() {
        return Describer.of(NumenThaumcraft.NAMESPACE, ThaumcraftBlockSummary.class, ThaumcraftDescribers::describeBlock);
    }

    static boolean canSeeAura(EntityPlayer player) {
        return ThaumcraftLookups.canSeeNodes(player);
    }

    static boolean canReadAuraDetails(EntityPlayer player) {
        return ThaumcraftLookups.canReadAuraDetails(player);
    }

    static boolean hasScannedStack(EntityPlayer player, ItemStack stack) {
        return ThaumcraftLookups.isItemScanned(player, stack);
    }

    public record ThaumcraftItemSummary(
        @Doc("True when this item is a Thaumcraft wand, staff, or sceptre.") Optional<Boolean> tcWand,
        @Doc("Wand subtype: wand, staff, or sceptre.") Optional<String> tcWandType,
        @Doc("Wand rod tag.") Optional<String> tcWandRod,
        @Doc("Wand cap tag.") Optional<String> tcWandCap,
        @Doc("Maximum Vis per primal aspect stored in this wand.") Optional<Double> tcVisMax,
        @Doc("Stored Vis per primal aspect in this wand (converted from centivis).") Optional<Map<String, Double>> tcVis,
        @Doc("Stored essentia aspects in a phial or filled warded jar.") Optional<Map<String, Integer>> tcEssentia,
        @Doc("Aspect filter label on a filled warded jar.") Optional<String> tcEssentiaFilter,
        @Doc("Research key on Thaumcraft research notes.") Optional<String> tcNoteKey,
        @Doc("True when Thaumcraft research notes are completed and ready to learn.") Optional<Boolean> tcNoteComplete,
        @Doc("Number of copies recorded on Thaumcraft research notes.") Optional<Integer> tcNoteCopies,
        @Doc("Thaumcraft tool role: thaumometer, goggles, revealer, or scribe_tools.") Optional<String> tcToolRole,
        @Doc("Remaining durability uses for scribe tools.") Optional<Integer> tcUsesLeft,
        @Doc("Player name stored inside a Thaumic Tinkerer Tome of Knowledge Sharing.") Optional<String> tcShareBookPlayer,
        @Doc("True if you have scanned this item with a Thaumometer.") Optional<Boolean> tcScanned,
        @Doc("Aspects of this item (only exposed after scanning with a Thaumometer).") Optional<Map<String, Integer>> tcAspects) {}

    private static ThaumcraftItemSummary describeItem(NumenPlayer her, ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return null;
        }
        Item item = stack.getItem();
        boolean isWand = item instanceof ItemWandCasting;
        boolean isPhial = item instanceof ItemEssence;
        boolean isJar = item instanceof ItemJarFilled;
        boolean isNote = item instanceof ItemResearchNotes;
        boolean isThaumometer = item instanceof ItemThaumometer;
        boolean isGoggles = item instanceof IGoggles;
        boolean isRevealer = item instanceof IRevealer;
        boolean isScribe = item instanceof IScribeTools;
        boolean isShareBook = SHARE_BOOK_CLASS.equals(item.getClass().getName());
        boolean scanned = ThaumcraftLookups.isItemScanned(her, stack);

        if (!isWand && !isPhial && !isJar && !isNote && !isThaumometer
            && !isGoggles && !isRevealer && !isScribe && !isShareBook && !scanned) {
            return null;
        }

        Optional<Boolean> tcWand = Optional.empty();
        Optional<String> tcWandType = Optional.empty();
        Optional<String> tcWandRod = Optional.empty();
        Optional<String> tcWandCap = Optional.empty();
        Optional<Double> tcVisMax = Optional.empty();
        Optional<Map<String, Double>> tcVis = Optional.empty();
        if (isWand) {
            ItemWandCasting wand = (ItemWandCasting) item;
            tcWand = Optional.of(Boolean.TRUE);
            String type = wand.isSceptre(stack) ? "sceptre" : (wand.isStaff(stack) ? "staff" : "wand");
            tcWandType = Optional.of(type);
            if (wand.getRod(stack) != null) {
                tcWandRod = Optional.of(wand.getRod(stack).getTag());
            }
            if (wand.getCap(stack) != null) {
                tcWandCap = Optional.of(wand.getCap(stack).getTag());
            }
            tcVisMax = Optional.of(ThaumcraftLogic.centivisToVis(wand.getMaxVis(stack)));
            AspectList vis = wand.getAllVis(stack);
            if (vis != null && vis.size() > 0) {
                tcVis = Optional.of(ThaumcraftLookups.aspectVisMapFromCentivis(vis));
            }
        }

        Optional<Map<String, Integer>> tcEssentia = Optional.empty();
        Optional<String> tcEssentiaFilter = Optional.empty();
        if (isPhial) {
            AspectList al = ((ItemEssence) item).getAspects(stack);
            if (al != null && al.size() > 0) {
                tcEssentia = Optional.of(ThaumcraftLookups.aspectMapFromList(al));
            }
        } else if (isJar) {
            ItemJarFilled jar = (ItemJarFilled) item;
            AspectList al = jar.getAspects(stack);
            if (al != null && al.size() > 0) {
                tcEssentia = Optional.of(ThaumcraftLookups.aspectMapFromList(al));
            }
            Aspect filter = jar.getFilter(stack);
            if (filter != null) {
                tcEssentiaFilter = Optional.of(filter.getTag());
            }
        }

        Optional<String> tcNoteKey = Optional.empty();
        Optional<Boolean> tcNoteComplete = Optional.empty();
        Optional<Integer> tcNoteCopies = Optional.empty();
        if (isNote) {
            ResearchNoteData data = ResearchManager.getData(stack);
            if (data != null) {
                if (data.key != null && !data.key.isEmpty()) {
                    tcNoteKey = Optional.of(data.key);
                }
                tcNoteComplete = Optional.of(data.isComplete());
                tcNoteCopies = Optional.of(data.copies);
            } else {
                tcNoteComplete = Optional.of(stack.getItemDamage() >= 64);
            }
        }

        Optional<String> tcToolRole = Optional.empty();
        Optional<Integer> tcUsesLeft = Optional.empty();
        if (isThaumometer) {
            tcToolRole = Optional.of("thaumometer");
        } else if (isGoggles) {
            tcToolRole = Optional.of("goggles");
        } else if (isRevealer) {
            tcToolRole = Optional.of("revealer");
        } else if (isScribe) {
            tcToolRole = Optional.of("scribe_tools");
            if (stack.getMaxDamage() > 0) {
                tcUsesLeft = Optional.of(Math.max(0, stack.getMaxDamage() - stack.getItemDamage()));
            }
        }

        Optional<String> tcShareBookPlayer = Optional.empty();
        if (isShareBook && stack.hasTagCompound()) {
            NBTTagCompound tag = stack.getTagCompound();
            if (tag.hasKey("player")) {
                String owner = tag.getString("player");
                if (owner != null && !owner.isBlank()) {
                    tcShareBookPlayer = Optional.of(owner);
                }
            }
        }

        Optional<Boolean> tcScanned = scanned ? Optional.of(Boolean.TRUE) : Optional.empty();
        Optional<Map<String, Integer>> tcAspects = Optional.empty();
        if (scanned) {
            AspectList objAspects = ThaumcraftLookups.readItemAspects(stack);
            if (objAspects != null && objAspects.size() > 0) {
                tcAspects = Optional.of(ThaumcraftLookups.aspectMapFromList(objAspects));
            }
        }

        return new ThaumcraftItemSummary(
            tcWand, tcWandType, tcWandRod, tcWandCap, tcVisMax, tcVis,
            tcEssentia, tcEssentiaFilter,
            tcNoteKey, tcNoteComplete, tcNoteCopies,
            tcToolRole, tcUsesLeft, tcShareBookPlayer,
            tcScanned, tcAspects);
    }

    public record ThaumcraftBlockSummary(
        @Doc("Thaumcraft block kind: node, arcane_workbench, crucible, research_table, jar, essentia_reservoir, essentia_tube, alchemy_furnace, alembic, pedestal, or infusion_matrix.") String tcKind,
        @Doc("Aura node type (visible with Thaumometer or Revealer).") Optional<String> tcNodeType,
        @Doc("Aura node modifier (visible with Thaumometer or Revealer).") Optional<String> tcNodeModifier,
        @Doc("True when exact aspect details are hidden because you are not wearing Goggles of Revealing.") Optional<Boolean> tcDetailsHidden,
        @Doc("True when this node has already been scanned.") Optional<Boolean> tcScanned,
        @Doc("Current aspects (only visible with Goggles of Revealing).") Optional<Map<String, Integer>> tcAspects,
        @Doc("Base/max aspects of an aura node (only visible with Goggles of Revealing).") Optional<Map<String, Integer>> tcNodeBase,
        @Doc("True when an arcane workbench currently holds a wand in slot 10.") Optional<Boolean> tcHasWand,
        @Doc("Previewed crafting result item key on an arcane workbench.") Optional<String> tcResult,
        @Doc("Water stored inside a crucible (mB).") Optional<Integer> tcWaterMb,
        @Doc("Water tank capacity of a crucible (mB).") Optional<Integer> tcWaterCapacityMb,
        @Doc("Current crucible heat (boils at 151+).") Optional<Integer> tcHeat,
        @Doc("True when the crucible is boiling and ready for alchemy.") Optional<Boolean> tcBoiling,
        @Doc("Essentia label/filter on a jar, alembic, or filter tube.") Optional<String> tcEssentiaFilter,
        @Doc("True when a jar is a void jar.") Optional<Boolean> tcVoidJar,
        @Doc("True when an alchemy furnace is actively burning fuel.") Optional<Boolean> tcBurning,
        @Doc("Item key currently resting on an infusion pedestal.") Optional<String> tcPedestalItem,
        @Doc("True when an infusion matrix is validly assembled/active.") Optional<Boolean> tcActive,
        @Doc("True when an infusion matrix is currently running an infusion.") Optional<Boolean> tcCrafting,
        @Doc("Remaining ink uses of scribing tools in a research table.") Optional<Integer> tcScribeUsesLeft,
        @Doc("Research key on notes placed in a research table.") Optional<String> tcNoteKey,
        @Doc("True when research notes in a research table are completed.") Optional<Boolean> tcNoteComplete,
        @Doc("True when an essentia valve tube currently allows flow.") Optional<Boolean> tcAllowFlow,
        @Doc("Current venting timer (> 0 means clogged/venting essentia tube).") Optional<Integer> tcVenting) {}

    private static ThaumcraftBlockSummary describeBlock(NumenPlayer her, BlockPos pos) {
        WorldServer world = her.getServerForPlayer();
        TileEntity te = world.getTileEntity(pos.x(), pos.y(), pos.z());
        if (te == null) {
            return null;
        }
        boolean seeDetails = canReadAuraDetails(her);

        if (te instanceof INode node) {
            if (!canSeeAura(her)) {
                return null;
            }
            Optional<String> nodeType = node.getNodeType() != null ? Optional.of(node.getNodeType().name()) : Optional.empty();
            Optional<String> nodeMod = node.getNodeModifier() != null ? Optional.of(node.getNodeModifier().name()) : Optional.empty();
            boolean scanned = ThaumcraftLookups.isNodeScanned(her, node);
            Optional<Map<String, Integer>> cur = seeDetails
                ? Optional.of(ThaumcraftLookups.aspectMapFromList(node.getAspects()))
                : Optional.empty();
            Optional<Map<String, Integer>> base = seeDetails
                ? Optional.of(ThaumcraftLookups.aspectMapFromList(node.getAspectsBase()))
                : Optional.empty();
            return new ThaumcraftBlockSummary(
                "node", nodeType, nodeMod, seeDetails ? Optional.empty() : Optional.of(Boolean.TRUE),
                Optional.of(scanned), cur, base,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileArcaneWorkbench wb) {
            ItemStack wand = wb.getStackInSlot(10);
            ItemStack out = wb.getStackInSlot(9);
            boolean hasWand = !Stacks.isEmpty(wand) && wand.getItem() instanceof ItemWandCasting;
            Optional<String> res = !Stacks.isEmpty(out) ? Optional.of(ThaumcraftLookups.itemKey(out)) : Optional.empty();
            return new ThaumcraftBlockSummary(
                "arcane_workbench", Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(hasWand), res,
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileCrucible crucible) {
            int water = crucible.tank != null ? crucible.tank.getFluidAmount() : 0;
            int cap = crucible.tank != null ? crucible.tank.getCapacity() : 1000;
            int heat = crucible.heat;
            boolean boiling = ThaumcraftLookups.isCrucibleBoiling(crucible);
            Optional<Map<String, Integer>> aspects = seeDetails
                ? Optional.of(ThaumcraftLookups.aspectMapFromList(crucible.aspects))
                : Optional.empty();
            return new ThaumcraftBlockSummary(
                "crucible", Optional.empty(), Optional.empty(),
                seeDetails ? Optional.empty() : Optional.of(Boolean.TRUE),
                Optional.empty(), aspects, Optional.empty(),
                Optional.empty(), Optional.empty(),
                Optional.of(water), Optional.of(cap), Optional.of(heat), Optional.of(boiling),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileResearchTable rt) {
            ItemStack scribe = rt.getStackInSlot(0);
            Optional<Integer> usesLeft = (!Stacks.isEmpty(scribe) && scribe.getItem() instanceof IScribeTools && scribe.getMaxDamage() > 0)
                ? Optional.of(Math.max(0, scribe.getMaxDamage() - scribe.getItemDamage()))
                : Optional.empty();
            ItemStack note = rt.getStackInSlot(1);
            Optional<String> noteKey = Optional.empty();
            Optional<Boolean> noteComplete = Optional.empty();
            if (!Stacks.isEmpty(note) && note.getItem() instanceof ItemResearchNotes) {
                ResearchNoteData data = ResearchManager.getData(note);
                if (data != null) {
                    if (data.key != null && !data.key.isEmpty()) {
                        noteKey = Optional.of(data.key);
                    }
                    noteComplete = Optional.of(data.isComplete());
                } else {
                    noteComplete = Optional.of(note.getItemDamage() >= 64);
                }
            }
            return new ThaumcraftBlockSummary(
                "research_table", Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                usesLeft, noteKey, noteComplete, Optional.empty(), Optional.empty());
        }

        if (te instanceof TileJarFillable jar) {
            Optional<String> filter = jar.aspectFilter != null ? Optional.of(jar.aspectFilter.getTag()) : Optional.empty();
            Optional<Map<String, Integer>> aspects = (seeDetails && jar.aspect != null && jar.amount > 0)
                ? Optional.of(Map.of(jar.aspect.getTag(), jar.amount))
                : Optional.empty();
            boolean isVoid = te instanceof thaumcraft.common.tiles.TileJarFillableVoid;
            return new ThaumcraftBlockSummary(
                "jar", Optional.empty(), Optional.empty(),
                seeDetails ? Optional.empty() : Optional.of(Boolean.TRUE),
                Optional.empty(), aspects, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), filter, Optional.of(isVoid),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileEssentiaReservoir reservoir) {
            Optional<Map<String, Integer>> aspects = seeDetails
                ? Optional.of(ThaumcraftLookups.aspectMapFromList(reservoir.essentia))
                : Optional.empty();
            return new ThaumcraftBlockSummary(
                "essentia_reservoir", Optional.empty(), Optional.empty(),
                seeDetails ? Optional.empty() : Optional.of(Boolean.TRUE),
                Optional.empty(), aspects, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileTube tube) {
            Optional<Boolean> allowFlow = te instanceof TileTubeValve valve
                ? Optional.of(valve.allowFlow)
                : Optional.empty();
            Optional<String> filter = (te instanceof TileTubeFilter ft && ft.aspectFilter != null)
                ? Optional.of(ft.aspectFilter.getTag())
                : Optional.empty();
            int vent = ThaumcraftPhase2Lookups.readTubeVenting(tube);
            Optional<Integer> venting = vent > 0 ? Optional.of(vent) : Optional.empty();
            return new ThaumcraftBlockSummary(
                "essentia_tube", Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), filter, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), allowFlow, venting);
        }

        if (te instanceof TileAlchemyFurnace furnace) {
            Optional<Map<String, Integer>> aspects = seeDetails
                ? Optional.of(ThaumcraftLookups.aspectMapFromList(furnace.aspects))
                : Optional.empty();
            return new ThaumcraftBlockSummary(
                "alchemy_furnace", Optional.empty(), Optional.empty(),
                seeDetails ? Optional.empty() : Optional.of(Boolean.TRUE),
                Optional.empty(), aspects, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.of(furnace.isBurning()), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileAlembic alembic) {
            Optional<String> filter = alembic.aspectFilter != null ? Optional.of(alembic.aspectFilter.getTag()) : Optional.empty();
            Optional<Map<String, Integer>> aspects = (seeDetails && alembic.aspect != null && alembic.amount > 0)
                ? Optional.of(Map.of(alembic.aspect.getTag(), alembic.amount))
                : Optional.empty();
            return new ThaumcraftBlockSummary(
                "alembic", Optional.empty(), Optional.empty(),
                seeDetails ? Optional.empty() : Optional.of(Boolean.TRUE),
                Optional.empty(), aspects, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), filter, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TilePedestal pedestal) {
            ItemStack held = pedestal.getStackInSlot(0);
            Optional<String> key = !Stacks.isEmpty(held) ? Optional.of(ThaumcraftLookups.itemKey(held)) : Optional.empty();
            return new ThaumcraftBlockSummary(
                "pedestal", Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), key, Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        if (te instanceof TileInfusionMatrix matrix) {
            return new ThaumcraftBlockSummary(
                "infusion_matrix", Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(matrix.active), Optional.of(matrix.crafting),
                Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        return null;
    }
}
