package online.blizzen.bucketlist.ui;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import online.blizzen.bucketlist.BucketlistClient;
import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.ui.ScreenLayout.Rect;
import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;
import org.lwjgl.glfw.GLFW;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Plays the mod in the real client: collects fish in every way there is, looks at every view of
 * the collection screen at the smallest and most common window sizes, and reopens the world.
 * Then joins a real server on this machine, is kicked from it, rejoins, and leaves.
 *
 * <p>Fish are checked on the pixels of screenshots, which are left in
 * build/run/clientGameTest/screenshots; latest.png is the one that was checked last.
 */
public class BucketlistClientGameTest implements FabricClientGameTest {

	private static final List<Window> WINDOWS = List.of(new Window(320, 240), new Window(427, 240),
			new Window(480, 270), new Window(960, 540));
	private static final int KOB = 0;
	private static final int SUNSTREAK = 1;
	private static final int SNOOPER = 2;
	private static final int DASHER = 3;
	private static final int STRIPEY = 7;
	private static final int BLOCKFISH = 9;
	private static final int CLOWNFISH = NamedVarieties.PACKED.get(5); // a Kob
	private static final int ANEMONE = NamedVarieties.PACKED.get(0); // a Stripey

	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			world.getClientWorld().waitForChunksRender();
			waitForCount(context, 0, "a new world");
			collect(context, world);
			openAndCloseWithKey(context);
			context.runOnClient(client -> {
				client.options.getGuiScale().setValue(1);
				BucketlistClient.settings().missingOnly = false;
				BucketlistClient.settings().sideView = false;
				client.setScreen(new BucketlistScreen());
			});
			for (Window window : WINDOWS) {
				context.getInput().resizeWindow(window.w, window.h);
				ScreenLayout layout = ScreenLayout.of(window.w, window.h);
				waitFor(context, "the screen to fit the window", client -> onScreen(client, BucketlistScreen::layout).equals(layout));
				overview(context, layout, window);
				named(context, layout, window);
				grid(context, layout, window);
				previewPanel(context, layout, window);
				missing(context, layout, window);
			}
			context.setScreen(() -> null);
		}

		// Progress belongs to the world folder and survives a restart of the world.
		waitFor(context, "the collection to close", client -> !BucketlistClient.store().isOpen());
		try (TestSingleplayerContext world = save.open()) {
			waitForCount(context, 263, "the reopened world");
		}
		multiplayer(context);
	}

	private static void multiplayer(ClientGameTestContext context) {
		int old = variant(SUNSTREAK, 0, 0);
		int caught = variant(SUNSTREAK, 0, 1);
		Properties properties = new Properties();
		properties.setProperty("server-ip", "127.0.0.1"); // nobody else can join
		properties.setProperty("server-port", Integer.toString(prepareAddress(old)));
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties)) {
			server.connect(); // not to be closed: the kick ends it
			waitForExactly(context, Set.of(old), "joining a server v0.1.0 knew");
			onPlayer(server, player -> player.giveItemStack(bucket(caught)));
			waitForExactly(context, Set.of(old, caught), "a fish on the server");

			onPlayer(server, player -> {
				player.getInventory().clear(); // or the fish would be found again
				player.networkHandler.disconnect(Text.literal("Kicked by the test"));
			});
			waitFor(context, "the collection to close after a kick", client -> !BucketlistClient.store().isOpen());
			MinecraftServer minecraftServer = server.computeOnServer(s -> s);
			waitFor(context, "the server to have room again", client -> minecraftServer.getCurrentPlayerCount() == 0);

			try (TestServerConnection connection = server.connect()) {
				waitForExactly(context, Set.of(old, caught), "rejoining the server");
			}
			waitFor(context, "the collection to close after leaving", client -> !BucketlistClient.store().isOpen());
		}
	}

	/** Finds a free port, and leaves the file v0.1.0 would have written for a server there. */
	private static int prepareAddress(int variant) {
		try (ServerSocket socket = new ServerSocket(0)) {
			int port = socket.getLocalPort();
			Files.writeString(FabricLoader.getInstance().getConfigDir().resolve("bucketlist/localhost_" + port + ".json"),
					"{\"variants\":{\"" + variant + "\":5}}");
			return port;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Leaves a Clownfish, a Snooper, all Stripeys and the first five Blockfish in the collection. */
	private static void collect(ClientGameTestContext context, TestSingleplayerContext world) {
		onPlayer(world, player -> player.giveItemStack(bucket(CLOWNFISH)));
		waitForCount(context, 1, "a fish in the inventory");
		context.waitTicks(35); // a second scan without news, then the toast slides in
		context.takeScreenshot("toast-named");

		// A whole type inside shulker boxes, never opened.
		onPlayer(world, player -> {
			List<FishCatalog.Leaf> leaves = FishCatalog.types().get(STRIPEY).leaves();
			for (int i = 0; i < leaves.size(); i += 27) {
				ItemStack box = new ItemStack(Items.SHULKER_BOX);
				box.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(
						leaves.subList(i, Math.min(i + 27, leaves.size())).stream().map(l -> bucket(l.variant())).toList()));
				player.giveItemStack(box);
			}
		});
		waitForCount(context, 257, "shulker boxes in the inventory");
		context.waitTicks(35);
		context.takeScreenshot("toast-type");

		onPlayer(world, player -> {
			ItemStack bundle = new ItemStack(Items.BUNDLE);
			bundle.set(DataComponentTypes.BUNDLE_CONTENTS, new BundleContentsComponent(List.of(bucket(variant(SNOOPER, 0, 0)))));
			player.giveItemStack(bundle);
		});
		waitForCount(context, 258, "a bundle in the inventory");

		// Chests that are open for 4 ticks each, less than the scan interval.
		for (int n = 0; n < 5; n++) {
			ItemStack fish = bucket(variant(BLOCKFISH, 0, n));
			onPlayer(world, player -> {
				BlockPos pos = player.getBlockPos().up(3);
				player.getServerWorld().setBlockState(pos, Blocks.CHEST.getDefaultState());
				ChestBlockEntity chest = (ChestBlockEntity) player.getServerWorld().getBlockEntity(pos);
				chest.setStack(13, fish);
				player.openHandledScreen(chest);
			});
			context.waitForScreen(GenericContainerScreen.class);
			context.waitTicks(4);
			context.runOnClient(client -> client.player.closeHandledScreen());
			waitForCount(context, 259 + n, "a chest that was open briefly");
		}

		// The items to pick from in the creative inventory are not the player's.
		onPlayer(world, player -> player.changeGameMode(GameMode.CREATIVE));
		waitFor(context, "creative mode", client -> client.interactionManager.hasCreativeInventory());
		context.getInput().pressKey(options -> options.inventoryKey);
		context.waitForScreen(CreativeInventoryScreen.class);
		context.runOnClient(client -> {
			var palette = ((CreativeInventoryScreen) client.currentScreen).getScreenHandler();
			palette.itemList.set(0, bucket(variant(DASHER, 0, 0)));
			palette.scrollItems(0);
			check(palette.getSlot(0).getStack().isOf(Items.TROPICAL_FISH_BUCKET), "no fish in the creative palette");
		});
		context.waitTicks(25); // at least one scan
		context.runOnClient(client -> client.player.closeHandledScreen()); // and one more as it closes
		context.waitForScreen(null);
		check(count(context) == 263, "the creative palette was counted");
		onPlayer(world, player -> player.changeGameMode(GameMode.SURVIVAL));
	}

	private static void openAndCloseWithKey(ClientGameTestContext context) {
		KeyBinding key = KeyBinding.byId("key.bucketlist.open");
		context.runOnClient(client -> {
			key.setBoundKey(InputUtil.Type.KEYSYM.createFromCode(GLFW.GLFW_KEY_K));
			KeyBinding.updateKeysByCode();
		});
		context.getInput().pressKey(key);
		waitFor(context, "the key to open the screen", client -> client.currentScreen instanceof BucketlistScreen);
		context.getInput().pressKey(key);
		waitFor(context, "the key to close the screen", client -> client.currentScreen == null);
		context.waitTicks(2);
		context.runOnClient(client -> check(client.currentScreen == null, "the key press that closed the screen opened it again"));
	}

	private static void overview(ClientGameTestContext context, ScreenLayout layout, Window window) {
		click(context, layout.overviewButton());
		expectView(context, BucketlistScreen.VIEW_OVERVIEW);
		for (boolean side : new boolean[] {false, true}) {
			setSide(context, layout, side);
			for (int[] mouse : side ? window.anywhere() : window.corners()) {
				context.getInput().setCursorPos(mouse[0], mouse[1]);
				BufferedImage shot = look(context);
				for (int type = 0; type < TropicalFishVariant.TYPES; type++) {
					checkFish(shot, ScreenLayout.fishInCard(layout.cards().get(type)), side, false,
							name(type) + " in the overview", window, mouse);
				}
			}
			photograph(context, "overview-" + (side ? "side-" : "") + window);
		}

		// Nothing, one, a few and all of a type collected.
		BufferedImage shot = look(context);
		checkBar(shot, layout, SUNSTREAK, 0);
		checkBar(shot, layout, KOB, 1);
		checkBar(shot, layout, BLOCKFISH, 5);
		checkBar(shot, layout, STRIPEY, 256);

		click(context, layout.cards().get(DASHER));
		expectView(context, DASHER);
	}

	private static void named(ClientGameTestContext context, ScreenLayout layout, Window window) {
		click(context, layout.namedButton());
		expectView(context, BucketlistScreen.VIEW_NAMED);
		int hovered = 2;
		BufferedImage before = look(context);
		hover(context, layout.named().get(hovered));
		BufferedImage shot = photograph(context, "named-" + window);
		Rect row = layout.named().get(hovered);
		check(before.getRGB(row.x() + 1, row.y() + 1) != shot.getRGB(row.x() + 1, row.y() + 1), "a hovered named row looks the same");
		for (int i = 0; i < NamedVarieties.total(); i++) {
			checkFish(shot, ScreenLayout.fishInRow(layout.named().get(i)), true, false, "named fish " + i, window, null);
		}
	}

	private static void grid(ClientGameTestContext context, ScreenLayout layout, Window window) {
		setSide(context, layout, false);
		click(context, layout.tabs().get(BLOCKFISH));
		expectView(context, BLOCKFISH);
		BufferedImage shot = hoverCell(context, layout, variant(BLOCKFISH, 0, 6), false);
		check(brightness(shot, layout.cell(0, 4)) > 200, "a collected cell is not shown in full color");
		check(brightness(shot, layout.cell(0, 5)) < 100, "an uncollected cell is not dimmed");
		hoverCell(context, layout, variant(BLOCKFISH, 0, 4), true);

		click(context, layout.tabs().get(STRIPEY));
		expectView(context, STRIPEY);
		hoverCell(context, layout, ANEMONE, true);
		photograph(context, "grid-" + window);
	}

	/** Puts the mouse on a variant's cell and checks that the panel describes that variant. */
	private static BufferedImage hoverCell(ClientGameTestContext context, ScreenLayout layout, int variant, boolean collected) {
		TropicalFishVariant v = TropicalFishVariant.unpack(variant);
		hover(context, layout.cell(v.baseColor(), v.patternColor()));
		BufferedImage shot = look(context);
		int shown = context.computeOnClient(client -> onScreen(client, BucketlistScreen::shownVariant));
		check(shown == variant, "hovering " + v + " shows " + TropicalFishVariant.unpack(shown));
		Rect panel = layout.panel();
		Rect lastLine = new Rect(panel.x() + 3, panel.bottom() - 13, panel.w() - 6, 10);
		check(hasGreen(shot, lastLine) == collected, "wrong status of " + v);
		return shot;
	}

	/** The first fish of every type, which is white: only that stands out from the panel's background. */
	private static void previewPanel(ClientGameTestContext context, ScreenLayout layout, Window window) {
		for (boolean side : new boolean[] {false, true}) {
			setSide(context, layout, side);
			for (int type = 0; type < TropicalFishVariant.TYPES; type++) {
				click(context, layout.tabs().get(type));
				expectView(context, type);
				for (int[] mouse : side ? window.anywhere() : window.leftCorners()) { // away from the panel
					context.getInput().setCursorPos(mouse[0], mouse[1]);
					checkFish(look(context), layout.fishInPanel(), side, true, name(type) + " in the preview panel", window, mouse);
				}
			}
			photograph(context, "panel-" + (side ? "side-" : "") + window);
		}
	}

	private static void missing(ClientGameTestContext context, ScreenLayout layout, Window window) {
		click(context, layout.showButton());
		check(context.computeOnClient(client -> BucketlistClient.settings().missingOnly), "the Show button did nothing");

		click(context, layout.tabs().get(BLOCKFISH));
		expectView(context, BLOCKFISH);
		BufferedImage shot = photograph(context, "missing-grid-" + window);
		check(brightness(shot, layout.cell(0, 4)) < 100, "a collected cell is not empty in the Missing view");
		check(brightness(shot, layout.cell(0, 5)) > 200, "a missing cell is not shown in full color");

		click(context, layout.namedButton());
		expectView(context, BucketlistScreen.VIEW_NAMED);
		shot = photograph(context, "missing-named-" + window);
		for (int i = 0; i < NamedVarieties.total(); i++) {
			boolean collected = NamedVarieties.PACKED.get(i) == CLOWNFISH || NamedVarieties.PACKED.get(i) == ANEMONE;
			Rect box = ScreenLayout.fishInRow(layout.named().get(i));
			if (collected) {
				check(findFish(shot, box, false) == null, "collected named fish " + i + " is still in the Missing view at " + window);
			} else {
				checkFish(shot, box, true, false, "missing named fish " + i, window, null);
			}
		}

		click(context, layout.showButton());
		check(!context.computeOnClient(client -> BucketlistClient.settings().missingOnly), "the Show button did not switch back");
	}

	// Checks on pixels. At GUI scale 1 they are the layout's units.

	/** Checks that a fish is drawn, is not cut off, and sits in the middle of its box, using its room. */
	private static void checkFish(BufferedImage shot, Rect box, boolean side, boolean inPanel,
			String what, Window window, int[] mouse) {
		String where = what + " at " + window + (side ? ", side on" : ", mouse at " + mouse[0] + "," + mouse[1]);
		Rect fish = findFish(shot, box, inPanel);
		check(fish != null, "there is no " + where);
		int left = fish.x() - box.x();
		int top = fish.y() - box.y();
		int right = box.right() - fish.right();
		int bottom = box.bottom() - fish.bottom();
		where += ": " + fish + " in " + box;
		check(left > 0 && top > 0 && right > 0 && bottom > 0, "cut off: " + where);
		// The swinging tail of a turned fish is out of sight for a moment, which makes it look shorter.
		int slack = side ? 10 : 6;
		check(Math.abs(left - right) <= 3 + box.w() / slack && Math.abs(top - bottom) <= 3 + box.h() / slack, "off centre: " + where);
		// It is not larger in every pose because it needs some of the room when turned further.
		check(Math.max(fish.w() / (double) box.w(), fish.h() / (double) box.h()) >= 0.4, "too small: " + where);
	}

	/**
	 * The smallest rectangle around the fish in {@code box}, or null if there is none. Only squares of
	 * 2x2 pixels count: vanilla's paper-thin fins have a hidden edge that can show up as a stray pixel.
	 */
	private static Rect findFish(BufferedImage shot, Rect box, boolean inPanel) {
		int left = Integer.MAX_VALUE;
		int top = Integer.MAX_VALUE;
		int right = -1;
		int bottom = -1;
		for (int y = box.y(); y < box.bottom() - 1; y++) {
			for (int x = box.x(); x < box.right() - 1; x++) {
				if (isFish(shot, box, inPanel, x, y) && isFish(shot, box, inPanel, x + 1, y)
						&& isFish(shot, box, inPanel, x, y + 1) && isFish(shot, box, inPanel, x + 1, y + 1)) {
					left = Math.min(left, x);
					top = Math.min(top, y);
					right = Math.max(right, x + 2);
					bottom = Math.max(bottom, y + 2);
				}
			}
		}
		return right < 0 ? null : new Rect(left, top, right - left, bottom - top);
	}

	private static boolean isFish(BufferedImage shot, Rect box, boolean inPanel, int x, int y) {
		int color = shot.getRGB(x, y);
		// The world shines through the panel, but only up to a quarter of full brightness.
		// Elsewhere a row of pixels has one background color, which is also at the box's edge.
		return inPanel ? brightness(color) > 64 : color != shot.getRGB(box.x(), y);
	}

	private static void checkBar(BufferedImage shot, ScreenLayout layout, int type, int count) {
		Rect card = layout.cards().get(type);
		int start = card.x() + 6;
		int width = card.w() - 12;
		int filled = 0;
		while (filled < width && shot.getRGB(start + filled, card.bottom() - 5) != 0xFF101010) {
			filled++;
		}
		boolean ok = count == 0 ? filled == 0 : count == 256 ? filled == width : filled > 0 && filled < width;
		check(ok, "progress bar of " + count + " fish has " + filled + " of " + width + " pixels");
	}

	private static boolean hasGreen(BufferedImage shot, Rect area) {
		for (int y = area.y(); y < area.bottom(); y++) {
			for (int x = area.x(); x < area.right(); x++) {
				int color = shot.getRGB(x, y);
				if ((color >> 8 & 0xFF) - (color >> 16 & 0xFF) > 100) {
					return true;
				}
			}
		}
		return false;
	}

	/** Brightness of a grid cell's rim, which shows the base color. */
	private static int brightness(BufferedImage shot, Rect cell) {
		return brightness(shot.getRGB(cell.x() + 1, cell.y() + 1));
	}

	private static int brightness(int color) {
		return Math.max(color >> 16 & 0xFF, Math.max(color >> 8 & 0xFF, color & 0xFF));
	}

	// Input and waiting.

	/** A window size, and mouse positions that turn the fish as far as possible. */
	private record Window(int w, int h) {
		int[][] corners() {
			return new int[][] {{0, 0}, {0, h - 1}, {w - 1, 0}, {w - 1, h - 1}};
		}

		int[][] leftCorners() {
			return new int[][] {{0, 0}, {0, h - 1}};
		}

		int[][] anywhere() {
			return new int[][] {{0, 0}};
		}

		@Override
		public String toString() {
			return w + "x" + h;
		}
	}

	private static void setSide(ClientGameTestContext context, ScreenLayout layout, boolean side) {
		if (context.computeOnClient(client -> BucketlistClient.settings().sideView) != side) {
			click(context, layout.sideButton());
		}
		check(context.computeOnClient(client -> BucketlistClient.settings().sideView) == side, "the Side button did nothing");
	}

	private static void click(ClientGameTestContext context, Rect target) {
		hover(context, target);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
	}

	private static void hover(ClientGameTestContext context, Rect target) {
		context.getInput().setCursorPos(target.centerX(), target.y() + target.h() / 2);
	}

	/** Takes a screenshot to keep. */
	private static BufferedImage photograph(ClientGameTestContext context, String name) {
		return shoot(context, TestScreenshotOptions.of(name));
	}

	/** Takes a screenshot that the next look replaces. */
	private static BufferedImage look(ClientGameTestContext context) {
		return shoot(context, TestScreenshotOptions.of("latest").disableCounterPrefix());
	}

	private static BufferedImage shoot(ClientGameTestContext context, TestScreenshotOptions options) {
		context.runOnClient(client -> client.getToastManager().clear()); // they would cover the buttons
		Path file = context.takeScreenshot(options);
		try {
			return ImageIO.read(file.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static <T> T onScreen(MinecraftClient client, Function<BucketlistScreen, T> question) {
		check(client.currentScreen instanceof BucketlistScreen, "the collection screen is not open but " + client.currentScreen);
		return question.apply((BucketlistScreen) client.currentScreen);
	}

	private static void expectView(ClientGameTestContext context, int expected) {
		int view = context.computeOnClient(client -> onScreen(client, BucketlistScreen::view));
		check(view == expected, "expected view " + expected + ", got " + view);
	}

	private static void onPlayer(TestSingleplayerContext world, Consumer<ServerPlayerEntity> action) {
		onPlayer(world.getServer(), action);
	}

	private static void onPlayer(TestServerContext context, Consumer<ServerPlayerEntity> action) {
		context.runOnServer(server -> action.accept(server.getPlayerManager().getPlayerList().get(0)));
	}

	private static int count(ClientGameTestContext context) {
		return context.computeOnClient(client -> BucketlistClient.store().count());
	}

	private static void waitForCount(ClientGameTestContext context, int expected, String after) {
		waitFor(context, expected + " collected after " + after, client -> BucketlistClient.store().isOpen()
				&& BucketlistClient.store().count() == expected);
	}

	private static void waitForExactly(ClientGameTestContext context, Set<Integer> expected, String after) {
		waitFor(context, "exactly " + expected + " after " + after, client -> BucketlistClient.store().isOpen()
				&& BucketlistClient.store().collectedVariants().equals(expected));
	}

	private static void waitFor(ClientGameTestContext context, String what, Predicate<MinecraftClient> condition) {
		try {
			context.waitFor(condition);
		} catch (AssertionError e) {
			throw new AssertionError("Timed out waiting for " + what + "; " + count(context) + " collected", e);
		}
	}

	private static void check(boolean ok, String message) {
		if (!ok) {
			throw new AssertionError(message);
		}
	}

	private static String name(int type) {
		return TropicalFishVariant.typeName(type).getString();
	}

	private static int variant(int type, int baseColor, int patternColor) {
		return TropicalFishVariant.of(type, baseColor, patternColor).pack();
	}

	private static ItemStack bucket(int variant) {
		NbtCompound nbt = new NbtCompound();
		nbt.putInt(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY, variant);
		ItemStack stack = new ItemStack(Items.TROPICAL_FISH_BUCKET);
		stack.set(DataComponentTypes.BUCKET_ENTITY_DATA, NbtComponent.of(nbt));
		return stack;
	}
}
