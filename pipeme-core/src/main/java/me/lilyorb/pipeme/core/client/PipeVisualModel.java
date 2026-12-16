package me.lilyorb.pipeme.core.client;

import java.util.List;
import me.lilyorb.pipeme.core.PipeCore;
import me.lilyorb.pipeme.core.block.PipeBlock;
import me.lilyorb.pipeme.core.client.PipeCoreIcons;
import me.lilyorb.pipeme.core.client.VisualClient;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = PipeCore.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PipeVisualModel extends me.lilyorb.pipeme.core.client.PipeModel {
    private static final Materials MATERIALS =
            new Materials(new ResourceLocation(PipeCore.CONTENT_NAMESPACE, "block/routing_arrow"),
                    new ResourceLocation(PipeCore.CONTENT_NAMESPACE, "block/routing_collar"), PipeCoreIcons::clear);
    public PipeVisualModel(final BakedModel original) {
        super(original, MATERIALS);
    }
    public static void clear() {
        MATERIALS.clear();
    }
    @SubscribeEvent
    public static void colors(final net.minecraftforge.client.event.RegisterColorHandlersEvent.Block event) {
        for (final var block : ForgeRegistries.BLOCKS.getValues())
            if (block instanceof PipeBlock) {
                event.register((state, level, pos, tint) -> {
                    final int color = tint - TINT_BASE;
                    return color >= 0 && color < 16 ? DyeColor.byId(color).getTextColor()
                            : color == 16           ? 0xf9801d
                            : color == 17           ? 0x3ab3da
                            : color == 18           ? 0x303030
                                                    : -1;
                }, block);
            }
    }
    @SubscribeEvent
    public static void materials(final ModelEvent.RegisterAdditional event) {
        event.register(new ResourceLocation(PipeCore.CONTENT_NAMESPACE, "block/routing_materials"));
    }
    @SubscribeEvent
    public static void bake(final ModelEvent.ModifyBakingResult event) {
        clear();
        event.getModels().replaceAll((location, model) -> {
            if (!(location instanceof final ModelResourceLocation variant) || variant.getVariant().equals("inventory"))
                return model;
            return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(location.getNamespace(), location.getPath()))
                                    instanceof PipeBlock
                    ? new PipeVisualModel(model)
                    : model;
        });
    }
    @Override
    public ModelData getModelData(
            final BlockAndTintGetter level, final BlockPos position, final BlockState state, final ModelData data) {
        final int[] cached = VisualClient.CACHE.get(
                SectionPos.asLong(position), me.lilyorb.pipeme.core.routing.VisualSync.local(position.asLong()));
        return this.originalModel.getModelData(level, position, state, data)
                .derive()
                .with(ARROWS, me.lilyorb.pipeme.core.client.PipeVisualState.visible(state, cached))
                .build();
    }
    @Override
    protected List<BakedQuad> extraGeometry(final BlockState state, final int[] arrows) {
        return PipeCoreIcons.geometry(state, arrows);
    }
}
