package me.lilyorb.pipeme.extended;

import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import com.mojang.logging.LogUtils;

final class NativeStorage {
    private NativeStorage() {
    }
    private enum Mode { SOURCE, AIR, MANA, HEAT_MEK, HEAT_PNC }
    static final Binding SOURCE = new Binding("ars_nouveau","ars_nouveau", "com.hollingsworth.arsnouveau.api.source.ISourceTile",null,null,Mode.SOURCE);
    static final Binding AIR = new Binding("pneumaticcraft","pneumaticcraft", "me.desht.pneumaticcraft.api.tileentity.IAirHandlerMachine","me.desht.pneumaticcraft.api.PNCCapabilities","AIR_HANDLER_MACHINE_CAPABILITY",Mode.AIR);
    static final Binding MANA = new Binding("botania","botania","vazkii.botania.api.mana.ManaPool",null,null,Mode.MANA);
    static final Binding MEK_HEAT = new Binding("mekanism","mekanism","mekanism.api.heat.IHeatHandler","mekanism.common.capabilities.Capabilities","HEAT_HANDLER",Mode.HEAT_MEK);
    static final Binding PNC_HEAT = new Binding("pneumaticcraft","pneumaticcraft","me.desht.pneumaticcraft.api.heat.IHeatExchangerLogic","me.desht.pneumaticcraft.api.PNCCapabilities","HEAT_EXCHANGER_CAPABILITY",Mode.HEAT_PNC);
    static final class Binding {
        private final String mod, variant, typeName, capabilityOwner, capabilityName;
        private final Mode mode;
        private volatile boolean attempted;
        private volatile Methods methods;
        Binding(String mod,String variant,String typeName,String capabilityOwner,String capabilityName,Mode mode) {
            this.mod = mod; this.variant = variant; this.typeName = typeName; this.capabilityOwner = capabilityOwner; this.capabilityName = capabilityName; this.mode = mode;
        }
        String variant() {
            return this.variant;
        }
        boolean available() {
            return resolve() != null;
        }
        private synchronized Methods resolve() {
            if (!ModList.get().isLoaded(mod)) return null;
            if (attempted) return methods;
            attempted = true;
            try {
                final ClassLoader loader = NativeStorage.class.getClassLoader();
                final Class<?> type = Class.forName(typeName,false,loader);
                final Class<?> owner = capabilityOwner == null ? null : Class.forName(capabilityOwner,false,loader);
                if (owner != null) owner.getField(capabilityName);
                methods = switch (mode) {
                    case SOURCE -> new Methods(type,owner,type.getMethod("getSource"),type.getMethod("getMaxSource"),type.getMethod("canAcceptSource"),type.getMethod("getTransferRate"),type.getMethod("addSource",int.class),type.getMethod("removeSource",int.class));
                    case AIR -> new Methods(type,owner,type.getMethod("getAir"),type.getMethod("getVolume"),type.getMethod("getDangerPressure"),type.getMethod("maxPressure"),type.getMethod("addAir",int.class),null);
                    case MANA -> new Methods(type,owner,type.getMethod("getCurrentMana"),type.getMethod("getMaxMana"),type.getMethod("canReceiveManaFromBursts"),null,type.getMethod("receiveMana",int.class),null);
                    case HEAT_MEK -> new Methods(type,owner,type.getMethod("getTotalTemperature"),type.getMethod("getTotalHeatCapacity"),type.getMethod("getHeatCapacitorCount"),null,type.getMethod("handleHeat",double.class),null);
                    case HEAT_PNC -> new Methods(type,owner,type.getMethod("getTemperature"),type.getMethod("getThermalCapacity"),null,null,type.getMethod("addHeat",double.class),null);
                };
            } catch (ReflectiveOperationException | LinkageError failure) {
                LogUtils.getLogger().warn("Pipe Me Extended: incompatible {} integration ({})",mod,typeName,failure);
            }
            return methods;
        }
        @SuppressWarnings("unchecked")
        Access open(BlockEntity machine,Direction side) {
            final Methods api = resolve(); if (api == null) return null;
            LazyOptional<Object> optional = null; Object handler = machine;
            if (api.capabilityOwner != null) {
                try { optional = machine.getCapability((Capability<Object>)api.capabilityOwner.getField(capabilityName).get(null),side); handler = optional.orElse(null); }
                catch (ReflectiveOperationException | LinkageError failure) {
                  return null;
              }
            }
            if (!api.type.isInstance(handler)) return null;
            return new Access(machine,handler,optional,variant,mode,api);
        }
    }
    private record Methods(Class<?> type,Class<?> capabilityOwner,Method current,Method capacity,Method constraint,Method limit,Method add,Method remove) {
    }
    private record HeatState(long tick,double observed,double pending) {
    }
    private static final Map<Object,HeatState> HEAT = new WeakHashMap<>();
    static final class Access {
        private static final double MIN_HEAT = 300.0, MAX_HEAT = 2000.0;
        private final BlockEntity machine;
        private final Object handler;
        private final LazyOptional<Object> optional;
        private final String variant;
        private final Mode mode;
        private final Methods api;
        Access(BlockEntity machine,Object handler,LazyOptional<Object> optional,String variant,Mode mode,Methods api) {
            this.machine = machine; this.handler = handler; this.optional = optional; this.variant = variant; this.mode = mode; this.api = api;
        }
        Object handler() {
            return handler;
        }
        LazyOptional<Object> optional() {
            return optional;
        }
        String variant() {
            return variant;
        }
        private boolean thermal() {
            return mode == Mode.HEAT_MEK || mode == Mode.HEAT_PNC;
        }
        private Object call(Method method,Object... arguments) {
            try { return method.invoke(handler,arguments); }
            catch (IllegalAccessException failure) {
              throw new IllegalStateException(failure);
          }
            catch (InvocationTargetException failure) {
              throw new IllegalStateException("Native resource handler failed",failure.getCause());
          }
        }
        private double number(Method method) {
            return ((Number)call(method)).doubleValue();
        }
        private boolean flag(Method method) {
            return Boolean.TRUE.equals(call(method));
        }
        private long count(Method method) {
            return Math.max(0,((Number)call(method)).longValue());
        }
        private long integerAmount(double value) {
            return Double.isFinite(value) && value > 0 ? (long)Math.min(Integer.MAX_VALUE,Math.floor(value)) : 0;
        }
        private double heatCapacity() {
            if (mode == Mode.HEAT_MEK && count(api.constraint) == 0) return 0;
            final double value = number(api.capacity); return Double.isFinite(value) && value > 0 ? value : 0;
        }
        private double effectiveHeat(double capacity) {
            final double temperature = number(api.current);
            if (!Double.isFinite(temperature) || temperature < 0 || capacity <= 0) return Double.NaN;
            final double observed = temperature * capacity;
            if (!Double.isFinite(observed)) return Double.NaN;
            if (mode != Mode.HEAT_MEK) return observed;
            assert machine.getLevel() != null;
            final long tick = machine.getLevel().getGameTime();
            synchronized (HEAT) {
                final HeatState state = HEAT.get(handler);
                if (state == null || state.tick != tick || Double.compare(state.observed,observed) != 0) {
                    HEAT.put(handler,new HeatState(tick,observed,0)); return observed;
                }
                return observed + state.pending;
            }
        }
        long available() {
            if (thermal()) {
              final double capacity = heatCapacity();
              return integerAmount(effectiveHeat(capacity) - capacity * MIN_HEAT);
          }
            final long current = count(api.current);
            return mode == Mode.SOURCE ? Math.min(current,count(api.limit)) : Math.min(Integer.MAX_VALUE,current);
        }
        long room() {
            if (thermal()) {
              final double capacity = heatCapacity();
              return integerAmount(capacity * MAX_HEAT - effectiveHeat(capacity));
          }
            if ((mode == Mode.SOURCE || mode == Mode.MANA) && !flag(api.constraint)) return 0;
            if (mode == Mode.AIR) {
                final double pressure = Math.min(number(api.constraint),number(api.limit)) - .05;
                final double volume = number(api.capacity), air = number(api.current);
                if (!Double.isFinite(pressure) || pressure <= 0 || !Double.isFinite(volume) || volume <= 0) return 0;
                return integerAmount(Math.min(Integer.MAX_VALUE,Math.floor(pressure * volume)) - air);
            }
            return Math.min(Integer.MAX_VALUE,Math.max(0,count(api.capacity) - count(api.current)));
        }
        long add(long amount) {
            return change(Math.min(amount,room()),true);
        }
        long remove(long amount) {
            return change(Math.min(amount,available()),false);
        }
        private long change(long amount,boolean inserting) {
            if (amount <= 0) return 0;
            final int requested = (int)Math.min(Integer.MAX_VALUE,amount);
            if (thermal()) {
                final double delta = inserting ? requested : -requested;
                if (mode == Mode.HEAT_MEK) {
                    synchronized (HEAT) {
                        final double capacity = heatCapacity(); if (!Double.isFinite(effectiveHeat(capacity))) return 0;
                        final HeatState state = HEAT.get(handler);
                        call(api.add,delta);
                        HEAT.put(handler,new HeatState(state.tick,state.observed,state.pending + delta));
                    }
                } else call(api.add,delta);
                machine.setChanged(); return requested;
            }
            final double before = number(api.current);
            if (!inserting && api.remove != null) call(api.remove,requested);
            else call(api.add,inserting ? requested : -requested);
            final double after = number(api.current);
            final long moved = Math.min(requested,integerAmount(inserting ? after - before : before - after));
            if (moved > 0) machine.setChanged();
            return moved;
        }
    }
}
