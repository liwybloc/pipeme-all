package me.lilyorb.pipeme.transport;

import me.lilyorb.pipeme.core.transport.ResourceAdapter;

import me.lilyorb.pipeme.integration.MekanismAdapter;
import me.lilyorb.pipeme.network.ResourceType;
import net.minecraftforge.fml.ModList;

public final class Adapters {
    private static ResourceAdapter chemical;
    private Adapters() {
    }

    public static ResourceAdapter get(final me.lilyorb.pipeme.core.transport.ResourceKind kind) {
        return switch ((ResourceType) kind) {
            case ITEM -> ForgeAdapters.ITEMS;
            case ENERGY -> ForgeAdapters.ENERGY;
            case FLUID -> ForgeAdapters.FLUIDS;
            case CHEMICAL -> chemical();
        };
    }

    public static boolean chemicalExists(final String id) {
        return ModList.get().isLoaded("mekanism") && MekanismAdapter.exists(id);
    }

    private static ResourceAdapter chemical() {
        if (!ModList.get().isLoaded("mekanism")) return null;
        if (chemical == null) chemical = new MekanismAdapter();
        return chemical;
    }
}
