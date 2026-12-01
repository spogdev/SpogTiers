package dev.spog.tiers.util;

import dev.spog.tiers.client.TierPeek;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Carries the extra tag rows from where they are resolved to where they are
 * drawn.
 *
 * <p>This version's {@code EntityRenderState} has no field for a second label
 * line -- 26.x added one -- so the value is parked here between the two
 * mixins rather than folded into the name, where it would share the name's
 * single background.
 *
 * <p>Weakly keyed, so a render state that goes away takes its entry with it.
 * Render states are pooled and reused, so entries are overwritten rather than
 * accumulating.
 */
public final class AboveLabel {
	private static final Map<EntityRenderState, Text> ABOVE = new WeakHashMap<>();
	private static final Map<EntityRenderState, Text> BELOW = new WeakHashMap<>();
	/** Tier Peek's rows for a player, top first, drawn as a card of their own. */
	private static final Map<EntityRenderState, List<TierPeek.WorldRow>> PEEK = new WeakHashMap<>();

	private AboveLabel() {
	}

	public static void set(EntityRenderState state, Text label) {
		put(ABOVE, state, label);
	}

	public static Text get(EntityRenderState state) {
		return ABOVE.get(state);
	}

	/** The row drawn under the name, which the tag editor can also fill. */
	public static void setBelow(EntityRenderState state, Text label) {
		put(BELOW, state, label);
	}

	public static Text getBelow(EntityRenderState state) {
		return BELOW.get(state);
	}

	public static void setPeek(EntityRenderState state, List<TierPeek.WorldRow> rows) {
		if (rows == null) {
			PEEK.remove(state);
		} else {
			PEEK.put(state, rows);
		}
	}

	public static List<TierPeek.WorldRow> getPeek(EntityRenderState state) {
		return PEEK.get(state);
	}

	private static void put(Map<EntityRenderState, Text> into,
			EntityRenderState state, Text label) {
		if (label == null) {
			into.remove(state);
		} else {
			into.put(state, label);
		}
	}
}
