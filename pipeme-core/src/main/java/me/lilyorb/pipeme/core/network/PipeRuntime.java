package me.lilyorb.pipeme.core.network;

import net.minecraft.server.level.ServerLevel;
import java.util.Objects;
import java.util.function.Function;

/** Explicit world lifecycle and work-budget bridge. No live world state is retained here. */
public final class PipeRuntime {
    public interface RoutingSettings {
        int visualMicros();
        int startupMicros();
        int visualSteps();
        boolean diagnostics();
    }
    private static Function<ServerLevel, ? extends PipeNetworkAccess> access;
    private static RoutingSettings settings;

    private PipeRuntime() { }
    public static void configure(final Function<ServerLevel, ? extends PipeNetworkAccess> access, final RoutingSettings settings) {
        if (PipeRuntime.access != null) throw new IllegalStateException("Pipe runtime already configured");
        PipeRuntime.access = Objects.requireNonNull(access);
        PipeRuntime.settings = Objects.requireNonNull(settings);
    }
    public static PipeNetworkAccess access(final ServerLevel level) { return Objects.requireNonNull(access,"Pipe runtime is not configured").apply(level); }
    public static RoutingSettings settings() { return Objects.requireNonNull(settings,"Pipe runtime is not configured"); }
}
