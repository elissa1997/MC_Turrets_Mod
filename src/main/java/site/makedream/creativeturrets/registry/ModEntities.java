package site.makedream.creativeturrets.registry;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.entity.CannonShell;
import site.makedream.creativeturrets.entity.GdfSeatEntity;

public final class ModEntities {
	private static final ResourceKey<EntityType<?>> SHELL_KEY = ResourceKey.create(Registries.ENTITY_TYPE, CreativeTurrets.id("cannon_shell"));
	private static final ResourceKey<EntityType<?>> ROCKET_KEY = ResourceKey.create(Registries.ENTITY_TYPE, CreativeTurrets.id("rocket"));
	private static final ResourceKey<EntityType<?>> GDF_SEAT_KEY = ResourceKey.create(Registries.ENTITY_TYPE, CreativeTurrets.id("gdf_seat"));
	public static final EntityType<CannonShell> SHELL = projectile(SHELL_KEY);
	public static final EntityType<CannonShell> ROCKET = projectile(ROCKET_KEY);
	// MC 26.2 startRiding 拒绝非可序列化实体，座椅通过 tick 自检自动清理而非 noSave()。
	public static final EntityType<GdfSeatEntity> GDF_SEAT = EntityType.Builder.<GdfSeatEntity>of(GdfSeatEntity::new, MobCategory.MISC)
			.sized(0.1F, 0.1F).noSummon().clientTrackingRange(6).updateInterval(1).build(GDF_SEAT_KEY);

	private ModEntities() {}

	private static EntityType<CannonShell> projectile(ResourceKey<EntityType<?>> key) {
		return EntityType.Builder.<CannonShell>of(CannonShell::new, MobCategory.MISC)
				.sized(0.25F, 0.25F).noSave().noSummon().clientTrackingRange(6).updateInterval(2).build(key);
	}

	public static void register() {
		Registry.register(BuiltInRegistries.ENTITY_TYPE, SHELL_KEY, SHELL);
		Registry.register(BuiltInRegistries.ENTITY_TYPE, ROCKET_KEY, ROCKET);
		Registry.register(BuiltInRegistries.ENTITY_TYPE, GDF_SEAT_KEY, GDF_SEAT);
	}
}
