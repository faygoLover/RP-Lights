package faygolover.rplights.item;

import faygolover.rplights.menu.HolderMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * Пенал для маркеров и кольцо для ХИС: мини-инвентарь на несколько ячеек. ПКМ в руке открывает окно, внутри — только
 * подходящие предметы ({@code accepts}), всего не больше {@code capacity} штук. Содержимое — NBT {@code Held}: список
 * стопок, у каждой номер ячейки {@code Slot} (старый формат без номеров читается подряд).
 */
public class HolderItem extends Item {
    public static final String KEY = "Held";

    private final int slots;
    private final int capacity;
    private final Predicate<ItemStack> accepts;
    private final String id;

    public HolderItem(Properties props, String id, int slots, int capacity, Predicate<ItemStack> accepts) {
        super(props);
        this.id = id;
        this.slots = slots;
        this.capacity = capacity;
        this.accepts = accepts;
    }

    public int slots() {
        return slots;
    }

    public int capacity() {
        return capacity;
    }

    public boolean accepts(ItemStack s) {
        return !s.isEmpty() && !(s.getItem() instanceof HolderItem) && accepts.test(s);
    }

    // ---------------------------------------------------------------------------------------------- содержимое

    /** Стопки по ячейкам: массив длиной {@code slots}, пустые — {@link ItemStack#EMPTY}. */
    public static ItemStack[] load(ItemStack holder, int slots) {
        ItemStack[] out = new ItemStack[slots];
        Arrays.fill(out, ItemStack.EMPTY);
        CompoundTag tag = holder.getTag();
        if (tag == null || !tag.contains(KEY, Tag.TAG_LIST)) return out;
        ListTag list = tag.getList(KEY, Tag.TAG_COMPOUND);
        int next = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag c = list.getCompound(i);
            ItemStack s = ItemStack.of(c);
            if (s.isEmpty()) continue;
            int at = c.contains("Slot", Tag.TAG_BYTE) ? c.getByte("Slot") : next;
            while (at >= 0 && at < slots && !out[at].isEmpty()) at++;
            if (at >= 0 && at < slots) out[at] = s;
            next = at + 1;
        }
        return out;
    }

    public static void save(ItemStack holder, List<ItemStack> stacks) {
        ListTag tags = new ListTag();
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack s = stacks.get(i);
            if (s.isEmpty()) continue;
            CompoundTag c = s.save(new CompoundTag());
            c.putByte("Slot", (byte) i);
            tags.add(c);
        }
        if (tags.isEmpty()) holder.removeTagKey(KEY);
        else holder.getOrCreateTag().put(KEY, tags);
    }

    public static List<ItemStack> contents(ItemStack holder) {
        int n = holder.getItem() instanceof HolderItem h ? h.slots : 16;
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack s : load(holder, n)) if (!s.isEmpty()) out.add(s);
        return out;
    }

    public static int total(ItemStack holder) {
        int n = 0;
        for (ItemStack s : contents(holder)) n += s.getCount();
        return n;
    }

    // ---------------------------------------------------------------------------------------------- открытие окна

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack holder = player.getItemInHand(hand);
        if (holder.getCount() != 1) return InteractionResultHolder.pass(holder);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            int index = hand == InteractionHand.OFF_HAND ? 40 : player.getInventory().selected;
            NetworkHooks.openScreen(sp, new SimpleMenuProvider(
                    (id, inv, p) -> new HolderMenu(id, inv, index), holder.getHoverName()), buf -> buf.writeVarInt(index));
        }
        return InteractionResultHolder.sidedSuccess(holder, level.isClientSide);
    }

    // ---------------------------------------------------------------------------------------------- вид

    @Override
    public boolean isBarVisible(ItemStack s) {
        return total(s) > 0;
    }

    @Override
    public int getBarWidth(ItemStack s) {
        return Math.min(13, 1 + 12 * total(s) / Math.max(1, capacity));
    }

    @Override
    public int getBarColor(ItemStack s) {
        return total(s) >= capacity ? 0xFF7A5A : 0x6EA8FF;
    }

    @Override
    public void appendHoverText(ItemStack s, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.rplights." + id + ".desc").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("rplights.holder.fill", total(s), capacity).withStyle(ChatFormatting.AQUA));
        for (ItemStack c : contents(s)) {
            tip.add(Component.literal(" ").append(c.getHoverName()).append(c.getCount() > 1 ? " ×" + c.getCount() : "")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        tip.add(Component.translatable("rplights.holder.how").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        ItemUtils.onContainerDestroyed(entity, contents(entity.getItem()).stream());
    }
}
