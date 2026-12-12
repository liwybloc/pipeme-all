package me.lilyorb.pipeme.core;

import net.minecraftforge.common.ForgeConfigSpec;

public final class PipeConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue RETRY;
    public static final ForgeConfigSpec.IntValue VISUAL_MICROS;
    public static final ForgeConfigSpec.IntValue VISUAL_STEPS;
    public static final ForgeConfigSpec.IntValue VISUAL_STARTUP_MICROS;
    public static final ForgeConfigSpec.IntValue PROVIDERS;
    public static final ForgeConfigSpec.IntValue TOPOLOGY;
    public static final ForgeConfigSpec.IntValue MIGRATIONS;
    public static final ForgeConfigSpec.IntValue ENDPOINTS;
    public static final ForgeConfigSpec.IntValue WAKES;
    public static final ForgeConfigSpec.IntValue BUDGET_MICROS;
    public static final ForgeConfigSpec.BooleanValue DIAGNOSTICS;
    public static final ForgeConfigSpec.BooleanValue INFINITY;

    static {
        final ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        VISUAL_MICROS = builder.defineInRange("visualRoutingBudgetMicros",500,100,50000);
        VISUAL_STARTUP_MICROS = builder.defineInRange("visualStartupBudgetMicros",2000,100,50000);
        VISUAL_STEPS = builder.defineInRange("visualRoutingStepsPerTick",8192,1,1000000);
        RETRY = builder.defineInRange("maximumRetryTicks", 64, 1, 1200);
        INFINITY = builder.comment("Allow crafting and using infinity upgrades. Disabling downgrades installed infinity upgrades to nether star speed.",
                "The infinity recipe makes 32 upgrades from a dragon egg, three netherite blocks and a lever. Reload recipes after changing this option.")
                .define("enableInfinityUpgrade", true);
        BUDGET_MICROS = builder.defineInRange("processingBudgetMicros", 1500, 100, 50000);
        MIGRATIONS = builder.defineInRange("memberMigrationsPerTick", 8192, 1, 1000000);
        TOPOLOGY = builder.defineInRange("topologyStepsPerTick", 8192, 1, 1000000);
        WAKES = builder.defineInRange("providerWakeupsPerTick", 256, 1, 100000);
        ENDPOINTS = builder.defineInRange("endpointChecksPerTick", 256, 1, 100000);
        PROVIDERS = builder.defineInRange("providerAttemptsPerTick", 256, 1, 100000);
        DIAGNOSTICS = builder.define("diagnostics", false);
        SPEC = builder.build();
    }

    private PipeConfig() { }

}
