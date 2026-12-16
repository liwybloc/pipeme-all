package me.lilyorb.pipeme.extended;

import com.mojang.logging.LogUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;

final class NativeStorage {
    private NativeStorage() {
    }
    private enum Mode { SOURCE, AIR, MANA, HEAT_MEK, HEAT_PNC }

    static final Binding SOURCE = new Binding("ars_nouveau", "ars_nouveau",
            "com.hollingsworth.arsnouveau.api.source.ISourceTile", null, null, Mode.SOURCE);
    static final Binding AIR =
            new Binding("pneumaticcraft", "pneumaticcraft", "me.desht.pneumaticcraft.api.tileentity.IAirHandlerMachine",
                    "me.desht.pneumaticcraft.api.PNCCapabilities", "AIR_HANDLER_MACHINE_CAPABILITY", Mode.AIR);
    static final Binding MANA =
            new Binding("botania", "botania", "vazkii.botania.api.mana.ManaPool", null, null, Mode.MANA);
    static final Binding MEK_HEAT = new Binding("mekanism", "mekanism", "mekanism.api.heat.IHeatHandler",
            "mekanism.common.capabilities.Capabilities", "HEAT_HANDLER", Mode.HEAT_MEK);
    static final Binding PNC_HEAT =
            new Binding("pneumaticcraft", "pneumaticcraft", "me.desht.pneumaticcraft.api.heat.IHeatExchangerLogic",
                    "me.desht.pneumaticcraft.api.PNCCapabilities", "HEAT_EXCHANGER_CAPABILITY", Mode.HEAT_PNC);
    static final class Binding {
        private final String mod;
        private final String variant;
        private final String typeName;
        private final String capabilityOwner;
        private final String capabilityName;
        private final Mode mode;
        private volatile boolean attempted;
        private volatile Methods methods;
        Binding(final String mod, final String variant, final String typeName, final String capabilityOwner,
                final String capabilityName, final Mode mode) {
            this.mod = mod;
            this.variant = variant;
            this.typeName = typeName;
            this.capabilityOwner = capabilityOwner;
            this.capabilityName = capabilityName;
            this.mode = mode;
        }
        String variant() {
            return this.variant;
        }
        boolean available() {
            return resolve() != null;
        }
        private synchronized Methods resolve() {
            if (!ModList.get().isLoaded(this.mod)) return null;
            if (this.attempted) return this.methods;
            this.attempted = true;
            try {
                final ClassLoader loader = NativeStorage.class.getClassLoader();
                final Class<?> type = Class.forName(this.typeName, false, loader);
                final Class<?> owner =
                        this.capabilityOwner == null ? null : Class.forName(this.capabilityOwner, false, loader);
                if (owner != null) owner.getField(this.capabilityName);
                this.methods = switch (this.mode) {
                    case SOURCE ->
                        new Methods(type, owner, type.getMethod("getSource"), type.getMethod("getMaxSource"),
                                type.getMethod("canAcceptSource"), type.getMethod("getTransferRate"),
                                type.getMethod("addSource", int.class), type.getMethod("removeSource", int.class));
                    case AIR ->
                        new Methods(type, owner, type.getMethod("getAir"), type.getMethod("getVolume"),
                                type.getMethod("getDangerPressure"), type.getMethod("maxPressure"),
                                type.getMethod("addAir", int.class), null);
                    case MANA ->
                        new Methods(type, owner, type.getMethod("getCurrentMana"), type.getMethod("getMaxMana"),
                                type.getMethod("canReceiveManaFromBursts"), null,
                                type.getMethod("receiveMana", int.class), null);
                    case HEAT_MEK ->
                        new Methods(type, owner, type.getMethod("getTotalTemperature"),
                                type.getMethod("getTotalHeatCapacity"), type.getMethod("getHeatCapacitorCount"), null,
                                type.getMethod("handleHeat", double.class), null);
                    case HEAT_PNC ->
                        new Methods(type, owner, type.getMethod("getTemperature"), type.getMethod("getThermalCapacity"),
                                null, null, type.getMethod("addHeat", double.class), null);
                };
            } catch (ReflectiveOperationException | LinkageError failure) {
                LogUtils.getLogger().warn(
                        "Pipe Me Extended: incompatible {} integration ({})", this.mod, this.typeName, failure);
            }
            return this.methods;
        }

        @SuppressWarnings("unchecked")
        Access open(final BlockEntity machine, final Direction side) {
            final Methods api = this.resolve();
            if (api == null) return null;
            LazyOptional<Object> optional = null;
            Object handler = machine;
            if (api.capabilityOwner != null) {
                try {
                    final Capability<Object> capability =
                            (Capability<Object>) api.capabilityOwner.getField(this.capabilityName).get(null);
                    optional = machine.getCapability(capability, side);
                    handler = optional.orElse(null);
                } catch (ReflectiveOperationException | LinkageError failure) {
                    return null;
                }
            }
            if (!api.type.isInstance(handler)) return null;
            return new Access(machine, handler, optional, this.variant, this.mode, api);
        }
    }

    private record Methods(Class<?> type, Class<?> capabilityOwner, Method current, Method capacity, Method constraint,
            Method limit, Method add, Method remove) {}

    private record HeatState(long tick, double observed, double pending) {}

    private static final Map<Object, HeatState> HEAT = new WeakHashMap<>();

    static final class Access {
        private static final double MIN_HEAT = 300.0, MAX_HEAT = 2000.0;
        private final BlockEntity machine;
        private final Object handler;
        private final LazyOptional<Object> optional;
        private final String variant;
        private final Mode mode;
        private final Methods api;
        Access(final BlockEntity machine, final Object handler, final LazyOptional<Object> optional,
                final String variant, final Mode mode, final Methods api) {
            this.machine = machine;
            this.handler = handler;
            this.optional = optional;
            this.variant = variant;
            this.mode = mode;
            this.api = api;
        }
        Object handler() {
            return this.handler;
        }
        LazyOptional<Object> optional() {
            return this.optional;
        }
        String variant() {
            return this.variant;
        }
        private boolean thermal() {
            return this.mode == Mode.HEAT_MEK || this.mode == Mode.HEAT_PNC;
        }

        private Object call(final Method method, final Object... arguments) {
            try {
                return method.invoke(this.handler, arguments);
            } catch (final IllegalAccessException failure) {
                throw new IllegalStateException(failure);
            } catch (final InvocationTargetException failure) {
                throw new IllegalStateException("Native resource handler failed", failure.getCause());
            }
        }

        private double number(final Method method) {
            return ((Number) this.call(method)).doubleValue();
        }

        private boolean flag(final Method method) {
            return Boolean.TRUE.equals(this.call(method));
        }

        private long count(final Method method) {
            return Math.max(0, ((Number) this.call(method)).longValue());
        }

        private long integerAmount(final double value) {
            return Double.isFinite(value) && value > 0 ? (long) Math.min(Integer.MAX_VALUE, Math.floor(value)) : 0;
        }

        private double heatCapacity() {
            if (this.mode == Mode.HEAT_MEK && this.count(this.api.constraint) == 0) return 0;
            final double value = this.number(this.api.capacity);
            return Double.isFinite(value) && value > 0 ? value : 0;
        }

        private double effectiveHeat(final double capacity) {
            final double temperature = this.number(this.api.current);
            if (!Double.isFinite(temperature) || temperature < 0 || capacity <= 0) return Double.NaN;
            final double observed = temperature * capacity;
            if (!Double.isFinite(observed)) return Double.NaN;
            if (this.mode != Mode.HEAT_MEK) return observed;
            assert this.machine.getLevel() != null;
            final long tick = this.machine.getLevel().getGameTime();
            synchronized (HEAT) {
                final HeatState state = HEAT.get(this.handler);
                if (state == null || state.tick != tick || Double.compare(state.observed, observed) != 0) {
                    HEAT.put(this.handler, new HeatState(tick, observed, 0));
                    return observed;
                }
                return observed + state.pending;
            }
        }
        long available() {
            if (this.thermal()) {
                final double capacity = this.heatCapacity();
                return this.integerAmount(this.effectiveHeat(capacity) - capacity * MIN_HEAT);
            }
            final long current = this.count(this.api.current);
            return this.mode == Mode.SOURCE ? Math.min(current, this.count(this.api.limit))
                                            : Math.min(Integer.MAX_VALUE, current);
        }

        long room() {
            if (this.thermal()) {
                final double capacity = this.heatCapacity();
                return this.integerAmount(capacity * MAX_HEAT - this.effectiveHeat(capacity));
            }
            if ((this.mode == Mode.SOURCE || this.mode == Mode.MANA) && !this.flag(this.api.constraint)) return 0;
            if (this.mode == Mode.AIR) {
                final double pressure = Math.min(this.number(this.api.constraint), this.number(this.api.limit)) - .05;
                final double volume = this.number(this.api.capacity);
                final double air = this.number(this.api.current);
                if (!Double.isFinite(pressure) || pressure <= 0 || !Double.isFinite(volume) || volume <= 0) return 0;
                return this.integerAmount(Math.min(Integer.MAX_VALUE, Math.floor(pressure * volume)) - air);
            }
            return Math.min(
                    Integer.MAX_VALUE, Math.max(0, this.count(this.api.capacity) - this.count(this.api.current)));
        }

        long add(final long amount) {
            return this.change(Math.min(amount, this.room()), true);
        }

        long remove(final long amount) {
            return this.change(Math.min(amount, this.available()), false);
        }

        private long change(final long amount, final boolean inserting) {
            if (amount <= 0) return 0;
            final int requested = (int) Math.min(Integer.MAX_VALUE, amount);
            if (this.thermal()) {
                final double delta = inserting ? requested : -requested;
                if (this.mode == Mode.HEAT_MEK) {
                    synchronized (HEAT) {
                        final double capacity = this.heatCapacity();
                        if (!Double.isFinite(this.effectiveHeat(capacity))) return 0;
                        final HeatState state = HEAT.get(this.handler);
                        this.call(this.api.add, delta);
                        HEAT.put(this.handler, new HeatState(state.tick, state.observed, state.pending + delta));
                    }
                } else {
                    this.call(this.api.add, delta);
                }
                this.machine.setChanged();
                return requested;
            }
            final double before = this.number(this.api.current);
            if (!inserting && this.api.remove != null) {
                this.call(this.api.remove, requested);
            } else {
                this.call(this.api.add, inserting ? requested : -requested);
            }
            final double after = this.number(this.api.current);
            final long moved = Math.min(requested, this.integerAmount(inserting ? after - before : before - after));
            if (moved > 0) this.machine.setChanged();
            return moved;
        }
    }
}
