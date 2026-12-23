package online.blizzen.bucketlist.detect;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.screen.slot.Slot;
import online.blizzen.bucketlist.variant.TropicalFishVariant;

import java.util.HashSet;
import java.util.Set;

/**
 * Deep-scan detector. Gathers the tropical-fish variants the player currently has access to:
 *
 * <ul>
 *   <li>player inventory (main + offhand) — their real possessions</li>
 *   <li>the contents of a genuinely open container screen (ender chest, stash chests, ...) —
 *       but never the <b>creative inventory palette</b>, which shows items the player does
 *       not actually own</li>
 *   <li>the contents of any shulker box or bundle found in the above, including a bundle in a
 *       shulker box (readable without opening them)</li>
 * </ul>
 */
public final class CollectionScanner {

	/** Vanilla needs 2 (a bundle in a shulker box). Bounded because item data comes from the
	 *  server. */
	private static final int MAX_DEPTH = 3;

	/** Scans the player's inventory and the open container, if any. */
	public ScanResult scan(MinecraftClient client) {
		return scan(client, client.currentScreen);
	}

	/** As {@link #scan(MinecraftClient)}, for a screen that may no longer be the current one. */
	public ScanResult scan(MinecraftClient client, Screen screen) {
		ClientPlayerEntity player = client.player;
		if (player == null) {
			return ScanResult.EMPTY;
		}

		Set<Integer> variants = new HashSet<>();
		int bucketStacks = 0;

		// Real possessions.
		PlayerInventory inv = player.getInventory();
		for (ItemStack stack : inv.main) {
			bucketStacks += collect(stack, variants, 0);
		}
		for (ItemStack stack : inv.offHand) {
			bucketStacks += collect(stack, variants, 0);
		}

		// A genuinely open container (chest / ender chest / barrel / ...). Excludes the
		// creative inventory, whose slots are a palette of items the player does not own.
		if (screen instanceof HandledScreen<?> handledScreen && !(screen instanceof CreativeInventoryScreen)) {
			for (Slot slot : handledScreen.getScreenHandler().slots) {
				if (slot.inventory != inv) { // every container screen also shows the player's own slots
					bucketStacks += collect(slot.getStack(), variants, 0);
				}
			}
		}

		return new ScanResult(variants, bucketStacks);
	}

	/** Adds the variants in {@code stack} and in anything it contains to {@code out}; returns
	 *  how many fish buckets were seen. Reads the stacks in place: this runs over every slot
	 *  of a chest full of shulker boxes, so it must not copy them. */
	static int collect(ItemStack stack, Set<Integer> out, int depth) {
		if (stack == null || stack.isEmpty()) {
			return 0;
		}

		if (stack.isOf(Items.TROPICAL_FISH_BUCKET)) {
			NbtComponent data = stack.get(DataComponentTypes.BUCKET_ENTITY_DATA);
			if (data != null) {
				@SuppressWarnings("deprecation") // read-only use, avoids copying the NBT
				NbtCompound nbt = data.getNbt();
				if (nbt.contains(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY, NbtElement.INT_TYPE)) {
					int variant = nbt.getInt(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY);
					if (TropicalFishVariant.isValid(variant)) {
						out.add(variant);
						return 1;
					}
				}
			}
			return 0;
		}

		if (depth >= MAX_DEPTH) {
			return 0;
		}
		int buckets = 0;
		ContainerComponent container = stack.get(DataComponentTypes.CONTAINER);
		if (container != null) {
			for (ItemStack inner : container.iterateNonEmpty()) {
				buckets += collect(inner, out, depth + 1);
			}
		}
		BundleContentsComponent bundle = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
		if (bundle != null) {
			for (ItemStack inner : bundle.iterate()) {
				buckets += collect(inner, out, depth + 1);
			}
		}
		return buckets;
	}
}
