package com.kodu16.vsie.content.misc.electromagnet_rail.structure.core;

// NeoForge 1.21.1 迁移：ResourceLocation 构造器已不可用，这里统一改用静态工厂方法创建资源ID。


import com.kodu16.vsie.vsie;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;
@SuppressWarnings("removal")
public class ElectroMagnetRailCoreModel extends DefaultedBlockGeoModel<ElectroMagnetRailCoreBlockEntity> {
    public ElectroMagnetRailCoreModel() {
        super(ResourceLocation.fromNamespaceAndPath(vsie.ID, "heavy_electromagnet_turret"));
    }
    @Override
    public ResourceLocation getModelResource(ElectroMagnetRailCoreBlockEntity core) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "geo/block/electro_magnet_rail_core.geo.json");
    }
    public ResourceLocation getTextureResource(ElectroMagnetRailCoreBlockEntity core) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "textures/block/electro_magnet_rail_core.png");
    }
    public ResourceLocation getAnimationResource(ElectroMagnetRailCoreBlockEntity core) {
        return ResourceLocation.fromNamespaceAndPath(vsie.ID, "animations/block/electro_magnet_rail_core_anim.json");
    }
}
