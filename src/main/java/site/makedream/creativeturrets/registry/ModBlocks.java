package site.makedream.creativeturrets.registry;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.MapColor;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.block.GdfBlock;
import site.makedream.creativeturrets.block.TurretBlock;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;

import java.util.Set;

public final class ModBlocks {
	private static final Identifier ID = CreativeTurrets.id("turret");
	private static final ResourceKey<Block> BLOCK_KEY = ResourceKey.create(Registries.BLOCK, ID);
	public static final TurretBlock TURRET = new TurretBlock(BlockBehaviour.Properties.of()
			.setId(BLOCK_KEY).mapColor(MapColor.METAL).sound(SoundType.METAL)
			.strength(5.0F, 6.0F).noOcclusion().noLootTable());
	public static final BlockEntityType<TurretBlockEntity> TURRET_ENTITY =
			new BlockEntityType<>(TurretBlockEntity::new, Set.of(TURRET));

	private static final Identifier GDF_ID = CreativeTurrets.id("gdf007");
	private static final ResourceKey<Block> GDF_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, GDF_ID);
	public static final GdfBlock GDF007 = new GdfBlock(BlockBehaviour.Properties.of()
			.setId(GDF_BLOCK_KEY).mapColor(MapColor.METAL).sound(SoundType.METAL)
			.strength(6.0F, 8.0F).noOcclusion().noLootTable());
	public static final BlockEntityType<GdfBlockEntity> GDF_ENTITY =
			new BlockEntityType<>(GdfBlockEntity::new, Set.of(GDF007));

	private ModBlocks() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.BLOCK, BLOCK_KEY, TURRET);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ID, TURRET_ENTITY);
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, ID);
		BlockItem item = new BlockItem(TURRET, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix());
		item.registerBlocks(Item.BY_BLOCK, item);
		Registry.register(BuiltInRegistries.ITEM, itemKey, item);

		Registry.register(BuiltInRegistries.BLOCK, GDF_BLOCK_KEY, GDF007);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, GDF_ID, GDF_ENTITY);
		ResourceKey<Item> gdfItemKey = ResourceKey.create(Registries.ITEM, GDF_ID);
		BlockItem gdfItem = new BlockItem(GDF007, new Item.Properties().setId(gdfItemKey).useBlockDescriptionPrefix());
		gdfItem.registerBlocks(Item.BY_BLOCK, gdfItem);
		Registry.register(BuiltInRegistries.ITEM, gdfItemKey, gdfItem);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
				.register(output -> {
					output.insertAfter(Items.CROSSBOW, item);
					output.insertAfter(item, gdfItem);
				});

		// P1 存档只有方块状态。只在已有区块载入时给缺失的炮塔补建方块实体。
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (!generated) {
				chunk.findBlocks(state -> state.is(TURRET), (pos, state) -> {
					if (chunk.getBlockEntity(pos) == null) {
						chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
						chunk.markUnsaved();
					}
				});
			}
		});
	}
}
