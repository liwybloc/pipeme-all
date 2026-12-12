package me.lilyorb.pipeme.integration;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.client.PipeSettingsScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.List;

@JeiPlugin
public final class PipeJeiPlugin implements IModPlugin {
    @Override public ResourceLocation getPluginUid() { return new ResourceLocation(PipeMe.MODID,"pipe_settings"); }
    @Override public void registerItemSubtypes(final mezz.jei.api.registration.ISubtypeRegistration registration) {
        // Only base PIPE has extra creative/search entries; JEI must distinguish their tags.
        registration.registerSubtypeInterpreter(PipeMe.TIER_PIPES.get(me.lilyorb.pipeme.transport.PipeTier.NONE).get().asItem(),
                (stack,context) -> me.lilyorb.pipeme.core.item.TierPipeItem.variant(stack).getSerializedName());
    }
    @Override public void registerGuiHandlers(final IGuiHandlerRegistration registration) {
        registration.addGhostIngredientHandler(PipeSettingsScreen.class,new GhostHandler());
    }
    public static final class GhostHandler implements IGhostIngredientHandler<PipeSettingsScreen> {
        @Override public <I> List<Target<I>> getTargetsTyped(final PipeSettingsScreen screen, final ITypedIngredient<I> ingredient, final boolean start) {
            if (!screen.getMenu().state().filtersEnabled()) return List.of();
            final Object value = ingredient.getIngredient();
            final String gas = net.minecraftforge.fml.ModList.get().isLoaded("mekanism") ? MekanismAdapter.ingredientId(value) : null;
            if (!(value instanceof ItemStack) && !(value instanceof net.minecraftforge.fluids.FluidStack) && gas == null) return List.of();
            return List.of(new Target<I>() {
                @Override public Rect2i getArea() { return screen.ghostArea(); }
                @Override public void accept(final I ignored) { if (value instanceof final ItemStack stack) screen.acceptGhost(stack);
                    else if (value instanceof final net.minecraftforge.fluids.FluidStack fluid) screen.acceptFluidGhost(fluid);
                    else if (gas != null) screen.acceptResourceGhost(gas); }
            });
        }
        @Override public void onComplete() { }
    }
}
