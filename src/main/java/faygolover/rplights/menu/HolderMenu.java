package faygolover.rplights.menu;

import faygolover.rplights.item.HolderItem;
import faygolover.rplights.registry.LightItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Окно пенала и кольца: ячейки хранилища сверху, инвентарь игрока снизу. Сам предмет-хранилище взять нельзя. */
public class HolderMenu extends AbstractContainerMenu {
    private final Inventory inv;
    private final int holderIndex;
    private final HolderItem item;
    private final SimpleContainer box;
    private final int boxSlots;
    private boolean loading = true;

    public HolderMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, buf.readVarInt());
    }

    public HolderMenu(int id, Inventory inv, int holderIndex) {
        super(LightItems.HOLDER_MENU.get(), id);
        this.inv = inv;
        this.holderIndex = holderIndex;
        ItemStack held = inv.getItem(holderIndex);
        this.item = held.getItem() instanceof HolderItem h ? h : (HolderItem) LightItems.MARKER_CASE.get();
        this.boxSlots = item.slots();
        this.box = new SimpleContainer(boxSlots);
        ItemStack[] loaded = HolderItem.load(held, boxSlots);
        for (int i = 0; i < boxSlots; i++) box.setItem(i, loaded[i]);

        int perRow = Math.min(5, boxSlots);
        int rows = (boxSlots + perRow - 1) / perRow;
        int left = 8 + (9 - perRow) * 9;
        for (int i = 0; i < boxSlots; i++) {
            addSlot(new BoxSlot(box, i, left + (i % perRow) * 18, 18 + (i / perRow) * 18));
        }
        int base = 14 + rows * 18 + 18;
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++) addSlot(playerSlot(9 + r * 9 + c, 8 + c * 18, base + r * 18));
        for (int c = 0; c < 9; c++) addSlot(playerSlot(c, 8 + c * 18, base + 58));
        loading = false;
    }

    public static int imageHeight(int boxSlots) {
        int perRow = Math.min(5, boxSlots);
        int rows = (boxSlots + perRow - 1) / perRow;
        return 14 + rows * 18 + 18 + 58 + 18 + 8;
    }

    public int boxSlots() {
        return boxSlots;
    }

    private Slot playerSlot(int index, int x, int y) {
        if (index == holderIndex) {
            return new Slot(inv, index, x, y) {
                @Override
                public boolean mayPickup(Player p) {
                    return false;
                }

                @Override
                public boolean mayPlace(ItemStack s) {
                    return false;
                }
            };
        }
        return new Slot(inv, index, x, y);
    }

    private int total() {
        int n = 0;
        for (int i = 0; i < boxSlots; i++) n += box.getItem(i).getCount();
        return n;
    }

    private void saveBox() {
        ItemStack held = inv.getItem(holderIndex);
        if (!(held.getItem() instanceof HolderItem)) return;
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < boxSlots; i++) l.add(box.getItem(i));
        HolderItem.save(held, l);
    }

    @Override
    public void slotsChanged(Container c) {
        super.slotsChanged(c);
        if (!loading && c == box && !inv.player.level().isClientSide) saveBox();
    }

    @Override
    public void removed(Player p) {
        super.removed(p);
        if (!p.level().isClientSide) saveBox();
    }

    @Override
    public boolean stillValid(Player p) {
        return inv.getItem(holderIndex).getItem() == item;
    }

    @Override
    public ItemStack quickMoveStack(Player p, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < boxSlots) {
            if (!moveItemStackTo(stack, boxSlots, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (!item.accepts(stack)) return ItemStack.EMPTY;
            if (!intoBox(stack)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    /** Кладёт в ячейки хранилища, сколько позволяет общий предел. */
    private boolean intoBox(ItemStack stack) {
        int room = item.capacity() - total();
        boolean moved = false;
        for (int pass = 0; pass < 2 && room > 0 && !stack.isEmpty(); pass++) {
            for (int i = 0; i < boxSlots && room > 0 && !stack.isEmpty(); i++) {
                ItemStack in = box.getItem(i);
                if (pass == 0 ? (!in.isEmpty() && ItemStack.isSameItemSameTags(in, stack)) : in.isEmpty()) {
                    int n = Math.min(Math.min(room, stack.getCount()), stack.getMaxStackSize() - in.getCount());
                    if (n <= 0) continue;
                    if (in.isEmpty()) box.setItem(i, stack.copyWithCount(n));
                    else in.grow(n);
                    stack.shrink(n);
                    room -= n;
                    moved = true;
                    box.setChanged();
                }
            }
        }
        return moved;
    }

    private final class BoxSlot extends Slot {
        BoxSlot(Container c, int i, int x, int y) {
            super(c, i, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack s) {
            return item.accepts(s);
        }

        @Override
        public int getMaxStackSize(ItemStack s) {
            int others = total() - getItem().getCount();
            return Math.max(0, Math.min(s.getMaxStackSize(), item.capacity() - others));
        }
    }
}
