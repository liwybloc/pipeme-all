package me.lilyorb.pipeme.client;

import me.lilyorb.pipeme.core.routing.VisualSync;
import me.lilyorb.pipeme.core.client.VisualClient;

import me.lilyorb.pipeme.PipeMe;
import me.lilyorb.pipeme.block.PipeBlock;
import me.lilyorb.pipeme.core.routing.ArrowLayout;
import me.lilyorb.pipeme.core.routing.VisualArrow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

@Mod.EventBusSubscriber(modid=PipeMe.MODID,value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class PipeVisualModel extends me.lilyorb.pipeme.core.client.PipeModel {
    private static final Materials MATERIALS = new Materials(new ResourceLocation(PipeMe.MODID,"block/routing_arrow"),new ResourceLocation(PipeMe.MODID,"block/routing_collar"),PipeCoreIcons::clear);
    private static final Object HEAD_LOCK = new Object();
    private static final int[][] HEADS = new int[4096][];
    public PipeVisualModel(final BakedModel original) { super(original,MATERIALS); }
    public static void clear() { MATERIALS.clear(); }
    @SubscribeEvent public static void colors(final net.minecraftforge.client.event.RegisterColorHandlersEvent.Block event) {
        for (final var block : ForgeRegistries.BLOCKS.getValues()) if (block instanceof PipeBlock) {
            event.register((state,level,pos,tint) -> {
                final int color = tint - TINT_BASE;
                return color >= 0 && color < 16 ? DyeColor.byId(color).getTextColor()
                        : color == 16 ? 0xf9801d : color == 17 ? 0x3ab3da : color == 18 ? 0x303030 : -1;
            },block);
        }
    }
    @SubscribeEvent public static void materials(final ModelEvent.RegisterAdditional event) { event.register(new ResourceLocation(PipeMe.MODID,"block/routing_materials")); }
    @SubscribeEvent public static void bake(final ModelEvent.ModifyBakingResult event) {
        clear();
        event.getModels().replaceAll((location,model) -> {
            if (!(location instanceof final ModelResourceLocation variant) || variant.getVariant().equals("inventory")) return model;
            return ForgeRegistries.BLOCKS.getValue(new ResourceLocation(location.getNamespace(),location.getPath())) instanceof PipeBlock ? new PipeVisualModel(model) : model;
        });
    }
    @Override public ModelData getModelData(final BlockAndTintGetter level, final BlockPos position, final BlockState state, final ModelData data) {
        final int[] cached = VisualClient.CACHE.get(SectionPos.asLong(position),me.lilyorb.pipeme.core.routing.VisualSync.local(position.asLong()));
        final int[] arrows = display(state,cached);
        int[] visible = arrows;
        if (!PipeBlock.functional(state)) for (int i = 0; i < arrows.length; i++) {
            if (VisualArrow.channels(arrows[i]) == 0) continue;
            if (visible == arrows) visible = arrows.clone();
            visible[i] = arrows[i] & ~0xffff;
        }
        return this.originalModel.getModelData(level,position,state,data).derive().with(ARROWS,visible).build();
    }
    private static int[] display(final BlockState state, final int[] cached) {
        int providers = 0, destinations = 0, present = 0;
        for (int face = 0; face < 6; face++) {
            final PipeBlock.Connection connection = state.getValue(PipeBlock.FACES[face]);
            if (connection == PipeBlock.Connection.PROVIDER) providers |= 1 << face;
            if (connection == PipeBlock.Connection.DESTINATION) destinations |= 1 << face;
        }
        for (final int arrow : cached) if (VisualArrow.head(arrow)) present |= 1 << VisualArrow.arm(arrow);
        final int missing = (providers | destinations) & ~present;
        if (missing == 0) return cached;
        final int key = (providers & missing) | (destinations & missing) << 6;
        final int[] fallback;
        synchronized (HEAD_LOCK) {
            if (HEADS[key] == null) HEADS[key] = ArrowLayout.heads(providers & missing,destinations & missing);
            fallback = HEADS[key];
        }
        if (cached.length == 0) return fallback;
        final int[] combined = Arrays.copyOf(cached,cached.length + fallback.length);
        System.arraycopy(fallback,0,combined,cached.length,fallback.length); return combined;
    }
    @Override protected List<BakedQuad> extraGeometry(final BlockState state, final int[] arrows) { return PipeCoreIcons.geometry(state,arrows); }
}
