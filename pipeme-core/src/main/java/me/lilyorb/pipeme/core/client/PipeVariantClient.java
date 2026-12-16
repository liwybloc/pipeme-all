package me.lilyorb.pipeme.core.client;

import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.item.TierPipeItem;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = PipeCore.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PipeVariantClient {
    private PipeVariantClient() {
    }
    @SubscribeEvent
    public static void setup(final FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            final ResourceLocation property = new ResourceLocation(PipeCore.CONTENT_NAMESPACE, "variant");
            for (final var item : ForgeRegistries.ITEMS.getValues())
                if (item instanceof final BlockItem block && block.getBlock() instanceof PipeBlock) {
                    ItemProperties.register(
                            item, property, (stack, level, entity, seed) -> TierPipeItem.variant(stack).ordinal());
                }
        });
    }
}
