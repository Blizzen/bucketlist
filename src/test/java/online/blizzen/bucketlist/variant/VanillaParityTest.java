package online.blizzen.bucketlist.variant;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Language;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks what this mod knows of the game's fish, and the names it takes from there, against the game itself. */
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
	void typesAndColorsAreInVanillasOrder() {
		for (int t = 0; t < TropicalFishVariant.TYPES; t++) {
			int packed = TropicalFishVariant.of(t, 3, 9).pack();
			assertEquals(TropicalFishEntity.Variety.values()[t], TropicalFishEntity.getVariety(packed));
			assertEquals(TropicalFishEntity.getVariety(packed).getText(), TropicalFishVariant.typeName(t));
			assertEquals(DyeColor.byId(3), TropicalFishEntity.getBaseDyeColor(packed));
			assertEquals(DyeColor.byId(9), TropicalFishEntity.getPatternDyeColor(packed));
		}
	}

	/** Outside the client, texts are in the English of the game's own en_us.json. */
	@Test
	void everyNameIsInTheGamesLanguageFile() {
		Set<String> names = new HashSet<>();
		for (int t = 0; t < TropicalFishVariant.TYPES; t++) {
			names.add(english(TropicalFishVariant.typeName(t)));
		}
		for (int c = 0; c < TropicalFishVariant.COLORS; c++) {
			names.add(english(TropicalFishVariant.colorName(c)));
		}
		for (int variant : NamedVarieties.PACKED) {
			names.add(english(Text.translatable(NamedVarieties.nameKey(variant))));
		}
		assertEquals(12 + 16 + 22, names.size());

		assertEquals("Kob", english(TropicalFishVariant.typeName(0)));
		assertEquals("Flopper", english(TropicalFishVariant.typeName(6)));
		assertEquals("Clayfish", english(TropicalFishVariant.typeName(11)));
		assertEquals("White", english(TropicalFishVariant.colorName(0)));
		assertEquals("Light Blue", english(TropicalFishVariant.colorName(3)));
		assertEquals("Light Gray", english(TropicalFishVariant.colorName(8)));
		assertEquals("Clownfish", english(Text.translatable(NamedVarieties.nameKey(NamedVarieties.PACKED.get(5)))));
	}

	private static String english(Text name) {
		String key = ((TranslatableTextContent) name.getContent()).getKey();
		assertTrue(Language.getInstance().hasTranslation(key), key);
		return name.getString();
	}
}
