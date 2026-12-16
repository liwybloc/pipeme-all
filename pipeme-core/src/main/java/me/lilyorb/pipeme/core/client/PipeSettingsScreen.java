package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.menu.PipeSettingsMenu;
import me.lilyorb.pipeme.core.menu.PipeSettingsPackets;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.ResourceKind;
import me.lilyorb.pipeme.core.transport.TransferMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class PipeSettingsScreen extends AbstractContainerScreen<PipeSettingsMenu> {
    private static final ResourceLocation BACKGROUND = new ResourceLocation("pipeme", "textures/gui/provider.png");
    private static final ResourceLocation ROWS = new ResourceLocation("pipeme", "textures/gui/filter_rows.png");
    private EditBox entry;
    private Button mode, toggle, matchNbt, add, remove, up, down;
    private final java.util.List<ResourceKind> kinds = PipeManager.platform().displayKinds();
    private final Button[] resources = new Button[kinds.size()];
    private final Button[] colors = new Button[16];
    private Button extraction, insertion, role, clearLegacy;
    private boolean extracting;
    private int color;
    private java.util.List<String> displayed = java.util.List.of();
    private int offset;
    private String selected;
    private boolean editing;
    private boolean adding, selecting;
    private int requestedColor;
    private boolean requestedExtraction;
    private String pendingFilterEntry;

    public PipeSettingsScreen(final PipeSettingsMenu menu, final Inventory inventory, final Component title) {
        super(menu, inventory, title);
        this.imageWidth = 176;
        this.imageHeight = 280;
    }
    @Override
    protected void init() {
        final String draft = this.entry == null ? "" : this.entry.getValue();
        super.init();
        this.mode = this.addRenderableWidget(
                Button.builder(Component.empty(), button -> this.edit(PipeSettingsMenu.Action.MODE, ""))
                        .bounds(this.leftPos + 7, this.topPos + 55, 20, 20)
                        .build());
        this.toggle = this.addRenderableWidget(
                Button.builder(Component.empty(), button -> this.edit(PipeSettingsMenu.Action.TOGGLE, ""))
                        .bounds(this.leftPos + 7, this.topPos + 79, 20, 20)
                        .build());
        this.entry = this.addRenderableWidget(new EditBox(this.font, this.leftPos + 54, this.topPos + 52, 110, 18,
                Component.translatable("gui.pipeme.filter_entry")));
        this.entry.setMaxLength(256);
        this.entry.setValue(draft);
        this.entry.setHint(Component.literal("resource ID / #tag"));
        this.entry.setResponder(value -> {
            if (this.pendingFilterEntry != null && !ResourceFilter.entryId(this.pendingFilterEntry).equals(value))
                this.pendingFilterEntry = null;
        });
        this.matchNbt = this.addRenderableWidget(
                Button.builder(Component.empty(), button -> this.edit(PipeSettingsMenu.Action.MATCH_NBT, ""))
                        .bounds(this.leftPos + 7, this.topPos + 103, 20, 20)
                        .build());
        this.add = this.addRenderableWidget(
                Button.builder(Component.translatable("gui.pipeme.add"), button -> {
                          if (!this.editing) {
                              this.entry.setValue("");
                              this.editing = true;
                              this.refresh();
                              this.setFocused(this.entry);
                              this.entry.setFocused(true);
                          } else
                              this.addEntry();
                      }).bounds(this.leftPos + 31, this.topPos + 103, 64, 20).build());
        this.remove = this.addRenderableWidget(
                Button.builder(Component.empty(), button -> {
                          if (this.editing) {
                              this.editing = false;
                              this.refresh();
                          } else if (this.selected != null)
                              this.edit(PipeSettingsMenu.Action.REMOVE, this.selected);
                      }).bounds(this.leftPos + 100, this.topPos + 103, 68, 20).build());
        this.up = this.addRenderableWidget(Button.builder(Component.literal("▲"), button -> this.scroll(-1))
                        .bounds(this.leftPos + 155, this.topPos + 32, 13, 16)
                        .build());
        this.down = this.addRenderableWidget(Button.builder(Component.literal("▼"), button -> this.scroll(1))
                        .bounds(this.leftPos + 155, this.topPos + 82, 13, 16)
                        .build());
        for (int i = 0; i < this.kinds.size(); i++) {
            final ResourceKind kind = this.kinds.get(i);
            this.resources[i] = this.addRenderableWidget(
                    Button.builder(Component.literal(kind.abbreviation()),
                                  button
                                  -> this.edit(PipeSettingsMenu.Action.RESOURCE, Integer.toString(kind.ordinal())))
                            .bounds(this.leftPos + 7 + i * (this.kinds.size() > 4 ? 12 : 23), this.topPos + 7,
                                    this.kinds.size() > 4 ? 12 : 21, 20)
                            .build());
        }
        this.extraction = this.addRenderableWidget(
                Button.builder(Component.literal("Extract"), button -> {
                          this.select(this.color, true);
                      }).bounds(this.leftPos + 7, this.topPos + 128, 78, 16).build());
        this.insertion = this.addRenderableWidget(
                Button.builder(Component.literal("Insert"), button -> {
                          this.select(this.color, false);
                      }).bounds(this.leftPos + 90, this.topPos + 128, 78, 16).build());
        this.role = this.addRenderableWidget(
                Button.builder(Component.empty(), button -> this.edit(PipeSettingsMenu.Action.ROLE, ""))
                        .bounds(this.leftPos + 104, this.topPos + 7, 64, 20)
                        .build());
        for (int color = 0; color < 16; color++) {
            final int index = color;
            this.colors[color] = this.addRenderableWidget(
                    Button.builder(Component.empty(),
                                  button -> {
                                      if (this.selecting) return;
                                      if (index == this.color)
                                          this.edit(PipeSettingsMenu.Action.ENABLE_CHANNEL, "");
                                      else
                                          this.select(index, this.extracting);
                                  })
                            .bounds(this.leftPos + 8 + color % 8 * 20, this.topPos + 148 + color / 8 * 16, 19, 14)
                            .build());
        }
        this.clearLegacy = this.addRenderableWidget(
                Button.builder(Component.literal("Clear map"),
                              button -> this.edit(PipeSettingsMenu.Action.CLEAR_LEGACY, ""))
                        .bounds(this.leftPos + 113, this.topPos + 176, 55, 10)
                        .build());
        this.clearLegacy.setTooltip(Tooltip.create(Component.literal(
                "Remove this color's inherited resource-to-channel mapping. Its own filter remains active.")));
        this.refresh();
    }
    private void edit(final PipeSettingsMenu.Action action, final String value) {
        if (!this.selecting)
            PipeSettingsPackets.edit(this.menu.containerId, action, value, this.color, this.extracting);
    }
    private void select(final int color, final boolean extracting) {
        this.editing = false;
        this.selected = null;
        this.offset = 0;
        this.selecting = true;
        this.requestedColor = color;
        this.requestedExtraction = extracting;
        this.refresh();
        PipeSettingsPackets.edit(this.menu.containerId, PipeSettingsMenu.Action.SELECT_CHANNEL, "", color, extracting);
    }
    private void addEntry() {
        if (this.menu.state().filtersEnabled() && !this.entry.getValue().isBlank()) {
            final String value = this.pendingFilterEntry != null
                            && ResourceFilter.entryId(this.pendingFilterEntry).equals(this.entry.getValue())
                    ? this.pendingFilterEntry
                    : this.entry.getValue();
            this.adding = true;
            this.edit(PipeSettingsMenu.Action.ADD, value);
        }
    }
    private void scroll(final int amount) {
        this.offset = Math.max(0, Math.min(Math.max(0, this.displayed.size() - 3), this.offset + amount));
    }
    private void refresh() {
        final var state = this.menu.state();
        this.color = state.color();
        this.extracting = state.extracting();
        this.displayed = state.entries();
        final int mask = this.extracting ? state.extractionChannels() : state.insertionChannels();
        this.extraction.active = !this.selecting && !this.extracting;
        this.insertion.active = !this.selecting && this.extracting;
        this.role.setMessage(Component.literal(state.role() == 3 ? "Both"
                        : state.role() == 1                      ? "Extract"
                        : state.role() == 2                      ? "None"
                                                                 : "Insert"));
        this.role.setTooltip(Tooltip.create(Component.literal(state.link()
                        ? "Direction at this wireless connection: insert, extract, both, or none."
                        : "Cycle insert, extract, both, or none.")));
        for (int color = 0; color < 16; color++) {
            final boolean enabled = (mask & 1 << color) != 0;
            final boolean selectedTab = color == this.color;
            this.colors[color].setMessage(Component.literal(enabled ? "■" : "□")
                            .setStyle(net.minecraft.network.chat.Style.EMPTY
                                            .withColor(net.minecraft.world.item.DyeColor.byId(color).getTextColor())
                                            .withUnderlined(selectedTab)));
            this.colors[color].active = !this.selecting;
            this.colors[color].setTooltip(Tooltip.create(Component.literal(
                    net.minecraft.world.item.DyeColor.byId(color).getName() + (enabled ? ": ON" : ": OFF")
                    + (selectedTab ? " - click to toggle" : " - click to select"))));
        }

        for (final Button channel : this.colors) {
            channel.visible = state.functional();
            if (!state.functional()) channel.active = false;
        }
        for (int i = 0; i < this.kinds.size(); i++) {
            final ResourceKind kind = this.kinds.get(i);
            final boolean enabled = (state.resources() & 1 << kind.ordinal()) != 0;
            this.resources[i].setMessage(Component.literal(kind.abbreviation())
                            .withStyle(enabled ? net.minecraft.ChatFormatting.DARK_GREEN
                                               : net.minecraft.ChatFormatting.DARK_GRAY));
            this.resources[i].setTooltip(Tooltip.create(Component.literal(
                    (this.extracting ? "Extract " : "Insert ") + kind.label() + ": " + (enabled ? "ON" : "OFF"))));
            this.resources[i].visible = (state.availableResources() & 1 << kind.ordinal()) != 0;
        }
        final TransferMode transfer = state.modesEnabled() ? state.mode() : TransferMode.ROUND_ROBIN;
        this.mode.setMessage(Component.literal(switch (transfer) {
            case ROUND_ROBIN -> "R";
            case NEAREST -> "N";
            case FURTHEST -> "F";
            case RANDOM -> "?";
        }));
        this.mode.setTooltip(Tooltip.create(state.modesEnabled()
                        ? Component.translatable("gui.pipeme.transfer_mode",
                                  Component.translatable(
                                          "transfer.pipeme." + transfer.name().toLowerCase(java.util.Locale.ROOT)))
                        : Component.translatable("gui.pipeme.iron_required")));
        this.mode.active = state.modesEnabled() && this.extracting;
        this.toggle.setMessage(Component.literal(state.deny() ? "B" : "W"));
        this.toggle.setTooltip(Tooltip.create(state.filtersEnabled()
                        ? Component.translatable(state.deny() ? "gui.pipeme.blacklist" : "gui.pipeme.whitelist")
                        : Component.translatable("gui.pipeme.diamond_required")));
        this.toggle.active = state.filtersEnabled();
        this.add.active = state.filtersEnabled();
        this.matchNbt.setMessage(Component.literal(state.matchNbt() ? "N✓" : "N"));
        this.matchNbt.setTooltip(
                Tooltip.create(Component.literal(state.matchNbt() ? "Match item NBT: ON" : "Match item NBT: OFF")));
        this.matchNbt.visible = state.filtersEnabled();
        this.matchNbt.active = state.filtersEnabled() && !this.selecting;
        if (!state.filtersEnabled()) this.editing = false;
        this.entry.visible = this.editing;
        this.entry.setEditable(state.filtersEnabled());
        if (!this.editing && this.getFocused() == this.entry) {
            this.entry.setFocused(false);
            this.setFocused(null);
        }
        if (this.selected != null && !this.displayed.contains(this.selected)) this.selected = null;
        this.remove.active = this.editing || state.filtersEnabled() && this.selected != null;
        this.remove.setMessage(Component.translatable(this.editing ? "gui.cancel" : "gui.pipeme.remove"));
        this.up.visible = this.down.visible = !this.editing;
        this.clearLegacy.visible = state.legacyGuard();
        this.clearLegacy.active = !this.selecting;
        if (this.selecting) {
            this.role.active = this.mode.active = this.toggle.active = this.matchNbt.active = this.add.active =
                    this.remove.active = false;
            for (final Button button : this.resources)
                button.active = false;
            this.entry.setEditable(false);
        } else {
            this.role.active = true;
            for (final Button button : this.resources)
                button.active = true;
        }
        this.scroll(0);
    }
    public void sync(final PipeSettingsPackets.State packet) {
        if (this.selecting && packet.settings().color() == this.requestedColor
                && packet.settings().extracting() == this.requestedExtraction)
            this.selecting = false;
        if (packet.settings().color() != this.color || packet.settings().extracting() != this.extracting) {
            this.editing = false;
            this.selected = null;
            this.offset = 0;
        }
        this.menu.update(packet.settings(), packet.message());
        if (this.adding && "Settings saved".equals(packet.message())) {
            this.editing = false;
            this.pendingFilterEntry = null;
        }
        this.adding = false;
        this.refresh();
    }
    public Rect2i ghostArea() {
        return this.editing ? new Rect2i(this.leftPos + 33, this.topPos + 51, 18, 18)
                            : new Rect2i(this.leftPos + 32, this.topPos + 32, 122, 66);
    }
    public void acceptGhost(final ItemStack stack) {
        final String id = PipeManager.platform().ingredientId(stack);
        if (id == null) return;
        this.pendingFilterEntry = null;
        try {
            this.pendingFilterEntry =
                    ResourceFilter.itemEntry(id, stack.getTag() == null ? new CompoundTag() : stack.getTag());
            this.acceptResourceGhost(id);
        } catch (final IllegalArgumentException tooLarge) {
            this.acceptResourceGhost(id);
        }
    }
    public void acceptResourceGhost(final String id) {
        if (this.selecting || !this.menu.state().filtersEnabled() || id == null) return;
        this.editing = true;
        this.refresh();
        this.entry.setValue(id);
    }
    private ItemStack icon(final String id) {
        final String resourceId = id == null ? null : ResourceFilter.entryId(id);
        return resourceId == null || resourceId.startsWith("#") ? ItemStack.EMPTY
                                                                : PipeManager.platform().resourceIcon(resourceId);
    }
    @Override
    protected void containerTick() {
        this.entry.tick();
        super.containerTick();
    }
    @Override
    protected void renderBg(final GuiGraphics graphics, final float partialTick, final int mouseX, final int mouseY) {
        graphics.blit(BACKGROUND, this.leftPos, this.topPos, 0, 0, this.imageWidth, this.imageHeight, 256, 512);
        if (this.editing) {
            graphics.blit(new ResourceLocation("minecraft", "textures/gui/container/generic_54.png"), this.leftPos + 33,
                    this.topPos + 51, 7, 17, 18, 18);
            graphics.renderItem(this.icon(this.entry.getValue()), this.leftPos + 34, this.topPos + 52);
            graphics.drawString(this.font, Component.translatable("gui.pipeme.filter_entry"), this.leftPos + 33,
                    this.topPos + 37, 0x404040, false);
            graphics.drawString(this.font, Component.translatable("gui.pipeme.ghost_short"), this.leftPos + 33,
                    this.topPos + 76, 0x606060, false);
        } else {
            final var entries = this.displayed;
            for (int row = 0; row < 3; row++) {
                final int index = this.offset + row, y = this.topPos + 32 + row * 22;
                final String value = index < entries.size() ? entries.get(index) : null;
                graphics.blit(ROWS, this.leftPos + 32, y, 0, value != null && value.equals(this.selected) ? 22 : 0, 122,
                        22, 122, 44);
                if (value != null) {
                    final ItemStack stack = this.icon(value);
                    graphics.renderItem(stack, this.leftPos + 35, y + 3);
                    final String label = stack.isEmpty()
                            ? ResourceFilter.entryId(value)
                            : stack.getHoverName().getString() + (value.indexOf('|') >= 0 ? " (NBT)" : "");
                    graphics.drawString(this.font, this.font.plainSubstrByWidth(label, 97), this.leftPos + 54, y + 7,
                            0x404040, false);
                }
            }
        }
    }
    @Override
    protected void renderLabels(final GuiGraphics graphics, final int mouseX, final int mouseY) {
        graphics.drawString(this.font,
                this.font.plainSubstrByWidth(
                        (this.menu.state().functional() ? net.minecraft.world.item.DyeColor.byId(this.color).getName()
                                                        : "General settings")
                                + (this.extracting ? " / Out" : " / In"),
                        this.clearLegacy.visible ? 100 : 160),
                8, 178, 0x404040, false);
        final String error = this.menu.message();
        graphics.drawString(this.font,
                !error.isEmpty() && !error.equals("Settings saved") ? this.font.plainSubstrByWidth(error, 160)
                                                                    : this.playerInventoryTitle.getString(),
                8, 186, 0x404040, false);
    }
    @Override
    public void render(final GuiGraphics graphics, final int mouseX, final int mouseY, final float partialTick) {
        this.renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
        if (!this.editing && this.ghostArea().contains(mouseX, mouseY)) {
            final int index = this.offset + (mouseY - this.topPos - 32) / 22;
            final var entries = this.displayed;
            final Component tooltip = index < entries.size()
                    ? Component.literal(ResourceFilter.entryId(entries.get(index))
                              + (entries.get(index).indexOf('|') >= 0 ? " (NBT match data stored)" : ""))
                    : Component.translatable("gui.pipeme.ghost_hint");
            graphics.renderTooltip(this.font, tooltip, mouseX, mouseY);
        }
    }
    @Override
    public boolean mouseClicked(final double x, final double y, final int button) {
        if (!this.selecting && this.ghostArea().contains((int) x, (int) y)) {
            if (!this.menu.getCarried().isEmpty()) {
                this.acceptGhost(this.menu.getCarried());
                return true;
            }
            if (!this.editing) {
                final int index = this.offset + ((int) y - this.topPos - 32) / 22;
                if (index < this.displayed.size()) {
                    this.selected = this.displayed.get(index);
                    this.refresh();
                }
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }
    @Override
    public boolean mouseReleased(final double x, final double y, final int button) {
        if (!this.menu.getCarried().isEmpty() && this.ghostArea().contains((int) x, (int) y)) {
            this.acceptGhost(this.menu.getCarried());
            return true;
        }
        return super.mouseReleased(x, y, button);
    }
    @Override
    public boolean mouseScrolled(final double x, final double y, final double delta) {
        if (!this.editing && this.ghostArea().contains((int) x, (int) y)) {
            this.scroll(delta > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, delta);
    }
    @Override
    public boolean keyPressed(final int key, final int scan, final int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && this.editing) {
            this.editing = false;
            this.refresh();
            return true;
        }
        if (this.editing && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            this.addEntry();
            return true;
        }
        if (this.entry.visible && this.entry.isFocused() && key != GLFW.GLFW_KEY_ESCAPE && key != GLFW.GLFW_KEY_TAB)
            return this.entry.keyPressed(key, scan, modifiers);
        return super.keyPressed(key, scan, modifiers);
    }
}
