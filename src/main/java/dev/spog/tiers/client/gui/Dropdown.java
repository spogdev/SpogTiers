package dev.spog.tiers.client.gui;

import dev.spog.spore.ui.theme.SporeDraw;
import dev.spog.spore.ui.theme.SporeTheme;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.text.Text;
import dev.spog.tiers.client.GlyphIcons;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A small dropdown drawn in the panel style, with an optional icon per entry.
 *
 * <p>The open list is painted after everything else so it overlaps the rows
 * beneath it, which is why {@link #drawOverlay} is separate from {@link #draw}.
 */
public class Dropdown<T> {
	private static final int ROW_HEIGHT = 16;
	private static final int ICON_SIZE = 12;
	private static final int MAX_VISIBLE = 6;

	private static final int FILL = 0x50161B22;
	private static final int FILL_OPEN = 0xF00E1219;
	private static final int BORDER = 0x70323B47;
	private static final int BORDER_OPEN = 0xA05B6B7D;
	private static final int TEXT = 0xFFE4EAF2;
	private static final int TEXT_HOVER = 0xFFFFFFFF;

	private final List<Entry<T>> entries = new ArrayList<>();
	private final Consumer<T> onPick;

	private int x;
	private int y;
	private int width;
	private boolean open;
	private int scroll;

	public Dropdown(Consumer<T> onPick) {
		this.onPick = onPick;
	}

	/**
	 * Replaces the entries.
	 *
	 * <p>Called every frame from the draw pass, so the scroll offset is only
	 * reset when the contents actually change -- resetting unconditionally
	 * wiped any scrolling before it could render.
	 */
	public void setEntries(List<Entry<T>> values) {
		if (entries.equals(values)) {
			return;
		}
		entries.clear();
		entries.addAll(values);
		scroll = 0;
	}

	public void setBounds(int x, int y, int width) {
		this.x = x;
		this.y = y;
		this.width = width;
	}

	public boolean isOpen() {
		return open;
	}

	public void close() {
		open = false;
	}

	public int height(TextRenderer font) {
		// The extra pixel goes on the bottom: the label and caret are both
		// placed from the top, so the box grows downward without moving them.
		return font.fontHeight + 9;
	}

	/** The closed control: current value plus a caret. */
	public void draw(DrawContext graphics, TextRenderer textRenderer, T current, int mouseX, int mouseY) {
		int boxHeight = height(textRenderer);
		boolean hovered = contains(mouseX, mouseY, x, y, width, boxHeight);

		frame(graphics, x, y, x + width, y + boxHeight,
				open ? FILL_OPEN : FILL, open || hovered ? BORDER_OPEN : BORDER);

		Entry<T> entry = find(current);
		int textX = x + 6;
		if (entry != null && entry.hasIcon()) {
			icon(graphics, textRenderer, entry, textX, y + 3);
			textX += ICON_SIZE + 4;
		}

		String label = entry == null ? "-" : entry.label();
		graphics.drawTextWithShadow(textRenderer,
				Text.literal(trim(textRenderer, label, width - (textX - x) - 16)),
				textX, y + 6, hovered || open ? TEXT_HOVER : TEXT);

		// Caret, pointing the way the list will open. Its rows run downward
		// from caretY, so the middle row rather than the top one is what has
		// to sit on the box's centre line.
		int caretX = x + width - 10;
		int caretY = y + boxHeight / 2 + 2;
		for (int i = 0; i < 3; i++) {
			graphics.fill(caretX - i, caretY + (open ? i : -i),
					caretX + i + 1, caretY + (open ? i : -i) + 1, 0xFF8A93A0);
		}
	}

	/**
	 * The hover text of the row under the pointer, or null.
	 *
	 * <p>Recorded while the list is drawn rather than worked out again: the
	 * rows are laid out there, and measuring them twice would mean keeping two
	 * copies of the same arithmetic in step.
	 */
	private String hoveredTooltip;

	/** The hover text of the row under the pointer, or null for none. */
	public String hoveredTooltip() {
		return hoveredTooltip;
	}

	/** The open list, drawn last so it sits above neighbouring rows. */
	public void drawOverlay(DrawContext graphics, TextRenderer textRenderer, T current, int mouseX, int mouseY) {
		hoveredTooltip = null;
		if (!open || entries.isEmpty()) {
			return;
		}

		int visible = Math.min(MAX_VISIBLE, entries.size());
		int listHeight = visible * ROW_HEIGHT + 4;
		int listTop = listTop(textRenderer, listHeight);

		frame(graphics, x, listTop, x + width, listTop + listHeight, FILL_OPEN, BORDER_OPEN);

		for (int i = 0; i < visible; i++) {
			Entry<T> entry = entries.get(i + scroll);
			int rowY = listTop + 2 + i * ROW_HEIGHT;
			boolean hovered = contains(mouseX, mouseY, x + 1, rowY, width - 2, ROW_HEIGHT);
			boolean selected = entry.value() == current
					|| (entry.value() != null && entry.value().equals(current));

			if (hovered) {
				hoveredTooltip = entry.tooltip();
				graphics.fill(x + 1, rowY, x + width - 1, rowY + ROW_HEIGHT, 0x5022303F);
			} else if (selected) {
				graphics.fill(x + 1, rowY, x + width - 1, rowY + ROW_HEIGHT, 0x3016202B);
			}

			int textX = x + 6;
			if (entry.hasIcon()) {
				icon(graphics, textRenderer, entry, textX, rowY + 2);
				textX += ICON_SIZE + 4;
			}
			graphics.drawTextWithShadow(textRenderer, Text.literal(
							trim(textRenderer, entry.label(), width - (textX - x) - 8)),
					textX, rowY + 4, hovered ? TEXT_HOVER : TEXT);
		}

		// Scrollbar, only when the list is longer than the window.
		if (entries.size() > visible) {
			int trackTop = listTop + 2;
			int trackHeight = visible * ROW_HEIGHT;
			int thumbHeight = Math.max(12, trackHeight * visible / entries.size());
			int thumbY = trackTop + (trackHeight - thumbHeight)
					* scroll / Math.max(1, entries.size() - visible);
			graphics.fill(x + width - 4, trackTop, x + width - 2, trackTop + trackHeight, 0x40202A38);
			graphics.fill(x + width - 4, thumbY, x + width - 2, thumbY + thumbHeight, 0x90727F8F);
		}
	}

	/**
	 * True when the cursor is over the control or, while open, over its list.
	 *
	 * <p>Used to pick the hover cursor, so it must match what {@link #click}
	 * would actually accept.
	 */
	public boolean isHovered(TextRenderer textRenderer, int mouseX, int mouseY) {
		int boxHeight = height(textRenderer);
		if (contains(mouseX, mouseY, x, y, width, boxHeight)) {
			return true;
		}
		return isOverList(textRenderer, mouseX, mouseY);
	}

	/** True when the list is open and the pointer is over it. */
	public boolean isOverList(TextRenderer textRenderer, int mouseX, int mouseY) {
		if (!open || entries.isEmpty()) {
			return false;
		}
		int visible = Math.min(MAX_VISIBLE, entries.size());
		int listTop = listTop(textRenderer, visible * ROW_HEIGHT + 4);
		return contains(mouseX, mouseY, x, listTop, width, visible * ROW_HEIGHT + 4);
	}

	/** @return true when the click was consumed */
	public boolean click(TextRenderer textRenderer, double mouseX, double mouseY) {
		int boxHeight = height(textRenderer);
		if (contains((int) mouseX, (int) mouseY, x, y, width, boxHeight)) {
			open = !open;
			return true;
		}

		if (!open) {
			return false;
		}

		int visible = Math.min(MAX_VISIBLE, entries.size());
		int listTop = listTop(textRenderer, visible * ROW_HEIGHT + 4);
		for (int i = 0; i < visible; i++) {
			int rowY = listTop + 2 + i * ROW_HEIGHT;
			if (contains((int) mouseX, (int) mouseY, x + 1, rowY, width - 2, ROW_HEIGHT)) {
				onPick.accept(entries.get(i + scroll).value());
				open = false;
				return true;
			}
		}

		// Clicking away closes without picking.
		open = false;
		return true;
	}

	/**
	 * Scrolls the open list.
	 *
	 * <p>An open dropdown takes the wheel wherever the cursor is: requiring the
	 * cursor to be inside the list made scrolling feel broken, because the page
	 * moved underneath instead.
	 */
	public boolean scroll(double amount) {
		if (!open || entries.size() <= MAX_VISIBLE) {
			return false;
		}
		int max = Math.max(0, entries.size() - MAX_VISIBLE);
		scroll = Math.clamp(scroll - (int) Math.signum(amount), 0, max);
		return true;
	}

	/**
	 * Where the open list starts: below the control, unless that runs it off
	 * the bottom of the window and there is more room above, in which case
	 * it opens upward instead.
	 */
	private int listTop(TextRenderer textRenderer, int listHeight) {
		int below = y + height(textRenderer) + 2;
		int above = y - 2 - listHeight;
		int screenHeight = MinecraftClient.getInstance().getWindow().getScaledHeight();
		return below + listHeight > screenHeight && y > screenHeight - (y + height(textRenderer))
				? above : below;
	}

	private Entry<T> find(T value) {
		for (Entry<T> entry : entries) {
			// null is a real choice here ("Best tier"), so match it explicitly
			// rather than falling through to the placeholder.
			if (entry.value() == null ? value == null : entry.value().equals(value)) {
				return entry;
			}
		}
		return null;
	}

	private static String trim(TextRenderer textRenderer, String text, int max) {
		String out = text;
		while (textRenderer.getWidth(out) > max && out.length() > 1) {
			out = out.substring(0, out.length() - 1);
		}
		return out;
	}

	/**
	 * Whether a point is inside a box, its right and bottom edges excluded.
	 *
	 * <p>Exclusive at the far edges because the list's rows are laid end to
	 * end: one ends exactly where the next begins, so an inclusive test
	 * matched both on the pixel they share and lit two rows at once. The
	 * fills are drawn on the same half-open convention, so this is what makes
	 * the highlight agree with the box that was drawn -- and with the row a
	 * click lands on, which uses this same test.
	 */
	private static boolean contains(int mouseX, int mouseY, int left, int top, int w, int h) {
		return mouseX >= left && mouseX < left + w && mouseY >= top && mouseY < top + h;
	}

	private static void frame(DrawContext graphics, int left, int top, int right,
			int bottom, int fill, int border) {
		// The library's control corner, so this dropdown matches the ones
		// SporeUI draws. Both callers are control-height boxes -- the closed
		// box and the list under it -- so one radius covers them.
		SporeDraw.roundedPanel(graphics, left, top, right, bottom,
				SporeTheme.CONTROL_RADIUS, fill, border);
	}

	/** An entry's icon: its glyph when it has one, otherwise its texture. */
	private static void icon(DrawContext graphics, TextRenderer font, Entry<?> entry, int x, int y) {
		if (entry.glyph() != null) {
			GlyphIcons.draw(graphics, font, entry.glyph(), x, y, ICON_SIZE);
		} else {
			graphics.drawTexture(RenderPipelines.GUI_TEXTURED, entry.icon(), x, y,
					0.0f, 0.0f, ICON_SIZE, ICON_SIZE, 64, 64, 64, 64);
		}
	}

	/**
	 * One row: a value, its label, an optional 64x64 icon and optional hover
	 * text. A glyph, when given, is drawn in place of the icon.
	 *
	 * <p>The three-argument form is the common case, for a list whose labels
	 * speak for themselves.
	 */
	public record Entry<T>(T value, String label, Identifier icon, String tooltip,
			Text glyph) {
		public Entry(T value, String label, Identifier icon) {
			this(value, label, icon, null, null);
		}

		public Entry(T value, String label, Identifier icon, String tooltip) {
			this(value, label, icon, tooltip, null);
		}

		boolean hasIcon() {
			return icon != null || glyph != null;
		}
	}
}
