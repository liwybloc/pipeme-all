package me.lilyorb.pipeme.extended;

import me.lilyorb.pipeme.core.transport.ResourceExtensions;
import net.minecraftforge.fml.common.Mod;

@Mod(PipeMeExtended.MODID)
public final class PipeMeExtended {
    public static final String MODID = "pipeme_extended";
    public PipeMeExtended() {
        register(ExtendedKind.SOURCE, 32, NativeStorage.SOURCE);
        register(ExtendedKind.PRESSURE, 128, NativeStorage.AIR);
        register(ExtendedKind.HEAT, 64, NativeStorage.MEK_HEAT, NativeStorage.PNC_HEAT);
        register(ExtendedKind.MANA, 64, NativeStorage.MANA);
    }
    private static void register(ExtendedKind kind, long baseRate, NativeStorage.Binding... bindings) {
        final var adapter = new ScalarAdapter(kind, bindings);
        ResourceExtensions.register(kind, adapter, adapter::available, baseRate);
    }
}
