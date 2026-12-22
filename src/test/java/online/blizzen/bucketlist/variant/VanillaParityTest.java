package online.blizzen.bucketlist.variant;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.util.DyeColor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Checks the hand-copied tables against the game itself. */
class VanillaParityTest {

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void namedVarietiesMatchVanillaInOrder() {
		List<Integer> vanilla = TropicalFishEntity.COMMON_VARIANTS.stream()
				.map(TropicalFishEntity.Variant::getId).toList();
		assertEquals(vanilla, NamedVarieties.PACKED);
		for (int i = 0; i < vanilla.size(); i++) {
			assertEquals(TropicalFishEntity.getToolTipForVariant(i), NamedVarieties.nameKey(vanilla.get(i)));
		}
		assertNull(NamedVarieties.nameKey(0));
	}

	@Test
	void typeAndColorNamesMatchVanilla() {
		for (int t = 0; t < TropicalFishVariant.TYPES; t++) {
			int packed = new TropicalFishVariant(t / 6, t % 6, 3, 9).pack();
			assertEquals(TropicalFishEntity.getVariety(packed).asString(),
					TropicalFishVariant.TYPE_NAMES[t].toLowerCase());
			assertEquals(DyeColor.byId(3), TropicalFishEntity.getBaseDyeColor(packed));
			assertEquals(DyeColor.byId(9), TropicalFishEntity.getPatternDyeColor(packed));
		}
		for (int c = 0; c < TropicalFishVariant.COLORS; c++) {
			assertEquals(DyeColor.byId(c).asString(),
					TropicalFishVariant.COLOR_NAMES[c].toLowerCase().replace(' ', '_'));
		}
	}
}
