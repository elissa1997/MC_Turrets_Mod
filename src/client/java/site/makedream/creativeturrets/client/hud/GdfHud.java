package site.makedream.creativeturrets.client.hud;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import site.makedream.creativeturrets.blockentity.GdfBlockEntity;
import site.makedream.creativeturrets.entity.GdfSeatEntity;

/**
 * 乘坐厄利孔 GDF-007 时的简洁防空光学准星 HUD。
 */
public final class GdfHud {
	private static final int SIGHT_COLOR = 0xD87CF4A8;
	private static final int FIRE_COLOR = 0xF0FFAE52;
	private static final int BG_COLOR = 0x8A10161E;

	private GdfHud() {
	}

	public static boolean isOperating(Minecraft client) {
		return client.player != null && client.player.getVehicle() instanceof GdfSeatEntity;
	}

	public static void render(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || !(client.player.getVehicle() instanceof GdfSeatEntity seat) || client.level == null) {
			return;
		}
		boolean firing = client.level.getBlockEntity(seat.turretPos()) instanceof GdfBlockEntity gdf && gdf.isClientFiring();
		int cx = g.guiWidth() / 2;
		int cy = g.guiHeight() / 2;
		int color = firing ? FIRE_COLOR : SIGHT_COLOR;

		// 中心防空准星与十字刻度。
		g.fill(cx - 1, cy - 1, cx + 1, cy + 1, color);
		g.fill(cx - 18, cy, cx - 7, cy + 1, color);
		g.fill(cx + 8, cy, cx + 19, cy + 1, color);
		g.fill(cx, cy - 18, cx + 1, cy - 7, color);
		g.fill(cx, cy + 8, cx + 1, cy + 19, color);

		// 外框括号环。
		g.fill(cx - 32, cy - 12, cx - 30, cy + 13, color);
		g.fill(cx - 32, cy - 12, cx - 24, cy - 10, color);
		g.fill(cx - 32, cy + 11, cx - 24, cy + 13, color);
		g.fill(cx + 30, cy - 12, cx + 32, cy + 13, color);
		g.fill(cx + 24, cy - 12, cx + 32, cy - 10, color);
		g.fill(cx + 24, cy + 11, cx + 32, cy + 13, color);

		// 实时方位角与高炮仰角读数（MC 俯仰取反显示真实 -5° ~ +85° 仰角）。
		float yaw = Mth.wrapDegrees(client.player.getYRot());
		float heading = (yaw % 360.0F + 360.0F) % 360.0F;
		float elevation = -client.player.getXRot();

		var font = client.font;
		String readout = "GDF-007  35MM  •  1100 RPM  •  HEI-T";
		String angles = String.format("AZ %05.1f°   EL %+05.1f°", heading, elevation);
		int boxW = 216;
		int boxY = cy + 36;
		g.fill(cx - boxW / 2, boxY, cx + boxW / 2, boxY + 26, BG_COLOR);
		g.centeredText(font, readout, cx, boxY + 3, color);
		g.centeredText(font, angles, cx, boxY + 15, 0xFFF2F6FA);

		// 提示条固定在快捷栏上方，避免小窗口高度下与角度读数框拥挤重叠。
		g.centeredText(font, Component.translatable("hud.creativeturrets.gdf007.hint"), cx, g.guiHeight() - 38, 0xD0DCE6F2);
	}
}
