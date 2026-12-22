package online.blizzen.bucketlist.fish;

import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FishCatalogTest {

	@Test
	void holdsEveryVariantOnce() {
		Set<Integer> seen = new HashSet<>();
		int named = 0;
		assertEquals(TropicalFishVariant.TYPES, FishCatalog.types().size());
		for (FishCatalog.Type type : FishCatalog.types()) {
			assertEquals(256, type.leaves().size());
			for (FishCatalog.Leaf leaf : type.leaves()) {
				assertTrue(seen.add(leaf.variant()), "duplicate " + leaf);
				TropicalFishVariant v = TropicalFishVariant.unpack(leaf.variant());
				assertEquals(type.index(), v.typeIndex());
				assertEquals(leaf.baseColor(), v.baseColor());
				assertEquals(leaf.patternColor(), v.patternColor());
				if (leaf.named()) {
					named++;
				}
			}
		}
		assertEquals(FishCatalog.totalVariants(), seen.size());
		assertEquals(22, named);
		assertEquals(22, NamedVarieties.total());
	}
}
