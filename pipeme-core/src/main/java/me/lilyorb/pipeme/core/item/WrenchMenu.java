package me.lilyorb.pipeme.core.item;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.NetworkHooks;

public final class WrenchMenu extends AbstractContainerMenu {
    private static java.util.function.Supplier<MenuType<WrenchMenu>> type;
    public static void configure(final java.util.function.Supplier<MenuType<WrenchMenu>> menuType) { type = menuType; }
    private final Player owner;
    private final int slot;
    private final ItemStack tool;
    private final boolean gas;
    private int settings;
    public WrenchMenu(final int id, final Inventory inventory, final int slot, final int settings, final boolean gas) {
        super(type.get(),id);
        if (slot < 0 || slot > 40 || (settings & ~WrenchSettings.DEFAULT) != 0) throw new IllegalArgumentException("Invalid wrench menu");
        this.owner = inventory.player; this.slot = slot; this.tool = inventory.getItem(slot); this.settings = settings; this.gas = gas;
        this.addDataSlot(new DataSlot() {
            @Override public int get() { return WrenchMenu.this.settings; }
            @Override public void set(final int value) { WrenchMenu.this.settings = value & WrenchSettings.DEFAULT; }
        });
    }
    public static WrenchMenu client(final int id, final Inventory inventory, final FriendlyByteBuf buffer) { return new WrenchMenu(id,inventory,buffer.readUnsignedByte(),buffer.readUnsignedByte(),buffer.readBoolean()); }
    public static void open(final ServerPlayer player, final InteractionHand hand) {
        if (!(player.getItemInHand(hand).getItem() instanceof PipeWrenchItem)) return;
        final int slot = hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : 40;
        final int settings = WrenchSettings.read(player.getItemInHand(hand));
        final boolean gas = ModList.get().isLoaded("mekanism");
        NetworkHooks.openScreen(player,new SimpleMenuProvider((id,inventory,ignored) -> new WrenchMenu(id,inventory,slot,settings,gas),Component.translatable("gui.pipeme.wrench_me")),buffer -> {
            buffer.writeByte(slot); buffer.writeByte(settings); buffer.writeBoolean(gas);
        });
    }
    public int settings() { return this.settings; }
    public boolean gas() { return this.gas; }
    @Override public boolean stillValid(final Player player) { return player == this.owner && player.isAlive() && player.getInventory().getItem(this.slot) == this.tool && this.tool.getItem() instanceof PipeWrenchItem; }
    @Override public boolean clickMenuButton(final Player player, final int button) {
        if (!this.stillValid(player) || player.level().isClientSide || button < 0 || button >= WrenchSettings.Option.values().length) return false;
        final var option = WrenchSettings.Option.values()[button];
        if (option == WrenchSettings.Option.GAS && !this.gas) return false;
        this.settings ^= option.flag;
        WrenchSettings.write(this.tool,this.settings);
        player.getInventory().setChanged();
        this.broadcastChanges();
        return true;
    }
    @Override public ItemStack quickMoveStack(final Player player, final int slot) { return ItemStack.EMPTY; }
}
