package me.lilyorb.pipeme.core.menu;

import java.util.List;
import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.block.WirelessPipeBlock;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.network.PipeState;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.TransferMode;
import me.lilyorb.pipeme.core.wireless.WirelessMenuAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.ForgeRegistries;

public final class PipeSettingsMenu extends AbstractContainerMenu {
    public enum Action {
        MODE,
        TOGGLE,
        MATCH_NBT,
        ADD,
        REMOVE,
        RESOURCE,
        ROLE,
        EXTRACT_COLOR,
        INSERT_COLOR,
        EXTRACT_ALL,
        INSERT_ALL,
        EXTRACT_NONE,
        INSERT_NONE,
        ASSIGN_EXTRACT,
        ASSIGN_INSERT,
        REMOVE_EXTRACT,
        REMOVE_INSERT,
        SELECT_CHANNEL,
        ENABLE_CHANNEL,
        CLEAR_LEGACY
    }
    public record State(int tier, TransferMode mode, boolean deny, boolean matchNbt, boolean items,
            List<String> entries, int resources, int availableResources, boolean insertion, int role,
            int extractionChannels, int insertionChannels, java.util.Map<String, Integer> extractionRules,
            java.util.Map<String, Integer> insertionRules, int color, boolean extracting, boolean legacyGuard,
            boolean functional, boolean link) {
        public State {
            if (color < 0 || color >= 16) throw new IllegalArgumentException("Invalid color");
            entries = List.copyOf(entries);
            extractionRules = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(extractionRules));
            insertionRules = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(insertionRules));
        }
        public boolean modesEnabled() {
            return !this.link && this.tier >= PipeManager.platform().ironTier();
        }
        public boolean filtersEnabled() {
            return this.items;
        }
        public void write(final FriendlyByteBuf buffer) {
            buffer.writeVarInt(this.tier);
            buffer.writeEnum(this.mode);
            buffer.writeBoolean(this.deny);
            buffer.writeBoolean(this.matchNbt);
            buffer.writeBoolean(this.items);
            buffer.writeByte(this.resources);
            buffer.writeByte(this.availableResources);
            buffer.writeBoolean(this.insertion);
            buffer.writeVarInt(this.entries.size());
            for (final String entry : this.entries)
                buffer.writeUtf(entry, ResourceFilter.MAX_ENTRY_LENGTH);
            buffer.writeByte(this.role);
            buffer.writeShort(this.extractionChannels);
            buffer.writeShort(this.insertionChannels);
            writeRules(buffer, this.extractionRules);
            writeRules(buffer, this.insertionRules);
            buffer.writeByte(this.color);
            buffer.writeBoolean(this.extracting);
            buffer.writeBoolean(this.legacyGuard);
            buffer.writeBoolean(this.functional);
            buffer.writeBoolean(this.link);
        }
        public static State read(final FriendlyByteBuf buffer) {
            final int tier = buffer.readVarInt();
            final TransferMode mode = buffer.readEnum(TransferMode.class);
            final boolean deny = buffer.readBoolean(), matchNbt = buffer.readBoolean(), items = buffer.readBoolean();
            final int resources = buffer.readUnsignedByte();
            final int availableResources = buffer.readUnsignedByte();
            final boolean insertion = buffer.readBoolean();
            final int count = buffer.readVarInt();
            if (count < 0 || count > ResourceFilter.LIMIT) throw new IllegalArgumentException("Invalid filter size");
            final java.util.ArrayList<String> entries = new java.util.ArrayList<>(count);
            for (int i = 0; i < count; i++)
                entries.add(buffer.readUtf(ResourceFilter.MAX_ENTRY_LENGTH));
            final int role = buffer.readUnsignedByte();
            if (role > 3) throw new IllegalArgumentException("Invalid role");
            return new State(tier, mode, deny, matchNbt, items, entries, resources, availableResources, insertion, role,
                    buffer.readUnsignedShort(), buffer.readUnsignedShort(), readRules(buffer), readRules(buffer),
                    buffer.readUnsignedByte(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readBoolean());
        }
        private static void writeRules(final FriendlyByteBuf buffer, final java.util.Map<String, Integer> rules) {
            buffer.writeVarInt(rules.size());
            for (final var entry : rules.entrySet()) {
                buffer.writeUtf(entry.getKey(), 256);
                buffer.writeShort(entry.getValue());
            }
        }
        private static java.util.Map<String, Integer> readRules(final FriendlyByteBuf buffer) {
            final int count = buffer.readVarInt();
            if (count < 0 || count > 64) throw new IllegalArgumentException("Invalid assignment count");
            final java.util.Map<String, Integer> rules = new java.util.LinkedHashMap<>();
            for (int i = 0; i < count; i++)
                rules.put(ResourceFilter.normalize(buffer.readUtf(256)), buffer.readUnsignedShort());
            return rules;
        }
    }
    private final Player viewer;
    private final net.minecraft.world.level.Level level;
    private final BlockPos position;
    private final int face;
    private final PipeBlock block;
    private State state;
    private int selectedColor;
    private boolean selectedExtraction;
    private String message = "";

    public PipeSettingsMenu(final int id, final Inventory inventory, final BlockPos position, final int face) {
        this(id, inventory, position, face, null);
        this.selectedExtraction = isLink(((ServerPlayer) this.viewer).serverLevel(), position, face)
                || (PipeSavedData.get(((ServerPlayer) this.viewer).serverLevel()).configuration(position.asLong())
                                   >>> (face * 2)
                           & 3)
                        != PipeState.AUTO;
        this.state = this.snapshot();
    }
    private PipeSettingsMenu(
            final int id, final Inventory inventory, final BlockPos position, final int face, final State state) {
        super(PipeCore.settingsMenu(), id);
        if (face < 0 || face >= 6) throw new IllegalArgumentException("Invalid pipe face");
        this.viewer = inventory.player;
        this.level = this.viewer.level();
        this.position = position.immutable();
        this.face = face;
        this.state = state;
        this.block =
                this.viewer.level().getBlockState(position).getBlock() instanceof final PipeBlock pipe ? pipe : null;
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                this.addSlot(new Slot(inventory, 9 + row * 9 + col, 8 + col * 18, 198 + row * 18));
        for (int col = 0; col < 9; col++)
            this.addSlot(new Slot(inventory, col, 8 + col * 18, 256));
    }
    public static PipeSettingsMenu client(final int id, final Inventory inventory, final FriendlyByteBuf buffer) {
        return new PipeSettingsMenu(
                id, inventory, buffer.readBlockPos(), buffer.readUnsignedByte(), State.read(buffer));
    }
    public static boolean open(final ServerPlayer player, final BlockPos position, final int face) {
        if (face < 0 || face >= 6 || !player.mayBuild() || !player.level().hasChunkAt(position)
                || !(player.level().getBlockState(position).getBlock() instanceof PipeBlock))
            return false;
        if (!isEndpoint(player.serverLevel(), position, face)) return false;
        if (player.level().getBlockEntity(position) instanceof final WirelessMenuAccess entity
                && !entity.canManage(player))
            return false;
        final boolean insertion =
                (PipeSavedData.get(player.serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3)
                == PipeState.AUTO;
        final Component title =
                Component
                        .translatable(isLink(player.serverLevel(), position, face) ? "gui.pipeme.wireless_connection"
                                        : insertion                                ? "gui.pipeme.insertion_settings"
                                                                                   : "gui.pipeme.provider_settings")
                        .append(" - ")
                        .append(Component.translatable(
                                "face.pipeme." + net.minecraft.core.Direction.from3DDataValue(face).getName()));
        NetworkHooks.openScreen(player,
                new SimpleMenuProvider(
                        (id, inventory, ignored) -> new PipeSettingsMenu(id, inventory, position, face), title),
                buffer -> {
                    buffer.writeBlockPos(position);
                    buffer.writeByte(face);
                    snapshot(player, position, face, 0, isLink(player.serverLevel(), position, face) || !insertion)
                            .write(buffer);
                });
        return true;
    }
    private static boolean isEndpoint(
            final net.minecraft.server.level.ServerLevel level, final BlockPos position, final int face) {
        final BlockPos adjacent = position.relative(net.minecraft.core.Direction.from3DDataValue(face));
        if (isLink(level, position, face)) return true;
        return level.hasChunkAt(adjacent) && !(level.getBlockState(adjacent).getBlock() instanceof PipeBlock)
                && (level.getBlockEntity(adjacent) != null
                        || PipeManager.platform().conduit(level.getBlockState(adjacent))
                                && PipeSavedData.get(level).conduitsAllowed(position.asLong()));
    }
    private static boolean isLink(
            final net.minecraft.server.level.ServerLevel level, final BlockPos position, final int face) {
        if (!(level.getBlockState(position).getBlock() instanceof WirelessPipeBlock)) return false;
        final var graph = PipeManager.get(level).visualGraph();
        final int pipe = graph.index(position.asLong());
        return pipe >= 0 && graph.neighbor(pipe, face) >= 0;
    }
    private static State snapshot(final ServerPlayer player, final BlockPos position, final int face, final int color,
            final boolean extracting) {
        final PipeSavedData.Face saved = PipeSavedData.get(player.serverLevel()).face(position.asLong(), face, true);
        final int tier = PipeManager.get(player.serverLevel()).tier(position, face).ordinal();
        final boolean items = player.level().getBlockState(position).getBlock() instanceof final PipeBlock pipe
                && (pipe.universal()
                        || pipe.resourceType() == PipeManager.platform().sharedKind()
                                && tier >= PipeManager.platform().diamondTier());
        final boolean functional = PipeBlock.functional(player.level().getBlockState(position));
        if (isLink(player.serverLevel(), position, face))
            return new State(tier, TransferMode.ROUND_ROBIN, true, false, false, List.of(), saved.resources(extracting),
                    PipeManager.platform().availableResources(), false, saved.linkMode, saved.linkExtractionChannels,
                    saved.linkInsertionChannels, java.util.Map.of(), java.util.Map.of(), color, extracting, false, true,
                    true);
        final var profile = !functional || saved.routing == null ? null : saved.routing.profile(extracting, color);
        final ResourceFilter filter = profile == null ? saved.filter(extracting) : profile.filter;
        return new State(tier, profile == null ? saved.mode : profile.mode, filter.deny(), filter.matchNbt(), items,
                filter.entries(), profile == null ? saved.resources(extracting) : profile.resources,
                PipeManager.platform().availableResources(),
                (PipeSavedData.get(player.serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3)
                        == PipeState.AUTO,
                PipeSavedData.get(player.serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3,
                functional ? saved.extractionChannels() : 0, functional ? saved.insertionChannels() : 0,
                !functional || saved.routing == null ? java.util.Map.of() : saved.routing.rules(true),
                !functional || saved.routing == null ? java.util.Map.of() : saved.routing.rules(false), color,
                extracting,
                functional && saved.routing != null && !saved.routing.rules(extracting).isEmpty()
                        && (profile == null || profile.legacyRules),
                functional, false);
    }
    private State snapshot() {
        return snapshot(
                (ServerPlayer) this.viewer, this.position, this.face, this.selectedColor, this.selectedExtraction);
    }
    public State state() {
        return this.state;
    }
    public String message() {
        return this.message;
    }
    public void update(final State state, final String message) {
        this.state = state;
        this.message = message;
    }
    public boolean applyChannel(final ServerPlayer player, final Action action, final String entry, final int color,
            final boolean extracting) {
        if (!this.stillValid(player) || color < 0 || color >= 16) return false;
        if (isLink(player.serverLevel(), this.position, this.face)) {
            final PipeSavedData.Face saved =
                    PipeSavedData.get(player.serverLevel()).face(this.position.asLong(), this.face, true);
            switch (action) {
                case SELECT_CHANNEL -> {
                    this.selectedColor = color;
                    this.selectedExtraction = extracting;
                }
                case ENABLE_CHANNEL -> {
                    if (extracting)
                        saved.linkExtractionChannels ^= 1 << color;
                    else
                        saved.linkInsertionChannels ^= 1 << color;
                }
                case RESOURCE -> {
                    final int resource = resource(action, entry);
                    if (resource < 0 || resource >= 8
                            || (PipeManager.platform().availableResources() & 1 << resource) == 0)
                        return false;
                    saved.resources(extracting, saved.resources(extracting) ^ 1 << resource);
                }
                case ROLE -> {
                    saved.linkMode = nextRole(saved.linkMode);
                    if (saved.linkMode != PipeState.BOTH)
                        this.selectedExtraction = saved.linkMode == PipeState.PROVIDER;
                }
                default -> {
                    return false;
                }
            }
            if (action != Action.SELECT_CHANNEL) {
                saved.linkConfigured = true;
                PipeManager.get(player.serverLevel()).routingChanged(this.position, this.face);
            }
            this.message = action == Action.SELECT_CHANNEL ? "" : "Settings saved";
            this.state = this.snapshot();
            return true;
        }
        if (!PipeBlock.functional(player.level().getBlockState(this.position))) {
            if (action == Action.SELECT_CHANNEL) {
                if (color != 0) return false;
                this.selectedColor = 0;
                this.selectedExtraction = extracting;
                this.message = "";
                this.state = this.snapshot();
                return true;
            }
            if (color != 0 || action == Action.MODE && !extracting) return false;
            switch (action) {
                case MODE, TOGGLE, MATCH_NBT, ADD, REMOVE, RESOURCE, ROLE -> {
                    return this.apply(player, action, entry, extracting);
                }
                default -> {
                    return false;
                }
            }
        }
        if (action == Action.SELECT_CHANNEL) {
            this.selectedColor = color;
            this.selectedExtraction = extracting;
            this.message = "";
            this.state = this.snapshot();
            return true;
        }
        if (action == Action.ROLE) return this.apply(player, action, entry, extracting);
        final State current = this.snapshot();
        final int resource = resource(action, entry);
        if (action == Action.MODE && (!current.modesEnabled() || !extracting)) return false;
        if ((action == Action.ADD || action == Action.REMOVE || action == Action.TOGGLE || action == Action.MATCH_NBT)
                && !current.filtersEnabled())
            return false;
        if (action == Action.RESOURCE
                && (resource < 0 || resource >= 8 || (current.availableResources() & 1 << resource) == 0))
            return false;
        if (resource < 0 && action != Action.MODE && action != Action.ADD && action != Action.REMOVE
                && action != Action.TOGGLE && action != Action.MATCH_NBT && action != Action.ENABLE_CHANNEL
                && action != Action.CLEAR_LEGACY)
            return false;
        final PipeSavedData.Face saved =
                PipeSavedData.get(player.serverLevel()).face(this.position.asLong(), this.face, true);
        try {
            final var routing = saved.routing();
            if (action == Action.ENABLE_CHANNEL) {
                if (extracting)
                    routing.extraction ^= 1 << color;
                else
                    routing.insertion ^= 1 << color;
            } else {
                if (action == Action.ADD) validateResource(ResourceFilter.normalize(entry));
                final var profile = routing.editProfile(
                        extracting, color, saved.resources(extracting), saved.filter(extracting), saved.mode);
                switch (action) {
                    case RESOURCE -> profile.resources ^= 1 << resource;
                    case MODE -> profile.mode = profile.mode.next();
                    case TOGGLE -> profile.filter.deny(!profile.filter.deny());
                    case MATCH_NBT -> profile.filter.matchNbt(!profile.filter.matchNbt());
                    case ADD -> profile.filter.add(entry);
                    case REMOVE -> profile.filter.remove(entry);
                    case CLEAR_LEGACY -> profile.legacyRules = false;
                    default -> throw new IllegalArgumentException("Invalid channel action");
                }
            }
            final PipeManager manager = PipeManager.get(player.serverLevel());
            if (resource >= 0 || action == Action.ENABLE_CHANNEL)
                manager.routingChanged(this.position, this.face);
            else
                manager.settingsChanged(this.position, this.face);
            this.message = "Settings saved";
            this.state = this.snapshot();
            return true;
        } catch (IllegalArgumentException invalid) {
            this.message = invalid.getMessage();
            return false;
        }
    }
    public boolean apply(final ServerPlayer player, final Action action, final String entry, final boolean extracting) {
        if (!this.stillValid(player)) return false;
        if (!PipeBlock.functional(player.level().getBlockState(this.position))) switch (action) {
                case MODE, TOGGLE, MATCH_NBT, ADD, REMOVE, RESOURCE, ROLE -> {
                }
                default -> {
                    return false;
                }
            }
        final State current = this.snapshot();
        final int resource = resource(action, entry);
        if (action == Action.MODE && !current.modesEnabled()) return false;
        if ((action == Action.TOGGLE || action == Action.MATCH_NBT || action == Action.ADD || action == Action.REMOVE)
                && !current.filtersEnabled())
            return false;
        if (action == Action.RESOURCE
                && (resource < 0 || resource >= 8 || (current.availableResources() & 1 << resource) == 0))
            return false;
        final PipeSavedData.Face saved =
                PipeSavedData.get(player.serverLevel()).face(this.position.asLong(), this.face, true);
        try {
            switch (action) {
                case RESOURCE -> saved.resources(extracting, saved.resources(extracting) ^ 1 << resource);
                case ROLE -> {
                    final int role = nextRole(current.role());
                    PipeManager.get(player.serverLevel()).role(this.position, this.face, role);
                    if (role != PipeState.BOTH) this.selectedExtraction = role == PipeState.PROVIDER;
                }
                case EXTRACT_COLOR, INSERT_COLOR -> {
                    final int color = Integer.parseInt(entry);
                    if (color < 0 || color >= 16) throw new IllegalArgumentException("Invalid dye color");
                    if (action == Action.EXTRACT_COLOR)
                        saved.routing().extraction ^= 1 << color;
                    else
                        saved.routing().insertion ^= 1 << color;
                }
                case EXTRACT_ALL -> saved.routing().extraction = 65535;
                case INSERT_ALL -> saved.routing().insertion = 65535;
                case EXTRACT_NONE -> saved.routing().extraction = 0;
                case INSERT_NONE -> saved.routing().insertion = 0;
                case ASSIGN_EXTRACT, ASSIGN_INSERT -> {
                    final int split = entry.lastIndexOf('=');
                    if (split < 1) throw new IllegalArgumentException("Use resource=channel-mask");
                    final String id = ResourceFilter.normalize(entry.substring(0, split));
                    validateResource(id);
                    final int colors = Integer.parseInt(entry.substring(split + 1), 16);
                    saved.routing().assign(action == Action.ASSIGN_EXTRACT, id, colors);
                }
                case REMOVE_EXTRACT, REMOVE_INSERT -> saved.routing().remove(action == Action.REMOVE_EXTRACT, entry);
                case MODE -> saved.mode = saved.mode.next();
                case TOGGLE -> saved.filter(extracting).deny(!saved.filter(extracting).deny());
                case MATCH_NBT -> saved.filter(extracting).matchNbt(!saved.filter(extracting).matchNbt());
                case ADD -> {
                    final String normalized = ResourceFilter.normalize(entry);
                    validateResource(normalized);
                    saved.filter(extracting).add(normalized);
                }
                case REMOVE -> saved.filter(extracting).remove(entry);
                case SELECT_CHANNEL, ENABLE_CHANNEL, CLEAR_LEGACY -> {
                    return false;
                }
            }
            this.message = "Settings saved";
            if (resource >= 0 || action == Action.EXTRACT_COLOR || action == Action.INSERT_COLOR
                    || action == Action.EXTRACT_ALL || action == Action.INSERT_ALL || action == Action.EXTRACT_NONE
                    || action == Action.INSERT_NONE)
                PipeManager.get(player.serverLevel()).routingChanged(this.position, this.face);
            else
                PipeManager.get(player.serverLevel()).settingsChanged(this.position, this.face);
            this.state = this.snapshot();
            return true;
        } catch (final IllegalArgumentException invalid) {
            this.message = invalid.getMessage();
            return false;
        }
    }
    private static int resource(final Action action, final String entry) {
        if (action != Action.RESOURCE) return -1;
        try {
            return Integer.parseInt(entry);
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }
    private static int nextRole(final int role) {
        return switch (role) {
            case PipeState.AUTO -> PipeState.PROVIDER;
            case PipeState.PROVIDER -> PipeState.BOTH;
            case PipeState.BOTH -> PipeState.DISCONNECTED;
            default -> PipeState.AUTO;
        };
    }
    private static void validateResource(final String id) {
        final String resourceId = ResourceFilter.entryId(id);
        if (!resourceId.startsWith("#") && !PipeManager.platform().resourceExists(resourceId))
            throw new IllegalArgumentException("Unknown resource ID");
    }
    @Override
    public boolean stillValid(final Player player) {
        if (this.viewer.level().isClientSide) return player == this.viewer;
        if (player != this.viewer || player.level() != this.level || !(player instanceof final ServerPlayer server)
                || !player.mayBuild() || !player.level().hasChunkAt(this.position)
                || player.distanceToSqr(this.position.getCenter()) > 64
                || player.level().getBlockState(this.position).getBlock() != this.block || this.block == null
                || !server.serverLevel().mayInteract(server, this.position))
            return false;
        if (player.level().getBlockEntity(this.position) instanceof final WirelessMenuAccess wireless
                && !wireless.canManage(server))
            return false;
        return (this.state == null || this.state.link()
                       || this.state.functional() == PipeBlock.functional(player.level().getBlockState(this.position)))
                && isEndpoint(server.serverLevel(), this.position, this.face);
    }
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (this.viewer instanceof final ServerPlayer player && this.stillValid(player)) {
            final State current = this.snapshot();
            if (!current.equals(this.state)) {
                this.state = current;
                PipeSettingsPackets.sync(player, this);
            }
        }
    }
    @Override
    public void clicked(final int slot, final int button, final ClickType type, final Player player) {
        if (this.stillValid(player)) super.clicked(slot, button, type, player);
    }
    @Override
    public ItemStack quickMoveStack(final Player player, final int index) {
        if (!this.stillValid(player) || index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        final Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        final ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < 27) {
            if (!this.moveItemStackTo(stack, 27, 36, false)) return ItemStack.EMPTY;
        } else if (!this.moveItemStackTo(stack, 0, 27, false))
            return ItemStack.EMPTY;
        if (stack.isEmpty())
            slot.set(ItemStack.EMPTY);
        else
            slot.setChanged();
        slot.onTake(player, stack);
        return original;
    }
}
