package test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import org.lwjgl.glfw.GLFW;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.client.screen.TurretConfigScreen;
import site.makedream.creativeturrets.network.TurretConfigPayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.util.List;

final class ConfigTest {
	private static final String UI = "screen.creativeturrets.";
	private static final String MODE = "machine_gun";
	private static final TurretConfig FIRST = new TurretConfig(false, MODE, 7, 5, 8, 3, false, false);
	private static final TurretConfig SECOND = new TurretConfig(true, MODE, 6, 3, 10, 3, false, false);

	private static void check(boolean ok, String message) {
		if (!ok) {
			throw new AssertionError(message);
		}
	}

	private static TurretBlockEntity turret(ServerLevel level, BlockPos pos) {
		return (TurretBlockEntity) level.getBlockEntity(pos);
	}

	static void open(ClientGameTestContext ctx, BlockPos at) {
		ctx.waitFor(mc -> mc.gui.screen() == null && mc.level.getBlockEntity(at) instanceof TurretBlockEntity, 100);
		ctx.getInput().lookAt(at);
		ctx.waitTicks(5);
		ctx.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		ctx.waitFor(mc -> mc.gui.screen() instanceof TurretConfigScreen, 80);
	}

	static List<EditBox> fields(TurretConfigScreen screen) {
		return screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
	}

	private static void fill(ClientGameTestContext ctx, TurretConfig value) {
		ctx.runOnClient(mc -> {
			var inputs = fields((TurretConfigScreen) mc.gui.screen());
			inputs.get(0).setValue(Integer.toString(value.range()));
			inputs.get(1).setValue(Integer.toString(value.damage()));
			inputs.get(2).setValue(Integer.toString(value.interval()));
		});
	}

	static void edit(ClientGameTestContext ctx, TestServerContext server, BlockPos first) {
		BlockPos second = first.east(3);
		server.runOnServer(s -> {
			s.overworld().setBlockAndUpdate(second.below(), Blocks.SMOOTH_STONE.defaultBlockState());
			s.overworld().setBlockAndUpdate(second, ModBlocks.TURRET.defaultBlockState());
		});
		open(ctx, first);
		ctx.runOnClient(mc -> {
			var screen = (TurretConfigScreen) mc.gui.screen();
			var inputs = fields(screen);
			Button save = (Button) screen.children().getLast();
			for (String invalid : List.of("", "0", "33", "2.5", "-1", "99999999")) {
				inputs.getFirst().setValue(invalid);
				check(!save.active, "invalid input " + invalid);
			}
		});
		ctx.clickScreenButton(UI + "reset");
		ctx.clickScreenButton(UI + "plus");
		ctx.runOnClient(mc -> check(fields((TurretConfigScreen) mc.gui.screen()).getFirst().getValue().equals("17"), "step"));
		ctx.clickScreenButton(UI + "enabled");
		fill(ctx, FIRST);
		ctx.clickScreenButton(UI + "save");
		server.waitFor(s -> turret(s.overworld(), first).config().equals(FIRST), 80);
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		open(ctx, second);
		fill(ctx, SECOND);
		ctx.runOnClient(mc -> {
			var screen = (TurretConfigScreen) mc.gui.screen();
			var input = fields(screen).getLast();
			input.setValue("");
			screen.setFocused(input);
		});
		ctx.getInput().typeChars("10");
		ctx.runOnClient(mc -> {
			var screen = (TurretConfigScreen) mc.gui.screen();
			check(fields(screen).getLast().getValue().equals("10"), "keyboard input");
			screen.setFocused(null);
		});
		ctx.waitTicks(5);
		System.out.println("P4 screenshot " + ctx.takeScreenshot("p4_config"));
		String previous = ctx.computeOnClient(mc -> mc.getLanguageManager().getSelected());
		try {
			language(ctx, "zh_cn");
			ctx.runOnClient(mc -> check(Component.translatable(UI + "title").getString().equals("炮塔配置"), "zh_cn"));
			ctx.waitTicks(4);
			System.out.println("P4 screenshot " + ctx.takeScreenshot("p4_zh_cn"));
		} finally {
			language(ctx, previous);
		}
		ctx.clickScreenButton(UI + "save");
		ctx.getInput().pressKey(GLFW.GLFW_KEY_F1);
		server.waitFor(s -> turret(s.overworld(), second).config().equals(SECOND), 80);
		System.out.println("P4 PASS right-click, invalid input, step, save and two turrets");
	}

	static void language(ClientGameTestContext ctx, String code) {
		ctx.runOnClient(mc -> {
			mc.getLanguageManager().setSelected(code);
			mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
		});
	}

	static void reload(ClientGameTestContext ctx, TestServerContext server, BlockPos first) {
		server.runOnServer(s -> {
			check(turret(s.overworld(), first).config().equals(FIRST), "disabled config reloaded");
			check(turret(s.overworld(), first.east(3)).config().equals(SECOND), "active config reloaded");
		});
		open(ctx, first);
		ctx.runOnClient(mc -> check(fields((TurretConfigScreen) mc.gui.screen()).stream().map(EditBox::getValue)
				.toList().equals(List.of("7", "5", "8")), "reopened values"));
		ctx.clickScreenButton(UI + "disabled");
		ctx.clickScreenButton(UI + "reset");
		ctx.clickScreenButton("gui.cancel");
		server.runOnServer(s -> check(turret(s.overworld(), first).config().equals(FIRST), "cancel"));
		System.out.println("P4 PASS independent persistence, reopen and cancel");
	}

	static void reject(ClientGameTestContext ctx, TestServerContext server, BlockPos at) {
		var opened = server.computeOnServer(s -> turret(s.overworld(), at).beginEdit());
		ctx.runOnClient(mc -> {
			for (var invalid : List.of(new TurretConfig(true, MODE, 33, 2, 4, 3, false, false), new TurretConfig(false, MODE, 16, -1, 4, 3, false, false),
					new TurretConfig(true, MODE, 16, 2, 0, 3, false, false), new TurretConfig(false, "unknown", 16, 2, 4, 3, false, false),
					new TurretConfig(true, MODE, 16, 2, 4, 3, true, false), new TurretConfig(true, "cannon", 16, 2, 1, 3, true, false),
					new TurretConfig(true, "cannon", 16, 2, 30, 6, true, false),
					new TurretConfig(true, "rocket", 20, 12, 40, 3, true, true),
					new TurretConfig(true, "laser", 16, 2, 4, 3, true, false),
					new TurretConfig(true, "flame", 9, 2, 4, 3, false, true))) {
				ClientPlayNetworking.send(new TurretConfigPayload(at, opened.session(), invalid));
			}
		});
		ctx.waitTicks(8);
		server.runOnServer(s -> {
			var level = s.overworld();
			var player = s.getPlayerList().getPlayers().getFirst();
			var original = turret(level, at);
			check(original.config().equals(SECOND), "invalid payload changed config");
			var valid = new TurretConfigPayload(at, opened.session(), FIRST);
			player.teleportTo(at.getX() + 9, at.getY(), at.getZ());
			valid.submit(player);
			check(original.config().equals(SECOND), "remote save");
			player.teleportTo(at.getX() + 1.5, at.getY(), at.getZ() + 1.5);
			player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			valid.submit(player);
			check(original.config().equals(SECOND), "survival save");
			player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
			valid.submit(player);
			check(original.config().equals(FIRST), "valid request");
			opened.submit(player);
			check(original.config().equals(FIRST), "replay");
			var stale = original.beginEdit();
			level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(at, ModBlocks.TURRET.defaultBlockState());
			stale.submit(player);
			check(turret(level, at).config().equals(TurretConfig.DEFAULT), "replaced turret");
			var tag = new CompoundTag();
			tag.putInt("version", 1);
			tag.putBoolean("enabled", false);
			tag.putString("mode", MODE);
			tag.putInt("range", 22);
			tag.putInt("damage", 7);
			tag.putInt("interval_ticks", 2);
			check(TurretConfig.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag))
					.equals(new TurretConfig(false, MODE, 22, 7, 2, 3, false, false)), "P4 config migration");
			tag.putBoolean("enabled", true);
			tag.putString("mode", "unknown");
			tag.putInt("range", Integer.MAX_VALUE);
			tag.putInt("damage", 0);
			tag.putInt("interval_ticks", 10);
			check(TurretConfig.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag))
					.equals(new TurretConfig(true, MODE, 16, 2, 10, 3, false, false)), "invalid save fallback");
			System.out.println("P4 PASS invalid packets, distance, permissions, replay, replacement, migration and save fallback");
		});
	}
}
