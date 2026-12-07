package dev.spog.tiers.util;

import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.client.ModeIcons;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

/**
 * Pads the nametag's rows out to a common width.
 *
 * <p>Each row's backdrop comes from the font and is only as wide as the text it
 * is handed, so three rows of different lengths stack up as a ragged set of
 * boxes. Auto Expand pads the shorter ones until the three read as one plate.
 *
 * <p>All three are padded together, when the render state is filled, so they
 * are measured once and the same way.
 */
public final class RowPadding {
	private RowPadding() {
	}

	/** Whether Auto Expand is on. */
	public static boolean wanted() {
		var config = SpogTiersClient.config();
		return config != null && config.tagLayout != null && config.tagLayout.autoExpand;
	}

	/**
	 * The widest of the three rows as they will be drawn, or zero when the
	 * setting is off.
	 *
	 * @param plateExtra how much wider than its text the plate is drawn, by
	 *     another mod's decoration; see {@link EssentialNameplate}
	 */
	public static int widest(Text plate, Text above, Text below, int plateExtra) {
		if (!wanted()) {
			return 0;
		}
		TextRenderer font = MinecraftClient.getInstance().textRenderer;
		int widest = plate == null ? 0 : font.getWidth(plate) + plateExtra;
		if (above != null) {
			widest = Math.max(widest, font.getWidth(above));
		}
		if (below != null) {
			widest = Math.max(widest, font.getWidth(below));
		}
		return widest;
	}

	/**
	 * One row padded out to {@code width}, centred in it.
	 *
	 * <p>Half the padding either side rather than a run on the end, so the row
	 * stays centred on whatever it was centred on before.
	 */
	public static Text pad(Text row, int width) {
		if (row == null || width <= 0) {
			return row;
		}
		TextRenderer font = MinecraftClient.getInstance().textRenderer;
		int missing = width - font.getWidth(row);
		if (missing <= 0) {
			return row;
		}
		MutableText out = Text.empty();
		// The odd pixel goes left, matching how the editor lays a row out.
		out.append(spaces(missing - missing / 2));
		out.append(row);
		out.append(spaces(missing / 2));
		return out;
	}

	/**
	 * A run of padding as close to {@code pixels} wide as the spaces allow.
	 *
	 * <p>The four, two and one pixel spaces from our own font include, so any
	 * width lands exactly rather than being rounded down.
	 */
	private static Text spaces(int pixels) {
		MutableText out = Text.empty();
		int left = pixels;
		while (left >= 4) {
			out.append(Text.literal(" "));
			left -= 4;
		}
		// Four, two and one, so any remainder lands exactly. With only the
		// four and the two, a one or three pixel remainder was dropped on each
		// side independently -- which is what left the rows short of the plate
		// rather than level with it.
		if (left >= 2) {
			out.append(ModeIcons.narrowSpace());
			left -= 2;
		}
		if (left >= 1) {
			out.append(ModeIcons.hairSpace());
		}
		return out;
	}
}
