package com.kodu16.vsie.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Keep DeepSpace entity movement from creating terrain tickets in the empty space dimension. */
@Mixin(targets="world.landfall.deepspace.server.SpaceEntityChunkSupport",remap=false)
@Pseudo
public abstract class DeepSpaceNoTerrainTicketMixin {
    @WrapOperation(method="tick",at=@At(value="INVOKE",remap=false,target=
            "Lnet/minecraft/server/level/ServerChunkCache;addRegionTicket(Lnet/minecraft/server/level/TicketType;Lnet/minecraft/world/level/ChunkPos;ILjava/lang/Object;)V"))
    private static <T> void vsie$skipGalaxyEntityTickets(ServerChunkCache cache,TicketType<T> type,ChunkPos pos,
            int distance,T key,Operation<Void> original,@Local(ordinal=0) ServerLevel level) {
        // CBC shells keep their own server tick and cached collision path; only this terrain ticket is omitted.
        if("deepspace:space".equals(level.dimension().location().toString())) return;
        original.call(cache,type,pos,distance,key);
    }
}
