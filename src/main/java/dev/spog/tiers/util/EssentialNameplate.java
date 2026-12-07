package dev.spog.tiers.util;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;

/**
 * How much wider Essential makes a player's name plate than its text.
 *
 * <p>Essential pads every backdrop with strips of its own, after we measure
 * the plate. For a player showing its nameplate icon it also moves the plate
 * right by {@code IconCosmeticRenderer.getNameplateXOffset} and draws the
 * icon in a strip twice that wide on its left. Auto Expand, padding every row
 * to the plate's text, left the plate wider than the rows by the icon's
 * strip, and a pixel short of them on the left without it.
 *
 * <p>Essential is not a dependency, so this is reflective and quiet: when the
 * class or method is missing, or the call fails, the answer is zero and the
 * rows are padded as if Essential were not there.
 */
public final class EssentialNameplate {
	private static final String RENDERER = "gg.essential.cosmetics.IconCosmeticRenderer";

	/** Resolved once; null once resolving has failed. */
	private static Object instance;
	private static Method offset;
	private static boolean resolved;

	private EssentialNameplate() {
	}

	/** Whether Essential is installed, and so drawing its strips at all. */
	public static boolean installed() {
		return FabricLoader.getInstance().isModLoaded("essential-container");
	}

	/**
	 * How much wider than a row of the same text the plate is drawn, in font
	 * pixels, for this entity. Negative when it is narrower.
	 *
	 * <p>Measured off screenshots rather than derived: Essential pads the
	 * plate and the extra rows by different paths, and the plate finishes one
	 * pixel short of a row on the left, level on the right. Its icon then
	 * widens the plate by the offset on each side.
	 */
	public static int plateExtra(Entity entity) {
		if (!installed()) {
			return 0;
		}
		return Math.round(offset(entity) * 2.0f) - 1;
	}

	/**
	 * How far right the extra rows move to sit level with the plate: half of
	 * the pixel the plate is short on the left, so that a row one pixel
	 * narrower than the plate's text lines up with it on both sides.
	 */
	public static float rowShift() {
		return installed() ? 0.5f : 0.0f;
	}

	/** Essential's own plate offset for the entity, zero without its icon. */
	private static float offset(Entity entity) {
		if (!resolve()) {
			return 0.0f;
		}
		try {
			return (float) offset.invoke(instance, entity);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// A change on their side: stop asking rather than fail every frame.
			offset = null;
			return 0.0f;
		}
	}

	private static boolean resolve() {
		if (!resolved) {
			resolved = true;
			if (installed()) {
				try {
					Class<?> renderer = Class.forName(RENDERER);
					instance = renderer.getField("INSTANCE").get(null);
					offset = renderer.getMethod("getNameplateXOffset", Entity.class);
				} catch (ReflectiveOperationException | LinkageError e) {
					offset = null;
				}
			}
		}
		return offset != null;
	}
}
