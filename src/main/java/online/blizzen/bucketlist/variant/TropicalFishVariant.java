package online.blizzen.bucketlist.variant;

import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.text.Text;
import net.minecraft.util.DyeColor;

/**
 * A tropical fish variant: 2 body sizes x 6 patterns x 16 base colors x 16 pattern colors
 * = {@value #TOTAL} total combinations.
 *
 * <p>The "type" of a fish (its tab in the UI) is the (size, pattern) pair — 12 of them,
 * kob, sunstreak, ... clayfish, in the order of vanilla's {@code Variety} enum. Colors are
 * {@code DyeColor} ids.
 */
public record TropicalFishVariant(int size, int pattern, int baseColor, int patternColor) {
	private static final int SIZES = 2;
	private static final int PATTERNS = 6;

	public static final int COLORS = 16;
	public static final int TYPES = SIZES * PATTERNS;          // 12
	public static final int TOTAL = TYPES * COLORS * COLORS;   // 3072

	/** The variant of a type, given by its {@link #typeIndex()}. */
	public static TropicalFishVariant of(int typeIndex, int baseColor, int patternColor) {
		return new TropicalFishVariant(typeIndex / PATTERNS, typeIndex % PATTERNS, baseColor, patternColor);
	}

	/** Vanilla's name of a type, in the player's language. */
	public static Text typeName(int typeIndex) {
		return TropicalFishEntity.Variety.fromId(of(typeIndex, 0, 0).pack()).getText();
	}

	/** Vanilla's name of a color, in the player's language: the one in the bucket's tooltip. */
	public static Text colorName(int color) {
		return Text.translatable("color.minecraft." + DyeColor.byId(color).asString());
	}

	/**
	 * Packs into the integer carried by a Bucket of Tropical Fish in its
	 * {@code minecraft:bucket_entity_data} {@code BucketVariantTag}.
	 *
	 * <p>Layout: {@code size | pattern<<8 | baseColor<<16 | patternColor<<24}, the same as
	 * vanilla 1.21.4 {@code TropicalFishEntity.getVariantId}.
	 */
	public int pack() {
		return (size & 0xFF)
				| ((pattern & 0xFF) << 8)
				| ((baseColor & 0xFF) << 16)
				| ((patternColor & 0xFF) << 24);
	}

	public static TropicalFishVariant unpack(int packed) {
		return new TropicalFishVariant(
				packed & 0xFF,
				(packed >> 8) & 0xFF,
				(packed >> 16) & 0xFF,
				(packed >> 24) & 0xFF);
	}

	/** Whether a packed int is one of the {@value #TOTAL} real variants. Item data comes from the
	 *  server, so a custom item can carry anything. */
	public static boolean isValid(int packed) {
		TropicalFishVariant v = unpack(packed);
		return v.size < SIZES && v.pattern < PATTERNS && v.baseColor < COLORS && v.patternColor < COLORS;
	}

	/** Index in [0, 12): which (size, pattern) tab this variant belongs to. */
	public int typeIndex() {
		return size * PATTERNS + pattern;
	}
}
