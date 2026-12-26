package com.kodu16.vsie.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.kodu16.vsie.content.aeroie_custom.CustomDeviceDefinition;
import com.kodu16.vsie.content.bullet.AbstractBulletEntity;
import com.kodu16.vsie.content.bullet.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;

/** Immutable per-server damage profiles. Missing fields retain the original impact behavior. */
public record CombatDamage(float direct, float damage, float aoe, int radius, boolean blocks,
                           double penetration, float chance, float power, float secondary) {
    private static final String FILE = "aeroie-damage.toml";
    private static final CombatDamage DEFAULT = new CombatDamage(-1,-1,-1,-1,true,1,-1,4,-1);
    private static volatile Map<String,CombatDamage> profiles = Map.of();
    private static volatile Map<String,UnmodifiableConfig> devices = Map.of();

    public static void load() {
        var path = FMLPaths.CONFIGDIR.get().resolve(FILE);
        profiles = Map.of();
        devices = Map.of();
        try {
            if (Files.notExists(path)) try (var input = CombatDamage.class.getResourceAsStream("/"+FILE)) {
                Files.copy(Objects.requireNonNull(input),path);
            }
            var root = new TomlParser().parse(Files.readString(path));
            var values = new HashMap<String,CombatDamage>();
            var overrides = new HashMap<String,UnmodifiableConfig>();
            for (String group : List.of("weapons","turrets")) {
                UnmodifiableConfig section = root.get(group);
                if (section == null) continue;
                for (var entry : section.entrySet()) {
                    UnmodifiableConfig data = entry.getValue();
                    if (entry.getKey().equals("devices")) {
                        for (var row : data.entrySet()) {
                            UnmodifiableConfig table = row.getValue();
                            DEFAULT.merge(table);
                            overrides.put(group+"."+row.getKey(),table);
                        }
                    } else values.put(group+"."+entry.getKey(), DEFAULT.merge(data));
                }
            }
            profiles = Map.copyOf(values);
            devices = Map.copyOf(overrides);
        } catch (Exception ex) {
            com.mojang.logging.LogUtils.getLogger().error("Invalid {}. Using native damage values",path,ex);
        }
    }

    private static float number(UnmodifiableConfig c,String key,double fallback,double max) {
        if (!c.contains(key)) return (float)fallback;
        Number n = c.get(key);
        double v = n.doubleValue();
        if (!Double.isFinite(v) || v > max || (v < 0 && v != -1)
                || (key.equals("blockRadius") && v != Math.floor(v)))
            throw new IllegalArgumentException(key+" out of range: "+v);
        return (float)v;
    }

    private CombatDamage merge(UnmodifiableConfig c) {
        return new CombatDamage(number(c,"directDamage",direct,1000000),number(c,"explosionDamage",damage,1000000),
                number(c,"aoeRadius",aoe,256),(int)number(c,"blockRadius",radius,32),
                c.getOrElse("breakBlocks",blocks),number(c,"penetrationScale",penetration,100),
                number(c,"secondaryChance",chance,1),number(c,"secondaryPower",power,32),
                number(c,"secondaryDamage",secondary,1000000));
    }

    public static CombatDamage of(String key) { return profiles.getOrDefault(key,DEFAULT); }
    public static CombatDamage custom(CustomDeviceDefinition d) {
        return custom("weapon".equals(d.deviceType), d.id, d.weaponType);
    }
    public static CombatDamage custom(boolean weapon,String id,String type) {
        String group = weapon ? "weapons." : "turrets.";
        var base = of(group+(type.startsWith("mining_") ? type : "custom_"+type));
        var row = devices.get(group+id);
        return row == null ? base : base.merge(row);
    }
    public static CombatDamage bullet(AbstractBulletEntity bullet) {
        if (bullet instanceof ElectroMagnetRailCannonBulletEntity) return of("weapons.electro_magnet_rail_cannon");
        if (bullet instanceof HeavyElectroMagnetBulletEntity) return of("turrets.heavy_electromagnet_turret");
        if (bullet instanceof ParticleBulletEntity) return of("turrets.particle_turret");
        if (bullet instanceof CenixPlasmaBulletEntity) return of("weapons.cenix_plasma_cannon");
        if (bullet instanceof InfraKnifeBulletEntity) return of("weapons.infra_knife_accelerator");
        return DEFAULT;
    }

    // Bound each entity query to a short segment. Never test entities behind the first terrain hit.
    public static net.minecraft.world.phys.EntityHitResult firstLiving(Level level, Vec3 start, Vec3 end) {
        if (!(level instanceof ServerLevel server)) return null;
        int steps = Math.clamp((int)Math.ceil(start.distanceTo(end)/32),1,128);
        for (int i=0;i<steps;i++) {
            Vec3 from = start.lerp(end,(double)i/steps), to = start.lerp(end,(double)(i+1)/steps);
            var box = new net.minecraft.world.phys.AABB(from,to).inflate(1);
            net.minecraft.world.phys.EntityHitResult best = null;
            for (var target : server.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box,
                    e -> e.isAlive() && !e.isSpectator() && e.isPickable())) {
                var bounds = target.getBoundingBox().inflate(0.05);
                Vec3 point = bounds.contains(from) ? from : bounds.clip(from,to).orElse(null);
                if (point != null && (best == null || point.distanceToSqr(from)<best.getLocation().distanceToSqr(from)))
                    best = new net.minecraft.world.phys.EntityHitResult(target,point);
            }
            if (best != null) return best;
        }
        return null;
    }

    public double size(double original) { return radius < 0 ? original : radius; }
    public double depth() { return penetration < 0 ? 1 : penetration; }
    public void hit(Entity target, DamageSource source, float original) {
        float amount = direct < 0 ? original : direct;
        if (amount > 0) target.hurt(source,amount);
    }
    public void area(Level level,BlockPos center,int original,Consumer<BlockPos> action) {
        if (!blocks || !(level instanceof ServerLevel server)) return;
        int r = (int)size(original);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r,-r,-r),center.offset(r,r,r)))
            if (server.isLoaded(pos)) action.accept(pos.immutable());
    }
    public float strength(float original) { return aoe < 0 ? original : aoe/2; }
    public Explosion blast(Level level,Entity owner,Vec3 at,float original) {
        return explode(level,owner,at,strength(original),damage,Level.ExplosionInteraction.NONE);
    }
    public void followUp(Level level,Entity owner,BlockPos pos,float original) {
        float probability = chance < 0 ? original : chance;
        if (blocks && probability > 0 && level.random.nextFloat() < probability)
            explode(level,owner,Vec3.atCenterOf(pos),power < 0 ? 4 : power,secondary,Level.ExplosionInteraction.TNT);
    }
    // Vanilla computes exposure and falloff. Normalize its peak to separate damage from blast reach.
    private static Explosion explode(Level level,Entity owner,Vec3 at,float power,float peak,Level.ExplosionInteraction mode) {
        if (power <= 0 || !(level instanceof ServerLevel)) return null;
        if (peak < 0) return level.explode(owner,at.x,at.y,at.z,power,false,mode);
        return level.explode(owner,null,new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion explosion,Entity target) { return peak > 0; }
            @Override public float getEntityDamageAmount(Explosion explosion,Entity target) {
                return super.getEntityDamageAmount(explosion,target)*peak/(14*power+1);
            }
        },at,power,false,mode);
    }
}
