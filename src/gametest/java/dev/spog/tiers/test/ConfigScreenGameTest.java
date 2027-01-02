package dev.spog.tiers.test;

import dev.spog.tiers.client.gui.ConfigScreen;
import dev.spog.tiers.client.gui.CopyToast;
import dev.spog.tiers.data.Gamemode;
import dev.spog.tiers.data.TierList;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.Locale;

/**
 * Opens the settings screen and visits every tab in a real client.
 *
 * <p>The screen moved onto SporeUI, which means the four settings tabs are now
 * drawn by the library rather than by this mod, while the Tier Tagger tab is
 * still drawn by its own editor through the library's bare-tab hooks.
 * Compiling proves the call sites match; it proves nothing about whether the
 * panel still paints, because all of that happens inside
 * {@code extractRenderState}, which the compiler checks and never runs.
 *
 * <p>It asserts nothing about the pixels. A screenshot comparison would need
 * regenerating on every deliberate change, and what is worth catching here is
 * a screen that throws or lays out wrongly -- which is what looking at the
 * screenshots catches.
 */
public class ConfigScreenGameTest implements FabricClientGameTest {
	private static void check(boolean ok, String what) {
		if (!ok) {
			throw new AssertionError(what);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		// Built on the client thread: the constructor reaches
		// Minecraft.getInstance() for the font the nametag editor measures
		// with, which throws off it.
		ConfigScreen screen = context.computeOnClient(client -> new ConfigScreen(null));
		context.setScreen(() -> screen);
		context.waitForScreen(ConfigScreen.class);

		// GUI scale 1, so the panel is measured at the size a player on a
		// normal window sees. The harness runs an 854x480 window, which at the
		// default scale of 2 is only 427x240 logical -- short enough that
		// every tab overflows and the test would be screenshotting a scrollbar
		// rather than the layout.
		context.runOnClient(client -> {
			client.options.guiScale().set(1);
			client.resizeGui();
		});
		context.waitTicks(5);

		// A tierlist icon style takes that list's artwork wherever it has the
		// mode, and leaves a mode it lacks on the list the tier came from.
		context.runOnClient(client -> {
			var config = dev.spog.tiers.SpogTiersClient.config();
			var before = config.iconStyle;
			config.iconStyle = dev.spog.tiers.config.SpogTiersConfig.IconStyle.MCTIERS;
			try {
				check(dev.spog.tiers.client.ModeIcons.artworkList(TierList.PVPTIERS,
						Gamemode.SWORD) == TierList.MCTIERS, "MCTiers sword on PvPTiers");
				check(dev.spog.tiers.client.ModeIcons.artworkList(TierList.MCPVP,
						Gamemode.NETH_POT) == TierList.MCTIERS, "MCTiers neth pot on MCPvP");
				check(dev.spog.tiers.client.ModeIcons.artworkList(TierList.SUBTIERS,
						Gamemode.BED) == TierList.SUBTIERS, "SubTiers bed kept");
			} finally {
				config.iconStyle = before;
			}
		});

		// Partway through the wipe between two tabs, the boxed Tier Tagger among them.
		context.runOnClient(client -> screen.openTabForTest(ConfigScreen.Tab.NAMETAG));
		context.waitTick();
		context.takeScreenshot("spogtiers-wipe-to-tagger");
		context.waitTicks(20);
		context.runOnClient(client -> screen.openTabForTest(ConfigScreen.Tab.TAB));
		context.waitTick();
		context.takeScreenshot("spogtiers-wipe-from-tagger");
		context.waitTicks(20);
		// Everything after looks straight at a settled page.
		dev.spog.spore.ui.screen.Glide.enabled = false;

		for (ConfigScreen.Tab tab : ConfigScreen.Tab.values()) {
			context.runOnClient(client -> screen.openTabForTest(tab));
			context.waitTicks(5);
			context.takeScreenshot("spogtiers-" + tab.name().toLowerCase(Locale.ROOT));
		}

		// The pointer on a switch row of the tag editor's settings, so its row
		// highlight is seen.
		context.runOnClient(client -> screen.openTabForTest(ConfigScreen.Tab.NAMETAG));
		context.getInput().setCursorPos(80, 131);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-nametag-hover");

		// A short window, where all three of the editor's panes scroll once a
		// tier is picked: each caught gliding, then where it came to rest.
		context.getInput().resizeWindow(854, 200);
		context.waitTicks(5);
		context.getInput().setCursorPos(386, 97);
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		for (int x : new int[] {150, 427, 700}) {
			context.getInput().setCursorPos(x, 100);
			context.waitTicks(2);
			dev.spog.spore.ui.screen.Glide.enabled = true;
			context.getInput().scroll(-10);
			context.waitTick();
			context.takeScreenshot("spogtiers-pane-gliding-" + x);
			context.waitTicks(20);
			context.takeScreenshot("spogtiers-pane-glided-" + x);
			dev.spog.spore.ui.screen.Glide.enabled = false;
		}
		context.getInput().resizeWindow(854, 480);
		context.runOnClient(client -> screen.openTabForTest(ConfigScreen.Tab.GENERAL));
		context.waitTicks(5);
		context.runOnClient(client -> screen.openTabForTest(ConfigScreen.Tab.NAMETAG));
		context.waitTicks(5);

		// A narrower window, where the side panels give up width to the
		// preview and their labels are cut short to fit.
		context.getInput().resizeWindow(560, 480);
		context.getInput().setCursorPos(280, 470);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-nametag-narrow");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(5);

		// The default GUI scale on this window is too narrow for all three of
		// the editor's panels, so the side ones fold into tabs: shown folded,
		// then with each drawn out by the pointer on its tab.
		context.runOnClient(client -> {
			client.options.guiScale().set(2);
			client.resizeGui();
		});
		context.getInput().setCursorPos(427, 470);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-nametag-folded");
		context.getInput().setCursorPos(58, 240);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-nametag-folded-left");
		context.getInput().setCursorPos(796, 240);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-nametag-folded-right");
		// At this scale the tab row is wider than the panel: the wheel over it
		// scrolls it sideways to the tabs cut off on the right.
		context.getInput().setCursorPos(427, 40);
		context.getInput().scroll(-10);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-tabs-scrolled");
		// The toast a copy from the profile raises, shown over the config screen.
		context.runOnClient(client -> CopyToast.show("Username: _Spog"));
		context.waitTicks(20);
		context.takeScreenshot("spogtiers-copy-toast");
		// In a shorter window the Text Shadow dropdown sits at the bottom edge,
		// too low for its list to fit below, so the list opens upward instead.
		context.getInput().resizeWindow(854, 400);
		context.waitTicks(5);
		context.getInput().setCursorPos(100, 352);
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-dropdown-flipped");
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(5);
		context.runOnClient(client -> {
			client.options.guiScale().set(1);
			client.resizeGui();
		});
		context.waitTicks(5);

		// Tier Peek with a few tiers on, under each display, so both sets of
		// per-display settings and the switches in both states are seen.
		context.runOnClient(client -> {
			var config = dev.spog.tiers.SpogTiersClient.config();
			config.setPeeked(dev.spog.tiers.data.TierList.MCTIERS,
					dev.spog.tiers.data.Gamemode.SWORD, true);
			config.setPeeked(dev.spog.tiers.data.TierList.SUBTIERS,
					dev.spog.tiers.data.Gamemode.HOLE, true);
			config.tierPeekDisplay = dev.spog.tiers.config.SpogTiersConfig.TierPeekDisplay.IN_WORLD;
			screen.openTabForTest(ConfigScreen.Tab.TIER_PEEK);
		});
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-tier-peek-in-world");
		context.runOnClient(client -> dev.spog.tiers.SpogTiersClient.config().tierPeekDisplay =
				dev.spog.tiers.config.SpogTiersConfig.TierPeekDisplay.HUD);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-tier-peek-hud");

		// The Tiers table with one list unfolded and another shown whole in
		// Tier Peek, then a search by a gamemode's other name.
		context.runOnClient(client -> {
			var config = dev.spog.tiers.SpogTiersClient.config();
			config.setPeekedWhole(dev.spog.tiers.data.TierList.PVPTIERS, true);
			screen.expandForTest(dev.spog.tiers.data.TierList.MCTIERS);
			screen.expandForTest(dev.spog.tiers.data.TierList.PVPTIERS);
			screen.openTabForTest(ConfigScreen.Tab.TIER_LISTS);
		});
		// On the unfolded list's own row, so its frame is seen round the
		// highlight.
		context.getInput().setCursorPos(300, 179);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-tiers-expanded");
		// On its first gamemode, whose highlight should meet the line under
		// the list's row.
		context.getInput().setCursorPos(300, 198);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-tiers-first-mode");
		context.runOnClient(client -> screen.searchForTest("npot"));
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-tiers-search");
		context.runOnClient(client -> screen.searchForTest(""));

		// The pointer in the empty middle of the Tier Colors row and of a
		// tierlist row, so the screenshots show the whole row lighting up.
		context.runOnClient(client -> screen.openTabForTest(ConfigScreen.Tab.TIER_LISTS));
		context.getInput().setCursorPos(300, 156);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-hover-tierlist");
		context.getInput().setCursorPos(300, 68);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-hover-tier-colors");

		// The Tier Colors list open over the tierlist rows, with the pointer
		// on the list: nothing under it may light up.
		context.getInput().setCursorPos(750, 70);
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		context.getInput().setCursorPos(740, 112);
		context.waitTicks(5);
		context.takeScreenshot("spogtiers-list-over-rows");
		context.getInput().setCursorPos(750, 70);
		context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		context.getInput().setCursorPos(0, 0);

		// A profile's tooltips, following the pointer and then locked to what
		// they describe. Made-up ranks, so nothing depends on a live tierlist.
		java.util.UUID player = new java.util.UUID(0x4000L, 0x8000000000000001L);
		context.runOnClient(client -> {
			var tiers = new dev.spog.tiers.data.PlayerTiers(TierList.MCTIERS, "Tooltips",
					System.currentTimeMillis());
			tiers.region("NA");
			tiers.put(Gamemode.SWORD, dev.spog.tiers.data.Tier.parseLabel("HT1", 0));
			tiers.put(Gamemode.NETH_POT, dev.spog.tiers.data.Tier.parseLabel("LT3", 0));
			var cache = dev.spog.tiers.SpogTiersClient.cache();
			cache.put(player, TierList.MCTIERS, tiers);
			cache.markComplete(player);
		});
		context.setScreen(() -> new dev.spog.tiers.client.gui.ProfileScreen(
				new com.mojang.authlib.GameProfile(player, "Tooltips")));
		context.waitTicks(20);
		for (var style : dev.spog.tiers.config.SpogTiersConfig.TooltipStyle.values()) {
			context.runOnClient(client ->
					dev.spog.tiers.SpogTiersClient.config().tooltipStyle = style);
			int[][] spots = {{480, 96}, {480, 127}, {150, 56}, {233, 420}};
			for (int i = 0; i < spots.length; i++) {
				context.getInput().setCursorPos(spots[i][0], spots[i][1]);
				context.waitTicks(3);
				context.takeScreenshot("spogtiers-tooltip-" + style.name().toLowerCase(Locale.ROOT) + "-" + i);
			}
		}
		// Wider, where a tier's tooltip has room on the right of its card; in
		// the window above it has to take the left.
		context.getInput().resizeWindow(1280, 480);
		context.waitTicks(5);
		context.getInput().setCursorPos(770, 96);
		context.waitTicks(3);
		context.takeScreenshot("spogtiers-tooltip-right-wide");
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(5);
		context.runOnClient(client -> dev.spog.tiers.SpogTiersClient.config().tooltipStyle =
				dev.spog.tiers.config.SpogTiersConfig.TooltipStyle.UNLOCKED);
		context.getInput().setCursorPos(0, 0);

		// The harness requires the client to end on the title screen, so one
		// test cannot leave a screen open for the next to trip over.
		context.setScreen(TitleScreen::new);
		context.waitForScreen(TitleScreen.class);
	}
}
