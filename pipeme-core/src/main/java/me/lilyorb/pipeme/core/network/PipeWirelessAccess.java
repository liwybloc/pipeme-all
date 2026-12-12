package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.transport.PipeRate;

public interface PipeWirelessAccess {
    PipeRate tier();
    net.minecraftforge.items.IItemHandlerModifiable upgradeInventory();
}
