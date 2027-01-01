package test;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.control.TurretPose;

import java.util.ArrayList;
import java.util.List;

public final class TurretTest implements FabricClientGameTest {
	private BlockPos pos;
	private Mob near;
	private Mob far;
	private Mob cow;
	private Mob neutral;
	private final List<Long> hits = new ArrayList<>();
	private float previousHealth;

	static void check(boolean ok, String message) {
		if (!ok) {
			throw new AssertionError(message);
		}
	}

	static Mob spawn(ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.setNoAi(true);
		mob.setNoGravity(true);
		mob.setPersistenceRequired();
		mob.snapTo(Vec3.atBottomCenterOf(at));
		check(level.addFreshEntity(mob), "spawn " + type);
		return mob;
	}

	static void ticks(TestServerContext server, int count) {
		long finish = server.computeOnServer(s -> s.overworld().getGameTime()) + count;
		server.waitFor(s -> s.overworld().getGameTime() >= finish, count + 100);
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		if (System.getProperty("creativeturrets.testJar") != null) {
			ReleaseTest.verifyArtifact();
			new ReleaseTest().run(ctx);
		}
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (near != null && near.level() == level && near.getHealth() < previousHealth) {
				hits.add(level.getGameTime());
				previousHealth = near.getHealth();
			}
		});
		TestWorldSave save;
		try (var world = ctx.worldBuilder().adjustSettings(settings ->
				settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
			world.getConnection().waitForChunksDownload();
			save = world.getWorldSave();
			var server = world.getServer();
			server.runCommand("difficulty normal");
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
				var player = s.getPlayerList().getPlayers().getFirst();
				check(player.isCreative(), "creative world");
				pos = player.blockPosition().west(3);
				level.setBlockAndUpdate(pos, ModBlocks.TURRET.defaultBlockState());
				check(level.getChunkAt(pos).getBlockEntity(pos) instanceof TurretBlockEntity, "placement");
				near = spawn(level, EntityTypes.CREEPER, pos.south(6));
				previousHealth = near.getHealth();
				far = spawn(level, EntityTypes.CREEPER, pos.south(9).east(4));
				cow = spawn(level, EntityTypes.COW, pos.north(2));
				neutral = spawn(level, EntityTypes.ENDERMAN, pos.west(2));
			});
			ticks(server, 6);
			server.runOnServer(s -> check(hits.isEmpty(), "must turn before shooting behind"));
			ticks(server, 16);
			server.runOnServer(s -> {
				check(hits.size() >= 3 && hits.get(1) - hits.get(0) == 4 && hits.get(2) - hits.get(1) == 4,
						"shot ticks " + hits);
				check(near.getHealth() == 20 - hits.size() * 2 && far.getHealth() == 20, "nearest + damage");
				System.out.println("P2 PASS turn, nearest, damage and cooldown " + hits);
				s.overworld().setBlockAndUpdate(pos.south(), Blocks.GLASS.defaultBlockState());
			});
			int beforeWall = server.computeOnServer(s -> hits.size());
			ticks(server, 16);
			server.runOnServer(s -> {
				check(hits.size() == beforeWall, "adjacent glass");
				check(far.getHealth() == 20, "both paths through glass");
				s.overworld().setBlockAndUpdate(pos.south(), Blocks.AIR.defaultBlockState());
				s.overworld().setBlockAndUpdate(pos.south(3), Blocks.STONE.defaultBlockState());
			});
			ticks(server, 14);
			server.runOnServer(s -> {
				check(hits.size() == beforeWall && far.getHealth() < 20, "blocked near, visible far");
				System.out.println("P2 PASS adjacent glass and stone wall, alternate target");
				far.discard();
				s.overworld().setBlockAndUpdate(pos.south(3), Blocks.AIR.defaultBlockState());
				cow.snapTo(Vec3.atBottomCenterOf(pos.south(3)));
			});
			ticks(server, 18);
			server.runOnServer(s -> {
				check(hits.size() == beforeWall && cow.getHealth() == cow.getMaxHealth(), "cow cover");
				cow.snapTo(Vec3.atBottomCenterOf(pos.north(2)));
				var player = s.getPlayerList().getPlayers().getFirst();
				player.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 3.5);
			});
			ticks(server, 18);
			server.runOnServer(s -> {
				var player = s.getPlayerList().getPlayers().getFirst();
				check(hits.size() == beforeWall && player.getHealth() == player.getMaxHealth(), "player cover");
				check(neutral.getHealth() == neutral.getMaxHealth(), "neutral protection");
				System.out.println("P2 PASS player, passive, neutral and line of fire");
				player.teleportTo(pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
				near.snapTo(Vec3.atBottomCenterOf(pos.south(14).east(12)));
			});
			ticks(server, 16);
			server.runOnServer(s -> {
				check(hits.size() == beforeWall, "spherical range");
				near.snapTo(Vec3.atBottomCenterOf(pos.south(5)));
				near.setHealth(2);
				previousHealth = 2;
				far = spawn(s.overworld(), EntityTypes.BLAZE, pos.south(8).above(5));
			});
			ticks(server, 21);
			server.runOnServer(s -> {
				check(!near.isAlive() && far.getHealth() < far.getMaxHealth(), "death and airborne reselection");
				System.out.println("P2 PASS range, death, airborne target");
				check(s.getPlayerList().getPlayers().getFirst().gameMode.destroyBlock(pos), "break");
			});
			float afterBreak = server.computeOnServer(s -> far.getHealth());
			ticks(server, 12);
			server.runOnServer(s -> {
				check(far.getHealth() == afterBreak, "no shots after removal");
				far.discard();
				cow.discard();
				neutral.discard();
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(pos, ModBlocks.TURRET.defaultBlockState());
				level.setBlockAndUpdate(pos.east(5), ModBlocks.TURRET.defaultBlockState());
				// 模拟旧存档只有方块状态，没有方块实体。
				level.removeBlockEntity(pos);
				check(level.getChunkAt(pos).getBlockEntity(pos) == null, "P1 fixture");
			});
		}
		try (var world = save.open()) {
			world.getConnection().waitForChunksDownload();
			var server = world.getServer();
			server.runOnServer(s -> {
				var level = s.overworld();
				for (var at : List.of(pos, pos.east(5))) {
					check(level.getChunkAt(at).getBlockEntity(at) instanceof TurretBlockEntity, "reload " + at);
				}
				near = spawn(level, EntityTypes.CREEPER, pos.north(6));
				far = spawn(level, EntityTypes.CREEPER, pos.east(5).north(6));
			});
			ticks(server, 9);
			server.runOnServer(s -> {
				check(near.getHealth() < 20 && far.getHealth() < 20, "independent turrets");
				System.out.println("P2 PASS break, P1 migration, world reload and multiple turrets");
				near.discard();
				far.discard();
				near = spawn(s.overworld(), EntityTypes.SPIDER, pos.north(6));
				far = spawn(s.overworld(), EntityTypes.CAVE_SPIDER, pos.east(5).north(6));
				neutral = spawn(s.overworld(), EntityTypes.PIGLIN, pos.north(2).east(2));
			});
			ticks(server, 12);
			server.runOnServer(s -> {
				check(near.getHealth() < near.getMaxHealth(), "spider damage");
				check(far.getHealth() < far.getMaxHealth(), "cave spider damage");
				check(neutral.getHealth() == neutral.getMaxHealth(), "piglin protection");
				System.out.println("P2 PASS spider, cave spider and piglin protection");
				near.discard();
				far.discard();
				neutral.discard();
				s.getPlayerList().getPlayers().getFirst().teleportTo(pos.getX() + 640.5, pos.getY(), pos.getZ() + 0.5);
			});
			server.waitFor(s -> !s.overworld().isLoaded(pos), 600);
			ticks(server, 12);
			server.runOnServer(s -> {
				check(!s.overworld().isLoaded(pos), "turret must not force-load chunks");
				s.getPlayerList().getPlayers().getFirst().teleportTo(pos.getX() + 3.5, pos.getY(), pos.getZ() + 0.5);
			});
			server.waitFor(s -> s.overworld().isPositionEntityTicking(pos), 600);
			server.runOnServer(s -> {
				near = spawn(s.overworld(), EntityTypes.CREEPER, pos.north(5));
			});
			ticks(server, 10);
			server.runOnServer(s -> {
				check(near.getHealth() < 20, "fire after chunk reload");
				System.out.println("P2 PASS chunk unload, reload and firing");
				near.snapTo(Vec3.atBottomCenterOf(pos.north(20)));
			});
			float outOfRange = server.computeOnServer(s -> near.getHealth());
			ticks(server, 15);
			server.runOnServer(s -> {
				check(near.getHealth() == outOfRange, "cached target left range");
				System.out.println("P2 PASS cached target leaving range");
				near.discard();
				var level = s.overworld();
				level.setBlockAndUpdate(pos.east(5), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
				level.setBlockAndUpdate(pos.above(), ModBlocks.TURRET.defaultBlockState());
			});
			server.runCommand("time set noon");
			server.runCommand("tp @a " + (pos.getX()+3) + " " + pos.getY() + " " + (pos.getZ()+5) + " 180 -9");
			world.getConnection().waitForClientboundPackets();
			world.getConnection().waitForChunksRender();
			checkMotion(ctx, server, pos.above());
			ConfigTest.edit(ctx, server, pos.above());
		}
		try (var world = save.open()) {
			world.getConnection().waitForChunksDownload();
			var server = world.getServer();
			BlockPos first = pos.above();
			BlockPos second = first.east(3);
			ConfigTest.reload(ctx, server, first);
			server.runOnServer(s -> {
				near = spawn(s.overworld(), EntityTypes.CREEPER, second.north(7));
				far = spawn(s.overworld(), EntityTypes.CREEPER, first.west(5));
				previousHealth = near.getHealth();
				hits.clear();
			});
			ticks(server, 18);
			server.runOnServer(s -> {
				check(hits.isEmpty() && far.getHealth() == 20, "disabled turret and custom range");
				near.snapTo(Vec3.atBottomCenterOf(second.north(5)));
			});
			ticks(server, 27);
			server.runOnServer(s -> {
				check(hits.size() >= 2 && hits.get(1) - hits.getFirst() == 10, "custom interval " + hits);
				check(near.getHealth() == 20 - 3 * hits.size() && far.getHealth() == 20, "custom damage");
				System.out.println("P4 PASS disabled, custom range, damage and cooldown " + hits);
				near.discard();
				far.discard();
			});
			ConfigTest.reject(ctx, server, second);
			CannonTest.configure(ctx, server, second);
		}
		try (var world = save.open()) {
			world.getConnection().waitForChunksDownload();
			new CannonTest(pos.above().east(3)).run(ctx, world.getServer());
			ModeTest.configure(ctx, world.getServer(), pos.south(40).above());
		}
		try (var world = save.open()) {
			world.getConnection().waitForChunksDownload();
			new ModeTest(ctx, world.getServer(), pos.south(40).above()).run();
		}
	}

	private void checkMotion(ClientGameTestContext ctx, TestServerContext server, BlockPos at) {
		var mid = new TurretPose(179, -20).interpolate(new TurretPose(-179, 20), 0.5F);
		check(Math.abs(mid.yaw()) == 180 && mid.pitch() == 0, "shortest yaw interpolation");
		ctx.runOnClient(mc -> {
			var item = new ItemStackRenderState();
			mc.getItemModelResolver().updateForLiving(item, new ItemStack(ModBlocks.TURRET), ItemDisplayContext.NONE, mc.player);
			var bounds = item.getModelBoundingBox();
			check(bounds.getYsize() == 14.0 / 16 && bounds.getZsize() == 15.0 / 16, "item parts " + bounds);
			System.out.println("P3 PASS composite item and shortest yaw");
		});
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		server.runOnServer(s -> near = spawn(s.overworld(), EntityTypes.CREEPER, at.west(5).below()));
		long first = checkShot(ctx, server, at, -1);
		server.runOnServer(s -> {
			near.discard();
			near = spawn(s.overworld(), EntityTypes.BLAZE, at.east(5).above(3));
		});
		checkShot(ctx, server, at, first);
		ctx.waitTicks(5);
		System.out.println("P3 screenshot " + ctx.takeScreenshot("p3_tracking"));
		server.runOnServer(s -> {
			near.discard();
			s.overworld().setBlockAndUpdate(at.east().south(2).below(), Blocks.SMOOTH_STONE.defaultBlockState());
		});
		server.runCommand("tp @a " + (at.getX()+1.7) + " " + at.getY() + " " + (at.getZ()+2.7) + " 151 20");
		ctx.waitTicks(15);
		System.out.println("P3 screenshot " + ctx.takeScreenshot("p3_turret"));
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
	}

	private long checkShot(ClientGameTestContext ctx, TestServerContext server, BlockPos at, long lastShot) {
		Vec3 pivot = TurretPose.pivot(at);
		Vec3 expected = server.computeOnServer(s -> near.getBoundingBox().getCenter()).subtract(pivot).normalize();
		ctx.waitFor(mc -> mc.level.getBlockEntity(at) instanceof TurretBlockEntity t && t.shotTick() > lastShot
				&& t.renderPose(mc.level.getGameTime(), 0).muzzle(pivot).subtract(pivot).normalize().dot(expected) > 0.99999, 100);
		server.runOnServer(s -> check(near.getHealth() < near.getMaxHealth(), "shot damage"));
		return ctx.computeOnClient(mc -> {
			var turret = (TurretBlockEntity) mc.level.getBlockEntity(at);
			var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(turret);
			var state = renderer.createRenderState();
			long age = mc.level.getGameTime() - turret.shotTick();
			float frame = 0.5F;
			renderer.extractRenderState(turret, state, frame, Vec3.ZERO, null);
			var models = new CapturedModels();
			renderer.submit(state, new PoseStack(), models, new CameraRenderState());
			check(models.tips.size() == 2, "body and barrel");
			Vec3 barrel = models.tips.getLast().subtract(TurretPose.pivot(BlockPos.ZERO));
			check(barrel.normalize().dot(expected) > 0.99999, "rendered barrel direction " + barrel);
			double length = barrel.length() * 16;
			check(length >= 7.249 && length <= 8.001 && (age >= 3 || length < 7.999), "recoil " + length);
			System.out.println("P3 PASS rendered muzzle alignment " + turret.renderPose(mc.level.getGameTime(), frame)
					+ " barrel length " + length);
			return turret.shotTick();
		});
	}

	// 截获实际渲染矩阵，用模型空间的炮口坐标验证旋转顺序、轴心及后坐方向。
	private static final class CapturedModels extends SubmitNodeStorage {
		final List<Vec3> tips = new ArrayList<>();

		@Override
		public void submitBlockModel(PoseStack stack, RenderType layer, List<BlockStateModelPart> parts,
				int[] tints, int light, int overlay, int outline) {
			check(!parts.isEmpty(), "missing model");
			var tip = stack.last().pose().transformPosition(0.5F, 11F / 16, 0, new org.joml.Vector3f());
			tips.add(new Vec3(tip.x, tip.y, tip.z));
		}
	}
}
