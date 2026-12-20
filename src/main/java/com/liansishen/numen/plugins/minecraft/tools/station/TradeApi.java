package com.liansishen.numen.plugins.minecraft.tools.station;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.Entity;
import net.minecraft.entity.IMerchant;
import net.minecraft.inventory.ContainerMerchant;
import net.minecraft.inventory.InventoryMerchant;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.village.MerchantRecipe;
import net.minecraft.village.MerchantRecipeList;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.StackLabel;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.EntityRef;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Omitted;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.Positional;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;
import com.liansishen.numen.plugins.minecraft.PlayerInv;
import com.liansishen.numen.plugins.minecraft.task.station.StationTaskRecord.Deed;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 村民交易工具 API：使用 {@link IMerchant#getRecipes(net.minecraft.entity.player.EntityPlayer)}、
 * {@link ContainerMerchant}、{@link InventoryMerchant} 与 {@link MerchantRecipe}。
 */
public final class TradeApi {

    private static final String KIND = "trader";
    private static final int PAY_A = 0;
    private static final int PAY_B = 1;
    private static final int RESULT = 2;

    private TradeApi() {}

    public static void install(NumenApi numen) {
        numen.api(TradeApi.class);
    }

    @Doc("One trade a villager offers.")
    public record TradeOffer(@Doc("Its number, from 1: what minecraft.trade takes.") int offer,
                             @Doc("What it asks for: one stack, or two.") List<Stations.Product> asks,
                             @Doc("What it gives.") Stations.Product gives,
                             @Doc("Sold out: trade is disabled.") boolean soldOut) {}

    @Doc("Everything a trader offers.")
    public record TradeOffers(List<TradeOffer> offers) {}

    @Doc("What trading got you.")
    public record Bought(@Doc("How many times the trade was made.") int trades,
                         @Doc("What you got, all of them together.") Stations.Product got,
                         @Doc("Why it made fewer than asked: sold out, or out of payment. Absent when it made them "
                             + "all.") Optional<String> stopped) {}

    public record Trader(@Doc("The villager: an Entity from minecraft.entities, or its id (villager@3f9a1c).") EntityRef trader) {}

    @Fn("Every trade a villager offers.")
    @Example("for _, o in ipairs(minecraft.trade_offers(\"villager@3f9a1c\").offers) do print(o.offer, o.gives.item, o.sold_out) end")
    @Note("Walks up to the trader when it is out of reach, reads its trades and steps back out of the trade; nothing "
        + "is bought.")
    @SeeAlso("minecraft.trade")
    public static Pending<TradeOffers> tradeOffers(ServerCall call, Trader args) {
        Entity trader = call.entity(args.trader());
        if (!(trader instanceof IMerchant merchant)) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, args.trader() + " is not a merchant", null);
        }
        AtomicReference<TradeOffers> read = new AtomicReference<>();
        return Stations.at(call, args.trader(), ContainerMerchant.class, KIND, List.of(new Deed((menu, her) -> {
            read.set(read(merchant, her));
            return "read its " + read.get().offers().size() + " trades";
        })), read::get);
    }

    public record Buy(@Doc("The villager: an Entity from minecraft.entities, or its id (villager@3f9a1c).") EntityRef trader,
                      @Doc("Which trade, by its number in minecraft.trade_offers.") int offer,
                      @Doc("How many times to make it.") @Omitted("once") @Positional Optional<Integer> times) {}

    @Fn("Make one of a trader's trades, once or several times, paying from your inventory.")
    @Example("minecraft.trade(\"villager@3f9a1c\", 1)")
    @Example("local b = minecraft.trade(\"villager@3f9a1c\", 2, 4) print(b.trades, b.got.count)")
    @Note("Walks up to the trader when it is out of reach and makes the trade times times; what you get goes into "
        + "your inventory.")
    @Note("Returns how many trades were made and what you got. It makes fewer than asked, and says why in stopped, "
        + "when the trade sells out or your payment runs out on the way.")
    @SeeAlso("minecraft.trade_offers")
    public static Pending<Bought> trade(ServerCall call, Buy args) {
        Entity trader = call.entity(args.trader());
        if (!(trader instanceof IMerchant merchant)) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, args.trader() + " is not a merchant", null);
        }
        int n = args.offer();
        if (n < 1) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "trades are numbered from 1; " + n + " is not one",
                Call.of("minecraft.trade_offers", args.trader()));
        }
        Integer times = Stations.count("times", args.times());
        AtomicReference<Bought> bought = new AtomicReference<>();
        return Stations.at(call, args.trader(), ContainerMerchant.class, KIND, List.of(new Deed((menu, her) ->
            buy((ContainerMerchant) menu, merchant, her, n, times == null ? 1 : times,
                Call.of("minecraft.trade_offers", args.trader()), bought))), bought::get);
    }

    @SuppressWarnings("unchecked")
    private static List<MerchantRecipe> listOffers(IMerchant merchant, NumenPlayer her) {
        MerchantRecipeList list = merchant.getRecipes(her);
        return list == null ? List.of() : new ArrayList<>((List<MerchantRecipe>) list);
    }

    private static TradeOffers read(IMerchant merchant, NumenPlayer her) {
        List<MerchantRecipe> offers = listOffers(merchant, her);
        List<TradeOffer> trades = new ArrayList<>();
        for (int i = 0; i < offers.size(); i++) {
            MerchantRecipe offer = offers.get(i);
            List<Stations.Product> asks = new ArrayList<>();
            asks.add(Stations.product(her, offer.getItemToBuy()));
            if (offer.hasSecondItemToBuy() && !Stacks.isEmpty(offer.getSecondItemToBuy())) {
                asks.add(Stations.product(her, offer.getSecondItemToBuy()));
            }
            trades.add(new TradeOffer(i + 1, asks, Stations.product(her, offer.getItemToSell()),
                offer.isRecipeDisabled()));
        }
        return new TradeOffers(trades);
    }

    private static String buy(ContainerMerchant menu, IMerchant merchant, NumenPlayer her, int n, int times,
                              String offersCall, AtomicReference<Bought> into) {
        List<MerchantRecipe> offers = listOffers(merchant, her);
        if (n > offers.size()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "this trader offers " + offers.size() + " trades; " + n
                + " is not one of them", offersCall);
        }
        MerchantRecipe offer = offers.get(n - 1);
        InventoryMerchant table = menu.getMerchantInventory();
        ItemStack given = offer.getItemToSell().copy();
        int payA = carried(her, offer.getItemToBuy());
        int payB = carried(her, offer.getSecondItemToBuy());
        int made = 0;
        int got = 0;
        String stopped = null;
        try {
            while (made < times) {
                if (offer.isRecipeDisabled()) {
                    if (made == 0) {
                        settle(menu, her);
                        throw refused(her, n, offer, offersCall);
                    }
                    stopped = "sold out";
                    break;
                }
                if (!fillPayment(menu, her, PAY_A, offer.getItemToBuy())
                    || (offer.hasSecondItemToBuy() && !fillPayment(menu, her, PAY_B, offer.getSecondItemToBuy()))) {
                    settle(menu, her);
                    if (made == 0) {
                        throw refused(her, n, offer, offersCall);
                    }
                    stopped = "out of payment";
                    break;
                }
                menu.setCurrentRecipeIndex(n - 1);
                table.resetRecipeAndSlots();
                ItemStack result = menu.getSlot(RESULT).getStack();
                if (Stacks.isEmpty(result)) {
                    settle(menu, her);
                    if (made == 0) {
                        throw refused(her, n, offer, offersCall);
                    }
                    stopped = offer.isRecipeDisabled() ? "sold out" : "out of payment";
                    break;
                }
                if (room(menu, her, result) < result.stackSize) {
                    throw new ApiError(ErrorKind.FAILED, "your inventory has no room for " + StackLabel.brief(her, result)
                        + " x" + result.stackSize + (made == 0 ? "" : " (after " + made + " of " + times
                        + " trades, which got you " + got + ")"), null);
                }
                menu.slotClick(RESULT, 0, 0, her);
                ItemStack held = her.inventory.getItemStack();
                if (!Stacks.isEmpty(held)) {
                    got += held.stackSize;
                }
                stow(menu, her);
                made++;
            }
        } finally {
            settle(menu, her);
        }
        into.set(new Bought(made, Stations.product(her, given, got), Optional.ofNullable(stopped)));
        List<String> paid = new ArrayList<>();
        paid(paid, her, offer.getItemToBuy(), payA - carried(her, offer.getItemToBuy()));
        paid(paid, her, offer.getSecondItemToBuy(), payB - carried(her, offer.getSecondItemToBuy()));
        return "made trade " + n + " " + made + " time" + (made == 1 ? "" : "s") + ": paid " + String.join(" and ", paid)
            + ", got " + got + " " + StackLabel.brief(given, into.get().got().asked())
            + (stopped == null ? "" : "; stopped there: " + stopped);
    }

    /** 从玩家背包往指定付款格搬入至少 {@code cost.stackSize} 个匹配物品。 */
    @SuppressWarnings("unchecked")
    private static boolean fillPayment(ContainerMerchant menu, NumenPlayer her, int targetSlot, ItemStack cost) {
        if (Stacks.isEmpty(cost)) {
            return true;
        }
        ItemStack existing = menu.getSlot(targetSlot).getStack();
        int have = Stacks.isEmpty(existing) ? 0 : (sameItem(existing, cost) ? existing.stackSize : 0);
        if (have >= cost.stackSize) {
            return true;
        }
        if (!Stacks.isEmpty(existing) && !sameItem(existing, cost)) {
            menu.slotClick(targetSlot, 0, 1, her);
            have = 0;
        }
        List<Slot> slots = menu.inventorySlots;
        for (Slot slot : slots) {
            if (have >= cost.stackSize) {
                break;
            }
            if (slot.inventory != her.inventory || !slot.getHasStack()) {
                continue;
            }
            ItemStack stack = slot.getStack();
            if (!sameItem(stack, cost)) {
                continue;
            }
            int move = Math.min(stack.stackSize, cost.stackSize - have);
            menu.slotClick(slot.slotNumber, 0, 0, her);
            for (int i = 0; i < move; i++) {
                menu.slotClick(targetSlot, 1, 0, her);
            }
            if (!Stacks.isEmpty(her.inventory.getItemStack())) {
                menu.slotClick(slot.slotNumber, 0, 0, her);
            }
            ItemStack now = menu.getSlot(targetSlot).getStack();
            have = Stacks.isEmpty(now) ? 0 : now.stackSize;
        }
        return have >= cost.stackSize;
    }

    private static boolean sameItem(ItemStack a, ItemStack b) {
        if (Stacks.isEmpty(a) || Stacks.isEmpty(b)) {
            return false;
        }
        return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage()
            && ItemStack.areItemStackTagsEqual(a, b);
    }

    private static ApiError refused(NumenPlayer her, int n, MerchantRecipe offer, String offersCall) {
        if (offer.isRecipeDisabled()) {
            return new ApiError(ErrorKind.FAILED, "trade " + n + " is sold out", offersCall);
        }
        List<String> asks = new ArrayList<>();
        for (ItemStack cost : new ItemStack[] {offer.getItemToBuy(), offer.getSecondItemToBuy()}) {
            if (!Stacks.isEmpty(cost)) {
                asks.add(cost.stackSize + " " + StackLabel.brief(her, cost) + " (you carry " + carried(her, cost) + ")");
            }
        }
        return new ApiError(ErrorKind.NO_MATERIAL, "trade " + n + " asks for " + String.join(" and ", asks), offersCall);
    }

    private static int carried(NumenPlayer her, ItemStack cost) {
        return Stacks.isEmpty(cost) ? 0 : PlayerInv.carriedCount(her.inventory, cost.getItem());
    }

    private static void paid(List<String> into, NumenPlayer her, ItemStack cost, int count) {
        if (!Stacks.isEmpty(cost) && count > 0) {
            into.add(count + " " + StackLabel.brief(her, cost));
        }
    }

    @SuppressWarnings("unchecked")
    private static int room(ContainerMerchant menu, NumenPlayer her, ItemStack stack) {
        int room = 0;
        for (Slot slot : (List<Slot>) menu.inventorySlots) {
            if (slot.inventory != her.inventory) {
                continue;
            }
            ItemStack there = slot.getStack();
            if (Stacks.isEmpty(there)) {
                room += Math.min(slot.getSlotStackLimit(), stack.getMaxStackSize());
            } else if (sameItem(there, stack)) {
                room += Math.min(slot.getSlotStackLimit(), there.getMaxStackSize()) - there.stackSize;
            }
        }
        return room;
    }

    @SuppressWarnings("unchecked")
    private static void stow(ContainerMerchant menu, NumenPlayer her) {
        for (boolean merging : new boolean[] {true, false}) {
            for (Slot slot : (List<Slot>) menu.inventorySlots) {
                ItemStack held = her.inventory.getItemStack();
                if (Stacks.isEmpty(held)) {
                    return;
                }
                if (slot.inventory != her.inventory) {
                    continue;
                }
                ItemStack there = slot.getStack();
                boolean fits = merging
                    ? (!Stacks.isEmpty(there) && sameItem(there, held)
                        && there.stackSize < Math.min(slot.getSlotStackLimit(), there.getMaxStackSize()))
                    : Stacks.isEmpty(there);
                if (fits) {
                    menu.slotClick(slot.slotNumber, 0, 0, her);
                }
            }
        }
    }

    private static void settle(ContainerMerchant menu, NumenPlayer her) {
        for (int slot : new int[] {PAY_A, PAY_B}) {
            if (menu.getSlot(slot).getHasStack()) {
                menu.slotClick(slot, 0, 1, her);
            }
        }
    }
}
