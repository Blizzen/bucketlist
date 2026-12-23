package online.blizzen.bucketlist.variant;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The 22 predefined "named" tropical fish varieties — the curated, recognizable fish that
 * show a proper name in the bucket tooltip. This is the reachable sub-goal alongside the
 * full {@value TropicalFishVariant#TOTAL}.
 *
 * <p>Source of truth: {@code TropicalFishEntity.COMMON_VARIANTS} (decompiled 1.21.4). Each
 * entry is (size, pattern, baseColorId, patternColorId); color ids are vanilla
 * {@code DyeColor} ids (white=0 … black=15).
 */
public final class NamedVarieties {

	/**
	 * One named variety: its packed variant int and its English display name (hard-coded here,
	 * not looked up from the game's translations).
	 */
	public record Named(int variant, String name) {}

	/** The 22 named varieties, in vanilla {@code COMMON_VARIANTS} order. */
	public static final List<Named> LIST;

	/** Packed variant ints of the 22 named varieties. */
	public static final Set<Integer> PACKED;

	static {
		List<Named> list = new ArrayList<>();
		list.add(n(1, 1, 1, 7, "Anemone"));                 // stripey  / orange / gray
		list.add(n(1, 0, 7, 7, "Black Tang"));              // flopper  / gray   / gray
		list.add(n(1, 0, 7, 11, "Blue Tang"));              // flopper  / gray   / blue
		list.add(n(1, 5, 0, 7, "Butterflyfish"));           // clayfish / white  / gray
		list.add(n(0, 1, 11, 7, "Cichlid"));                // sunstreak/ blue   / gray
		list.add(n(0, 0, 1, 0, "Clownfish"));               // kob      / orange / white
		list.add(n(0, 5, 6, 3, "Cotton Candy Betta"));      // spotty   / pink   / light_blue
		list.add(n(1, 3, 10, 4, "Dottyback"));              // blockfish/ purple / yellow
		list.add(n(1, 5, 0, 14, "Emperor Red Snapper"));    // clayfish / white  / red
		list.add(n(0, 5, 0, 4, "Goatfish"));                // spotty   / white  / yellow
		list.add(n(1, 2, 0, 7, "Moorish Idol"));            // glitter  / white  / gray
		list.add(n(1, 5, 0, 1, "Ornate Butterflyfish"));    // clayfish / white  / orange
		list.add(n(0, 3, 9, 6, "Parrotfish"));              // dasher   / cyan   / pink
		list.add(n(0, 4, 5, 3, "Queen Angelfish"));         // brinely  / lime   / light_blue
		list.add(n(1, 4, 14, 0, "Red Cichlid"));            // betty    / red    / white
		list.add(n(0, 2, 7, 14, "Red Lipped Blenny"));      // snooper  / gray   / red
		list.add(n(1, 3, 14, 0, "Red Snapper"));            // blockfish/ red    / white
		list.add(n(1, 0, 0, 4, "Threadfin"));               // flopper  / white  / yellow
		list.add(n(0, 0, 14, 0, "Tomato Clownfish"));       // kob      / red    / white
		list.add(n(0, 1, 7, 0, "Triggerfish"));             // sunstreak/ gray   / white
		list.add(n(0, 3, 9, 4, "Yellowtail Parrotfish"));   // dasher   / cyan   / yellow
		list.add(n(1, 0, 4, 4, "Yellow Tang"));             // flopper  / yellow / yellow
		LIST = List.copyOf(list);

		Set<Integer> set = new HashSet<>();
		for (Named named : list) {
			set.add(named.variant());
		}
		PACKED = Set.copyOf(set);
	}

	private static Named n(int size, int pattern, int base, int patternColor, String name) {
		return new Named(new TropicalFishVariant(size, pattern, base, patternColor).pack(), name);
	}

	public static int total() {
		return LIST.size(); // 22
	}

	public static boolean isNamed(int packedVariant) {
		return PACKED.contains(packedVariant);
	}

	private NamedVarieties() {}
}
