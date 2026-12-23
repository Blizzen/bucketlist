package online.blizzen.bucketlist.detect;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtInt;
import net.minecraft.nbt.NbtLong;
import net.minecraft.nbt.NbtString;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CollectionScannerTest {

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	private static ItemStack bucket(int variant) {
		return bucket(NbtInt.of(variant));
	}

	private static ItemStack bucket(NbtElement variant) {
		NbtCompound nbt = new NbtCompound();
		nbt.put(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY, variant);
		ItemStack stack = new ItemStack(Items.TROPICAL_FISH_BUCKET);
		stack.set(DataComponentTypes.BUCKET_ENTITY_DATA, NbtComponent.of(nbt));
		return stack;
	}

	private static ItemStack shulker(ItemStack... contents) {
		ItemStack stack = new ItemStack(Items.SHULKER_BOX);
		stack.set(DataComponentTypes.CONTAINER, ContainerComponent.fromStacks(List.of(contents)));
		return stack;
	}

	private static ItemStack bundle(ItemStack... contents) {
		ItemStack stack = new ItemStack(Items.BUNDLE);
		stack.set(DataComponentTypes.BUNDLE_CONTENTS, new BundleContentsComponent(List.of(contents)));
		return stack;
	}

	private static Set<Integer> scan(int expectedBuckets, ItemStack stack) {
		Set<Integer> out = new HashSet<>();
		assertEquals(expectedBuckets, CollectionScanner.collect(stack, out, 0));
		return out;
	}

	@Test
	void readsBuckets() {
		assertEquals(Set.of(257), scan(1, bucket(257)));
		assertEquals(Set.of(), scan(0, new ItemStack(Items.TROPICAL_FISH_BUCKET))); // no variant stored
		assertEquals(Set.of(), scan(0, ItemStack.EMPTY));
	}

	@Test
	void readsShulkersAndBundles() {
		assertEquals(Set.of(0, 1), scan(3, shulker(bucket(0), ItemStack.EMPTY, bucket(1), bucket(1))));
		assertEquals(Set.of(256), scan(1, bundle(bucket(256))));
		assertEquals(Set.of(1, 256), scan(2, shulker(bucket(1), bundle(bucket(256)))));
	}

	@Test
	void ignoresImpossibleVariants() {
		assertEquals(Set.of(1), scan(1, shulker(bucket(2), bucket(-1), bucket(1))));
	}

	@Test
	void ignoresVariantsThatAreNotInts() { // so does the game, and makes it a random fish
		for (NbtElement tag : new NbtElement[] {NbtString.of("0"), NbtLong.of(1L << 32), new NbtCompound()}) {
			assertEquals(Set.of(), scan(0, bucket(tag)));
		}
	}

	@Test
	void stopsAtDepthLimit() {
		ItemStack nested = bucket(1);
		for (int i = 0; i < 50; i++) {
			nested = shulker(nested);
		}
		assertEquals(Set.of(), scan(0, nested));
	}
}
