package me.lilyorb.pipeme.core.crafting;

import com.google.gson.JsonObject;
import me.lilyorb.pipeme.core.PipeConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.crafting.conditions.ICondition;
import net.minecraftforge.common.crafting.conditions.IConditionSerializer;

public final class InfinityEnabledCondition implements ICondition, IConditionSerializer<InfinityEnabledCondition> {
    private static final ResourceLocation ID = new ResourceLocation("pipeme", "infinity_enabled");
    @Override
    public ResourceLocation getID() {
        return ID;
    }
    @Override
    public boolean test(final IContext context) {
        return PipeConfig.INFINITY.get();
    }
    @Override
    public void write(final JsonObject json, final InfinityEnabledCondition condition) {
    }
    @Override
    public InfinityEnabledCondition read(final JsonObject json) {
        return this;
    }
}
