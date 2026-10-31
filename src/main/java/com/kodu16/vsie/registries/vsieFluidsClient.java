package com.kodu16.vsie.registries;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.createmod.catnip.theme.Color;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.tterrag.registrate.builders.FluidBuilder.FluidTypeFactory;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.FogRenderer.FogMode;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

@SuppressWarnings("removal")
public class vsieFluidsClient {

    public static Supplier<FluidTypeFactory> getDtfuelTypeFactory() {
        return () -> SolidRenderedPlaceableFluidType.create(0x06fcf4, () -> 1.0f / 4.0f, 0xff06fcf4);
    }

    public static Supplier<FluidTypeFactory> getE710TypeFactory() {
        // Authored E-710 colors come from its animated texture, not an extra water tint.
        return () -> SolidRenderedPlaceableFluidType.createTextured(0x120018, () -> 1.0f / 5.0f);
    }

    public static Supplier<FluidTypeFactory> getIceCreamTypeFactory(boolean frozen) {
        return () -> SolidRenderedPlaceableFluidType.createTextured(frozen ? 0xF4E4D2 : 0xE8DECC,
                () -> 1.0f / 4.0f, frozen ? 255 : 230);
    }

    public static Supplier<FluidTypeFactory> getChargedParticlesFuelTypeFactory() {
        // Function: charged-particles fuel uses a lime tint to separate it from D-T fuel and E-710.
        return () -> SolidRenderedPlaceableFluidType.create(0xB7FF2A, () -> 1.0f / 4.0f, 0xffB7FF2A);
    }

    public static Supplier<RenderType> getDtfuelRenderType() {
        return () -> RenderType.translucent();
    }

    // The shared base also preserves flavor names and components on the client.
    public static abstract class TintedFluidType extends com.kodu16.vsie.content.fluid.IceCreamFluidType {
        private ResourceLocation stillTexture;
        private ResourceLocation flowingTexture;

        public TintedFluidType(Properties properties, ResourceLocation stillTexture, ResourceLocation flowingTexture) {
            super(properties);
            this.stillTexture = stillTexture;
            this.flowingTexture = flowingTexture;
        }

        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new IClientFluidTypeExtensions() {

                @Override
                public ResourceLocation getStillTexture() {
                    return stillTexture;
                }

                @Override
                public ResourceLocation getFlowingTexture() {
                    return flowingTexture;
                }

                @Override
                public int getTintColor(FluidStack stack) {
                    return TintedFluidType.this.getTintColor(stack);
                }

                @Override
                public int getTintColor(FluidState state, BlockAndTintGetter getter, BlockPos pos) {
                    return TintedFluidType.this.getTintColor(state, getter, pos);
                }

                @Override
                public @NotNull Vector3f modifyFogColor(Camera camera, float partialTick, ClientLevel level,
                                                        int renderDistance, float darkenWorldAmount, Vector3f fluidFogColor) {
                    Vector3f customFogColor = TintedFluidType.this.getCustomFogColor();
                    return customFogColor == null ? fluidFogColor : customFogColor;
                }

                @Override
                public void modifyFogRender(Camera camera, FogMode mode, float renderDistance, float partialTick,
                                            float nearDistance, float farDistance, FogShape shape) {
                    float modifier = TintedFluidType.this.getFogDistanceModifier();
                    float baseWaterFog = 96.0f;
                    if (modifier != 1f) {
                        RenderSystem.setShaderFogShape(FogShape.CYLINDER);
                        RenderSystem.setShaderFogStart(-8);
                        RenderSystem.setShaderFogEnd(baseWaterFog * modifier);
                    }
                }

            });
        }

        protected abstract int getTintColor(FluidStack stack);

        protected abstract int getTintColor(FluidState state, BlockAndTintGetter getter, BlockPos pos);

        protected Vector3f getCustomFogColor() {
            return null;
        }

        protected float getFogDistanceModifier() {
            return 1f;
        }
    }

    private static class SolidRenderedPlaceableFluidType extends TintedFluidType {
        private Vector3f fogColor;
        private Supplier<Float> fogDistance;
        private int tintColor;
        private int opacity = 255;

        public static FluidTypeFactory create(int fogColor, Supplier<Float> fogDistance, int tintColor) {
            return (p, s, f) -> {
                s = ResourceLocation.parse("block/water_still");
                f = ResourceLocation.parse("block/water_flow");
                SolidRenderedPlaceableFluidType fluidType = new SolidRenderedPlaceableFluidType(p, s, f);
                fluidType.fogColor = new Color(fogColor, false).asVectorF();
                fluidType.fogDistance = fogDistance;
                fluidType.tintColor = tintColor;
                return fluidType;
            };
        }

        // Unlike the old tinted water fuels, custom fluids honor the textures passed by Registrate.
        public static FluidTypeFactory createTextured(int fogColor, Supplier<Float> fogDistance) {
            return createTextured(fogColor, fogDistance, 255);
        }

        // 230/255 rounds the requested 90% opacity to the nearest 8-bit alpha.
        public static FluidTypeFactory createTextured(int fogColor, Supplier<Float> fogDistance, int opacity) {
            return (properties, still, flowing) -> {
                SolidRenderedPlaceableFluidType type = new SolidRenderedPlaceableFluidType(properties, still, flowing);
                type.fogColor = new Color(fogColor, false).asVectorF();
                type.fogDistance = fogDistance;
                type.tintColor = 0xFFFFFFFF;
                type.opacity = opacity;
                return type;
            };
        }

        private SolidRenderedPlaceableFluidType(Properties properties, ResourceLocation stillTexture, ResourceLocation flowingTexture) {
            super(properties, stillTexture, flowingTexture);
        }

        @Override
        protected int getTintColor(FluidStack stack) {
            var ingredient = stack.get(com.kodu16.vsie.content.fluid.IceCreamFlavor.INGREDIENT.get());
            if (ingredient != null && com.kodu16.vsie.content.fluid.IceCreamFlavor.isIceCream(stack))
                return withOpacity(com.kodu16.vsie.content.fluid.IceCreamFlavorColors.get(ingredient));
            return withOpacity(tintColor);
        }

        @Override
        public int getTintColor(FluidState state, BlockAndTintGetter world, BlockPos pos) {
            if (!(state.createLegacyBlock().getBlock() instanceof com.kodu16.vsie.content.fluid.IceCreamLiquidBlock))
                return withOpacity(tintColor);
            // World fluid meshes use cell data; FluidState cannot carry stack components itself.
            var ingredient = com.kodu16.vsie.content.fluid.IceCreamLiquidBlockEntity.ingredientAt(world, pos);
            return withOpacity(ingredient == null ? tintColor
                    : com.kodu16.vsie.content.fluid.IceCreamFlavorColors.get(ingredient));
        }

        private int withOpacity(int color) { return (color & 0xFFFFFF) | (opacity << 24); }

        @Override
        protected Vector3f getCustomFogColor() {
            return fogColor;
        }

        @Override
        protected float getFogDistanceModifier() {
            return fogDistance.get();
        }
    }
}
