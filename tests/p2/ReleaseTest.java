package test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import site.makedream.creativeturrets.CreativeTurrets;
import site.makedream.creativeturrets.blockentity.TurretBlockEntity;
import site.makedream.creativeturrets.client.CreativeTurretsClient;
import site.makedream.creativeturrets.entity.CannonShell;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import static test.TurretTest.*;

final class ReleaseTest {
	private static final int COUNT = 64;
	private static final AttackMode[] MODES = AttackMode.values();
	private final BlockPos[] positions = new BlockPos[COUNT];
	private final Mob[] targets = new Mob[COUNT];
	private BlockPos center;

	static void verifyArtifact() {
		var loader = FabricLoader.getInstance();
		var mod = loader.getModContainer(CreativeTurrets.MOD_ID).orElseThrow();
		var paths = mod.getOrigin().getPaths();
		var jar = Path.of(System.getProperty("creativeturrets.testJar"));
		try {
			check(paths.size() == 1 && Files.isSameFile(jar, paths.getFirst()), "unexpected mod origin " + paths);
			for (var entry : new Class<?>[]{CreativeTurrets.class, CreativeTurretsClient.class}) {
				var location = entry.getProtectionDomain().getCodeSource().getLocation();
				check(Files.isSameFile(jar, Path.of(location.toURI())), "unexpected class origin " + location);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} catch (java.net.URISyntaxException e) {
			throw new AssertionError(e);
		}
		System.out.println("P7 PASS release JAR " + paths + " gameDir=" + loader.getGameDir());
	}

	void run(ClientGameTestContext ctx) {
		TestWorldSave save;
		try (var world = ctx.worldBuilder().adjustSettings(settings ->
				settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE)).create()) {
			world.getConnection().waitForChunksDownload();
			save = world.getWorldSave();
			var server = world.getServer();
			server.runCommand("difficulty normal");
			server.runOnServer(s -> {
				var level = s.overworld();
				level.getGameRules().set(GameRules.SPAWN_MOBS, false, s);
				center = s.getPlayerList().getPlayers().getFirst().blockPosition();
				for (int i = 0; i < COUNT; i++) {
					positions[i] = center.offset(i % 8 * 4 - 14, 0, i / 8 * 10 - 33);
				}
				checkBadData(level);
			});
			server.waitFor(s -> Arrays.stream(positions).allMatch(p -> s.overworld().isPositionEntityTicking(p)), 300);
			server.runOnServer(s -> {
				var level = s.overworld();
				for (var pos : positions) {
					level.setBlockAndUpdate(pos, ModBlocks.TURRET.defaultBlockState());
				}
				configure(level, false);
			});
			world.getConnection().waitForChunksRender();
			measure(server, "disabled");
			server.runOnServer(s -> configure(s.overworld(), true));
			measure(server, "idle");
			server.runOnServer(s -> {
				for (int i = 0; i < COUNT; i++) {
					var mob = spawn(s.overworld(), EntityTypes.CREEPER, positions[i].north(4));
					mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
					mob.setHealth(mob.getMaxHealth());
					targets[i] = mob;
				}
			});
			measure(server, "mixed");
			server.runOnServer(s -> {
				int hit = 0;
				for (Mob mob : targets) {
					if (mob.getHealth() < mob.getMaxHealth()) {
						hit++;
					}
					mob.discard();
				}
				check(hit == COUNT, "active lanes " + hit);
				System.out.println("P7 PASS damaged targets=" + hit);
			});
			ticks(server, 50);
			server.runOnServer(s -> {
				check(s.overworld().getEntitiesOfClass(CannonShell.class, new AABB(center).inflate(60)).isEmpty(), "projectile leak");
				s.getPlayerList().getPlayers().getFirst().teleportTo(center.getX()+640.5, center.getY(), center.getZ()+0.5);
			});
			server.waitFor(s -> Arrays.stream(positions).noneMatch(p -> s.overworld().isLoaded(p)), 600);
			server.runOnServer(s -> s.getPlayerList().getPlayers().getFirst().teleportTo(center.getX()+0.5, center.getY(), center.getZ()+0.5));
			server.waitFor(s -> Arrays.stream(positions).allMatch(p -> s.overworld().isPositionEntityTicking(p)), 600);
			server.runOnServer(s -> verifyConfigs(s.overworld()));
			System.out.println("P7 PASS projectile cleanup and full chunk unload/reload");
		}
		try (var world = save.open()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runOnServer(s -> verifyConfigs(s.overworld()));
			System.out.println("P7 PASS world restart and 64 independent configs");
		}
	}

	private static TurretConfig config(int i, boolean enabled) {
		var mode = MODES[i % MODES.length];
		return new TurretConfig(enabled, mode.id, mode.range.initial(), mode.damage.initial(), mode.interval.initial(),
				mode.explosive() ? 1 + i / 5 % 5 : 3, false, false);
	}

	private void configure(ServerLevel level, boolean enabled) {
		for (int i = 0; i < COUNT; i++) {
			var turret = (TurretBlockEntity) level.getBlockEntity(positions[i]);
			check(turret.applyConfig(turret.beginEdit().session(), config(i, enabled)), "configure " + i);
		}
	}

	private void verifyConfigs(ServerLevel level) {
		for (int i = 0; i < COUNT; i++) {
			check(level.isLoaded(positions[i]) && level.getBlockEntity(positions[i]) instanceof TurretBlockEntity turret
					&& turret.config().equals(config(i, true)), "reload " + positions[i]);
		}
	}

	private static void measure(TestServerContext server, String name) {
		// 原版保留最近 100 个完整的集成服务端 tick。每轮先预热 40 tick。
		ticks(server, 140);
		long[] samples = server.computeOnServer(s -> s.getTickTimesNanos().clone());
		Arrays.sort(samples);
		check(samples.length == 100 && samples[0] > 0, "incomplete tick sample");
		System.out.printf(Locale.ROOT, "P7 METRIC %s n=%d mean=%.3fms p95=%.3fms max=%.3fms over50=%d%n",
				name, samples.length, Arrays.stream(samples).average().orElseThrow() / 1e6, samples[94] / 1e6,
				samples[99] / 1e6, Arrays.stream(samples).filter(t -> t > 50_000_000).count());
	}

	private static void checkBadData(ServerLevel level) {
		var tag = new CompoundTag();
		tag.putInt("version", 3);
		tag.putString("mode", "rocket");
		tag.putInt("destroy_terrain", 2);
		tag.putLong("blast_radius", 4_294_967_301L);
		tag.putDouble("interval_ticks", 12.5);
		check(read(level, tag).equals(TurretConfig.defaults(AttackMode.ROCKET)), "malformed explosive settings");
		tag.putString("mode", "flame");
		tag.putInt("ignite", -1);
		check(read(level, tag).equals(TurretConfig.defaults(AttackMode.FLAME)), "malformed ignition");
		tag.putInt("version", 999);
		check(read(level, tag).equals(TurretConfig.DEFAULT), "unknown version");
		System.out.println("P7 PASS malformed numeric settings, unsafe flags and unknown save version");
	}

	private static TurretConfig read(ServerLevel level, CompoundTag tag) {
		return TurretConfig.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
	}
}
