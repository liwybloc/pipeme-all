package me.lilyorb.pipeme.core.network;

import me.lilyorb.pipeme.core.routing.VisualGraph;
import me.lilyorb.pipeme.core.routing.VisualRouting;
import me.lilyorb.pipeme.core.transport.Payload;
import me.lilyorb.pipeme.core.transport.ResourcePort;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/** Loaded-world integration supplied by the mod that owns the pipe blocks and endpoint policies. */
public interface PipeNetworkAccess {
    ServerLevel level();
    PipeGraph visualGraph();
    boolean visualReady();
    boolean wirelessReady();
    PipeGraph.Network wirelessNetwork(BlockPos position);
    ResourcePort wirelessPort(PipeGraph.Destination destination);
    ResourcePort wirelessPort(PipeGraph.Destination destination, ResourcePort source, Payload payload, int channels);
    void wirelessWake(PipeGraph.Network network);
    void visualEndpoints(int pipe, int vertex, VisualGraph target, VisualRouting.Identities identities);
    void placed(BlockPos position, LivingEntity placer);
    void queue(BlockPos position);
    void variantChanged(BlockPos position);
    void removed(BlockPos position);
    void neighbor(BlockPos position);
}
