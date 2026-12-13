package me.lilyorb.pipeme.interop;

import mekanism.api.Action;
import me.lilyorb.pipeme.core.network.ConduitBuffer;
import mekanism.api.chemical.gas.GasStack;
import mekanism.api.chemical.gas.IGasHandler;
import me.lilyorb.pipeme.network.ResourceType;
import me.lilyorb.pipeme.core.transport.Payload;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

final class ConduitGas {
    private static final Capability<IGasHandler> GAS = CapabilityManager.get(new CapabilityToken<>() { });
    private ConduitGas() {
    }
    public static boolean matches(final Capability<?> capability) {
        return capability == GAS;
    }
    private static Payload payload(final GasStack stack) {
        return stack.isEmpty() ? null : new Payload(ResourceType.CHEMICAL,new GasStack(stack,1),stack.getAmount());
    }
    private static GasStack stack(final Payload payload) {
        return payload == null ? GasStack.EMPTY : new GasStack((GasStack) payload.variant(),payload.amount());
    }
    public static Object handler(final ConduitBuffer buffer, final ConduitBuffer output) {
        return new IGasHandler() {
            @Override
            public int getTanks() {
                return 1;
            }
            @Override
            public GasStack getChemicalInTank(final int tank) {
                final Payload contents = output.contents();
                return tank == 0 && contents != null && output.allowsExternal(contents,false) ? stack(contents) : GasStack.EMPTY;
            }
            @Override
            public void setChemicalInTank(final int tank, final GasStack stack) {
                throw new UnsupportedOperationException("Use sided chemical insertion or extraction");
            }
            @Override
            public long getTankCapacity(final int tank) {
                return tank == 0 ? Long.MAX_VALUE : 0;
            }
            @Override
            public boolean isValid(final int tank, final GasStack stack) {
                final Payload payload = payload(stack);
                return tank == 0 && payload != null && buffer.allowsExternal(payload,true);
            }
            @Override
            public GasStack insertChemical(final int tank, final GasStack stack, final Action action) {
                final Payload payload = payload(stack);
                if (tank != 0 || payload == null || !buffer.allowsExternal(payload,true)) return stack;
                final long accepted = buffer.receive(payload,action.simulate());
                return accepted == stack.getAmount() ? GasStack.EMPTY : new GasStack(stack,stack.getAmount() - accepted);
            }
            @Override
            public GasStack extractChemical(final int tank, final long amount, final Action action) {
                final Payload contents = output.contents();
                return tank != 0 || contents == null ? GasStack.EMPTY : stack(output.export(contents,amount,action.simulate()));
            }
        };
    }
}
