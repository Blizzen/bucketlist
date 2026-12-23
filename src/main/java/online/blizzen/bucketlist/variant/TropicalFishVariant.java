package online.blizzen.bucketlist.variant;

/**
 * A tropical fish variant: 2 body sizes x 6 patterns x 16 base colors x 16 pattern colors
 * = {@value #TOTAL} total combinations.
 *
 * <p>The "type" of a fish (its tab in the UI) is the (size, pattern) pair — 12 of them,
 * named kob/sunstreak/.../clayfish.
 */
public record TropicalFishVariant(int size, int pattern, int baseColor, int patternColor) {
	public static final int SIZES = 2;
	public static final int PATTERNS = 6;
	public static final int COLORS = 16;
	public static final int TYPES = SIZES * PATTERNS;          // 12
	public static final int TOTAL = TYPES * COLORS * COLORS;   // 3072

	/** Type names indexed by {@link #typeIndex()} (Variety enum order). */
	public static final String[] TYPE_NAMES = {
			"Kob", "Sunstreak", "Snooper", "Dasher", "Brinely", "Spotty",
			"Flopper", "Stripey", "Glitter", "Blockfish", "Betty", "Clayfish"
	};

	/** Dye-color names indexed by DyeColor id (0..15). */
	public static final String[] COLOR_NAMES = {
			"White", "Orange", "Magenta", "Light Blue", "Yellow", "Lime", "Pink", "Gray",
			"Light Gray", "Cyan", "Purple", "Blue", "Brown", "Green", "Red", "Black"
	};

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

	/** Human-readable description, e.g. "Flopper · Red / White". Falls back to the raw
	 *  packed int if a field is out of the normal range (malformed bucket data). */
	public String describe() {
		if (!isValid(pack())) {
			return "Variant #" + pack();
		}
		return TYPE_NAMES[typeIndex()] + " · " + COLOR_NAMES[baseColor] + " / " + COLOR_NAMES[patternColor];
	}
}
