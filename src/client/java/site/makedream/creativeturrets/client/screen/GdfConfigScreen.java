package site.makedream.creativeturrets.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import site.makedream.creativeturrets.network.GdfConfigPayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.config.GdfConfig;
import site.makedream.creativeturrets.turret.config.TurretConfig;

public final class GdfConfigScreen extends Screen {
	private static final int WIDTH = 288;
	private static final int HEIGHT = 214;
	private static final int TEXT = 0xFFF4F6FA;
	private static final int MUTED = 0xFFB3BFCE;
	private static final int ACCENT = 0xFF7CF4A8;
	private static final int ERROR = 0xFFFF8880;

	private final GdfConfigPayload opened;
	private final ItemStack icon = new ItemStack(ModBlocks.GDF007);
	private NumberRow range, damage, radius;
	private boolean destroyTerrain;
	private boolean friendlyFire;
	private boolean autoFire;
	private boolean redstoneConnected;
	private boolean redstonePowered;
	private int left, top;
	private Button autoBtn, terrainBtn, friendlyBtn, save;
	private Component hint;

	public GdfConfigScreen(GdfConfigPayload opened) {
		super(label("gdf_title"));
		this.opened = opened;
		var config = opened.config();
		range = new NumberRow("range", GdfConfig.RANGE, config.range());
		damage = new NumberRow("damage", GdfConfig.DAMAGE, config.damage());
		radius = new NumberRow("gdf_radius", GdfConfig.BLAST_RADIUS, config.blastRadius());
		destroyTerrain = config.destroyTerrain();
		friendlyFire = config.friendlyFire();
		autoFire = config.autoFire();
		redstoneConnected = opened.redstoneConnected();
		redstonePowered = opened.redstonePowered();
	}

	public void updateRedstone(BlockPos pos, boolean connected, boolean powered) {
		if (!opened.pos().equals(pos)) {
			return;
		}
		redstoneConnected = connected;
		redstonePowered = powered;
		if (autoBtn != null) {
			autoBtn.setMessage(autoFireLabel());
			autoBtn.active = !redstoneConnected;
		}
	}

	private static Component label(String key, Object... args) {
		return Component.translatable("screen.creativeturrets." + key, args);
	}

	@Override
	protected void init() {
		left = (width - WIDTH) / 2;
		top = (height - HEIGHT) / 2;

		autoBtn = button(168, 11, 108, autoFireLabel(), b -> {
			if (!redstoneConnected) {
				autoFire = !autoFire;
				b.setMessage(autoFireLabel());
			}
		});
		autoBtn.active = !redstoneConnected;
		terrainBtn = button(12, 40, 128, toggleLabel("terrain_", destroyTerrain), b -> {
			destroyTerrain = !destroyTerrain;
			b.setMessage(toggleLabel("terrain_", destroyTerrain));
			validate();
		});
		friendlyBtn = button(148, 40, 128, toggleLabel("friendly_", friendlyFire), b -> {
			friendlyFire = !friendlyFire;
			b.setMessage(toggleLabel("friendly_", friendlyFire));
		});

		range.init(68);
		damage.init(96);
		radius.init(124);

		int footer = HEIGHT - 32;
		button(12, footer, 92, label("reset"), b -> {
			range = new NumberRow("range", GdfConfig.RANGE, GdfConfig.DEFAULT.range());
			damage = new NumberRow("damage", GdfConfig.DAMAGE, GdfConfig.DEFAULT.damage());
			radius = new NumberRow("gdf_radius", GdfConfig.BLAST_RADIUS, GdfConfig.DEFAULT.blastRadius());
			destroyTerrain = false;
			friendlyFire = false;
			autoFire = false;
			rebuildWidgets();
		});
		button(118, footer, 76, CommonComponents.GUI_CANCEL, b -> onClose());
		save = button(198, footer, 78, label("save"), b -> submit());
		validate();
	}

	private Component autoFireLabel() {
		if (redstoneConnected) {
			return label(redstonePowered ? "auto_fire_redstone_on" : "auto_fire_redstone_off")
					.copy().withColor(redstonePowered ? 0xFFA264 : 0xB8C4D4);
		}
		return toggleLabel("auto_fire_", autoFire);
	}

	private Component toggleLabel(String prefix, boolean on) {
		return label(prefix + (on ? "on" : "off")).copy().withColor(on ? 0xFF9887 : 0xC6F1D7);
	}

	private Button button(int x, int y, int w, Component text, Button.OnPress action) {
		return addRenderableWidget(Button.builder(text, action).bounds(left + x, top + y, w, 20).build());
	}

	private GdfConfig draft() {
		return new GdfConfig(range.value, damage.value, radius.value, radius.value > 0 && destroyTerrain, friendlyFire, autoFire);
	}

	private void validate() {
		if (terrainBtn != null) {
			terrainBtn.active = radius.value > 0;
			if (radius.value == 0 && destroyTerrain) {
				destroyTerrain = false;
				terrainBtn.setMessage(toggleLabel("terrain_", false));
			}
		}
		var cfg = draft();
		save.active = cfg.isValid();
		hint = save.active ? label("gdf_hint") : label("invalid");
	}

	private void submit() {
		var cfg = draft();
		if (cfg.isValid()) {
			ClientPlayNetworking.send(new GdfConfigPayload(opened.pos(), opened.session(), cfg,
					redstoneConnected, redstonePowered));
			onClose();
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		int bottom = top + HEIGHT;
		g.fill(left, top, left + WIDTH, bottom, 0xFC202630);
		g.outline(left, top, WIDTH, HEIGHT, 0xFF677487);
		g.fill(left + 1, top + 1, left + WIDTH - 1, top + 3, ACCENT);
		g.item(icon, left + 12, top + 13);
		g.text(font, title, left + 34, top + 10, TEXT);
		g.text(font, opened.pos().toShortString(), left + 34, top + 24, MUTED);

		range.render(g);
		damage.render(g);
		radius.render(g);

		g.centeredText(font, hint, left + WIDTH / 2, bottom - 54, save.active ? MUTED : ERROR);
		g.fill(left + 12, bottom - 40, left + WIDTH - 12, bottom - 39, 0xFF424C59);
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	}

	private final class NumberRow {
		private final String key;
		private final TurretConfig.Setting setting;
		private String text;
		private int value;
		private int y;
		private EditBox input;
		private Button minus, plus;

		NumberRow(String key, TurretConfig.Setting setting, int value) {
			this.key = key;
			this.setting = setting;
			this.text = Integer.toString(value);
		}

		void init(int y) {
			this.y = y;
			minus = button(154, y, 22, label("minus"), b -> step(-1));
			input = addRenderableWidget(new EditBox(font, left + 180, top + y, 70, 20, label(key)));
			input.setCentered(true);
			input.setMaxLength(8);
			input.setValue(text);
			plus = button(254, y, 22, label("plus"), b -> step(1));
			input.setResponder(ignored -> {
				text = input.getValue();
				refresh();
				validate();
			});
			refresh();
		}

		void refresh() {
			value = !text.isEmpty() && text.chars().allMatch(c -> c >= '0' && c <= '9') ? Integer.parseInt(text) : -1;
			input.setTextColor(setting.contains(value) ? TEXT : ERROR);
			minus.active = value > setting.min();
			plus.active = value < setting.max();
		}

		void step(int delta) {
			input.setValue(Integer.toString(Math.clamp(value + delta, setting.min(), setting.max())));
		}

		void render(GuiGraphicsExtractor g) {
			g.text(font, label(key), left + 12, top + y, TEXT);
			g.text(font, label(key + "_limits", setting.min(), setting.max()), left + 12, top + y + 12,
					setting.contains(value) ? MUTED : ERROR);
		}
	}
}
