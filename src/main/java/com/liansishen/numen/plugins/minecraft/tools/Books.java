package com.liansishen.numen.plugins.minecraft.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

import com.liansishen.numen.api.compat.McRegistries;
import com.liansishen.numen.api.entity.BodyAction;
import com.liansishen.numen.api.entity.Hotbar;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.entity.Stacks;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.plugins.minecraft.nav.NavText;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 书与笔 / 成书读写工具（基于 {@link NBTTagCompound}）。
 */
public final class Books {

    private static final int MAX_PAGES = 50;
    private static final int MAX_PAGE_LEN = 256;
    private static final int MAX_TITLE_LEN = 16;

    private Books() {}

    @Doc("A book and quill or a written book, read.")
    public record Book(
        String item,
        Optional<String> title,
        Optional<String> author,
        List<String> pages,
        boolean signed) {}

    public static Optional<Book> read(ItemStack stack) {
        if (Stacks.isEmpty(stack)) {
            return Optional.empty();
        }
        Item item = stack.getItem();
        if (item != Items.writable_book && item != Items.written_book) {
            return Optional.empty();
        }
        String id = McRegistries.itemId(item);
        NBTTagCompound tag = stack.getTagCompound();
        List<String> pages = new ArrayList<>();
        if (tag != null && tag.hasKey("pages", 9)) {
            NBTTagList list = tag.getTagList("pages", 8);
            for (int i = 0; i < list.tagCount(); i++) {
                pages.add(list.getStringTagAt(i));
            }
        }
        if (item == Items.writable_book) {
            return Optional.of(new Book(id, Optional.empty(), Optional.empty(), pages, false));
        }
        Optional<String> title = tag != null && tag.hasKey("title", 8) ? Optional.of(tag.getString("title")) : Optional.empty();
        Optional<String> author = tag != null && tag.hasKey("author", 8) ? Optional.of(tag.getString("author")) : Optional.empty();
        return Optional.of(new Book(id, title, author, pages, true));
    }

    public static List<Book> carried(NumenPlayer her, Item item) {
        if (item != Items.writable_book && item != Items.written_book) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "only a book and quill or a written book can be read",
                Call.of("minecraft.read_book", "minecraft:written_book"));
        }
        InventoryPlayer inv = her.inventory;
        List<Book> out = new ArrayList<>();
        for (int i = 0; i < inv.getSizeInventory(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!Stacks.isEmpty(s) && s.getItem() == item) {
                read(s).ifPresent(out::add);
            }
        }
        return out;
    }

    public static Pending<Book> write(NumenPlayer her, List<String> pages, String title) {
        if (pages.size() > MAX_PAGES || pages.stream().anyMatch(p -> p.length() > MAX_PAGE_LEN)) {
            throw new ApiError(
                ErrorKind.BAD_ARGUMENT,
                "a book holds at most " + MAX_PAGES + " pages of " + MAX_PAGE_LEN + " characters",
                null);
        }
        if (title != null && (title.isBlank() || title.length() > MAX_TITLE_LEN)) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "a title is 1 to " + MAX_TITLE_LEN + " characters", null);
        }
        Hotbar.Grip grip = her.hotbar().grip(Stacks.Which.of(Items.writable_book));
        if (!grip.ready()) {
            throw new ApiError(ErrorKind.NOT_FOUND, "you carry no book and quill", Call.of("minecraft.make", "minecraft:writable_book"));
        }
        int slot = her.inventory.currentItem;
        ItemStack stack = her.inventory.getStackInSlot(slot);
        if (Stacks.isEmpty(stack) || stack.getItem() != Items.writable_book) {
            throw new ApiError(ErrorKind.FAILED, "held item is no longer a book and quill", null);
        }
        NBTTagCompound tag = stack.hasTagCompound() ? stack.getTagCompound() : new NBTTagCompound();
        NBTTagList list = new NBTTagList();
        for (String page : pages) {
            list.appendTag(new NBTTagString(page));
        }
        tag.setTag("pages", list);
        if (title != null) {
            ItemStack signed = new ItemStack(Items.written_book, stack.stackSize);
            tag.setString("author", her.getCommandSenderName());
            tag.setString("title", title);
            signed.setTagCompound(tag);
            her.inventory.setInventorySlotContents(slot, signed);
        } else {
            stack.setTagCompound(tag);
        }
        her.inventory.markDirty();
        Book result = read(her.inventory.getStackInSlot(slot)).orElseThrow();
        Pending<Book> out = Pending.create();
        BodyAction moved = grip.action();
        out.report(
            (moved == null ? "" : NavText.actions(her, List.of(moved)) + "; ") + "wrote " + pages.size()
                + " pages" + (title == null ? " into the book and quill" : " and signed it \"" + title + "\"")
                + " in hotbar slot " + slot + ".");
        out.complete(result);
        return out;
    }
}
