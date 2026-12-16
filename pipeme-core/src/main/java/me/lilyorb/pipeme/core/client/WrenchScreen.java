package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.item.WrenchMenu;
import me.lilyorb.pipeme.core.item.WrenchSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;

public final class WrenchScreen extends AbstractContainerScreen<WrenchMenu> {
    private static final ResourceLocation TEXTURE = new ResourceLocation("pipeme", "textures/gui/wrench.png");
    private final java.util.List<WrenchSettings.Option> options = WrenchSettings.options();
    private final Button[] buttons = new Button[options.size()];
    public WrenchScreen(final WrenchMenu menu, final Inventory inventory, final Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = this.options.size() > 7 ? 232 : 184;
    }
    public static void register(final MenuType<WrenchMenu> type) {
        MenuScreens.register(type, WrenchScreen::new);
    }
    @Override
    protected void init() {
        super.init();
        for (final var option : this.options) {
            if (!this.menu.available(option)) continue;
            final int index = this.options.indexOf(option);
            final boolean resource = option.resourceOrdinal() >= 0;
            final int x = this.leftPos + 8 + (resource && (index & 1) != 0 ? 84 : 0);
            final int y = this.topPos
                    + (resource ? 38 + (index / 2) * 24
                                : (this.options.size() > 7 ? 48 : 0)
                                            + (option.flag() == WrenchSettings.OTHER_MODS                      ? 104
                                                            : option.flag() == WrenchSettings.OTHER_CONFIGURED ? 128
                                                                                                               : 156));
            this.buttons[index] = this.addRenderableWidget(
                    Button.builder(Component.empty(),
                                  button -> {
                                      if (this.minecraft != null && this.minecraft.gameMode != null)
                                          this.minecraft.gameMode.handleInventoryButtonClick(
                                                  this.menu.containerId, index);
                                  })
                            .bounds(x, y, resource ? 76 : 160, 20)
                            .tooltip(Tooltip.create(Component.translatable("tooltip.pipeme.wrench." + option.key())))
                            .build());
        }
        this.refresh();
    }
    private void refresh() {
        for (final var option : this.options) {
            final Button button = this.buttons[this.options.indexOf(option)];
            if (button == null) continue;
            final boolean enabled = (this.menu.settings() & option.flag()) != 0;
            button.setMessage(Component.translatable("gui.pipeme.wrench.toggle",
                    Component.translatable("gui.pipeme.wrench." + option.key()),
                    Component.translatable(enabled ? "options.on" : "options.off")));
        }
    }
    @Override
    protected void containerTick() {
        super.containerTick();
        this.refresh();
    }
    @Override
    protected void renderBg(final GuiGraphics graphics, final float partial, final int mouseX, final int mouseY) {
        if (this.options.size() <= 7)
            graphics.blit(TEXTURE, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight);
        else {
            graphics.fill(this.leftPos, this.topPos, this.leftPos + this.imageWidth, this.topPos + this.imageHeight,
                    0xffc6c6c6);
            graphics.renderOutline(this.leftPos, this.topPos, this.imageWidth, this.imageHeight, 0xff555555);
        }
    }
    @Override
    protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        graphics.drawString(this.font, this.title, 8, 6, 0x404040, false);
        graphics.drawString(this.font, Component.translatable("gui.pipeme.wrench.configure"), 8, 24, 0x404040, false);
        graphics.drawString(this.font, Component.translatable("gui.pipeme.wrench.connect"), 8,
                this.options.size() > 7 ? 138 : 90, 0x404040, false);
    }
    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partial) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partial);
        this.renderTooltip(graphics, mouseX, mouseY);
    }
}
