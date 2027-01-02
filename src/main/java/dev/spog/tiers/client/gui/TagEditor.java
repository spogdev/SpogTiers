package dev.spog.tiers.client.gui;

import dev.spog.spore.ui.screen.Glide;
import dev.spog.spore.ui.theme.SporeDraw;
import dev.spog.spore.ui.theme.SporeTheme;

import dev.spog.tiers.SpogTiers;
import dev.spog.tiers.client.GlyphIcons;
import dev.spog.tiers.client.ModeIcons;
import dev.spog.tiers.SpogTiersClient;
import dev.spog.tiers.client.ClientCommands;
import dev.spog.tiers.config.LayoutCode;
import dev.spog.tiers.config.SpogTiersConfig;
import dev.spog.tiers.config.TagLayout;
import dev.spog.tiers.data.Gamemode;
import dev.spog.tiers.data.Regions;
import dev.spog.tiers.data.Tier;
import dev.spog.tiers.data.TierList;
import dev.spog.tiers.util.TagRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The nametag tab: a live tag in the middle, settings either side.
 *
 * <p>Replaces three fixed rows of dropdowns with the tag itself. Everything
 * drawn in the centre is an element that can be clicked or dragged, and the
 * right panel then shows what that element can do -- so what a setting affects
 * is never in doubt, because the thing it affects is what was clicked.
 *
 * <p>Edits are made against a copy taken when the tab is opened. Save commits
 * it, Cancel throws it away, and Reset returns to the shipped layout without
 * committing anything -- so an editing session can always be abandoned whole.
 */
public final class TagEditor {
	/** How many steps back Undo can go. */
	private static final int HISTORY = 32;

	/**
	 * Where preview name lookups run.
	 *
	 * <p>One thread, and a daemon: the lookups are occasional and a queue of
	 * them is fine, but none should keep the game from closing.
	 */
	private static final java.util.concurrent.Executor LOOKUP =
			java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
				Thread thread = new Thread(runnable, "SpogTiers preview lookup");
				thread.setDaemon(true);
				return thread;
			});

	/**
	 * How tall a coloured button is.
	 *
	 * <p>Exactly as tall as the plus beside them, which is a square of the
	 * same row's height. A pixel short of it left their bottom edges visibly
	 * out of line along the row; the top edge is shared, so the difference
	 * showed up entirely at the bottom.
	 *
	 * <p>Shared with the code box so the two cannot drift apart: they sit on
	 * the same line, where any difference in height reads as one of them
	 * being wrong.
	 */
	private static final int BUTTON_HEIGHT = 18;

	/**
	 * The gap between the card's border and the text inside it.
	 *
	 * <p>Without it the first character sat on the border, which no other
	 * field on this screen does.
	 */
	private static final int CODE_INSET = 4;

	private static final int PANEL_FILL = 0x50161B22;
	private static final int PANEL_BORDER = 0x70323B47;
	private static final int LABEL_COLOR = 0xFFB9C4D0;
	private static final int MUTED_COLOR = 0xFF6C7683;
	private static final int TEXT_COLOR = 0xFFD7DEE6;
	private static final int ACCENT = 0xFF6FC3E8;

	/** A switch reads as on or off by colour, not by position alone. */
	private static final int ON_FILL = 0xFF4CAF50;
	private static final int OFF_FILL = 0xFFC1443C;

	/**
	 * The colour a message that worked is written in.
	 *
	 * <p>The green a switch's text uses when it is on, so "it worked" reads
	 * the same here as it does everywhere else on this screen.
	 */
	private static final int GOOD_FILL = 0xFFA8E39B;


	/**
	 * A button's three shades, matching the general tab's ON and OFF.
	 *
	 * @param fill the panel behind the text
	 * @param hovered the same, lifted, while the pointer is on it
	 * @param border the edge, at mid brightness
	 * @param text the label, a light tint of the same hue
	 */
	private record Tint(int fill, int hovered, int border, int text) {
	}

	/**
	 * The panel a tooltip takes for a coloured button.
	 *
	 * <p>Drawn in the button's own hue, so the explanation is visibly tied to
	 * the control it came from rather than being one anonymous grey box.
	 */
	private record Explained(String text, Tint tint) {
	}

	// The hovered fill is a long way above the resting one on purpose: at the
	// general tab's own step the lift was barely visible on these small
	// buttons, so hovering did not read as anything happening.

	/** Green: commits, and adds. The general tab's own ON colours. */
	private static final Tint GREEN =
			new Tint(0x5023351F, 0xE04C8F3F, 0xA05F9A56, 0xFFA8E39B);

	/** Red: discards, and deletes. Its OFF colours. */
	private static final Tint RED =
			new Tint(0x50241A1D, 0xE0A6453D, 0xA0955A5A, 0xFFE0A0A0);

	/** Blue: steps back, which neither commits nor discards the session. */
	private static final Tint BLUE =
			new Tint(0x501B2A38, 0xE03E6E96, 0xA04E7EA8, 0xFF9CC9E8);

	/** Amber: starts over, which is neither of the two. */
	private static final Tint AMBER =
			new Tint(0x50332813, 0xE0B07B31, 0xA0A8813E, 0xFFE8C88A);

	private static final int ROW_HEIGHT = 22;
	private static final int PADDING = 10;

	/**
	 * How tall a row of the preview is.
	 *
	 * <p>Tighter than a control row: these are three lines of one tag, and
	 * spacing them like separate settings made the tag read as three unrelated
	 * things rather than one stacked over another.
	 */
	private static final int PREVIEW_ROW = 15;

	/**
	 * How wide the side panels are when there is room; the centre takes what
	 * is left.
	 */
	private static final int SIDE_WIDTH = 256;

	/**
	 * The narrowest the preview is squeezed to. Past this the side panels give
	 * up width instead, since the tag being arranged is what the tab is for.
	 * Just wide enough for the creator, the plus and the three buttons after
	 * it on one row; any less and those buttons drop to a row of their own.
	 */
	private static final int CENTRE_MIN = 262;

	/**
	 * The narrowest a side panel gets before both fold away into tabs. Below
	 * this a label has room for a letter or two and the switch, which reads
	 * as broken rather than as cut short.
	 */
	private static final int SIDE_MIN = 114;

	/** Hole PvP's icon on a nametag, as a texture for the list dropdown. */
	private static final net.minecraft.resources.Identifier HOLE_PICKAXE =
			net.minecraft.resources.Identifier.withDefaultNamespace(
					"textures/item/netherite_pickaxe.png");

	/** How wide a folded panel's tab is. */
	private static final int TAB_WIDTH = 14;

	/** A folded panel's flyout: an opaque fill, so the preview does not show through. */
	private static final int FLYOUT_FILL = 0xFF121820;

	/** Which folded panel is out, when the panels are folded. */
	private enum Flyout {
		NONE, LEFT, RIGHT
	}

	/** Whether the side panels are folded into tabs, as of the last frame. */
	private boolean folded;
	/** The panel out over the preview, and the span it covers. */
	private Flyout flyout = Flyout.NONE;
	private int flyoutLeft;
	private int flyoutRight;
	/**
	 * Where the out panel's controls start in {@link #buttons}. They are
	 * drawn after the preview, over it, so a click inside the panel is
	 * matched against these alone rather than against the preview's controls
	 * underneath.
	 */
	private int flyoutButtons;

	/** The bar at the bottom of the right panel that delete is pinned to. */
	private static final int FOOTER_HEIGHT = 26;

	/** How far the pointer must travel before a click becomes a drag. */
	private static final int DRAG_SLOP = 3;

	/** The layout being edited, and the one to fall back to on cancel. */
	private TagLayout working;
	private TagLayout original;

	/**
	 * Every state the layout has been in this session, newest last.
	 *
	 * <p>Whole copies rather than a list of reversible actions: a layout is
	 * small, and a copy cannot disagree with what it is undoing the way a
	 * hand-written inverse can.
	 */
	private final Deque<TagLayout> history = new ArrayDeque<>();

	/** Who the preview is drawn for, and the box that name is typed into. */
	private UUID previewPlayer;
	private String previewName = "";
	private EditBox nameField;

	/** The box a shared code is pasted into. */
	private EditBox codeField;

	/** Where that box was drawn, for hit-testing and the text cursor. */
	private Button codeBox;

	/** Which element the right panel is showing, or null for none. */
	private TagLayout.Element selected;

	/** Set when a save is refused, and cleared by the next change. */
	private String complaint;

	/**
	 * Whether {@link #complaint} is good news rather than a refusal.
	 *
	 * <p>The same line carries both -- "Code copied!" and "That is not a
	 * layout code" appear in the same place -- so the colour is what tells
	 * them apart. Red for a refusal is the older meaning and stays the
	 * default; anything that worked has to say so.
	 */
	private boolean complaintGood;

	/** What to explain under the pointer this frame, or null. */
	private String hover;

	/** Hover text for an open dropdown row, painted after the list itself. */
	private String optionHover;

	/** The open dropdown row's hover text, or null. */
	public String optionHoverText() {
		return optionHover;
	}

	/** The same, for a coloured button, so its panel can match it. */
	private Explained hoverButton;

	private final Font font;

	/** Where each element was last drawn, for hit testing and dropping. */
	private final List<Hit> hits = new ArrayList<>();

	/** Where each button was last drawn, likewise. */
	private final List<Button> buttons = new ArrayList<>();

	/** Where each row was last drawn, so a drag can change rows. */
	private final List<RowBand> bands = new ArrayList<>();

	private final Dropdown<TagLayout.Kind> creator;
	/** The list a tier element reads; null is Best. */
	private final Dropdown<Choice> tierList;
	private final Dropdown<Gamemode> tierMode;
	private final Dropdown<SpogTiersConfig.IconStyle> iconStyle;
	private final Dropdown<SpogTiersConfig.TextShadow> textShadow;

	/** What to create next, and how far the right panel is scrolled. */
	private TagLayout.Kind creating = TagLayout.Kind.TIER;
	private int scroll;
	private int scrollMax;
	/** Where the right panel is drawn on its way to {@link #scroll}; the others likewise. */
	private final Glide scrollGlide = new Glide();

	/**
	 * The same, for the settings panel on the left.
	 *
	 * <p>Kept apart from the right panel's offset so each side stays where it
	 * was put: the two hold unrelated content, and scrolling one to reach a
	 * toggle should not move the other out from under the pointer.
	 */
	private int leftScroll;
	private int leftScrollMax;
	private final Glide leftScrollGlide = new Glide();

	/**
	 * The same, for the preview in the middle, which scrolls once a short
	 * window leaves its rows no room above the sharing row.
	 */
	private int centreScroll;
	private int centreScrollMax;
	private final Glide centreScrollGlide = new Glide();
	private int centreLeft;
	private int centreRight;

	/**
	 * Where each side panel was last drawn, so a scroll can be sent to
	 * whichever one the pointer is over.
	 */
	private int leftPaneLeft;
	private int leftPaneRight;
	private int paneTop;
	private int paneBottom;
	private int rightPaneLeft;
	private int rightPaneRight;

	/** The element under the pointer while dragging, and where it started. */
	private TagLayout.Element dragging;
	private int dragFromX;
	private int dragFromY;
	private boolean dragMoved;

	private final Runnable onChange;

	private record Hit(TagLayout.Element element, int left, int top, int right, int bottom) {
	}

	/**
	 * A control's hit box.
	 *
	 * <p>{@code clipped} says whether it lives inside the scrolling panels. Most
	 * do, and a press on one that has scrolled out of view has to be ignored.
	 * The footer's own controls do not: they are drawn below the panels and
	 * never scroll, so testing them against the panel bounds only ever threw
	 * the press away.
	 */
	private record Button(String id, int left, int top, int right, int bottom,
			boolean clipped) {
	}

	private record RowBand(TagLayout.Row row, int top, int bottom) {
	}

	/**
	 * What the list dropdown offers.
	 *
	 * <p>Its own type because null already means Best, and Hole PvP needs a
	 * value of its own: it is not a list here but one mode of SubTiers, which
	 * the dropdown still shows as a list since that is how it reads.
	 */
	private record Choice(TierList list, boolean hole) {
		static final Choice BEST = new Choice(null, false);
		static final Choice HOLE = new Choice(null, true);

		static Choice of(TierList list) {
			return new Choice(list, false);
		}
	}

	/** The choice an element currently represents. */
	private static Choice current(TagLayout.Element element) {
		return element.holePvp() ? Choice.HOLE : Choice.of(element.list());
	}

	public TagEditor(Font font, Runnable onChange) {
		this.font = font;
		this.onChange = onChange;
		// The dropdowns themselves are silent: ConfigScreen sounds every
		// dropdown click it routes, so sounding a pick here as well played
		// the click twice.
		this.creator = new Dropdown<>(value -> {
			creating = value;
		});
		this.tierList = new Dropdown<>(value -> {
			if (selected != null) {
				if (value.hole()) {
					selected.holePvp(true);
					changed();
					return;
				}
				selected.holePvp(false);
				selected.list(value.list());
				// A mode the new list does not rank would resolve to nothing,
				// so it falls back to that list's best rather than being kept
				// as a setting that cannot work.
				if (selected.gamemode != null
						&& !modesFor(value.list()).contains(selected.gamemode)) {
					selected.gamemode = null;
				}
				changed();
			}
		});
		this.iconStyle = new Dropdown<>(value -> {
			SpogTiersConfig config = SpogTiersClient.config();
			config.iconStyle = value;
			config.save();
		});
		this.textShadow = new Dropdown<>(value -> {
			SpogTiersConfig config = SpogTiersClient.config();
			config.textShadow = value;
			config.save();
		});
		this.tierMode = new Dropdown<>(value -> {
			if (selected != null) {
				selected.gamemode = value;
				changed();
			}
		});
	}

	/** Takes a fresh working copy. Call when the tab is opened. */
	public void open() {
		SpogTiersConfig config = SpogTiersClient.config();
		original = config.tagLayout.copy();
		working = config.tagLayout.copy();
		selected = null;
		complaint = null;
		dragging = null;
		scroll = 0;
		scrollGlide.jump(0);
		leftScroll = 0;
		leftScrollGlide.jump(0);
		history.clear();
		// The player's own name to start with: the preview is most useful
		// showing the tag they will actually be wearing.
		Minecraft client = Minecraft.getInstance();
		if (client.player != null) {
			previewName = client.player.getGameProfile().name();
			previewPlayer = client.player.getUUID();
		}
	}

	/** Remembers the layout before a change, so Undo can put it back. */
	private void remember() {
		history.addLast(working.copy());
		while (history.size() > HISTORY) {
			history.removeFirst();
		}
	}

	/** Steps back one change. */
	private void undo() {
		if (history.isEmpty()) {
			return;
		}
		working = history.removeLast();
		// The selection is an object in the old list, which the restored copy
		// does not contain, so it cannot survive the step.
		selected = null;
		complaint = null;
	}

	/**
	 * Handles a key press. Delete removes the selected element, the same as
	 * the button does.
	 *
	 * @return true when the key was used here
	 */
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		EditBox field = nameField();
		if (field != null && field.isFocused()) {
			return field.keyPressed(event);
		}
		// The code box takes the keys before Delete is read as "remove the
		// selected element": someone editing a code expects Backspace to edit
		// it, not to take a piece off their tag.
		if (codeField != null && codeField.isFocused()) {
			return codeField.keyPressed(event);
		}
		// Delete and Backspace both remove: which one people reach for
		// depends on their keyboard, and neither means anything else here.
		if ((event.key() == 261 || event.key() == 259) && selected != null) {
			act("delete");
			return true;
		}
		return false;
	}

	/** Typing, when either box has focus. */
	public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
		EditBox field = nameField();
		if (field != null && field.isFocused()) {
			return field.charTyped(event);
		}
		return codeField != null && codeField.isFocused() && codeField.charTyped(event);
	}

	/** Every dropdown, so the screen can route clicks and overlays to them. */
	public List<Dropdown<?>> dropdowns() {
		// iconStyle is always listed: it lives in the left pane rather than in
		// the panel that follows the selection, so it has to take clicks and
		// draw its list whatever is selected.
		// A folded panel that is not out has no lists to click or draw.
		List<Dropdown<?>> all = new ArrayList<>();
		all.add(creator);
		if (selected != null && selected.kind == TagLayout.Kind.TIER
				&& (!folded || flyout == Flyout.RIGHT)) {
			all.add(tierList);
			all.add(tierMode);
		}
		if (!folded || flyout == Flyout.LEFT) {
			all.add(iconStyle);
			all.add(textShadow);
		}
		return all;
	}

	public void closeDropdowns() {
		creator.close();
		tierList.close();
		tierMode.close();
		iconStyle.close();
		textShadow.close();
	}

	/** Draws all three panels. */
	public void draw(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom,
			int mouseX, int mouseY) {
		if (working == null) {
			open();
		}
		hits.clear();
		buttons.clear();
		bands.clear();
		// Cleared with the rest: the code box is only where it was last
		// drawn, and on a tab that does not draw it a stale rectangle would
		// still take clicks.
		codeBox = null;
		hover = null;
		optionHover = null;
		hoverButton = null;

		paneTop = top;
		paneBottom = bottom;

		// The side panels give width up to the preview on a narrow window, and
		// fold away entirely once they would be too thin to read.
		int side = Math.min(SIDE_WIDTH, (right - left - PADDING * 2 - CENTRE_MIN) / 2);
		folded = side < SIDE_MIN;
		if (folded) {
			drawFolded(graphics, left, top, right, bottom, mouseX, mouseY);
		} else {
			flyout = Flyout.NONE;
			flyoutButtons = 0;
			// Remembered so a scroll goes to the panel the pointer is over
			// rather than always to the right one.
			leftPaneLeft = left;
			leftPaneRight = left + side;
			rightPaneLeft = right - side;
			rightPaneRight = right;
			drawGeneral(graphics, left, top, left + side, bottom, mouseX, mouseY);
			drawPreview(graphics, left + side + PADDING, top, right - side - PADDING, bottom,
					mouseX, mouseY);
			drawElement(graphics, right - side, top, right, bottom, mouseX, mouseY);
		}

		// The dragged element rides the pointer, drawn last so it is over
		// everything it might be dropped onto.
		if (dragging != null && dragMoved) {
			int width = span(dragging);
			int x = mouseX - width / 2;
			int y = mouseY - PREVIEW_ROW / 2;
			filled(graphics, x, y, x + width, y + PREVIEW_ROW, 0x90222A35);
			outline(graphics, x, y, x + width, y + PREVIEW_ROW, ACCENT);
			drawElementText(graphics, dragging, x + 3,
					y + (PREVIEW_ROW - font.lineHeight) / 2, true);
		}
	}

	/**
	 * The three panels on a window too narrow for all of them: the preview
	 * between two tabs, and whichever side panel the pointer is on drawn out
	 * over it.
	 *
	 * <p>A panel comes out when the pointer reaches its tab and stays out
	 * while the pointer is anywhere over it, or while one of its lists is
	 * open -- a list hangs below its panel, and choosing from it should not
	 * fold the panel away under the pointer.
	 */
	private void drawFolded(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, int mouseX, int mouseY) {
		int width = Math.min(SIDE_WIDTH, right - left - TAB_WIDTH - PADDING);
		boolean leftHeld = iconStyle.isOpen() || textShadow.isOpen();
		boolean rightHeld = tierList.isOpen() || tierMode.isOpen();
		int leftReach = flyout == Flyout.LEFT ? left + width : left + TAB_WIDTH;
		int rightReach = flyout == Flyout.RIGHT ? right - width : right - TAB_WIDTH;
		boolean onLeft = mouseY >= top && mouseY < bottom && mouseX >= left && mouseX < leftReach;
		boolean onRight = mouseY >= top && mouseY < bottom && mouseX >= rightReach
				&& mouseX < right;
		if (leftHeld || (onLeft && !rightHeld)) {
			flyout = Flyout.LEFT;
		} else if (rightHeld || onRight) {
			flyout = Flyout.RIGHT;
		} else {
			flyout = Flyout.NONE;
		}
		// A panel folded away takes its lists with it, so none is left
		// hanging open with nothing to hang from.
		if (flyout != Flyout.LEFT) {
			iconStyle.close();
			textShadow.close();
		}
		if (flyout != Flyout.RIGHT) {
			tierList.close();
			tierMode.close();
		}
		flyoutLeft = flyout == Flyout.LEFT ? left : right - width;
		flyoutRight = flyout == Flyout.LEFT ? left + width : right;

		// The preview does not answer to a pointer that is over the panel
		// drawn on top of it.
		boolean covered = underFlyout(mouseX, mouseY);
		int previewX = covered ? Integer.MIN_VALUE / 2 : mouseX;
		int previewY = covered ? Integer.MIN_VALUE / 2 : mouseY;
		foldTab(graphics, left, top, left + TAB_WIDTH, bottom, true, flyout == Flyout.LEFT);
		foldTab(graphics, right - TAB_WIDTH, top, right, bottom, false,
				flyout == Flyout.RIGHT);
		drawPreview(graphics, left + TAB_WIDTH + PADDING, top, right - TAB_WIDTH - PADDING,
				bottom, previewX, previewY);

		// Nothing to scroll in a panel that is not out.
		leftPaneLeft = leftPaneRight = rightPaneLeft = rightPaneRight = 0;
		flyoutButtons = buttons.size();
		if (flyout == Flyout.NONE) {
			return;
		}
		SporeDraw.roundedFill(graphics, flyoutLeft, top, flyoutRight, bottom,
				SporeTheme.PANEL_RADIUS, FLYOUT_FILL);
		if (flyout == Flyout.LEFT) {
			leftPaneLeft = flyoutLeft;
			leftPaneRight = flyoutRight;
			drawGeneral(graphics, flyoutLeft, top, flyoutRight, bottom, mouseX, mouseY);
		} else {
			rightPaneLeft = flyoutLeft;
			rightPaneRight = flyoutRight;
			drawElement(graphics, flyoutLeft, top, flyoutRight, bottom, mouseX, mouseY);
		}
	}

	/** Whether a point is over the folded panel that is out, if one is. */
	private boolean underFlyout(double x, double y) {
		return folded && flyout != Flyout.NONE && x >= flyoutLeft && x < flyoutRight
				&& y >= paneTop && y < paneBottom;
	}

	/**
	 * A folded panel's tab: a slim panel with an arrow pointing the way the
	 * panel comes out.
	 */
	private void foldTab(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, boolean pointsRight, boolean out) {
		panel(graphics, left, top, right, bottom);
		int colour = out ? ACCENT : LABEL_COLOR;
		int cy = (top + bottom) / 2;
		// A solid triangle, five columns narrowing from nine rows to one.
		int x = (left + right) / 2 - 2;
		for (int i = 0; i < 5; i++) {
			int column = pointsRight ? x + i : x + 4 - i;
			graphics.fill(column, cy - 4 + i, column + 1, cy + 5 - i, colour);
		}
	}

	/**
	 * A line of text cut to fit {@code width}, ending in "..." when it was cut.
	 *
	 * <p>For the side panels' labels, which share their width with a switch
	 * or the panel's edge and would otherwise run under it once the panel
	 * narrows.
	 */
	private String fit(String text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		String dots = "...";
		return font.plainSubstrByWidth(text, Math.max(0, width - font.width(dots))) + dots;
	}

	/**
	 * Shows the preview as a different player.
	 *
	 * <p>The tab list first, which is free and covers everyone on the server.
	 * Failing that the name goes to Mojang on a background thread, so any
	 * account can be previewed, not only the ones currently online. The typed
	 * name is shown either way; only the tiers wait on the answer.
	 *
	 * <p>Each lookup carries the name it was started for, and a late reply for
	 * a name that has since been retyped is dropped: without that, typing
	 * quickly could leave the preview showing whichever request happened to
	 * finish last.
	 */
	private void previewAs(String name) {
		previewName = name;
		previewPlayer = null;
		String wanted = name.trim();
		if (wanted.isEmpty()) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.getConnection() != null) {
			for (var entry : client.getConnection().getOnlinePlayers()) {
				if (wanted.equalsIgnoreCase(entry.getProfile().name())) {
					adopt(wanted, entry.getProfile().id());
					return;
				}
			}
		}

		CompletableFuture
				.supplyAsync(() -> ClientCommands.resolveId(wanted), LOOKUP)
				.thenAcceptAsync(profile -> {
					if (profile != null) {
						adopt(wanted, profile.id());
					}
				}, client);
	}

	/** Takes a resolved id, unless the typed name has moved on since. */
	private void adopt(String forName, UUID id) {
		if (!forName.equalsIgnoreCase(previewName.trim())) {
			return;
		}
		previewPlayer = id;
		// Asked for while we are here, so the preview fills in rather than
		// staying on the stand-in tier.
		SpogTiersClient.service().requestNow(id);
	}


	/**
	 * The box a code is pasted into, built on first use and then moved.
	 *
	 * <p>Made here rather than by the screen because it belongs to this row
	 * and nothing else needs to know it exists. Rebuilt only when the width
	 * changes, so what someone has typed survives a resize.
	 */
	private void codeField(int x, int y, int width) {
		if (codeField == null || codeField.getWidth() != width) {
			String kept = codeField == null ? "" : codeField.getValue();
			// As tall as one line of text, not as tall as the card: an
			// unbordered box draws from its own top-left, so its height is
			// only its hit rectangle, and the card is hit-tested here
			// instead.
			codeField = new EditBox(font, x, y, width, font.lineHeight,
					Component.literal("Layout code"));
			// Vanilla's own box is a white outline on black, which is the one
			// thing on this screen that does not look like the rest of it.
			// Its border is turned off and the card behind it is drawn here
			// instead, in the same fill and border every panel uses.
			codeField.setBordered(false);
			codeField.setTextColor(TEXT_COLOR);
			codeField.setHint(Component.literal("Paste a code"));
			// Long enough for any code this build writes, with room for codes
			// a later one might write.
			codeField.setMaxLength(2048);
			codeField.setValue(kept);
		}
		codeField.setPosition(x, y);
	}

	/**
	 * Draws the card behind the code box, and the box on top of it.
	 *
	 * <p>The border lights to the accent while it has focus, which is how
	 * everything else on this screen shows what typing will reach.
	 */
	private void drawCodeField(GuiGraphicsExtractor graphics, int x, int y, int width,
			int mouseX, int mouseY) {
		// An unbordered box draws its text at its own top-left with no inset
		// of its own -- vanilla only insets a bordered one -- so the box is
		// placed where the glyphs should land and the card is drawn around
		// it. Sizing the box to the card instead left the text against the
		// top edge.
		int textY = y + (BUTTON_HEIGHT - font.lineHeight) / 2;
		codeField(x + CODE_INSET, textY, width - CODE_INSET * 2);
		boolean focused = codeField.isFocused();
		filled(graphics, x, y, x + width, y + BUTTON_HEIGHT, PANEL_FILL);
		outline(graphics, x, y, x + width, y + BUTTON_HEIGHT,
				focused ? ACCENT : PANEL_BORDER);
		codeField.extractWidgetRenderState(graphics, mouseX, mouseY, 0.0f);
		codeBox = new Button("code", x, y, x + width, y + BUTTON_HEIGHT, true);
	}

	/** The code box, so the screen can route typing to it. */
	public EditBox codeBox() {
		return codeField;
	}

	/** The name box, when one is on screen, so the screen can drive it. */
	public EditBox nameField() {
		return selected != null && selected.kind == TagLayout.Kind.NAME
				&& nameField != null && nameField.visible ? nameField : null;
	}

	/**
	 * Whether the pointer is over a box that takes typing.
	 *
	 * <p>Asked separately from {@link #isOverControl} because these two want
	 * different cursors: a button wants the hand, a text box wants the caret.
	 */
	public boolean isOverText(int mouseX, int mouseY) {
		if (codeBox != null && !underFlyout(mouseX, mouseY)
				&& mouseX >= codeBox.left() && mouseX < codeBox.right()
				&& mouseY >= codeBox.top() && mouseY < codeBox.bottom()) {
			return true;
		}
		EditBox field = nameField();
		return field != null && inside(field, mouseX, mouseY);
	}

	/**
	 * Whether an element is being held right now.
	 *
	 * <p>Asked from the moment the button goes down on one, not from the
	 * moment it has travelled far enough to count as a drag: the hand should
	 * close as soon as something is grasped, which is what makes the pick-up
	 * feel like it was registered.
	 */
	public boolean isHoldingElement() {
		return dragging != null;
	}

	/**
	 * Whether the pointer is over an element that can be picked up.
	 *
	 * <p>The elements only; the buttons and switches around them want the
	 * pointing hand, since they are pressed rather than moved.
	 */
	public boolean isOverElement(int mouseX, int mouseY) {
		if (underFlyout(mouseX, mouseY)) {
			return false;
		}
		for (Hit hit : hits) {
			if (!visible(hit.top(), hit.bottom())) {
				continue;
			}
			if (mouseX >= hit.left() && mouseX < hit.right()
					&& mouseY >= hit.top() && mouseY < hit.bottom()) {
				return true;
			}
		}
		return false;
	}

	/** Whether the pointer is over anything clickable, for the cursor. */
	public boolean isOverControl(int mouseX, int mouseY) {
		boolean covered = underFlyout(mouseX, mouseY);
		for (int i = covered ? flyoutButtons : 0; i < buttons.size(); i++) {
			Button button = buttons.get(i);
			if (button.clipped() && !visible(button.top(), button.bottom())) {
				continue;
			}
			if (mouseX >= button.left() && mouseX < button.right()
					&& mouseY >= button.top() && mouseY < button.bottom()) {
				return true;
			}
		}
		if (covered) {
			return false;
		}
		for (Hit hit : hits) {
			if (!visible(hit.top(), hit.bottom())) {
				continue;
			}
			if (mouseX >= hit.left() && mouseX < hit.right()
					&& mouseY >= hit.top() && mouseY < hit.bottom()) {
				return true;
			}
		}
		return false;
	}

	/** What the pointer is over, for the screen to draw as a tooltip. */
	public String hoverText() {
		return hover;
	}

	/**
	 * Draws a coloured button's own tooltip, in that button's hue.
	 *
	 * <p>Drawn here rather than handed to the screen, because the screen's
	 * tooltip is one fixed grey and the point is that these are not.
	 */
	public void drawButtonTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			int screenWidth, int screenHeight) {
		if (hoverButton == null) {
			return;
		}
		String text = hoverButton.text();
		Tint tint = hoverButton.tint();
		int boxWidth = font.width(text) + 12;
		int boxHeight = font.lineHeight + 12;
		int boxX = Tooltips.x(mouseX, boxWidth, screenWidth);
		int boxY = Math.clamp(mouseY - 8, 4, screenHeight - boxHeight - 4);

		SporeDraw.roundedFill(graphics, boxX, boxY, boxX + boxWidth, boxY + boxHeight,
				SporeTheme.CONTROL_RADIUS, tint.border());
		// One step less radius than the border. SporeDraw steps a corner in by
		// (radius - row), so a box inset by a pixel at the same radius sits a
		// pixel further in on every corner row than the border does: the
		// border colour showed through there as a stair, twice as thick at the
		// corners as along the sides. Taking the step off lines each row up
		// with the border's, which leaves exactly one pixel of it all round.
		SporeDraw.roundedFill(graphics, boxX + 1, boxY + 1, boxX + boxWidth - 1,
				boxY + boxHeight - 1, SporeTheme.CONTROL_RADIUS - 1,
				tint.fill() | 0xE0000000);
		graphics.text(font, Component.literal(text), boxX + 6, boxY + 6, tint.text());
	}

	/** Dropdown lists, drawn last so they sit over everything else. */
	public void drawOverlays(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		creator.drawOverlay(graphics, font, creating, mouseX, mouseY);
		iconStyle.drawOverlay(graphics, font,
				SpogTiersClient.config().iconStyle, mouseX, mouseY);
		// Each option says what it does while the list is open, which is the
		// only moment the difference between them matters. Drawn here rather
		// than left to hoverText(): the screen reads that before the overlays,
		// so a row's text would always be a frame behind the pointer.
		textShadow.drawOverlay(graphics, font,
				SpogTiersClient.config().textShadow, mouseX, mouseY);
		String option = iconStyle.hoveredTooltip();
		if (option == null) {
			option = textShadow.hoveredTooltip();
		}
		if (option != null) {
			optionHover = option;
		}
		if (selected != null && selected.kind == TagLayout.Kind.TIER) {
			tierList.drawOverlay(graphics, font, current(selected), mouseX, mouseY);
			if (!selected.holePvp()) {
				tierMode.drawOverlay(graphics, font, selected.gamemode, mouseX, mouseY);
			}
		}
	}

	// ---------------------------------------------------------------- panels

	private void drawGeneral(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, int mouseX, int mouseY) {
		SpogTiersConfig config = SpogTiersClient.config();
		panel(graphics, left, top, right, bottom);
		int x = left + PADDING;
		int shown = leftScrollGlide.toward(leftScroll);
		int y = top + PADDING - shown;

		// Clipped to the panel so scrolled-away rows do not draw over the
		// tabs above or the footer below. Inside the border, which stays put.
		graphics.enableScissor(left + 1, top + 1, right - 1, bottom - 1);

		graphics.text(font, Component.literal(fit("Settings", right - PADDING - x)), x, y,
				LABEL_COLOR);
		y += font.lineHeight + 6;
		y = rule(graphics, left, right, y);

		y = toggle(graphics, "Enabled", config.enabled, x, y, right - PADDING,
				mouseX, mouseY, "toggle.enabled");
		y = rule(graphics, left, right, y);

		graphics.text(font, Component.literal(fit("Show tiers in...", right - PADDING - x)), x, y,
				LABEL_COLOR);
		y += font.lineHeight + 6;
		y = toggle(graphics, "Nametag", config.showNametags, x, y, right - PADDING,
				mouseX, mouseY, "toggle.nametag");
		// Directly under Nametag, because it is the same setting for the tags
		// a server draws itself rather than a separate place tiers appear.
		y = toggle(graphics, "Custom Nametags", config.tagDisplays, x, y, right - PADDING,
				mouseX, mouseY, "toggle.displays");
		y = toggle(graphics, "Tab list", config.showTabList, x, y, right - PADDING,
				mouseX, mouseY, "toggle.tablist");
		y = toggle(graphics, "Chat", config.showInChat, x, y, right - PADDING,
				mouseX, mouseY, "toggle.chat");
		y = rule(graphics, left, right, y);

		int centreTop = y;
		y = toggle(graphics, "Center On Name", working.centerOnName, x, y,
				right - PADDING, mouseX, mouseY, "toggle.centre");
		if (overRow(mouseX, mouseY, x, right, centreTop)) {
			hover = "Centers the top and bottom rows with the name element";
		}

		int expandTop = y;
		y = toggle(graphics, "Auto Expand", working.autoExpand, x, y,
				right - PADDING, mouseX, mouseY, "toggle.expand");
		if (overRow(mouseX, mouseY, x, right, expandTop)) {
			hover = "Widens every row to match the longest one";
		}

		int adjustTop = y;
		y = toggle(graphics, "Auto Adjust Lines", working.autoAdjustLines, x, y,
				right - PADDING, mouseX, mouseY, "toggle.adjust");
		if (overRow(mouseX, mouseY, x, right, adjustTop)) {
			hover = "Splits a row either side of the name in chat and the tab "
					+ "list, where there is only one line to use";
		}

		int retiredTop = y;
		y = toggle(graphics, "Lunar Retired", config.lunarRetired, x, y,
				right - PADDING, mouseX, mouseY, "toggle.lunarretired");
		if (overRow(mouseX, mouseY, x, right, retiredTop)) {
			hover = "Mark retired tiers like how lunar client does with a "
					+ "(R) in front of the tier";
		}

		int duplicatesTop = y;
		y = toggle(graphics, "Prevent Duplicates", config.preventDuplicateTiers, x, y,
				right - PADDING, mouseX, mouseY, "toggle.duplicates");
		// Explained on hover: what it does depends on a Best option being
		// picked somewhere, which the label has no room to say.
		if (overRow(mouseX, mouseY, x, right, duplicatesTop)) {
			hover = "Prevent duplicate tiers from appearing when a best tierlist "
					+ "or best gamemode option is selected";
		}

		int shadowTop = y;
		graphics.text(font, Component.literal(fit("Text Shadow", right - PADDING - x)), x, y,
				LABEL_COLOR);
		if (overRow(mouseX, mouseY, x, right, shadowTop)) {
			hover = "Whether the rows this mod draws carry a text shadow";
		}
		y += font.lineHeight + 6;
		List<Dropdown.Entry<SpogTiersConfig.TextShadow>> shadows = new ArrayList<>();
		for (SpogTiersConfig.TextShadow value : SpogTiersConfig.TextShadow.values()) {
			shadows.add(new Dropdown.Entry<>(value, value.title(), null,
					value.description()));
		}
		textShadow.setEntries(shadows);
		textShadow.setBounds(x, y - 4, right - PADDING - x);
		textShadow.draw(graphics, font, config.textShadow, mouseX, mouseY);
		y += BUTTON_HEIGHT + 4;

		graphics.text(font, Component.literal(fit("Icons", right - PADDING - x)), x, y,
				LABEL_COLOR);
		y += font.lineHeight + 6;
		List<Dropdown.Entry<SpogTiersConfig.IconStyle>> styles = new ArrayList<>();
		for (SpogTiersConfig.IconStyle style : SpogTiersConfig.IconStyle.values()) {
			// A tierlist's style shows that list's logo beside its name.
			styles.add(new Dropdown.Entry<>(style, style.title(),
					style.source() == null ? null : ConfigScreen.logoOf(style.source()),
					style.description()));
		}
		iconStyle.setEntries(styles);
		iconStyle.setBounds(x, y - 4, right - PADDING - x);
		iconStyle.draw(graphics, font, config.iconStyle, mouseX, mouseY);
		// The dropdown is the last thing in the panel, so its own height is
		// what decides whether the panel overflows.
		y += BUTTON_HEIGHT;

		graphics.disableScissor();

		// How far the content ran past the bottom, so scrolling knows its
		// limit. Measured from the unscrolled height, hence adding it back.
		leftScrollMax = Math.max(0, (y + shown) - bottom + PADDING);
		if (leftScrollMax == 0) {
			leftScroll = 0;
		} else {
			// A panel that grew -- a window resize, or the tab being reopened
			// taller -- must not stay scrolled past its own end.
			leftScroll = Math.min(leftScroll, leftScrollMax);
		}
		drawScrollHint(graphics, right, top, bottom, shown, leftScrollMax);
	}

	/** Whether the pointer is over a settings row, which is 16 tall. */
	private boolean overRow(int mouseX, int mouseY, int x, int right, int top) {
		// Bounded by the panel too: a scrolled row keeps the coordinates it was
		// drawn at, which can be above or below the panel, and a row that is
		// not on screen must not answer to the pointer.
		return mouseX >= x && mouseX < right - PADDING
				&& mouseY >= top && mouseY < top + 16
				&& mouseY >= paneTop && mouseY < paneBottom;
	}

	/**
	 * The tag itself, as three rows of elements that can be dragged.
	 *
	 * <p>Drawn from the same layout the game draws from, so what is arranged
	 * here is what appears over a player's head.
	 */
	private void drawPreview(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, int mouseX, int mouseY) {
		panel(graphics, left, top, right, bottom);
		centreLeft = left;
		centreRight = right;

		// Clipped to the panel, so on a short window what runs past its foot
		// scrolls into view rather than drawing out over the screen below.
		graphics.enableScissor(left + 1, top + 1, right - 1, bottom - 1);
		int shown = centreScrollGlide.toward(centreScroll);
		int y = top + PADDING - shown;
		graphics.text(font, Component.literal("Editor"), left + PADDING, y, LABEL_COLOR);
		y += font.lineHeight + 8;

		// A dark plate behind the rows, so the tag reads the way it does in
		// the world rather than as three lines of loose text.
		int plateTop = y;
		int plateHeight = PREVIEW_ROW * 3 + 8;
		SporeDraw.roundedFill(graphics, left + PADDING, plateTop, right - PADDING,
				plateTop + plateHeight, SporeTheme.PANEL_RADIUS, 0xA0080C12);

		// How far the outer rows move to sit over the name, mirroring what
		// the game does, so the preview shows the arrangement that will be
		// drawn rather than one the editor invents.
		int shift = working.centerOnName ? nameShift(left + PADDING, right - PADDING) : 0;

		int rowY = plateTop + 4;
		for (TagLayout.Row row : TagLayout.Row.values()) {
			bands.add(new RowBand(row, rowY, rowY + PREVIEW_ROW));
			int nudge = row == TagLayout.Row.MIDDLE ? 0 : shift;
			drawRow(graphics, row, left + PADDING, rowY, right - PADDING, nudge,
					mouseX, mouseY);
			rowY += PREVIEW_ROW;
		}

		y = plateTop + plateHeight + 10;

		// Pick a kind and press plus; it lands at the end of the middle row
		// where it can be seen and then dragged.
		// A second name would draw the player's name twice with no way to
		// tell the two apart, so it is not offered once one exists.
		List<Dropdown.Entry<TagLayout.Kind>> kinds = new ArrayList<>();
		for (TagLayout.Kind kind : TagLayout.Kind.values()) {
			if (kind == TagLayout.Kind.NAME && working.hasName()) {
				continue;
			}
			kinds.add(new Dropdown.Entry<>(kind, kind.title(), null));
		}
		if (creating == TagLayout.Kind.NAME && working.hasName()) {
			creating = TagLayout.Kind.TIER;
		}
		int addSize = 18;
		int listWidth = Math.min(140, right - PADDING - addSize - 6 - (left + PADDING));
		creator.setEntries(kinds);
		creator.setBounds(left + PADDING, y, listWidth);
		creator.draw(graphics, font, creating, mouseX, mouseY);
		int addX = left + PADDING + listWidth + 6;
		plus(graphics, addX, y, addSize, mouseX, mouseY);

		// The session's controls sit on this row too, to the right of the
		// plus: they belong with the editing, not down beside Done, which
		// only closes the screen.
		// Beside the plus while they fit there, which they do at any ordinary
		// window size. At a large GUI scale this column is only a few dozen
		// pixels wide, and the three of them ran off its right-hand edge, so
		// they wrap onto rows of their own -- as many to a row as there is
		// room for.
		// Square, the plus's size, each an icon in its own colour rather than
		// a word.
		int narrow = addSize;
		int gap = 6;
		int barX = addX + addSize + gap * 2;
		String[] ids = {"undo", "reset", "revert"};
		Tint[] tints = {BLUE, AMBER, RED};
		String[] explains = {
			"Rolls back the most recent change",
			"Resets the tag to default settings",
			"Rolls back all changes done in this editing session",
		};
		int perRow = fitPerRow(right - PADDING - barX, narrow, gap, ids.length);
		if (perRow < ids.length) {
			// Below the creator rather than beside it, where the whole width
			// of the column is theirs instead of what the plus left over.
			barX = left + PADDING;
			y += ROW_HEIGHT + 4;
			perRow = fitPerRow(right - PADDING - barX, narrow, gap, ids.length);
		}

		// Against the pane's right edge, each row on its own: the buttons end
		// where the preview above them does rather than trailing the plus.
		for (int i = 0; i < ids.length; i++) {
			int rowStart = i / perRow * perRow;
			int inRow = Math.min(perRow, ids.length - rowStart);
			int rowX = right - PADDING - inRow * narrow - (inRow - 1) * gap;
			iconButton(graphics, rowX + (i - rowStart) * (narrow + gap),
					y + i / perRow * (ROW_HEIGHT + 4), narrow, mouseX, mouseY, ids[i],
					tints[i], explains[i]);
		}
		y += (ids.length - 1) / perRow * (ROW_HEIGHT + 4);
		y += ROW_HEIGHT + 6;

		// Sharing is pinned to the foot of the pane rather than following the
		// buttons down it: it is the one thing here that is not editing, and
		// the rows above it change height as elements are added, which kept
		// moving it. At the bottom it is always in the same place.
		// Except when the buttons above have wrapped far enough down to reach
		// it -- then it follows them instead of being drawn over them, which
		// is what a fixed position would do at a large GUI scale. The row
		// reserves the line above itself for its message, so pushing it down
		// has to leave room for that too.
		// Its own height, not the row pitch: the buttons are shorter than
		// ROW_HEIGHT, so measuring the gap with the pitch left more space
		// under the row than the padding either side of it.
		int room = complaint == null ? 0 : font.lineHeight + 3;
		int codeY = Math.max(y + room, bottom - PADDING - BUTTON_HEIGHT - shown);
		drawCodeRow(graphics, left, codeY, right, mouseX, mouseY);
		graphics.disableScissor();

		// How far the content ran past the foot, so scrolling knows its limit.
		// Measured unscrolled, hence adding the offset back.
		centreScrollMax = Math.max(0, codeY + BUTTON_HEIGHT + PADDING + shown - bottom);
		centreScroll = Math.min(centreScroll, centreScrollMax);
		drawScrollHint(graphics, right, top, bottom, shown, centreScrollMax);
	}

	/**
	 * The sharing row: a box to paste a code into, and the three buttons that
	 * work on it.
	 *
	 * <p>Clear, Import, Export, left to right. Clear is beside the box it
	 * empties, and Import next to it because that is the order the job runs
	 * in -- paste, then load. Export is last because it writes rather than
	 * reads, and putting it under the pointer that just pressed Import would
	 * overwrite the code someone had only just pasted.
	 */
	private void drawCodeRow(GuiGraphicsExtractor graphics, int left, int y, int right,
			int mouseX, int mouseY) {
		// What the last press had to say, directly above the box it came
		// from. Beside the buttons at the top of the pane it was too far from
		// what caused it to read as an answer to it.
		if (complaint != null) {
			graphics.text(font, Component.literal(complaint), left + PADDING,
					y - font.lineHeight - 3, complaintGood ? GOOD_FILL : OFF_FILL);
		}

		int codeGap = 6;
		// Narrower than the row above: three buttons and a box share this
		// width where that row shares it between three buttons alone.
		int codeButton = 44;
		int span = right - PADDING - (left + PADDING);
		int boxWidth = Math.max(40, span - (codeButton + codeGap) * 3);
		drawCodeField(graphics, left + PADDING, y, boxWidth, mouseX, mouseY);

		int x = left + PADDING + boxWidth + codeGap;
		// No explanation on Clear: the word says the whole of what it does,
		// and a tooltip over a row this tight was in the way more than it
		// was any help.
		colouredButton(graphics, "Clear", x, y, codeButton, mouseX, mouseY,
				"clear", AMBER, null);
		x += codeButton + codeGap;
		colouredButton(graphics, "Import", x, y, codeButton, mouseX, mouseY,
				"import", GREEN, "Loads the tag from the code in the box");
		x += codeButton + codeGap;
		colouredButton(graphics, "Export", x, y, codeButton, mouseX, mouseY,
				"export", BLUE, "Generate a code for your tag layout");
	}

	/** One row of the preview, and the hit boxes for its elements. */
	private void drawRow(GuiGraphicsExtractor graphics, TagLayout.Row row, int left, int y,
			int right, int shift, int mouseX, int mouseY) {
		List<TagLayout.Element> elements = new ArrayList<>(working.row(row));
		// The element being dragged leaves the row while it is in the air, so
		// the rest close up and the caret sits on a real seam. Leaving its gap
		// behind made the caret land inside a neighbour -- between a tier's
		// icon and its label, most visibly.
		if (dragging != null && dragMoved) {
			elements.remove(dragging);
		}
		int textY = y + (PREVIEW_ROW - font.lineHeight) / 2;

		boolean over = dragging != null && dragMoved
				&& mouseY >= y && mouseY < y + PREVIEW_ROW
				&& mouseX >= left && mouseX < right
				// No caret on a row the element cannot land on, so the name
				// shows no drop target over the outer rows. A caret there
				// would promise a move that release refuses.
				&& canHold(row, dragging);

		if (elements.isEmpty()) {
			return;
		}

		// Centred, the way every row of a nameplate is drawn in the world.
		// Measured with the same function that draws, so an icon is counted
		// in: measuring the plain text while drawing an icon too pushed each
		// row right by however wide its icons were, and rows with different
		// icons ended up misaligned with each other.
		int width = 0;
		for (TagLayout.Element element : elements) {
			width += span(element);
		}
		int x = left + Math.max(4, ((right - left) - width) / 2) + shift;

		for (TagLayout.Element element : elements) {
			int span = span(element);
			boolean hovered = mouseX >= x && mouseX < x + span
					&& mouseY >= y && mouseY < y + PREVIEW_ROW;
			boolean chosen = element == selected;

			// Hover still needs a hint of a box to show it is grabbable, but
			// the selection itself is carried by the text, not a panel behind it.
			if (hovered && dragging == null) {
				SporeDraw.roundedFill(graphics, x, y + 1, x + span, y + PREVIEW_ROW - 1,
						SporeTheme.SWITCH_RADIUS, 0x18FFFFFF);
			}
			drawElementText(graphics, element, x + 3, textY, chosen);

			hits.add(new Hit(element, x, y, x + span, y + PREVIEW_ROW));
			x += span;
		}

		// A caret exactly where the element would land, rather than lighting
		// the whole row: the row says which line it goes on, the caret says
		// where along it, which is the part a drop actually decides.
		if (over) {
			caret(graphics, dropX(row, left, right, mouseX), y);
		}
	}

	/**
	 * How far the outer rows move to line up on the name, in pixels.
	 *
	 * <p>The middle row is centred on its whole width, so the name's own
	 * middle sits off that centre by half of the difference between what
	 * precedes it and what follows. Moving the other rows by the same amount
	 * puts all three over the name.
	 */
	private int nameShift(int left, int right) {
		List<TagLayout.Element> middle = working.row(TagLayout.Row.MIDDLE);
		int before = 0;
		int after = 0;
		boolean seen = false;
		for (TagLayout.Element element : middle) {
			if (element.kind == TagLayout.Kind.NAME) {
				seen = true;
				continue;
			}
			if (seen) {
				after += span(element);
			} else {
				before += span(element);
			}
		}
		return (before - after) / 2;
	}

	/**
	 * Where along a row a drop at {@code mouseX} would land, in pixels.
	 *
	 * <p>Worked from the same centring the row is drawn with, so the caret is
	 * on the seam the element will actually be inserted at.
	 */
	private int dropX(TagLayout.Row row, int left, int right, int mouseX) {
		List<TagLayout.Element> elements = new ArrayList<>(working.row(row));
		elements.remove(dragging);
		if (elements.isEmpty()) {
			return left + Math.max(4, (right - left) / 2);
		}

		int width = 0;
		for (TagLayout.Element element : elements) {
			width += span(element);
		}
		int x = left + Math.max(4, ((right - left) - width) / 2);
		// Seams only: the caret lands before or after a whole element, never
		// part way through one, so it cannot appear between a tier's icon and
		// its label.
		for (TagLayout.Element element : elements) {
			int span = span(element);
			if (mouseX < x + span / 2) {
				return x;
			}
			x += span;
		}
		return x;
	}

	/** The insertion mark shown while dragging. */
	private void caret(GuiGraphicsExtractor graphics, int x, int y) {
		graphics.fill(x - 1, y + 1, x + 1, y + PREVIEW_ROW - 1, ACCENT);
		graphics.fill(x - 3, y + 1, x + 3, y + 2, ACCENT);
		graphics.fill(x - 3, y + PREVIEW_ROW - 2, x + 3, y + PREVIEW_ROW - 1, ACCENT);
	}

	/**
	 * One element's text, in the colours it will actually be drawn in.
	 *
	 * <p>A tier shows its list's icon and its own colour, so the preview says
	 * what the tag will look like rather than only what is in it. The
	 * selected element is drawn highlighted rather than boxed.
	 */
	private void drawElementText(GuiGraphicsExtractor graphics, TagLayout.Element element,
			int x, int y, boolean chosen) {
		if (element.kind == TagLayout.Kind.TIER) {
			Component icon = SpogTiersClient.config().showTagIcons ? icon(element) : null;
			Tier sample = tierFor(element);
			int cursor = x;
			if (icon != null) {
				// Drawn white and on its own: the glyphs are coloured artwork,
				// and passing the tier colour through tinted them to it, so
				// every list's icon came out the same shade as the label.
				graphics.text(font, icon, cursor, y, 0xFFFFFFFF);
				cursor += font.width(icon) + font.width(" ");
			}
			String label = labelFor(element, sample);
			graphics.text(font, Component.literal(label), cursor, y,
					chosen ? 0xFFFFFFFF : colourFor(element));
			if (chosen) {
				underline(graphics, x, y, (cursor - x) + font.width(label));
			}
			return;
		}
		String plain = preview(element);
		graphics.text(font, Component.literal(plain), x, y,
				chosen ? 0xFFFFFFFF : colour(element));
		if (chosen) {
			underline(graphics, x, y, font.width(plain));
		}
	}

	/** The mark under a selected element, in place of a box around it. */
	private void underline(GuiGraphicsExtractor graphics, int x, int y, int width) {
		graphics.fill(x, y + font.lineHeight, x + width, y + font.lineHeight + 1, ACCENT);
	}

	/**
	 * The right panel: what the selected element can do.
	 *
	 * <p>Scrolls, because a tier element carries two dropdowns and a
	 * separator a palette, which is more than fits on a short screen.
	 */
	private void drawElement(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, int mouseX, int mouseY) {
		panel(graphics, left, top, right, bottom);
		int x = left + PADDING;
		int footer = bottom - FOOTER_HEIGHT;

		if (selected == null) {
			// Centred both ways: with nothing to show, text tucked into the
			// top corner reads as a panel that failed to draw rather than one
			// that is deliberately empty.
			middle(graphics, "Nothing selected", left, top, right, bottom);
			scrollMax = 0;
			return;
		}

		// Some kinds have nothing to configure. Saying so in the same place
		// as "Nothing selected" is what distinguishes a panel with no options
		// from one that failed to draw: an empty panel under a selected
		// element otherwise looks like the editor lost track of it.
		if (!hasOptions(selected)) {
			middle(graphics, "This element type has no metadata",
					left, top, right, bottom);
			drawElementFooter(graphics, left, right, bottom, mouseX, mouseY);
			scrollMax = 0;
			return;
		}

		int shown = scrollGlide.toward(scroll);
		int y = top + PADDING - shown;
		// Clipped to the area above the footer, so scrolled content passes
		// under it instead of drawing over the footer and the border.
		graphics.enableScissor(left + 1, top + 1, right - 1, footer);
		graphics.text(font, Component.literal(fit(selected.title(), right - PADDING - x)), x, y,
				LABEL_COLOR);
		y += font.lineHeight + 8;

		if (selected.kind == TagLayout.Kind.TIER) {
			graphics.text(font, Component.literal("List"), x, y, LABEL_COLOR);
			y += font.lineHeight + 6;
			List<Dropdown.Entry<Choice>> lists = new ArrayList<>();
			lists.add(new Dropdown.Entry<>(Choice.BEST, "Best", null));
			for (TierList list : TierList.values()) {
				lists.add(new Dropdown.Entry<>(Choice.of(list), list.displayName(),
						ConfigScreen.logoOf(list)));
			}
			// The netherite pickaxe it wears on a nametag, not its shield logo,
			// so the list reads the same here as on the tag it is choosing for.
			lists.add(new Dropdown.Entry<>(Choice.HOLE, Gamemode.HOLE.displayName(),
					HOLE_PICKAXE));
			tierList.setEntries(lists);
			tierList.setBounds(x, y, right - x - PADDING);
			tierList.draw(graphics, font, current(selected), mouseX, mouseY);
			y += ROW_HEIGHT + 8;
		}

		// Hole PvP ranks one mode, so there is nothing for the second dropdown
		// to offer.
		if (selected.kind == TagLayout.Kind.TIER && !selected.holePvp()) {
			graphics.text(font, Component.literal("Gamemode"), x, y, LABEL_COLOR);
			y += font.lineHeight + 6;
			// Only the modes the chosen list actually ranks. Offering all of
			// them let someone pick a mode their list has never heard of,
			// which then resolved to nothing and looked like a broken tag.
			// A Best element has no one list, so it offers every mode any
			// enabled list ranks.
			List<Dropdown.Entry<Gamemode>> modes = new ArrayList<>();
			modes.add(new Dropdown.Entry<>(null, "Best", null));
			for (Gamemode mode : modesFor(selected.list())) {
				// A Best element has no one list to take artwork from, so its
				// modes are drawn from whichever list ranks them.
				TierList owner = selected.list() != null ? selected.list() : ownerOf(mode);
				// The Tier Tagger's glyph or chosen list's artwork when the
				// icon style has one, so the choice looks the way it will on
				// the tag.
				Identifier artwork = ConfigScreen.modeIcon(ModeIcons.artworkList(owner, mode), mode);
				if (artwork == null) {
					artwork = ConfigScreen.modeIcon(owner, mode);
				}
				modes.add(new Dropdown.Entry<>(mode, mode.displayName(), artwork, null,
						GlyphIcons.forMode(mode)));
			}
			tierMode.setEntries(modes);
			tierMode.setBounds(x, y, right - x - PADDING);
			tierMode.draw(graphics, font, selected.gamemode, mouseX, mouseY);
			y += ROW_HEIGHT + 8;
		}

		if (selected.kind == TagLayout.Kind.SEPARATOR) {
			graphics.text(font, Component.literal("Character"), x, y, LABEL_COLOR);
			y += font.lineHeight + 6;
			// A row of the characters worth having: typing one in would need a
			// text field, and these are what a separator is ever set to.
			String[] choices = {"|", "/", "-", "·", "•", ":"};
			int cx = x;
			for (String choice : choices) {
				boolean picked = choice.equals(selected.character);
				pill(graphics, choice, cx, y, 20, mouseX, mouseY, "char." + choice, picked);
				cx += 22;
				if (cx + 20 > right - PADDING) {
					cx = x;
					y += ROW_HEIGHT;
				}
			}
			y += ROW_HEIGHT + 8;

			graphics.text(font, Component.literal("Color"), x, y, MUTED_COLOR);
			y += font.lineHeight + 4;
			int[] palette = {0x555555, 0xFFFFFF, 0xB9C4D0, 0x6FC3E8, 0x89F19C,
					0xEDE04E, 0xEB8526, 0xD46A6A, 0xA034C7};
			int sx = x;
			for (int colour : palette) {
				if (colour == selected.colour) {
					// The ring sits a pixel outside the swatch, so the swatch
					// inside it takes one step less radius: at the same radius
					// each corner row started a pixel short of the ring and
					// left a notch of background between them.
					SporeDraw.roundedFill(graphics, sx, y, sx + 18, y + 18,
							SporeTheme.CONTROL_RADIUS - 1, 0xFF000000 | colour);
					outline(graphics, sx - 1, y - 1, sx + 19, y + 19, ACCENT);
				} else {
					filled(graphics, sx, y, sx + 18, y + 18, 0xFF000000 | colour);
				}
				buttons.add(new Button("colour." + colour, sx, y, sx + 18, y + 18, true));
				sx += 20;
				if (sx + 18 > right - PADDING) {
					sx = x;
					y += 20;
				}
			}
			y += 28;
		}

		graphics.disableScissor();

		// How far the content ran past the footer, so scrolling knows its limit.
		scrollMax = Math.max(0, (y + shown) - footer + PADDING);
		if (scrollMax == 0) {
			scroll = 0;
		} else {
			scroll = Math.min(scroll, scrollMax);
		}
		drawScrollHint(graphics, right, top, footer, shown, scrollMax);

		if (nameField != null && nameField.visible) {
			nameField.extractWidgetRenderState(graphics, mouseX, mouseY, 0.0f);
		}

		// The footer, and delete pinned to its right. Drawn after the content
		// so a long panel scrolls underneath rather than over it.
		drawElementFooter(graphics, left, right, bottom, mouseX, mouseY);
	}

	/**
	 * The element panel's footer, with delete pinned to its right.
	 *
	 * <p>Its own method because three paths out of the panel end here and
	 * each had its own copy, which is how one of them came to draw a bin a
	 * pixel out from the others.
	 */
	private void drawElementFooter(GuiGraphicsExtractor graphics, int left, int right,
			int bottom, int mouseX, int mouseY) {
		int footer = bottom - FOOTER_HEIGHT;
		graphics.fill(left + 1, footer, right - 1, footer + 1, PANEL_BORDER);
		// Rounded along the bottom only, by the panel's own radius: this strip
		// sits in the foot of a rounded panel, so square corners here would
		// poke out through the curve above them. The top edge stays straight,
		// since the rule just drawn is what separates it from the list.
		SporeDraw.roundedFillBottom(graphics, left + 1, footer + 1, right - 1, bottom - 1,
				SporeTheme.PANEL_RADIUS, 0x40101720);
		// The same gap from the right edge as from the top and bottom of the
		// footer, so it sits square in its corner.
		int inset = (FOOTER_HEIGHT - 18) / 2;
		trash(graphics, right - inset - 18, footer + inset, 18, mouseX, mouseY);
	}

	/**
	 * Whether an element may be removed.
	 *
	 * <p>Everything but the name. A layout has to have exactly one, so
	 * deleting it is a change that cannot be kept: {@code normalise} adds one
	 * back when the config is next read.
	 */
	private static boolean deletable(TagLayout.Element element) {
		return element.kind != TagLayout.Kind.NAME;
	}

	/**
	 * Whether an element has anything to configure.
	 *
	 * <p>A name is the player's own and a region is read from their tier
	 * data, so neither has a setting to offer; a tier picks a list and a mode,
	 * and a separator picks a character and a colour.
	 */
	private static boolean hasOptions(TagLayout.Element element) {
		return element.kind == TagLayout.Kind.TIER
				|| element.kind == TagLayout.Kind.SEPARATOR;
	}

	/**
	 * A line of muted text in the middle of a panel, wrapped to its width.
	 *
	 * <p>Wrapped rather than drawn straight: the panel is a fixed share of
	 * the screen, so at a large GUI scale it is only a few words wide and a
	 * sentence written across it ran out past its right-hand edge. Each line
	 * is centred on its own, which is what keeps a wrapped block looking
	 * deliberate rather than ragged.
	 */
	private void middle(GuiGraphicsExtractor graphics, String message, int left, int top,
			int right, int bottom) {
		List<net.minecraft.util.FormattedCharSequence> lines =
				font.split(Component.literal(message), right - left - PADDING * 2);
		int y = top + (bottom - top - lines.size() * font.lineHeight) / 2;
		for (var line : lines) {
			graphics.text(font, line, left + (right - left - font.width(line)) / 2, y,
					MUTED_COLOR);
			y += font.lineHeight;
		}
	}

	// ---------------------------------------------------------------- input

	/** @return true when the click was handled here */
	public boolean click(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
		// Focus follows the click: inside the box it takes typing, outside it
		// gives it back so Delete removes an element again.
		EditBox field = nameField();
		if (field != null) {
			boolean inside = inside(field, event.x(), event.y());
			field.setFocused(inside);
			if (inside) {
				// Handed the click itself, not just the focus: that is what
				// puts the caret where it was clicked and starts a
				// selection, so text can be dragged over and a double click
				// takes a word.
				field.mouseClicked(event, doubled);
				return true;
			}
		}
		if (codeField != null) {
			// The card's border, not the box inside it: the inset between
			// the two is part of the field as far as clicking goes, and
			// missing by two pixels reads as the box being broken.
			boolean inside = codeBox != null && !underFlyout(event.x(), event.y())
					&& event.x() >= codeBox.left() && event.x() < codeBox.right()
					&& event.y() >= codeBox.top() && event.y() < codeBox.bottom();
			codeField.setFocused(inside);
			if (inside) {
				// onClick rather than mouseClicked: that checks the widget's
				// own rectangle first, which is only the line of text, so a
				// press on the card's padding would be dropped and the caret
				// would not move.
				codeField.onClick(event, doubled);
				return true;
			}
		}
		double mouseX = event.x();
		double mouseY = event.y();
		// Over a panel drawn out above the preview, only that panel's own
		// controls are there to be pressed.
		boolean covered = underFlyout(mouseX, mouseY);
		for (int i = covered ? flyoutButtons : 0; i < buttons.size(); i++) {
			Button button = buttons.get(i);
			if (button.clipped() && !visible(button.top(), button.bottom())) {
				continue;
			}
			if (mouseX >= button.left() && mouseX < button.right()
					&& mouseY >= button.top() && mouseY < button.bottom()) {
				return act(button.id());
			}
		}
		if (covered) {
			return false;
		}
		for (Hit hit : hits) {
			if (!visible(hit.top(), hit.bottom())) {
				continue;
			}
			if (mouseX >= hit.left() && mouseX < hit.right()
					&& mouseY >= hit.top() && mouseY < hit.bottom()) {
				selected = hit.element();
				scroll = 0;
				scrollGlide.jump(0);
				closeDropdowns();
				// The boxes give up focus when an element is picked up. A
				// focused box owns the drag -- it is selecting text -- and
				// returns before the held element is tracked, so a box left
				// focused from an earlier click meant the element never
				// started moving: it stayed invisible on the pointer, since
				// it is only drawn once the drag has travelled.
				//
				// The field itself, not nameField(): that accessor only hands
				// back the box while a Name element is the selected one, and
				// selected has just been reassigned to the element being picked
				// up. Asking through it cleared the focus only when moving a
				// Name element -- picking up any other kind got null and left
				// the box focused, which is what still swallowed the drag.
				if (nameField != null) {
					nameField.setFocused(false);
				}
				if (codeField != null) {
					codeField.setFocused(false);
				}
				// Held rather than moved: a drag only begins once the pointer
				// has travelled, so a plain click still just selects.
				dragging = hit.element();
				dragFromX = (int) mouseX;
				dragFromY = (int) mouseY;
				dragMoved = false;
				return true;
			}
		}
		return false;
	}

	/** Whether a point is within a box's bounds. */
	private static boolean inside(EditBox box, double x, double y) {
		return x >= box.getX() && x < box.getX() + box.getWidth()
				&& y >= box.getY() && y < box.getY() + box.getHeight();
	}

	/**
	 * Tracks a held element, or extends a selection in a focused box.
	 *
	 * <p>Called while the button is down.
	 */
	public void drag(net.minecraft.client.input.MouseButtonEvent event,
			double dragX, double dragY) {
		// An element being held wins over a focused box. A box only owns a
		// drag when it is selecting text, and nothing is selecting text while
		// something is in the air -- picking one up drops the boxes' focus, so
		// a box still claiming it here is stale.
		if (dragging != null) {
			drag(event.x(), event.y());
			return;
		}
		// A box with focus owns the drag: it is selecting text, and nothing
		// on the tag is being moved.
		EditBox field = nameField();
		if (field != null && field.isFocused()) {
			field.mouseDragged(event, dragX, dragY);
			return;
		}
		if (codeField != null && codeField.isFocused()) {
			codeField.mouseDragged(event, dragX, dragY);
			return;
		}
		drag(event.x(), event.y());
	}

	/** Tracks a held element. Called while the button is down. */
	public void drag(double mouseX, double mouseY) {
		if (dragging == null) {
			return;
		}
		if (!dragMoved && (Math.abs(mouseX - dragFromX) > DRAG_SLOP
				|| Math.abs(mouseY - dragFromY) > DRAG_SLOP)) {
			dragMoved = true;
		}
	}

	/**
	 * Drops a dragged element wherever the pointer let go.
	 *
	 * @return true when a drop was handled here
	 */
	public boolean release(double mouseX, double mouseY) {
		if (dragging == null) {
			return false;
		}
		TagLayout.Element moved = dragging;
		boolean wasDrag = dragMoved;
		dragging = null;
		dragMoved = false;
		if (!wasDrag) {
			return false;
		}

		TagLayout.Row target = null;
		for (RowBand band : bands) {
			if (mouseY >= band.top() && mouseY < band.bottom()) {
				target = band.row();
				break;
			}
		}
		if (target == null) {
			return true;
		}

		// The name stays on the middle row, and a drop that would take it off
		// is refused the same way a drop outside the plate is: the element
		// goes back where it was rather than moving somewhere it cannot be.
		//
		// Its row is an invariant, not a preference. Centre on name measures
		// what sits either side of the name along the middle row, so a name
		// on an outer row leaves it centring on nothing, and the outer rows
		// are drawn offset from the middle one -- a name among them would be
		// shifted by a measurement taken of itself.
		if (!canHold(target, moved)) {
			return true;
		}

		// Placed by where it was dropped along the row rather than appended,
		// counted the same way the caret is positioned so the element lands
		// where the mark said it would.
		int at = 0;
		for (TagLayout.Element element : working.row(target)) {
			if (element == moved) {
				continue;
			}
			Hit hit = hitFor(element);
			if (hit != null && mouseX >= (hit.left() + hit.right()) / 2.0) {
				at++;
			}
		}

		working.elements.remove(moved);
		moved.row = target;
		insertAt(moved, target, at);
		changed();
		return true;
	}

	/**
	 * Whether a row may hold an element.
	 *
	 * <p>Asked by both the caret and the drop, so what the preview offers and
	 * what a release accepts cannot drift apart.
	 */
	private static boolean canHold(TagLayout.Row row, TagLayout.Element element) {
		return element.kind != TagLayout.Kind.NAME || row == TagLayout.Row.MIDDLE;
	}

	/** Puts an element at a place along its row, in the backing list. */
	private void insertAt(TagLayout.Element element, TagLayout.Row row, int at) {
		List<TagLayout.Element> existing = working.row(row);
		if (at >= existing.size()) {
			working.elements.add(element);
			return;
		}
		int index = working.elements.indexOf(existing.get(at));
		working.elements.add(index, element);
	}

	private Hit hitFor(TagLayout.Element element) {
		for (Hit hit : hits) {
			if (hit.element() == element) {
				return hit;
			}
		}
		return null;
	}

	/**
	 * Whether something drawn between these two rows is actually on screen.
	 *
	 * <p>Scrolling moves what is drawn but not what was recorded, so a control
	 * scrolled out of a panel still has coordinates -- ones that can fall on
	 * the tab row above or the footer below. Anything wholly outside the panels
	 * is treated as not there.
	 */
	private boolean visible(int top, int bottom) {
		return bottom > paneTop && top < paneBottom;
	}

	/**
	 * A slim bar down the inside edge of a panel that has more than it can show.
	 *
	 * <p>Drawn only while there is somewhere to scroll, so a panel that fits
	 * looks no different from before. Its only job is to say that scrolling
	 * will do something -- without it, a panel cut off at the bottom looks
	 * like the end of the list.
	 */
	private void drawScrollHint(GuiGraphicsExtractor graphics, int right, int top,
			int bottom, int offset, int max) {
		if (max <= 0) {
			return;
		}
		int height = bottom - top;
		if (height <= 0) {
			return;
		}
		int track = height - 4;
		// Proportional to how much is on show, with a floor so it stays
		// visible on a very long panel.
		int thumb = Math.max(12, track * height / (height + max));
		int travel = track - thumb;
		int y = top + 2 + (max == 0 ? 0 : travel * Math.min(offset, max) / max);
		graphics.fill(right - 4, top + 2, right - 2, bottom - 2, 0x30FFFFFF);
		graphics.fill(right - 4, y, right - 2, y + thumb, 0x80B9C4D0);
	}

	/**
	 * Scrolls whichever side panel the pointer is over.
	 *
	 * <p>Takes the pointer because the two panels scroll separately: without
	 * it the wheel always moved the right one, wherever the cursor was, and
	 * the settings panel could not be reached at all on a short window.
	 */
	public boolean scroll(double mouseX, double mouseY, double amount) {
		if (mouseY < paneTop || mouseY >= paneBottom) {
			return false;
		}
		int step = (int) (amount * 12);
		if (mouseX >= leftPaneLeft && mouseX < leftPaneRight) {
			if (leftScrollMax <= 0) {
				return false;
			}
			leftScroll = Math.clamp(leftScroll - step, 0, leftScrollMax);
			return true;
		}
		if (mouseX >= rightPaneLeft && mouseX < rightPaneRight) {
			if (scrollMax <= 0) {
				return false;
			}
			scroll = Math.clamp(scroll - step, 0, scrollMax);
			return true;
		}
		if (mouseX >= centreLeft && mouseX < centreRight) {
			if (centreScrollMax <= 0) {
				return false;
			}
			centreScroll = Math.clamp(centreScroll - step, 0, centreScrollMax);
			return true;
		}
		return false;
	}

	/** Runs whatever a button id means. */
	private boolean act(String id) {
		SpogTiersConfig config = SpogTiersClient.config();
		switch (id) {
			case "create" -> {
				remember();
				TagLayout.Element element =
						new TagLayout.Element(creating, TagLayout.Row.MIDDLE);
				working.elements.add(element);
				selected = element;
				changed();
			}
			case "delete" -> {
				// The name is not deletable. A tag without it draws no name
				// at all, and normalise puts one back on the next start --
				// so allowing the delete only meant losing whatever row and
				// position the name had, and getting a default one back.
				if (selected != null && deletable(selected)) {
					remember();
					working.elements.remove(selected);
					selected = null;
					changed();
				}
			}
			case "undo" -> {
				undo();
				changed();
			}
			case "revert" -> {
				// Back to how the tag was when the tab was opened, saved as
				// well: with edits committing immediately, undoing them has to
				// commit too or the file keeps the abandoned arrangement.
				remember();
				working = original.copy();
				selected = null;
				changed();
			}
			case "reset" -> {
				remember();
				working = TagLayout.defaults();
				selected = null;
				changed();
			}
			case "export" -> share();
			case "import" -> paste();
			case "clear" -> clear();
			case "toggle.enabled" -> {
				config.enabled = !config.enabled;
				config.save();
			}
			case "toggle.nametag" -> {
				config.showNametags = !config.showNametags;
				config.save();
			}
			case "toggle.tablist" -> {
				config.showTabList = !config.showTabList;
				config.save();
			}
			case "toggle.chat" -> {
				config.showInChat = !config.showInChat;
				config.save();
			}
			case "toggle.displays" -> {
				config.tagDisplays = !config.tagDisplays;
				config.save();
			}
			case "toggle.centre" -> {
				remember();
				working.centerOnName = !working.centerOnName;
				changed();
			}
			case "toggle.expand" -> {
				remember();
				working.autoExpand = !working.autoExpand;
				changed();
			}
			case "toggle.adjust" -> {
				remember();
				working.autoAdjustLines = !working.autoAdjustLines;
				changed();
			}
			case "toggle.lunarretired" -> {
				config.lunarRetired = !config.lunarRetired;
				config.save();
			}
			case "toggle.duplicates" -> {
				config.preventDuplicateTiers = !config.preventDuplicateTiers;
				config.save();
			}
			default -> {
				if (id.startsWith("char.") && selected != null) {
					selected.character = id.substring("char.".length());
					changed();
				} else if (id.startsWith("colour.") && selected != null) {
					selected.colour = Integer.parseInt(id.substring("colour.".length()));
					changed();
				} else {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * Commits the layout as it stands and tells the caller it moved.
	 *
	 * <p>Every edit saves at once, so the tag in the world matches the editor
	 * without anyone pressing anything. Revert is what puts it back, from the
	 * copy taken when the tab was opened.
	 */
	/**
	 * Empties the code box.
	 *
	 * <p>Its own button because clearing a couple of hundred characters by
	 * hand is a held Backspace, and because the box falls back to the
	 * clipboard when it is empty -- so emptying it is also how you tell
	 * Import to use what you have just copied.
	 */
	private void clear() {
		if (codeField != null) {
			codeField.setValue("");
			codeField.setFocused(true);
		}
		complaint = null;
	}

	/** Says something went well, in green. */
	private void report(String message) {
		complaint = message;
		complaintGood = true;
	}

	/** Says something was refused, in red. */
	private void refuse(String message) {
		complaint = message;
		complaintGood = false;
	}

	/**
	 * Puts a code for this tag and its settings on the clipboard.
	 *
	 * <p>The clipboard rather than a file or a screen full of text: a code is
	 * only useful once it is somewhere it can be sent to someone, and every
	 * way of sending it starts with a paste.
	 */
	private void share() {
		String code = LayoutCode.write(SpogTiersClient.config());
		if (code == null) {
			refuse("Could not build a code for this tag");
			return;
		}
		// Into the box as well as the clipboard: the box is where someone
		// looks to see that it worked, and having it there means it can be
		// re-copied by hand if the clipboard call went nowhere.
		if (codeField != null) {
			codeField.setValue(code);
		}
		Minecraft.getInstance().keyboardHandler.setClipboard(code);
		report("Code copied!");
	}

	/**
	 * Loads a tag from a code on the clipboard.
	 *
	 * <p>Read from the clipboard rather than typed into a box: the codes run
	 * to a couple of hundred characters, which nobody is going to retype, and
	 * anyone who has been sent one already has it copied.
	 *
	 * <p>The current tag is remembered first, so an import that turns out to
	 * be someone else's taste is one Undo away rather than a loss.
	 */
	private void paste() {
		// What is in the box, falling back to the clipboard when it is empty:
		// someone who has just copied a code can press Import without pasting
		// it first, and someone who typed one in gets theirs.
		String typed = codeField == null ? "" : codeField.getValue().trim();
		String code = typed.isEmpty()
				? Minecraft.getInstance().keyboardHandler.getClipboard() : typed;
		LayoutCode.Result result = LayoutCode.read(code);
		if (!result.ok()) {
			refuse(result.problem().message());
			return;
		}
		remember();
		SpogTiersConfig config = SpogTiersClient.config();
		String note = LayoutCode.apply(result.parts(), config);
		// Re-read from the config rather than trusting what went in: apply
		// normalises, so what is drawn has to be what was actually kept.
		working = config.tagLayout.copy();
		original = working.copy();
		selected = null;
		if (onChange != null) {
			onChange.run();
		}
		report(note == null ? "Tag imported" : note);
	}

	private void changed() {
		complaint = null;
		SpogTiersConfig config = SpogTiersClient.config();
		config.tagLayout = working.copy();
		config.save();
		if (onChange != null) {
			onChange.run();
		}
	}

	// ---------------------------------------------------------------- pieces

	/**
	 * How wide an element is drawn, its icon included.
	 *
	 * <p>The one measurement every part of the row uses -- centring, hit
	 * boxes and the dragged ghost -- so what is measured is always what is
	 * drawn.
	 */
	private int span(TagLayout.Element element) {
		if (element.kind == TagLayout.Kind.TIER) {
			Component icon = SpogTiersClient.config().showTagIcons ? icon(element) : null;
			int width = font.width(labelFor(element, tierFor(element)));
			if (icon != null) {
				width += font.width(icon) + font.width(" ");
			}
			return width + 6;
		}
		return font.width(preview(element)) + 6;
	}

	/** The text a tier element draws. */
	private String labelFor(TagLayout.Element element, Tier tier) {
		// The same shape the tag draws. The preview is one colour per element
		// rather than a component, so the marker is not blue here -- but its
		// text and width match, which is what the layout is judged on.
		if (SpogTiersClient.config().lunarRetired && tier.showsRetirement()) {
			return "(R) " + tier.bareLabel();
		}
		return tier.label();
	}

	/** The colour a tier element draws in. */
	private int colourFor(TagLayout.Element element) {
		return tierFor(element).color();
	}

	/** What an element reads as in the preview. */
	private String preview(TagLayout.Element element) {
		return switch (element.kind) {
			case NAME -> previewName.isBlank() ? "Player" : previewName;
			case REGION -> region();
			case SEPARATOR -> element.character;
			case TIER -> tierPreview(element);
		};
	}

	/** A tier's preview text, icon included, for measuring its width. */
	private String tierPreview(TagLayout.Element element) {
		Component icon = icon(element);
		String label = labelFor(element, tierFor(element));
		return icon != null && SpogTiersClient.config().showTagIcons
				? icon.getString() + " " + label : label;
	}

	/**
	 * The gamemodes a tier element may be set to.
	 *
	 * <p>One list ranks only its own; a Best element is not tied to a list, so
	 * it takes the union of every list's, which is what it will search.
	 */
	private List<Gamemode> modesFor(TierList list) {
		List<Gamemode> all = new ArrayList<>();
		for (TierList each : list != null ? List.of(list) : List.of(TierList.values())) {
			for (Gamemode mode : each.gamemodes()) {
				// Hole PvP is offered as a list of its own, not as one of
				// SubTiers' modes.
				if (mode != Gamemode.HOLE && !all.contains(mode)) {
					all.add(mode);
				}
			}
		}
		return all;
	}

	/** Any list that ranks this mode, for a Best element's artwork. */
	private TierList ownerOf(Gamemode mode) {
		for (TierList list : TierList.values()) {
			if (list.gamemodes().contains(mode)) {
				return list;
			}
		}
		return null;
	}

	/** The icon a tier element would draw, or null when it has none. */
	private Component icon(TagLayout.Element element) {
		TierList list = listFor(element);
		if (list == null) {
			return null;
		}
		Gamemode mode = element.gamemode;
		if (mode == null) {
			// The mode the tier on show actually came from, not the first the
			// list happens to declare: a Best element drawing an HT4 mace was
			// showing the axe icon because axe sorts first.
			mode = modeOf(list, element);
		}
		if (mode == null) {
			return null;
		}
		// The tag's own choice, so the preview shows what will be drawn: the
		// glyph a style puts in place of the artwork, and Hole PvP's pickaxe
		// rather than its shield logo.
		return TagRenderer.iconFor(list, mode);
	}

	/**
	 * Which list an element draws from.
	 *
	 * <p>A Best element has no list of its own, so it is the one holding the
	 * tier the preview is showing; before anything is cached there is nothing
	 * to go on, and the icon is left off rather than guessed at.
	 */
	private TierList listFor(TagLayout.Element element) {
		if (element.list() != null) {
			return element.list();
		}
		TagRenderer.Resolved shown = resolved(element);
		return shown == null ? null : shown.list();
	}

	/** The gamemode the shown tier came from, or null when it is not known. */
	private Gamemode modeOf(TierList list, TagLayout.Element element) {
		TagRenderer.Resolved shown = resolved(element);
		return shown == null ? null : shown.mode();
	}

	/**
	 * What the tag itself would draw for an element, or null when it draws
	 * nothing.
	 *
	 * <p>Asked of the renderer for the whole working layout, so the preview
	 * agrees with the nametag about which tier a Best element falls back to
	 * and which duplicate gives way. Resolving each element on its own drew
	 * every one of them as if it were alone in the tag, which showed two of
	 * a tier the nametag drew once.
	 */
	private TagRenderer.Resolved resolved(TagLayout.Element element) {
		if (previewPlayer == null || element == null) {
			return null;
		}
		return TagRenderer.resolveTiers(previewPlayer, working).get(element);
	}

	/**
	 * The tier an element would actually draw for the preview player.
	 *
	 * <p>Read from the cache and never fetched, since this runs on the render
	 * thread. Falls back to a stand-in only when nothing is known yet, so the
	 * row still has something to show and a width to measure.
	 */
	private Tier tierFor(TagLayout.Element element) {
		TagRenderer.Resolved shown = resolved(element);
		if (shown != null && shown.tier() != null) {
			return shown.tier();
		}
		return new Tier(1, Tier.Position.HIGH, false);
	}

	private int colour(TagLayout.Element element) {
		return switch (element.kind) {
			case NAME -> 0xFFFFFFFF;
			case REGION -> 0xFF89F19C;
			case SEPARATOR -> 0xFF000000 | element.colour;
			case TIER -> colourFor(element);
		};
	}

	/** The preview player's region where it is known, else a stand-in. */
	private String region() {
		if (previewPlayer == null) {
			return "EU";
		}
		String code = Regions.resolve(SpogTiersClient.cache().allLists(previewPlayer));
		return code.isEmpty() ? "EU" : code;
	}

	private void panel(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
		// The library's panel corner: these three fill the body of the
		// settings screen, so they round like the panels on every other tab.
		SporeDraw.roundedPanel(graphics, left, top, right, bottom,
				SporeTheme.PANEL_RADIUS, PANEL_FILL, PANEL_BORDER);
	}

	/** A one-pixel border, the same weight on every edge. */
	private void outline(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, int colour) {
		SporeDraw.roundedOutline(graphics, left, top, right, bottom,
				SporeTheme.CONTROL_RADIUS, colour);
	}

	/**
	 * The filled interior that an {@link #outline} is drawn around.
	 *
	 * <p>Paired with it so the two round by the same amount: a square fill
	 * under a rounded border shows its own corners poking out past the curve.
	 */
	private void filled(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom, int colour) {
		SporeDraw.roundedFill(graphics, left, top, right, bottom,
				SporeTheme.CONTROL_RADIUS, colour);
	}

	/** A divider between groups, inset from both edges of the panel. */
	private int rule(GuiGraphicsExtractor graphics, int left, int right, int y) {
		graphics.fill(left + PADDING, y + 2, right - PADDING, y + 3, PANEL_BORDER);
		return y + 9;
	}

	/** A button in the same style as Done and the rest of the screen. */
	private void pushButton(GuiGraphicsExtractor graphics, String label, int x, int y,
			int width, int mouseX, int mouseY, String id) {
		pushButton(graphics, label, x, y, width, mouseX, mouseY, id, true);
	}

	private void pushButton(GuiGraphicsExtractor graphics, String label, int x, int y,
			int width, int mouseX, int mouseY, String id, boolean clipped) {
		int height = 20;
		boolean hovered = mouseX >= x && mouseX < x + width
				&& mouseY >= y && mouseY < y + height;
		filled(graphics, x, y, x + width, y + height, hovered ? 0x8022303F : 0x60161B22);
		outline(graphics, x, y, x + width, y + height,
				hovered ? 0xA05B6B7D : PANEL_BORDER);
		graphics.text(font, Component.literal(label),
				x + (width - font.width(label)) / 2,
				y + (height - font.lineHeight) / 2, TEXT_COLOR);
		buttons.add(new Button(id, x, y, x + width, y + height, clipped));
	}

	/**
	 * How many fixed-width buttons fit across {@code width}, at least one and
	 * never more than {@code most}.
	 *
	 * <p>Never zero: a width too small even for one button still has to draw
	 * it, overhanging, rather than divide by zero or drop the control
	 * entirely. Somewhere to click beats nowhere.
	 */
	private static int fitPerRow(int width, int button, int gap, int most) {
		return Math.clamp((width + gap) / (button + gap), 1, most);
	}

	/**
	 * A button in the general tab's ON/OFF style: a dark tinted fill, a
	 * mid-brightness border and text in a light tint of the same hue.
	 *
	 * <p>Three shades of one colour rather than a solid block, which is what
	 * makes those switches read as controls rather than as coloured labels.
	 */
	private void colouredButton(GuiGraphicsExtractor graphics, String label, int x, int y,
			int width, int mouseX, int mouseY, String id, Tint tint, String explains) {
		int height = BUTTON_HEIGHT;
		boolean hovered = mouseX >= x && mouseX < x + width
				&& mouseY >= y && mouseY < y + height;
		filled(graphics, x, y, x + width, y + height, hovered ? tint.hovered() : tint.fill());
		outline(graphics, x, y, x + width, y + height,
				hovered ? tint.text() : tint.border());
		// Centred on the height the button used to be, so shortening it moved
		// the edge and not the word.
		graphics.text(font, Component.literal(label),
				x + (width - font.width(label)) / 2,
				y + (20 - font.lineHeight) / 2, tint.text());
		buttons.add(new Button(id, x, y, x + width, y + height, true));
		if (hovered && explains != null) {
			hoverButton = new Explained(explains, tint);
		}
	}





	/** The side of the icons the square editor buttons carry. */
	private static final int BUTTON_ICON = 16;

	/**
	 * A square button carrying an icon instead of a word, the icon drawn in
	 * the colour a label on the same tint would be.
	 *
	 * <p>The icon is {@code textures/gui/editor/<id>.png}: white artwork,
	 * tinted as it is drawn, so the one file serves any colour.
	 */
	private void iconButton(GuiGraphicsExtractor graphics, int x, int y, int size, int mouseX,
			int mouseY, String id, Tint tint, String explains) {
		boolean hovered = mouseX >= x && mouseX < x + size
				&& mouseY >= y && mouseY < y + size;
		filled(graphics, x, y, x + size, y + size, hovered ? tint.hovered() : tint.fill());
		outline(graphics, x, y, x + size, y + size, hovered ? tint.text() : tint.border());
		int inset = (size - BUTTON_ICON) / 2;
		graphics.blit(RenderPipelines.GUI_TEXTURED,
				Identifier.fromNamespaceAndPath(SpogTiers.MOD_ID, "textures/gui/editor/" + id + ".png"),
				x + inset, y + inset, 0.0f, 0.0f, BUTTON_ICON, BUTTON_ICON,
				BUTTON_ICON, BUTTON_ICON, tint.text());
		buttons.add(new Button(id, x, y, x + size, y + size, true));
		if (hovered && explains != null) {
			hoverButton = new Explained(explains, tint);
		}
	}

	/** A small square choice, lit when it is the current one. */
	private void pill(GuiGraphicsExtractor graphics, String label, int x, int y, int size,
			int mouseX, int mouseY, String id, boolean picked) {
		boolean hovered = mouseX >= x && mouseX < x + size
				&& mouseY >= y && mouseY < y + size;
		filled(graphics, x, y, x + size, y + size, hovered ? 0x8022303F : 0x60161B22);
		outline(graphics, x, y, x + size, y + size, picked ? ACCENT : PANEL_BORDER);
		graphics.text(font, Component.literal(label),
				x + (size - font.width(label)) / 2,
				y + (size - font.lineHeight) / 2, TEXT_COLOR);
		buttons.add(new Button(id, x, y, x + size, y + size, true));
	}

	/**
	 * The button that adds an element, in the same style as an ON switch.
	 *
	 * <p>Two bars thick rather than one, and built outward from the button's
	 * exact centre: an odd-width stroke on an even-width button sat a pixel
	 * off, which is what made it look askew.
	 */
	private void plus(GuiGraphicsExtractor graphics, int x, int y, int size,
			int mouseX, int mouseY) {
		boolean hovered = mouseX >= x && mouseX < x + size
				&& mouseY >= y && mouseY < y + size;
		filled(graphics, x, y, x + size, y + size, hovered ? GREEN.hovered() : GREEN.fill());
		outline(graphics, x, y, x + size, y + size, hovered ? GREEN.text() : GREEN.border());

		// Both strokes share one centre and one thickness, so the cross is
		// symmetrical whichever way it is measured.
		int thickness = 2;
		int arm = size / 2 - 4;
		int cx = x + size / 2;
		int cy = y + size / 2;
		int half = thickness / 2;
		graphics.fill(cx - arm, cy - half, cx + arm, cy + thickness - half, GREEN.text());
		graphics.fill(cx - half, cy - arm, cx + thickness - half, cy + arm, GREEN.text());
		buttons.add(new Button("create", x, y, x + size, y + size, true));
		if (hovered) {
			hoverButton = new Explained("Create element of this type", GREEN);
		}
	}


	/**
	 * The button that deletes the selected element, in the same style as an
	 * OFF switch.
	 *
	 * <p>The bin is drawn about the button's centre -- a handle, a lid and a
	 * body with two staves -- each piece placed from the middle out, so it is
	 * symmetrical whatever the button's size. Hovering lifts the lid off the
	 * body, so the icon answers the pointer as much as the panel behind it.
	 */
	private void trash(GuiGraphicsExtractor graphics, int x, int y, int size,
			int mouseX, int mouseY) {
		// Greyed while the selection cannot be deleted, but still in red:
		// a bin drawn in neutral grey reads as a different button, where a
		// dimmed red one reads as the same button turned off.
		boolean allowed = selected != null && deletable(selected);
		boolean hovered = allowed && mouseX >= x && mouseX < x + size
				&& mouseY >= y && mouseY < y + size;
		int fill = allowed ? (hovered ? RED.hovered() : RED.fill()) : dim(RED.fill());
		int border = allowed ? (hovered ? RED.text() : RED.border()) : dim(RED.border());
		filled(graphics, x, y, x + size, y + size, fill);
		outline(graphics, x, y, x + size, y + size, border);

		int ink = allowed ? RED.text() : dim(RED.text());
		int cx = x + size / 2;
		// A pixel below centre: the lid and handle sit above `top`, so
		// measuring from the middle left the bin riding high in its button.
		int top = y + size / 2 - 4;
		int lift = hovered ? 2 : 0;
		// Handle and lid rise together; the body stays where it is.
		graphics.fill(cx - 2, top - 2 - lift, cx + 2, top - 1 - lift, ink);
		graphics.fill(cx - 5, top - lift, cx + 5, top + 1 - lift, ink);
		graphics.fill(cx - 4, top + 2, cx + 4, top + 3, ink);
		graphics.fill(cx - 4, top + 2, cx - 3, top + 10, ink);
		graphics.fill(cx + 3, top + 2, cx + 4, top + 10, ink);
		graphics.fill(cx - 4, top + 9, cx + 4, top + 10, ink);
		graphics.fill(cx - 2, top + 4, cx - 1, top + 8, ink);
		graphics.fill(cx + 1, top + 4, cx + 2, top + 8, ink);
		if (allowed) {
			buttons.add(new Button("delete", x, y, x + size, y + size, true));
		}
		if (hovered) {
			hoverButton = new Explained("Delete selected element", RED);
		}
	}

	/**
	 * A colour at a third of its strength, for a control that cannot be used.
	 *
	 * <p>The alpha is dropped rather than the hue washed towards grey, so a
	 * disabled control keeps the colour that says which control it is.
	 */
	private static int dim(int colour) {
		int alpha = (colour >>> 24) / 3;
		return (alpha << 24) | (colour & 0xFFFFFF);
	}








	/**
	 * A labelled switch, returning the y to carry on from.
	 *
	 * <p>Ringed in white while the pointer is on it, as the config tab's
	 * switches and this editor's buttons already are.
	 */
	private int toggle(GuiGraphicsExtractor graphics, String label, boolean on, int x, int y,
			int right, int mouseX, int mouseY, String id) {
		int height = 16;
		int boxWidth = 22;
		int boxX = right - boxWidth;
		boolean hovered = overRow(mouseX, mouseY, x, right + PADDING, y);
		// The settings tabs' row highlight: the same band round the switch,
		// reaching four pixels past the row's text and switch each side.
		if (hovered) {
			SporeDraw.roundedFill(graphics, x - 4, y - 1, right + 4, y + height + 1,
					SporeTheme.CONTROL_RADIUS, SporeTheme.ROW_HOVER);
		}
		graphics.text(font, Component.literal(fit(label, boxX - 6 - x)), x, y + 4, LABEL_COLOR);
		SporeDraw.roundedFill(graphics, boxX, y + 2, boxX + boxWidth, y + height - 2,
				SporeTheme.SWITCH_RADIUS, on ? ON_FILL : OFF_FILL);
		int knob = on ? boxX + boxWidth - 10 : boxX + 2;
		SporeDraw.roundedFill(graphics, knob, y + 4, knob + 8, y + height - 4,
				SporeTheme.SWITCH_RADIUS, 0xFFFFFFFF);
		// Asked of overRow rather than of the painted box, because the whole
		// row takes the click here: ringing only on the box would leave most
		// of what is clickable saying nothing.
		if (hovered) {
			ring(graphics, boxX - 1, y + 1, boxX + boxWidth + 1, y + height - 1);
		}
		buttons.add(new Button(id, x, y, right, y + height, true));
		return y + height + 6;
	}

	/**
	 * A one-pixel outline, drawn just outside what it marks.
	 *
	 * <p>Four edges rather than a filled box: a ring has to leave the switch
	 * underneath it visible.
	 */
	private void ring(GuiGraphicsExtractor graphics, int left, int top, int right,
			int bottom) {
		// One step wider than the switch it rings, so it follows that corner
		// rather than cutting across it.
		SporeDraw.roundedOutline(graphics, left, top, right, bottom,
				SporeTheme.SWITCH_RADIUS + 1, 0xFFFFFFFF);
	}
}
