package com.kodu16.vsie.content.aeroie_custom.client;

import com.kodu16.vsie.content.aeroie_custom.CustomLibraryPackages;
import com.kodu16.vsie.vsie;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import java.util.Optional;

/** Mounts private Photon textures and nested effects from validated portable libraries. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = vsie.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class CustomLibraryPacks {
    private CustomLibraryPacks() { }
    @SubscribeEvent
    public static void find(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        event.addRepositorySource(consumer -> {
            for (String error : CustomLibraryPackages.refresh()) org.slf4j.LoggerFactory.getLogger(CustomLibraryPacks.class).warn("AeroIE library: {}", error);
            for (var path : CustomLibraryPackages.packs()) {
                var info = new PackLocationInfo("aeroie_library/" + path.getFileName(), Component.literal(path.getFileName().toString()), PackSource.BUILT_IN, Optional.empty());
                var pack = Pack.readMetaAndCreate(info, new FilePackResources.FileResourcesSupplier(path), PackType.CLIENT_RESOURCES,
                        new PackSelectionConfig(true, Pack.Position.TOP, false));
                if (pack != null) consumer.accept(pack);
            }
            // Server-supplied Photon textures/materials are mounted alongside validated local ZIP libraries.
            var serverPack = com.kodu16.vsie.content.aeroie_custom.sync.ServerLibraryMirror.pack();
            if (serverPack != null) {
                var info = new PackLocationInfo("aeroie_server_library", Component.literal("AeroIE Server Library"), PackSource.BUILT_IN, Optional.empty());
                var pack = Pack.readMetaAndCreate(info, new FilePackResources.FileResourcesSupplier(serverPack), PackType.CLIENT_RESOURCES,
                        new PackSelectionConfig(true, Pack.Position.TOP, true));
                if (pack != null) consumer.accept(pack);
            }
        });
    }
}
