package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.wireless.WirelessMenu;
import me.lilyorb.pipeme.core.wireless.WirelessPackets;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.lwjgl.glfw.GLFW;

public final class WirelessScreen extends AbstractContainerScreen<WirelessMenu> {
    private static net.minecraft.resources.ResourceLocation texture;
    public static void configure(final net.minecraft.resources.ResourceLocation value) {
        if (texture != null) throw new IllegalStateException("Wireless screen already configured");
        texture = java.util.Objects.requireNonNull(value);
    }
    private EditBox key;
    private Button access;
    private boolean privateChannel;
    public WirelessScreen(final WirelessMenu menu, final Inventory inventory, final Component title) {
        super(menu, inventory, title); this.imageWidth = 176; this.imageHeight = 196;
    }
    @Override
    protected void init() {
        super.init();
        this.privateChannel = this.menu.privateChannel();
        this.key = new EditBox(this.font, this.leftPos + 8, this.topPos + 27, 160, 18, Component.translatable("gui.pipeme.channel_key"));
        this.key.setMaxLength(64); this.key.setValue(this.menu.key()); this.addRenderableWidget(this.key); this.setInitialFocus(this.key);
        this.access = this.addRenderableWidget(Button.builder(this.accessText(), button -> {
            this.privateChannel = !this.privateChannel; button.setMessage(this.accessText());
        }).bounds(this.leftPos + 8, this.topPos + 49, 94, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.pipeme.save"), button -> this.save()).bounds(this.leftPos + 106, this.topPos + 49, 62, 20).build());
    }
    @Override
    protected void containerTick() {
        this.key.tick();
        super.containerTick();
    }
    private Component accessText() {
        return Component.translatable(this.privateChannel ? "gui.pipeme.private" : "gui.pipeme.public");
    }
    private void save() {
        WirelessPackets.configure(this.menu.containerId, this.key.getValue(), this.privateChannel);
    }
    public void sync(final WirelessPackets.State state) {
        this.menu.update(state.key(), state.privateChannel(), state.scope(), state.message());
        this.key.setValue(state.key()); this.privateChannel = state.privateChannel(); this.access.setMessage(this.accessText());
    }
    @Override
    protected void renderBg(final GuiGraphics graphics, final float partialTick, final int mouseX, final int mouseY) {
        graphics.blit(texture,this.leftPos,this.topPos,0,0,this.imageWidth,this.imageHeight);
    }
    @Override
    protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        graphics.drawString(this.font, this.title, 8, 6, 0x404040, false);
        graphics.drawString(this.font, Component.translatable("gui.pipeme.channel_key_short"), 8, 17, 0x404040, false);
        graphics.drawString(this.font, this.font.plainSubstrByWidth(this.menu.scope(), 160), 8, 78, 0x404040, false);
        graphics.drawString(this.font, this.font.plainSubstrByWidth(this.menu.message(), 160), 8, 93, 0x254d25, false);
        graphics.drawString(this.font, this.playerInventoryTitle, 8, 102, 0x404040, false);
    }
    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        this.renderBackground(graphics); super.render(graphics, mouseX, mouseY, partialTick); this.renderTooltip(graphics, mouseX, mouseY);
    }
    @Override
    public boolean keyPressed(final int key, final int scan, final int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
          this.save();
          return true;
      }
        if (this.key.isFocused() && key != GLFW.GLFW_KEY_ESCAPE && key != GLFW.GLFW_KEY_TAB) return this.key.keyPressed(key, scan, modifiers);
        return super.keyPressed(key, scan, modifiers);
    }
}
