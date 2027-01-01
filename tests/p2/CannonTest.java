package test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.client.screen.TurretConfigScreen;
import site.makedream.creativeturrets.entity.CannonShell;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.util.List;

import static test.TurretTest.*;

final class CannonTest {
	private static final String UI = "screen.creativeturrets.";
	private static final TurretConfig SAFE = new TurretConfig(true, "cannon", 16, 10, 30, 3, false, false);
	private final BlockPos at;
	private final BlockPos target;
	private final AABB area;
	private Mob direct, splash, outside, cow, neutral;

	CannonTest(BlockPos at) {
		this.at = at;
		target = at.north(10).below();
		area = new AABB(at).inflate(20);
	}

	private static TurretBlockEntity turret(ServerLevel level, BlockPos pos) {
		return (TurretBlockEntity) level.getBlockEntity(pos);
	}

	static void configure(ClientGameTestContext ctx, TestServerContext server, BlockPos pos) {
		server.runCommand("tp @a " + (pos.getX()+1.7) + " " + (pos.getY()-1) + " " + (pos.getZ()+2.7) + " 151 0");
		ctx.waitTicks(5);
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		ConfigTest.open(ctx, pos);
		ctx.clickScreenButton(UI + "machine_gun");
		ctx.runOnClient(mc -> {
			var fields = ConfigTest.fields((TurretConfigScreen) mc.gui.screen());
			check(fields.stream().map(EditBox::getValue).toList().equals(List.of("16", "10", "30", "3")), "cannon defaults");
		});
		ctx.clickScreenButton(UI + "terrain_off");
		ctx.clickScreenButton(UI + "reset");
		String previous = ctx.computeOnClient(mc -> mc.getLanguageManager().getSelected());
		try {
			ConfigTest.language(ctx, "zh_cn");
			ctx.waitTicks(4);
			System.out.println("P5 screenshot " + ctx.takeScreenshot("p5_config"));
		} finally {
			ConfigTest.language(ctx, previous);
		}
		ctx.clickScreenButton(UI + "save");
		server.waitFor(s -> turret(s.overworld(), pos).config().equals(SAFE), 60);
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		System.out.println("P5 PASS cannon mode, reset and safe defaults");
	}

	void run(ClientGameTestContext ctx, TestServerContext server) {
		server.runOnServer(s -> {
			var level = s.overworld();
			check(turret(level, at).config().equals(SAFE), "cannon reload");
			var player = s.getPlayerList().getPlayers().getFirst();
			player.teleportTo(target.getX() + 1.5, target.getY(), target.getZ() - 0.5);
			player.setGameMode(GameType.SURVIVAL);
			level.setBlockAndUpdate(target.north(), Blocks.OAK_PLANKS.defaultBlockState());
			direct = spawn(level, EntityTypes.CREEPER, target);
			splash = spawn(level, EntityTypes.CREEPER, target.east(2));
			outside = spawn(level, EntityTypes.CREEPER, target.east(4));
			cow = spawn(level, EntityTypes.COW, target.west());
			neutral = spawn(level, EntityTypes.ENDERMAN, target.west(2));
		});
		waitForShell(server);
		server.runOnServer(s -> check(direct.getHealth() == 20, "projectile not instant"));
		server.waitFor(s -> direct.getHealth() < 20, 60);
		server.runOnServer(s -> {
			var level = s.overworld();
			var player = s.getPlayerList().getPlayers().getFirst();
			check(direct.getHealth() == 10 && splash.getHealth() < 20 && splash.getHealth() > 10
					&& outside.getHealth() == 20, "direct, splash, outside " + direct.getHealth() + " " + splash.getHealth() + " " + outside.getHealth());
			check(cow.getHealth() == cow.getMaxHealth() && neutral.getHealth() == neutral.getMaxHealth()
					&& player.getHealth() == player.getMaxHealth(), "friendly protection");
			check(level.getBlockState(target.north()).is(Blocks.OAK_PLANKS) && !level.getBlockState(target.below()).isAir(), "terrain off");
			System.out.println("P5 PASS reload, flight, terrain off, survival player, cow, neutral, HP "
					+ direct.getHealth() + " " + splash.getHealth() + " " + outside.getHealth());
			for (Mob mob : List.of(direct, splash, outside, cow, neutral)) {
				mob.discard();
			}
			player.setGameMode(GameType.CREATIVE);
			player.teleportTo(at.getX() + 1.7, at.getY()-1, at.getZ() + 2.7);
		});
		ctx.waitTicks(6);
		ConfigTest.open(ctx, at);
		ctx.clickScreenButton(UI + "terrain_off");
		ctx.clickScreenButton(UI + "save");
		server.waitFor(s -> turret(s.overworld(), at).config().destroyTerrain(), 60);
		testIntercept(server);
		testRadiusAndCancel(server);
		testDestruction(ctx, server);
	}

	private void waitForShell(TestServerContext server) {
		server.waitFor(s -> !s.overworld().getEntitiesOfClass(CannonShell.class, area).isEmpty(), 80);
	}

	private void testIntercept(TestServerContext server) {
		server.runOnServer(s -> direct = spawn(s.overworld(), EntityTypes.CREEPER, target));
		waitForShell(server);
		server.runOnServer(s -> cow = spawn(s.overworld(), EntityTypes.COW, target.south(4)));
		ticks(server, 14);
		server.runOnServer(s -> {
			check(cow.getHealth() == cow.getMaxHealth() && direct.getHealth() == 20, "intervening cow");
			check(s.overworld().getEntitiesOfClass(CannonShell.class, area).isEmpty(), "shell discarded");
			cow.discard();
		});
		waitForShell(server);
		BlockPos wall = at.north(5);
		server.runOnServer(s -> {
			s.overworld().setBlockAndUpdate(wall, Blocks.OBSIDIAN.defaultBlockState());
			s.overworld().setBlockAndUpdate(wall.below(), Blocks.OBSIDIAN.defaultBlockState());
		});
		ticks(server, 14);
		server.runOnServer(s -> {
			var level = s.overworld();
			check(direct.getHealth() == 20 && level.getBlockState(wall).is(Blocks.OBSIDIAN), "wall during flight");
			direct.discard();
			level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(wall.below(), Blocks.AIR.defaultBlockState());
			System.out.println("P5 PASS in-flight friendly intercept and new wall");
		});
	}

	private void testRadiusAndCancel(TestServerContext server) {
		server.runOnServer(s -> direct = spawn(s.overworld(), EntityTypes.CREEPER, target));
		waitForShell(server);
		server.runOnServer(s -> {
			var turret = turret(s.overworld(), at);
			check(turret.applyConfig(turret.beginEdit().session(), SAFE), "disarm");
		});
		ticks(server, 14);
		server.runOnServer(s -> {
			var level = s.overworld();
			check(direct.getHealth() == 20 && level.getBlockState(target.north()).is(Blocks.OAK_PLANKS)
					&& level.getEntitiesOfClass(CannonShell.class, area).isEmpty(), "disarm in flight");
			splash = spawn(level, EntityTypes.CREEPER, target.east(2));
			var turret = turret(level, at);
			check(turret.applyConfig(turret.beginEdit().session(),
					new TurretConfig(true, "cannon", 16, 6, 30, 1, false, false)), "radius change");
		});
		server.waitFor(s -> direct.getHealth() < 20, 60);
		server.runOnServer(s -> {
			var level = s.overworld();
			check(direct.getHealth() == 14 && splash.getHealth() == 20, "radius one");
			direct.discard();
			splash.discard();
			var turret = turret(level, at);
			check(turret.applyConfig(turret.beginEdit().session(),
					new TurretConfig(true, "cannon", 16, 10, 30, 3, true, false)), "terrain enabled");
			System.out.println("P5 PASS disarm in flight, custom damage and radius one");
		});
	}

	private void testDestruction(ClientGameTestContext ctx, TestServerContext server) {
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		server.runCommand("tp @a " + (at.getX()+8.5) + " " + (at.getY()-1) + " " + (at.getZ()-4.5) + " 90 4");
		ctx.waitTicks(8);
		server.runOnServer(s -> {
			var level = s.overworld();
			level.setBlockAndUpdate(target.west(), Blocks.TNT.defaultBlockState());
			level.setBlockAndUpdate(target.east(), Blocks.BEDROCK.defaultBlockState());
			direct = spawn(level, EntityTypes.CREEPER, target);
		});
		waitForShell(server);
		ctx.waitFor(mc -> !mc.level.getEntitiesOfClass(CannonShell.class, area).isEmpty(), 40);
		ctx.waitTicks(5);
		System.out.println("P5 screenshot " + ctx.takeScreenshot("p5_flight"));
		server.waitFor(s -> direct.getHealth() < 20, 50);
		ctx.waitTicks(5);
		System.out.println("P5 screenshot " + ctx.takeScreenshot("p5_blast"));
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		server.runOnServer(s -> {
			var level = s.overworld();
			check(level.getBlockState(target.north()).isAir() && level.getBlockState(target.below()).isAir(), "terrain on");
			check(level.getBlockState(target.west()).is(Blocks.TNT) && level.getBlockState(target.east()).is(Blocks.BEDROCK), "TNT and bedrock");
			for (var p : BlockPos.betweenClosed(target.offset(-3,-2,-3), target.offset(3,3,3))) {
				check(!level.getBlockState(p).is(Blocks.FIRE), "fire");
			}
			System.out.println("P5 PASS terrain on, TNT, bedrock and fire protection");
		});
		waitForShell(server);
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
		ticks(server, 16);
		server.runOnServer(s -> check(direct.getHealth() == 10 && s.overworld().getEntitiesOfClass(CannonShell.class, area).isEmpty(), "source removed"));
		System.out.println("P5 PASS remove turret during flight");
	}
}
