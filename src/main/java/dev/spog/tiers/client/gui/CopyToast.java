package dev.spog.tiers.client.gui;

import dev.spog.spore.ui.theme.SporeTheme;
import dev.spog.spore.ui.toast.SporeToast;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.config.SpogTiersConfig;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

/**
 * Says that something from the profile reached the clipboard.
 *
 * <p>Copying gives no other sign -- the clipboard is invisible until you
 * paste -- so without this a click that worked and one that missed look the
 * same.
 */
public final class CopyToast {
	/** One copy toast at a time: a second copy replaces the first. */
	private static final Object TOKEN = new Object();
	/** Shorter than the default: it confirms a click rather than tells news. */
	private static final long DISPLAY_MS = 2500L;

	private CopyToast() {
	}

	/**
	 * Shows the toast, unless it is turned off. Safe from any thread: the
	 * image copy finishes on a worker, and toasts are added on the game's.
	 */
	public static void show(String what) {
		SpogTiersConfig config = SpogTiersClient.config();
		if (config != null && !config.copyToast) {
			return;
		}
		MinecraftClient.getInstance().execute(() -> SporeToast.show(new SporeToast(TOKEN,
				Text.literal("Copied to clipboard"), Text.literal(what),
				DISPLAY_MS, SporeTheme.ACCENT)));
	}
}
