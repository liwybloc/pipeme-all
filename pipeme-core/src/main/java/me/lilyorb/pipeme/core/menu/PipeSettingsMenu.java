package me.lilyorb.pipeme.menu;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.network.PipeManager;
import me.lilyorb.pipeme.core.network.PipeSavedData;
import me.lilyorb.pipeme.core.network.PipeState;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.transport.PipeTier;
import me.lilyorb.pipeme.core.transport.ResourceFilter;
import me.lilyorb.pipeme.core.transport.TransferMode;
import me.lilyorb.pipeme.wireless.WirelessPipeEntity;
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
import java.util.List;

public final class PipeSettingsMenu extends AbstractContainerMenu {
    public enum Action { MODE, TOGGLE, ADD, REMOVE, ITEM, FLUID, ENERGY, CHEMICAL, ROLE, EXTRACT_COLOR, INSERT_COLOR, EXTRACT_ALL, INSERT_ALL, EXTRACT_NONE, INSERT_NONE, ASSIGN_EXTRACT, ASSIGN_INSERT, REMOVE_EXTRACT, REMOVE_INSERT, SELECT_CHANNEL, ENABLE_CHANNEL, CLEAR_LEGACY }
    public record State(PipeTier tier, TransferMode mode, boolean deny, boolean items, List<String> entries, int resources, boolean gas, boolean insertion, int role, int extractionChannels, int insertionChannels, java.util.Map<String,Integer> extractionRules, java.util.Map<String,Integer> insertionRules, int color, boolean extracting, boolean legacyGuard, boolean functional) {
        public State { if (color < 0 || color >= 16) throw new IllegalArgumentException("Invalid color"); entries = List.copyOf(entries); extractionRules = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(extractionRules)); insertionRules = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(insertionRules)); }
        public boolean modesEnabled() { return this.tier.ordinal() >= PipeTier.IRON.ordinal(); }
        public boolean filtersEnabled() { return this.items; }
        public void write(final FriendlyByteBuf buffer) {
            buffer.writeEnum(this.tier); buffer.writeEnum(this.mode); buffer.writeBoolean(this.deny); buffer.writeBoolean(this.items); buffer.writeByte(this.resources); buffer.writeBoolean(this.gas); buffer.writeBoolean(this.insertion);
            buffer.writeVarInt(this.entries.size());
            for (final String entry : this.entries) buffer.writeUtf(entry,256);
            buffer.writeByte(this.role); buffer.writeShort(this.extractionChannels); buffer.writeShort(this.insertionChannels);
            writeRules(buffer,this.extractionRules); writeRules(buffer,this.insertionRules); buffer.writeByte(this.color); buffer.writeBoolean(this.extracting); buffer.writeBoolean(this.legacyGuard); buffer.writeBoolean(this.functional);
        }
        public static State read(final FriendlyByteBuf buffer) {
            final PipeTier tier = buffer.readEnum(PipeTier.class);
            final TransferMode mode = buffer.readEnum(TransferMode.class);
            final boolean deny = buffer.readBoolean(), items = buffer.readBoolean();
            final int resources = buffer.readUnsignedByte();
            final boolean gas = buffer.readBoolean(), insertion = buffer.readBoolean();
            final int count = buffer.readVarInt();
            if (count < 0 || count > ResourceFilter.LIMIT) throw new IllegalArgumentException("Invalid filter size");
            final java.util.ArrayList<String> entries = new java.util.ArrayList<>(count);
            for (int i = 0; i < count; i++) entries.add(buffer.readUtf(256));
            final int role = buffer.readUnsignedByte(); if (role > 3) throw new IllegalArgumentException("Invalid role");
            return new State(tier,mode,deny,items,entries,resources,gas,insertion,role,buffer.readUnsignedShort(),buffer.readUnsignedShort(),readRules(buffer),readRules(buffer),buffer.readUnsignedByte(),buffer.readBoolean(),buffer.readBoolean(),buffer.readBoolean());
        }
        private static void writeRules(final FriendlyByteBuf buffer, final java.util.Map<String,Integer> rules) {
            buffer.writeVarInt(rules.size()); for (final var entry : rules.entrySet()) { buffer.writeUtf(entry.getKey(),256); buffer.writeShort(entry.getValue()); }
        }
        private static java.util.Map<String,Integer> readRules(final FriendlyByteBuf buffer) {
            final int count = buffer.readVarInt(); if (count < 0 || count > 64) throw new IllegalArgumentException("Invalid assignment count");
            final java.util.Map<String,Integer> rules = new java.util.LinkedHashMap<>();
            for (int i = 0; i < count; i++) rules.put(ResourceFilter.normalize(buffer.readUtf(256)),buffer.readUnsignedShort());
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
        this.selectedExtraction = (PipeSavedData.get(((ServerPlayer)this.viewer).serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3) != PipeState.AUTO;
        this.state = this.snapshot();
    }
    private PipeSettingsMenu(final int id, final Inventory inventory, final BlockPos position, final int face, final State state) {
        super(PipeMe.PIPE_SETTINGS_MENU.get(), id);
        if (face < 0 || face >= 6) throw new IllegalArgumentException("Invalid pipe face");
        this.viewer = inventory.player; this.level = this.viewer.level(); this.position = position.immutable(); this.face = face; this.state = state;
        this.block = this.viewer.level().getBlockState(position).getBlock() instanceof final PipeBlock pipe ? pipe : null;
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) this.addSlot(new Slot(inventory, 9 + row * 9 + col, 8 + col * 18, 198 + row * 18));
        for (int col = 0; col < 9; col++) this.addSlot(new Slot(inventory, col, 8 + col * 18, 256));
    }
    public static PipeSettingsMenu client(final int id, final Inventory inventory, final FriendlyByteBuf buffer) {
        return new PipeSettingsMenu(id,inventory,buffer.readBlockPos(),buffer.readUnsignedByte(),State.read(buffer));
    }
    public static boolean open(final ServerPlayer player, final BlockPos position, final int face) {
        if (face < 0 || face >= 6 || !player.mayBuild() || !player.level().hasChunkAt(position)
                || !(player.level().getBlockState(position).getBlock() instanceof PipeBlock)) return false;
        if (!isEndpoint(player.serverLevel(),position,face)) return false;
        if (player.level().getBlockEntity(position) instanceof final WirelessPipeEntity entity && !entity.canManage(player)) return false;
        final boolean insertion = (PipeSavedData.get(player.serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3) == PipeState.AUTO;
        final Component title = Component.translatable(insertion ? "gui.pipeme.insertion_settings" : "gui.pipeme.provider_settings").append(" - ")
                .append(Component.translatable("face.pipeme." + net.minecraft.core.Direction.from3DDataValue(face).getName()));
        NetworkHooks.openScreen(player,new SimpleMenuProvider((id, inventory, ignored) -> new PipeSettingsMenu(id,inventory,position,face),title),buffer -> {
            buffer.writeBlockPos(position); buffer.writeByte(face);
            snapshot(player,position,face,0,!insertion).write(buffer);
        });
        return true;
    }
    private static boolean isEndpoint(final net.minecraft.server.level.ServerLevel level, final BlockPos position, final int face) {
        final int configuration = PipeSavedData.get(level).configuration(position.asLong());
        if ((configuration >>> (face * 2) & 3) == PipeState.DISCONNECTED) return false;
        final BlockPos adjacent = position.relative(net.minecraft.core.Direction.from3DDataValue(face));
        return level.hasChunkAt(adjacent) && !(level.getBlockState(adjacent).getBlock() instanceof PipeBlock)
                && (level.getBlockEntity(adjacent) != null || me.lilyorb.pipeme.interop.ConduitTypes.any(level.getBlockState(adjacent))
                    && PipeSavedData.get(level).conduitsAllowed(position.asLong()));
    }
    private static State snapshot(final ServerPlayer player, final BlockPos position, final int face, final int color, final boolean extracting) {
        final PipeSavedData.Face saved = PipeSavedData.get(player.serverLevel()).face(position.asLong(),face,true);
        final PipeTier tier = (PipeTier) PipeManager.get(player.serverLevel()).tier(position,face);
        final boolean items = player.level().getBlockState(position).getBlock() instanceof final PipeBlock pipe
                && (pipe.universal() || pipe.resourceType() == ResourceType.ITEM && tier.ordinal() >= PipeTier.DIAMOND.ordinal());
        final boolean functional = PipeBlock.functional(player.level().getBlockState(position));
        final var profile = !functional || saved.routing == null ? null : saved.routing.profile(extracting,color);
        final ResourceFilter filter = profile == null ? saved.filter : profile.filter;
        return new State(tier,profile == null ? saved.mode : profile.mode,filter.deny(),items,filter.entries(),profile == null ? saved.resources : profile.resources,
                net.minecraftforge.fml.ModList.get().isLoaded("mekanism"),
                (PipeSavedData.get(player.serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3) == PipeState.AUTO,
                PipeSavedData.get(player.serverLevel()).configuration(position.asLong()) >>> (face * 2) & 3,
                functional ? saved.extractionChannels() : 0,functional ? saved.insertionChannels() : 0,!functional || saved.routing == null ? java.util.Map.of() : saved.routing.rules(true),!functional || saved.routing == null ? java.util.Map.of() : saved.routing.rules(false),color,extracting,functional && saved.routing != null && !saved.routing.rules(extracting).isEmpty() && (profile == null || profile.legacyRules),functional);
    }
    private State snapshot() { return snapshot((ServerPlayer) this.viewer,this.position,this.face,this.selectedColor,this.selectedExtraction); }
    public State state() { return this.state; }
    public String message() { return this.message; }
    public void update(final State state, final String message) { this.state = state; this.message = message; }
    public boolean applyChannel(final ServerPlayer player, final Action action, final String entry, final int color, final boolean extracting) {
        if (!this.stillValid(player) || color < 0 || color >= 16) return false;
        if (!PipeBlock.functional(player.level().getBlockState(this.position))) {
            if (action == Action.SELECT_CHANNEL) {
                if (color != 0) return false;
                this.selectedColor = 0; this.selectedExtraction = extracting;
                this.message = ""; this.state = this.snapshot(); return true;
            }
            if (color != 0 || action == Action.MODE && !extracting) return false;
            switch (action) {
                case MODE, TOGGLE, ADD, REMOVE, ITEM, FLUID, ENERGY, CHEMICAL, ROLE -> { return this.apply(player,action,entry); }
                default -> { return false; }
            }
        }
        if (action == Action.SELECT_CHANNEL) {
            this.selectedColor = color; this.selectedExtraction = extracting;
            this.message = ""; this.state = this.snapshot(); return true;
        }
        if (action == Action.ROLE) return this.apply(player,action,entry);
        final State current = this.snapshot();
        final int resource = switch (action) { case ITEM -> 0; case ENERGY -> 1; case FLUID -> 2; case CHEMICAL -> 3; default -> -1; };
        if (action == Action.MODE && (!current.modesEnabled() || !extracting)) return false;
        if ((action == Action.ADD || action == Action.REMOVE || action == Action.TOGGLE) && !current.filtersEnabled()) return false;
        if (resource == 3 && !current.gas()) return false;
        if (resource < 0 && action != Action.MODE && action != Action.ADD && action != Action.REMOVE && action != Action.TOGGLE && action != Action.ENABLE_CHANNEL && action != Action.CLEAR_LEGACY) return false;
        final PipeSavedData.Face saved = PipeSavedData.get(player.serverLevel()).face(this.position.asLong(),this.face,true);
        try {
            final var routing = saved.routing();
            if (action == Action.ENABLE_CHANNEL) {
                if (extracting) routing.extraction ^= 1 << color; else routing.insertion ^= 1 << color;
            } else {
                if (action == Action.ADD) validateResource(ResourceFilter.normalize(entry));
                final var profile = routing.editProfile(extracting,color,saved.resources,saved.filter,saved.mode);
                switch (action) {
                    case ITEM, FLUID, ENERGY, CHEMICAL -> profile.resources ^= 1 << resource;
                    case MODE -> profile.mode = profile.mode.next();
                    case TOGGLE -> profile.filter.deny(!profile.filter.deny());
                    case ADD -> profile.filter.add(entry);
                    case REMOVE -> profile.filter.remove(entry);
                    case CLEAR_LEGACY -> profile.legacyRules = false;
                    default -> throw new IllegalArgumentException("Invalid channel action");
                }
            }
            final PipeManager manager = PipeManager.get(player.serverLevel());
            if (resource >= 0 || action == Action.ENABLE_CHANNEL) manager.routingChanged(this.position,this.face);
            else manager.settingsChanged(this.position,this.face);
            this.message = "Settings saved"; this.state = this.snapshot(); return true;
        } catch (IllegalArgumentException invalid) { this.message = invalid.getMessage(); return false; }
    }
    public boolean apply(final ServerPlayer player, final Action action, final String entry) {
        if (!this.stillValid(player)) return false;
        if (!PipeBlock.functional(player.level().getBlockState(this.position))) switch (action) {
            case MODE, TOGGLE, ADD, REMOVE, ITEM, FLUID, ENERGY, CHEMICAL, ROLE -> { }
            default -> { return false; }
        }
        final State current = this.snapshot();
        final int resource = switch (action) { case ITEM -> 0; case ENERGY -> 1; case FLUID -> 2; case CHEMICAL -> 3; default -> -1; };
        if (action == Action.MODE && !current.modesEnabled()) return false;
        if ((action == Action.TOGGLE || action == Action.ADD || action == Action.REMOVE) && !current.filtersEnabled()) return false;
        if (resource == 3 && !current.gas()) return false;
        final PipeSavedData.Face saved = PipeSavedData.get(player.serverLevel()).face(this.position.asLong(),this.face,true);
        try {
            switch (action) {
                case ITEM, FLUID, ENERGY, CHEMICAL -> saved.resources ^= 1 << resource;
                case ROLE -> {
                    int role = current.role() == PipeState.AUTO ? PipeState.PROVIDER : current.role() == PipeState.PROVIDER ? PipeState.BOTH : PipeState.AUTO;
                    PipeManager.get(player.serverLevel()).role(this.position,this.face,role);
                    if (role != PipeState.BOTH) this.selectedExtraction = role == PipeState.PROVIDER;
                }
                case EXTRACT_COLOR, INSERT_COLOR -> {
                    final int color = Integer.parseInt(entry); if (color < 0 || color >= 16) throw new IllegalArgumentException("Invalid dye color");
                    if (action == Action.EXTRACT_COLOR) saved.routing().extraction ^= 1 << color; else saved.routing().insertion ^= 1 << color;
                }
                case EXTRACT_ALL -> saved.routing().extraction = 65535;
                case INSERT_ALL -> saved.routing().insertion = 65535;
                case EXTRACT_NONE -> saved.routing().extraction = 0;
                case INSERT_NONE -> saved.routing().insertion = 0;
                case ASSIGN_EXTRACT, ASSIGN_INSERT -> {
                    final int split = entry.lastIndexOf('='); if (split < 1) throw new IllegalArgumentException("Use resource=channel-mask");
                    final String id = ResourceFilter.normalize(entry.substring(0,split));
                    validateResource(id);
                    final int colors = Integer.parseInt(entry.substring(split + 1),16);
                    saved.routing().assign(action == Action.ASSIGN_EXTRACT,id,colors);
                }
                case REMOVE_EXTRACT, REMOVE_INSERT -> saved.routing().remove(action == Action.REMOVE_EXTRACT,entry);
                case MODE -> saved.mode = saved.mode.next();
                case TOGGLE -> saved.filter.deny(!saved.filter.deny());
                case ADD -> {
                    final String normalized = ResourceFilter.normalize(entry);
                    if (!normalized.startsWith("#") && !ForgeRegistries.ITEMS.containsKey(new ResourceLocation(normalized))
                            && !ForgeRegistries.FLUIDS.containsKey(new ResourceLocation(normalized))
                            && !me.lilyorb.pipeme.transport.Adapters.chemicalExists(normalized)) throw new IllegalArgumentException("Unknown resource ID");
                    saved.filter.add(normalized);
                }
                case REMOVE -> saved.filter.remove(entry);
                case SELECT_CHANNEL, ENABLE_CHANNEL, CLEAR_LEGACY -> { return false; }
            }
            this.message = "Settings saved";
            if (resource >= 0 || action == Action.EXTRACT_COLOR || action == Action.INSERT_COLOR || action == Action.EXTRACT_ALL || action == Action.INSERT_ALL || action == Action.EXTRACT_NONE || action == Action.INSERT_NONE)
                PipeManager.get(player.serverLevel()).routingChanged(this.position,this.face);
            else PipeManager.get(player.serverLevel()).settingsChanged(this.position,this.face);
            this.state = this.snapshot();
            return true;
        } catch (final IllegalArgumentException invalid) { this.message = invalid.getMessage(); return false; }
    }
    private static void validateResource(final String id) {
        if (!id.equals("minecraft:energy") && !id.startsWith("#") && !ForgeRegistries.ITEMS.containsKey(new ResourceLocation(id)) && !ForgeRegistries.FLUIDS.containsKey(new ResourceLocation(id))
                && !me.lilyorb.pipeme.transport.Adapters.chemicalExists(id)) throw new IllegalArgumentException("Unknown resource ID");
    }
    @Override public boolean stillValid(final Player player) {
        if (this.viewer.level().isClientSide) return player == this.viewer;
        if (player != this.viewer || player.level() != this.level || !(player instanceof final ServerPlayer server) || !player.mayBuild()
                || !player.level().hasChunkAt(this.position) || player.distanceToSqr(this.position.getCenter()) > 64
                || player.level().getBlockState(this.position).getBlock() != this.block || this.block == null
                || !server.serverLevel().mayInteract(server,this.position)) return false;
        if (player.level().getBlockEntity(this.position) instanceof final WirelessPipeEntity wireless && !wireless.canManage(server)) return false;
        return (this.state == null || this.state.functional() == PipeBlock.functional(player.level().getBlockState(this.position)))
                && isEndpoint(server.serverLevel(),this.position,this.face);
    }
    @Override public void broadcastChanges() {
        super.broadcastChanges();
        if (this.viewer instanceof final ServerPlayer player && this.stillValid(player)) {
            final State current = this.snapshot();
            if (!current.equals(this.state)) { this.state = current; PipeSettingsPackets.sync(player,this); }
        }
    }
    @Override public void clicked(final int slot, final int button, final ClickType type, final Player player) {
        if (this.stillValid(player)) super.clicked(slot,button,type,player);
    }
    @Override public ItemStack quickMoveStack(final Player player, final int index) {
        if (!this.stillValid(player) || index < 0 || index >= this.slots.size()) return ItemStack.EMPTY;
        final Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        final ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < 27) {
            if (!this.moveItemStackTo(stack,27,36,false)) return ItemStack.EMPTY;
        } else if (!this.moveItemStackTo(stack,0,27,false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        slot.onTake(player,stack);
        return original;
    }
}
