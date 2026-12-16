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
    private Button locationsButton;
    private boolean privateChannel;
    private boolean locationsOpen;
    private int locationScroll;
    public WirelessScreen(final WirelessMenu menu, final Inventory inventory, final Component title) {
        super(menu, inventory, title);
        this.imageWidth = 370;
        this.imageHeight = 196;
    }
    @Override
    protected void init() {
        super.init();
        this.privateChannel = this.menu.privateChannel();
        this.key = new EditBox(this.font, this.leftPos + 8, this.topPos + 27, 160, 18,
                Component.translatable("gui.pipeme.channel_key"));
        this.key.setMaxLength(64);
        this.key.setValue(this.menu.key());
        this.addRenderableWidget(this.key);
        this.setInitialFocus(this.key);
        this.access = this.addRenderableWidget(
                Button.builder(this.accessText(), button -> {
                          this.privateChannel = !this.privateChannel;
                          button.setMessage(this.accessText());
                      }).bounds(this.leftPos + 8, this.topPos + 49, 94, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.pipeme.save"), button -> this.save())
                        .bounds(this.leftPos + 106, this.topPos + 49, 62, 20)
                        .build());
        this.locationsButton = this.addRenderableWidget(
                Button.builder(Component.translatable("gui.pipeme.wireless_locations_button"), button -> {
                          this.locationsOpen = !this.locationsOpen;
                          button.setMessage(
                                  Component.translatable(this.locationsOpen ? "gui.pipeme.wireless_locations_close"
                                                                            : "gui.pipeme.wireless_locations_button"));
                          this.locationScroll = 0;
                      }).bounds(this.leftPos + 184, this.topPos + 8, 76, 20).build());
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
        this.menu.locations(state.locations());
        this.key.setValue(state.key());
        this.privateChannel = state.privateChannel();
        this.access.setMessage(this.accessText());
    }
    @Override
    protected void renderBg(final GuiGraphics graphics, final float partialTick, final int mouseX, final int mouseY) {
        graphics.blit(texture, this.leftPos, this.topPos, 0, 0, 176, this.imageHeight);
        if (this.locationsOpen) {
            graphics.fill(this.leftPos + 178, this.topPos, this.leftPos + this.imageWidth,
                    this.topPos + this.imageHeight, 0xffc6c6c6);
            graphics.fill(this.leftPos + 180, this.topPos + 2, this.leftPos + this.imageWidth - 2,
                    this.topPos + this.imageHeight - 2, 0xfff0f0f0);
        }
    }
    @Override
    protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        graphics.drawString(this.font, this.title, 8, 6, 0x404040, false);
        graphics.drawString(this.font, Component.translatable("gui.pipeme.channel_key_short"), 8, 17, 0x404040, false);
        graphics.drawString(this.font, this.font.plainSubstrByWidth(this.menu.scope(), 160), 8, 78, 0x404040, false);
        graphics.drawString(this.font, this.font.plainSubstrByWidth(this.menu.message(), 160), 8, 93, 0x254d25, false);
        graphics.drawString(this.font, this.playerInventoryTitle, 8, 102, 0x404040, false);
        if (this.locationsOpen) {
            graphics.drawString(
                    this.font, Component.translatable("gui.pipeme.wireless_locations"), 186, 35, 0x404040, false);
            if (this.menu.locations().isEmpty()) {
                graphics.drawString(this.font, Component.translatable("gui.pipeme.wireless_locations_none"), 186, 49,
                        0x777777, false);
            }
            final int visible = Math.min(this.menu.locations().size() - this.locationScroll, 15);
            for (int index = 0; index < visible; index++) {
                final String location = this.menu.locations().get(this.locationScroll + index);
                graphics.drawString(
                        this.font, this.font.plainSubstrByWidth(location, 176), 186, 49 + index * 9, 0x404040, false);
            }
            if (this.locationScroll > 0) graphics.drawString(this.font, "▲", 348, 35, 0x404040, false);
            if (this.locationScroll + visible < this.menu.locations().size())
                graphics.drawString(this.font, "▼", 348, 184, 0x404040, false);
        }
    }
    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
        final int row = (mouseY - this.topPos - 49) / 9;
        final int index = this.locationScroll + row;
        if (this.locationsOpen && mouseX >= this.leftPos + 184 && mouseX < this.leftPos + this.imageWidth && row >= 0
                && index < this.menu.locations().size()) {
            graphics.renderTooltip(this.font, Component.literal(this.menu.locations().get(index)), mouseX, mouseY);
        }
    }
    @Override
    public boolean keyPressed(final int key, final int scan, final int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            this.save();
            return true;
        }
        if (this.key.isFocused() && key != GLFW.GLFW_KEY_ESCAPE && key != GLFW.GLFW_KEY_TAB)
            return this.key.keyPressed(key, scan, modifiers);
        return super.keyPressed(key, scan, modifiers);
    }
    @Override
    public boolean mouseScrolled(final double mouseX, final double mouseY, final double delta) {
        if (this.locationsOpen && mouseX >= this.leftPos + 178 && mouseX < this.leftPos + this.imageWidth
                && mouseY >= this.topPos + 35 && mouseY < this.topPos + 190) {
            final int maximum = Math.max(0, this.menu.locations().size() - 15);
            this.locationScroll = Math.max(0, Math.min(maximum, this.locationScroll - (int) Math.signum(delta)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }
}
