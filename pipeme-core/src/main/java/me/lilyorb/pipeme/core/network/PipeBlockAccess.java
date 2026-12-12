package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.transport.PipeRate;
import me.lilyorb.pipeme.core.transport.ResourceKind;

public interface PipeBlockAccess {
    boolean universal();
    PipeRate tier();
    int connectionTier();
    ResourceKind resourceType();
}
