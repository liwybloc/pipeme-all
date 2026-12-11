package me.lilyorb.pipeme.client;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.item.WrenchSettings;
import me.lilyorb.pipeme.menu.WrenchMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid=PipeMe.MODID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class WrenchScreen extends AbstractContainerScreen<WrenchMenu> {
    private static final ResourceLocation TEXTURE = new ResourceLocation(PipeMe.MODID,"textures/gui/wrench.png");
    private final Button[] buttons = new Button[WrenchSettings.Option.values().length];
    public WrenchScreen(final WrenchMenu menu, final Inventory inventory, final Component title) { super(menu,inventory,title); this.imageWidth = 176; this.imageHeight = 184; }
    @SubscribeEvent public static void setup(final FMLClientSetupEvent event) { event.enqueueWork(() -> MenuScreens.register(PipeMe.WRENCH_MENU.get(),WrenchScreen::new)); }
    @Override protected void init() {
        super.init();
        for (final var option : WrenchSettings.Option.values()) {
            if (option == WrenchSettings.Option.GAS && !this.menu.gas()) continue;
            final int index = option.ordinal();
            final boolean resource = index < 4;
            final int x = this.leftPos + 8 + (resource && (index & 1) != 0 ? 84 : 0);
            final int y = this.topPos + (resource ? 38 + (index / 2) * 24 : index == 4 ? 104 : index == 5 ? 128 : 156);
            this.buttons[index] = this.addRenderableWidget(Button.builder(Component.empty(),button -> {
                if (this.minecraft != null && this.minecraft.gameMode != null) this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId,index);
            }).bounds(x,y,resource ? 76 : 160,20).tooltip(Tooltip.create(Component.translatable("tooltip.pipeme.wrench." + option.key))).build());
        }
        this.refresh();
    }
    private void refresh() {
        for (final var option : WrenchSettings.Option.values()) {
            final Button button = this.buttons[option.ordinal()];
            if (button == null) continue;
            final boolean enabled = (this.menu.settings() & option.flag) != 0;
            button.setMessage(Component.translatable("gui.pipeme.wrench.toggle",Component.translatable("gui.pipeme.wrench." + option.key),Component.translatable(enabled ? "options.on" : "options.off")));
        }
    }
    @Override protected void containerTick() { super.containerTick(); this.refresh(); }
    @Override protected void renderBg(final GuiGraphics graphics, final float partial, final int mouseX, final int mouseY) { graphics.blit(TEXTURE,this.leftPos,this.topPos,0,0,this.imageWidth,this.imageHeight); }
    @Override protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        graphics.drawString(this.font,this.title,8,6,0x404040,false);
        graphics.drawString(this.font,Component.translatable("gui.pipeme.wrench.configure"),8,24,0x404040,false);
        graphics.drawString(this.font,Component.translatable("gui.pipeme.wrench.connect"),8,90,0x404040,false);
    }
    @Override public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partial) { this.renderBackground(graphics); super.render(graphics,mouseX,mouseY,partial); this.renderTooltip(graphics,mouseX,mouseY); }
}
