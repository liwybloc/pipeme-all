package me.lilyorb.pipeme.transport;

import me.lilyorb.pipeme.core.transport.ResourceAdapter;

import me.lilyorb.pipeme.integration.MekanismAdapter;
import me.lilyorb.pipeme.network.ResourceType;
import net.minecraftforge.fml.ModList;

public final class Adapters {
    private static ResourceAdapter chemical;
    private static ResourceAdapter energy;
    private Adapters() {
    }

    public static ResourceAdapter get(final me.lilyorb.pipeme.core.transport.ResourceKind kind) {
        return switch ((ResourceType) kind) {
            case ITEM -> ForgeAdapters.ITEMS;
            case ENERGY -> energy();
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

    private static ResourceAdapter energy() {
        if (!ModList.get().isLoaded("mekanism")) return ForgeAdapters.ENERGY;
        if (energy == null) energy = new me.lilyorb.pipeme.integration.MekanismEnergyAdapter();
        return energy;
    }
}
