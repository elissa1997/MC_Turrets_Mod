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
import site.makedream.creativeturrets.network.TurretConfigPayload;
import site.makedream.creativeturrets.registry.ModBlocks;
import site.makedream.creativeturrets.turret.config.AttackMode;
import site.makedream.creativeturrets.turret.config.TurretConfig;

import java.util.EnumMap;

public final class TurretConfigScreen extends Screen {
	private static final int WIDTH = 288;
	private static final int HEIGHT = 230;
	private static final int TEXT = 0xFFF4F6FA;
	private static final int MUTED = 0xFFB3BFCE;
	private static final int COPPER = 0xFFFFB77C;
	private static final int ERROR = 0xFFFF8880;

	private final TurretConfigPayload opened;
	private final ItemStack icon = new ItemStack(ModBlocks.TURRET);
	private final EnumMap<AttackMode, Draft> drafts = new EnumMap<>(AttackMode.class);
	private AttackMode mode;
	private Draft active;
	private boolean enabled;
	private boolean redstoneConnected;
	private boolean redstonePowered;
	private int left, top;
	private Button statusBtn, save;
	private Component hint;

	public TurretConfigScreen(TurretConfigPayload opened) {
		super(label("title"));
		this.opened = opened;
		var config = opened.config();
		enabled = config.enabled();
		redstoneConnected = opened.redstoneConnected();
		redstonePowered = opened.redstonePowered();
		mode = AttackMode.find(config.mode());
		active = new Draft(mode, config);
		drafts.put(mode, active);
	}

	public void updateRedstone(BlockPos pos, boolean connected, boolean powered) {
		if (!opened.pos().equals(pos)) {
			return;
		}
		redstoneConnected = connected;
		redstonePowered = powered;
		if (statusBtn != null) {
			statusBtn.setMessage(status());
			statusBtn.active = !redstoneConnected;
		}
	}

	private final class Draft {
		final NumberRow range, damage, interval, radius;
		boolean special;

		Draft(AttackMode type, TurretConfig config) {
			range = new NumberRow("range", type.range, config.range());
			damage = new NumberRow("damage", type.damage, config.damage());
			interval = new NumberRow("interval", type.interval, config.interval());
			radius = new NumberRow("radius", TurretConfig.BLAST_RADIUS, config.blastRadius());
			special = type.explosive() ? config.destroyTerrain() : config.ignite();
		}
	}

	private static Component label(String key, Object... args) {
		return Component.translatable("screen.creativeturrets." + key, args);
	}

	@Override
	protected void init() {
		left = (width - WIDTH) / 2;
		top = (height - HEIGHT) / 2;
		statusBtn = button(196, 11, 80, status(), b -> {
			if (!redstoneConnected) {
				enabled = !enabled;
				b.setMessage(status());
			}
		});
		statusBtn.active = !redstoneConnected;
		button(12, 40, 136, label(mode.id).copy().withColor(0xFFCC96), b -> {
			mode = mode.next();
			active = drafts.computeIfAbsent(mode, type -> new Draft(type, TurretConfig.defaults(type)));
			rebuildWidgets();
		});
		if (mode.explosive() || mode == AttackMode.FLAME) {
			button(154, 40, 122, optionLabel(), b -> {
				active.special = !active.special;
				b.setMessage(optionLabel());
			});
		}
		active.range.init(67);
		active.damage.init(94);
		active.interval.init(121);
		if (mode.explosive()) {
			active.radius.init(148);
		}
		int footer = HEIGHT - 32;
		button(12, footer, 92, label("reset"), b -> {
			enabled = TurretConfig.DEFAULT.enabled();
			active = new Draft(mode, TurretConfig.defaults(mode));
			drafts.put(mode, active);
			rebuildWidgets();
		});
		button(118, footer, 76, CommonComponents.GUI_CANCEL, b -> onClose());
		save = button(198, footer, 78, label("save"), b -> submit());
		validate();
	}

	private Component optionLabel() {
		String prefix = mode.explosive() ? "terrain_" : "ignite_";
		return label(prefix + (active.special ? "on" : "off")).copy().withColor(active.special ? 0xFF9887 : 0xC6F1D7);
	}

	private Button button(int x, int y, int width, Component text, Button.OnPress action) {
		return addRenderableWidget(Button.builder(text, action).bounds(left + x, top + y, width, 20).build());
	}

	private Component status() {
		if (redstoneConnected) {
			return label(redstonePowered ? "redstone_enabled" : "redstone_disabled")
					.copy().withColor(redstonePowered ? 0xFFA264 : 0xB8C4D4);
		}
		return label(enabled ? "enabled" : "disabled").copy().withColor(enabled ? 0xA2FFAC : 0xFFC4B8);
	}

	private TurretConfig draft() {
		return new TurretConfig(enabled, mode.id, active.range.value, active.damage.value, active.interval.value,
				mode.explosive() ? active.radius.value : TurretConfig.BLAST_RADIUS.initial(),
				mode.explosive() && active.special, mode == AttackMode.FLAME && active.special);
	}

	private void validate() {
		save.active = draft().isValid();
		hint = save.active ? label("timing", Float.toString(active.interval.value / 20.0F))
				: label("invalid");
	}

	private void submit() {
		var config = draft();
		if (config.isValid()) {
			ClientPlayNetworking.send(new TurretConfigPayload(opened.pos(), opened.session(), config,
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
		g.fill(left + 1, top + 1, left + WIDTH - 1, top + 3, COPPER);
		g.item(icon, left + 12, top + 13);
		g.text(font, title, left + 34, top + 10, TEXT);
		g.text(font, opened.pos().toShortString(), left + 34, top + 24, MUTED);
		if (mode.explosive()) {
			active.radius.render(g);
		} else {
			boolean fire = mode == AttackMode.FLAME && active.special;
			if (mode != AttackMode.FLAME) {
				g.centeredText(font, label("terrain_safe"), left + 215, top + 46, MUTED);
			}
			g.centeredText(font, label(fire ? "fire_warning" : mode.id + "_hint"), left + WIDTH / 2, top + 154, fire ? ERROR : COPPER);
		}
		active.range.render(g);
		active.damage.render(g);
		active.interval.render(g);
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
			text = Integer.toString(value);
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
