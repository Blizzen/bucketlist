package online.blizzen.bucketlist.variant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TropicalFishVariantTest {

	@Test
	void packsLikeVanilla() {
		// size | pattern<<8 | base<<16 | patternColor<<24
		assertEquals(0x07010101, new TropicalFishVariant(1, 1, 1, 7).pack());
		assertEquals(0, new TropicalFishVariant(0, 0, 0, 0).pack());
		assertEquals(0x0F0F0501, new TropicalFishVariant(1, 5, 15, 15).pack());
	}

	@Test
	void everyVariantRoundTripsAndIsValid() {
		int valid = 0;
		for (int size = 0; size < 2; size++) {
			for (int pattern = 0; pattern < 6; pattern++) {
				for (int base = 0; base < 16; base++) {
					for (int pc = 0; pc < 16; pc++) {
						TropicalFishVariant v = new TropicalFishVariant(size, pattern, base, pc);
						assertEquals(v, TropicalFishVariant.unpack(v.pack()));
						assertTrue(TropicalFishVariant.isValid(v.pack()));
						valid++;
					}
				}
			}
		}
		assertEquals(TropicalFishVariant.TOTAL, valid);
	}

	@Test
	void rejectsImpossibleVariants() {
		assertFalse(TropicalFishVariant.isValid(2)); // size 2
		assertFalse(TropicalFishVariant.isValid(6 << 8)); // small + pattern 6 is not "Flopper"
		assertFalse(TropicalFishVariant.isValid(16 << 16));
		assertFalse(TropicalFishVariant.isValid(16 << 24));
		assertFalse(TropicalFishVariant.isValid(-1));
	}

	@Test
	void describes() {
		assertEquals("Flopper · Red / White", new TropicalFishVariant(1, 0, 14, 0).describe());
		assertEquals("Variant #2", TropicalFishVariant.unpack(2).describe());
	}
}
