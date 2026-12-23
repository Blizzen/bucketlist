package online.blizzen.bucketlist.gametest;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import online.blizzen.bucketlist.BucketlistClient;
import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.ui.BucketlistScreen;
import online.blizzen.bucketlist.variant.NamedVarieties;

import java.util.List;
import java.util.function.Consumer;

/**
 * Plays the mod in the real client: collects from the inventory, a shulker box and a chest that
 * is only open for a moment, reopens the world, and takes screenshots of the collection screen
 * at the smallest and most common window sizes (build/run/clientGameTest/screenshots).
 */
public class BucketlistClientGameTest implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			world.getClientWorld().waitForChunksRender();
			expectCount(context, 0);

			// Inventory.
			onPlayer(world, player -> player.giveItemStack(bucket(NamedVarieties.PACKED.get(5))));
			context.waitTicks(45);
			expectCount(context, 1);
			context.takeScreenshot("toast-named");

			// A whole type inside shulker boxes, never opened.
			onPlayer(world, player -> {
				List<FishCatalog.Leaf> leaves = FishCatalog.types().get(7).leaves();
				for (int i = 0; i < leaves.size(); i += 27) {
					ItemStack box = new ItemStack(Items.SHULKER_BOX);
					box.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(
							leaves.subList(i, Math.min(i + 27, leaves.size())).stream().map(l -> bucket(l.variant())).toList()));
					player.giveItemStack(box);
				}
			});
			context.waitTicks(45);
			expectCount(context, 257);
			context.takeScreenshot("toast-type");

			// Chests that are open for 4 ticks each, less than the scan interval.
			for (int n = 0; n < 5; n++) {
				ItemStack fish = bucket(FishCatalog.types().get(9).leaves().get(n).variant());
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
				context.waitTick();
				expectCount(context, 258 + n);
			}

			// Let the last toast appear, then keep all toasts out of the screenshots.
			context.waitTicks(45);
			context.runOnClient(client -> client.getToastManager().clear());
			context.setScreen(BucketlistScreen::new);
			int[][] sizes = {{320, 240}, {427, 240}, {480, 270}, {960, 540}};
			for (int[] size : sizes) {
				context.runOnClient(client -> client.options.getGuiScale().setValue(1));
				context.getInput().resizeWindow(size[0], size[1]);
				String name = size[0] + "x" + size[1];
				click(context, 10, 8); // Overview
				context.takeScreenshot("overview-" + name);
				click(context, 10, size[1] < 286 ? 20 : 30); // Named
				context.takeScreenshot("named-" + name);
				int[] tab = size[1] < 286 ? new int[] {size[0] / 2 - 80, 52} : new int[] {size[0] / 2 - 88, 70};
				click(context, tab[0], tab[1]); // Stripey
				// 6th row, 8th column of the grid, roughly
				context.getInput().setCursorPos(size[0] / 2.0 - 60, size[1] / 2.0);
				context.takeScreenshot("grid-" + name);
			}
			click(context, 960 - 50, 30); // Side: On
			context.takeScreenshot("grid-side-view");
			context.runOnClient(client -> check(BucketlistClient.settings().sideView, "side view button"));
			context.setScreen(() -> null);
		}

		// Progress belongs to the world folder and survives a restart of the world.
		context.waitFor(client -> !BucketlistClient.store().isOpen());
		try (TestSingleplayerContext world = save.open()) {
			expectCount(context, 262);
		}
	}

	private static void click(ClientGameTestContext context, double x, double y) {
		context.getInput().setCursorPos(x, y);
		context.getInput().pressMouse(0);
		context.waitTick();
	}

	private static void onPlayer(TestSingleplayerContext world, Consumer<ServerPlayerEntity> action) {
		world.getServer().runOnServer(server -> action.accept(server.getPlayerManager().getPlayerList().get(0)));
	}

	private static void expectCount(ClientGameTestContext context, int expected) {
		int count = context.computeOnClient(client -> BucketlistClient.store().count());
		check(count == expected, "expected " + expected + " collected, got " + count);
	}

	private static void check(boolean ok, String message) {
		if (!ok) {
			throw new AssertionError(message);
		}
	}

	private static ItemStack bucket(int variant) {
		NbtCompound nbt = new NbtCompound();
		nbt.putInt(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY, variant);
		ItemStack stack = new ItemStack(Items.TROPICAL_FISH_BUCKET);
		stack.set(DataComponentTypes.BUCKET_ENTITY_DATA, NbtComponent.of(nbt));
		return stack;
	}
}
