package test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.client.screen.TurretConfigScreen;
import site.makedream.creativeturrets.entity.CannonShell;
import site.makedream.creativeturrets.network.TurretMotionPayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.registry.ModEntities;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.util.List;

import static test.TurretTest.*;

final class ModeTest {
	private static final String UI = "screen.creativeturrets.";
	private static final TurretConfig ROCKET = TurretConfig.defaults(AttackMode.ROCKET);
	private static final TurretConfig LASER = TurretConfig.defaults(AttackMode.LASER);
	private static final TurretConfig FLAME = TurretConfig.defaults(AttackMode.FLAME);
	private static final TurretConfig IGNITE = new TurretConfig(true, "flame", 6, 2, 4, 3, false, true);
	private final ClientGameTestContext ctx;
	private final TestServerContext server;
	private final BlockPos at;
	private Mob direct, side, cow, outside;

	ModeTest(ClientGameTestContext ctx, TestServerContext server, BlockPos at) {
		this.ctx = ctx;
		this.server = server;
		this.at = at;
	}

	private static TurretBlockEntity turret(ServerLevel level, BlockPos at) {
		return (TurretBlockEntity) level.getBlockEntity(at);
	}

	static void configure(ClientGameTestContext ctx, TestServerContext server, BlockPos at) {
		server.runCommand("tp @a " + (at.getX()+2.5) + " " + (at.getY()-1) + " " + (at.getZ()+2.8) + " 180 0");
		server.waitFor(s -> s.overworld().isPositionEntityTicking(at), 150);
		server.runOnServer(s -> {
			var level = s.overworld();
			var old = new CompoundTag();
			old.putInt("version", 2);
			old.putString("mode", "cannon");
			old.putInt("blast_radius", 4);
			old.putBoolean("destroy_terrain", true);
			check(TurretConfig.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), old))
					.equals(new TurretConfig(true, "cannon", 16, 10, 30, 4, true, false)), "v2 migration");
			for (BlockPos p : List.of(at, at.east(2), at.east(4))) {
				level.setBlockAndUpdate(p.below(), Blocks.SMOOTH_STONE.defaultBlockState());
				level.setBlockAndUpdate(p, ModBlocks.TURRET.defaultBlockState());
			}
		});
		ctx.waitTicks(10);
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		int index = 0;
		for (var config : List.of(ROCKET, LASER, IGNITE)) {
			BlockPos pos = at.east(index++ * 2);
			ConfigTest.open(ctx, pos);
			for (var mode = AttackMode.MACHINE_GUN; !mode.id.equals(config.mode()); mode = mode.next()) {
				ctx.clickScreenButton(UI + mode.id);
			}
			ctx.runOnClient(mc -> check(ConfigTest.fields((TurretConfigScreen) mc.gui.screen()).size()
					== (config == ROCKET ? 4 : 3), "mode fields"));
			if (config.ignite()) {
				ctx.clickScreenButton(UI + "ignite_off");
				String previous = ctx.computeOnClient(mc -> mc.getLanguageManager().getSelected());
				try {
					ConfigTest.language(ctx, "zh_cn");
					ctx.waitTicks(4);
					System.out.println("P6 screenshot " + ctx.takeScreenshot("p6_config"));
				} finally {
					ConfigTest.language(ctx, previous);
				}
			}
			ctx.clickScreenButton(UI + "save");
			server.waitFor(s -> turret(s.overworld(), pos).config().equals(config), 70);
		}
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		System.out.println("P6 PASS mode UI, flags and P5 migration");
	}

	void run() {
		server.runOnServer(s -> {
			var level = s.overworld();
			check(turret(level, at).config().equals(ROCKET) && turret(level, at.east(2)).config().equals(LASER)
					&& turret(level, at.east(4)).config().equals(IGNITE), "mode reload");
			for (int dx : List.of(2, 4)) {
				level.setBlockAndUpdate(at.east(dx), Blocks.AIR.defaultBlockState());
				level.setBlockAndUpdate(at.east(dx).below(), Blocks.AIR.defaultBlockState());
			}
		});
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		rocket();
		laser();
		flame();
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
	}

	private void camera(double x, double z) {
		server.runCommand("tp @a " + (at.getX()+x) + " " + (at.getY()-1) + " " + (at.getZ()+z) + " 90 4");
		ctx.waitTicks(8);
	}

	private void setMode(ServerLevel level, TurretConfig config) {
		var turret = turret(level, at);
		check(turret.applyConfig(turret.beginEdit().session(), config), "save " + config.mode());
	}

	private void rocket() {
		camera(11.5, -6.5);
		BlockPos hit = at.north(14).below();
		var area = new AABB(at).inflate(20);
		server.runOnServer(s -> {
			var level = s.overworld();
			direct = spawn(level, EntityTypes.CREEPER, hit);
			side = spawn(level, EntityTypes.CREEPER, hit.east(2));
			cow = spawn(level, EntityTypes.COW, hit.west());
			level.setBlockAndUpdate(hit.north(), Blocks.OAK_PLANKS.defaultBlockState());
		});
		ctx.waitFor(mc -> !mc.level.getEntitiesOfClass(CannonShell.class, area).isEmpty(), 80);
		double speed = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(CannonShell.class, area).getFirst().getDeltaMovement().length());
		ctx.waitTicks(6);
		server.runOnServer(s -> {
			var missile = s.overworld().getEntitiesOfClass(CannonShell.class, area).getFirst();
			check(missile.getType() == ModEntities.ROCKET && missile.getDeltaMovement().length() > speed && direct.getHealth() == 20, "rocket acceleration");
		});
		System.out.println("P6 screenshot " + ctx.takeScreenshot("p6_rocket"));
		server.waitFor(s -> direct.getHealth() < 20, 50);
		server.runOnServer(s -> {
			var level = s.overworld();
			check(direct.getHealth() == 8 && side.getHealth() < 20 && cow.getHealth() == cow.getMaxHealth(), "rocket splash");
			check(level.getBlockState(hit.north()).is(Blocks.OAK_PLANKS) && !cow.isOnFire(), "rocket terrain off");
			side.discard();
			cow.discard();
			direct.setHealth(20);
			setMode(level, new TurretConfig(true, "rocket", 24, 12, 20, 3, true, false));
		});
		server.waitFor(s -> direct.getHealth() < 20, 70);
		server.runOnServer(s -> {
			check(s.overworld().getBlockState(hit.north()).isAir(), "rocket terrain on");
			direct.discard();
			System.out.println("P6 PASS rocket acceleration, damage, splash, friendly protection and terrain off/on");
		});
	}

	private void laser() {
		camera(8.5, -4.5);
		BlockPos hit = at.north(10).below();
		BlockPos wall = at.north(5);
		server.runOnServer(s -> {
			var level = s.overworld();
			setMode(level, LASER);
			direct = spawn(level, EntityTypes.CREEPER, hit);
			side = spawn(level, EntityTypes.CREEPER, hit.north(2));
			level.setBlockAndUpdate(wall, Blocks.GLASS.defaultBlockState());
			level.setBlockAndUpdate(wall.below(), Blocks.GLASS.defaultBlockState());
		});
		ticks(server, 12);
		server.runOnServer(s -> {
			var level = s.overworld();
			check(direct.getHealth() == 20, "laser wall");
			level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(wall.below(), Blocks.AIR.defaultBlockState());
			cow = spawn(level, EntityTypes.COW, wall.below());
		});
		ticks(server, 12);
		server.runOnServer(s -> {
			check(direct.getHealth() == 20 && cow.getHealth() == cow.getMaxHealth(), "laser cow");
			cow.discard();
		});
		ctx.waitFor(mc -> mc.level.getBlockEntity(at) instanceof TurretBlockEntity turret && turret.lastEffect() != null
				&& turret.lastEffect().effect() == TurretMotionPayload.LASER && turret.lastEffect().length() > 9, 50);
		ctx.waitTick();
		System.out.println("P6 screenshot " + ctx.takeScreenshot("p6_laser"));
		server.runOnServer(s -> {
			check(direct.getHealth() == 15 && side.getHealth() == 20, "laser first hit");
			direct.discard();
			side.discard();
			System.out.println("P6 PASS laser beam, first hit, glass and friendly cover");
		});
	}

	private void flame() {
		camera(5.5, -2);
		BlockPos hit = at.north(4).below();
		BlockPos guard = hit.east().south();
		server.runOnServer(s -> {
			var level = s.overworld();
			setMode(level, FLAME);
			direct = spawn(level, EntityTypes.CREEPER, hit);
			side = spawn(level, EntityTypes.CREEPER, hit.east());
			cow = spawn(level, EntityTypes.COW, hit.west());
			outside = spawn(level, EntityTypes.CREEPER, hit.north(3).east(2));
			level.setBlockAndUpdate(guard, Blocks.GLASS.defaultBlockState());
			level.setBlockAndUpdate(guard.above(), Blocks.GLASS.defaultBlockState());
		});
		server.waitFor(s -> direct.getHealth() < 20, 50);
		server.runOnServer(s -> {
			check(side.getHealth() == 20, "side target behind glass");
			s.overworld().setBlockAndUpdate(guard, Blocks.AIR.defaultBlockState());
			s.overworld().setBlockAndUpdate(guard.above(), Blocks.AIR.defaultBlockState());
		});
		server.waitFor(s -> direct.getHealth() <= 14, 50);
		System.out.println("P6 screenshot " + ctx.takeScreenshot("p6_flame"));
		server.runOnServer(s -> {
			check(side.getHealth() < 20 && cow.getHealth() == cow.getMaxHealth() && outside.getHealth() == 20, "flame cone");
			check(!direct.isOnFire() && !cow.isOnFire() && s.overworld().getBlockState(hit).isAir(), "fire off");
			side.discard();
			outside.discard();
			setMode(s.overworld(), IGNITE);
		});
		server.waitFor(s -> direct.isOnFire(), 30);
		server.runOnServer(s -> {
			check(!cow.isOnFire() && s.overworld().getBlockState(hit).isAir(), "friendly ground fire guard");
			cow.discard();
		});
		server.waitFor(s -> s.overworld().getBlockState(hit).is(Blocks.FIRE), 30);
		System.out.println("P6 PASS flame cone, repeated damage, range, friendly guard, ignition off/on and ground fire");
	}
}
