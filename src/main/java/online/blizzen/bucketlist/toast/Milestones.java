package online.blizzen.bucketlist.toast;

import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a batch of newly collected variants completed. Pure logic, so it can be tested without
 * the game; {@link ToastQueue} turns it into toasts.
 *
 * @param rows  completed rows (one type + base color, all 16 pattern colors), each as the
 *              {@link TropicalFishVariant} of its first cell; rows of a type in {@code types}
 *              are left out
 * @param types completed type indexes
 * @param named whether the batch completed the 22 named varieties
 * @param all   whether the batch completed all variants
 */
public record Milestones(List<TropicalFishVariant> rows, List<Integer> types, boolean named, boolean all) {

	/** @param collected everything collected, already including {@code added} */
	public static Milestones of(Collection<Integer> added, Set<Integer> collected) {
		Set<Integer> rowKeys = new TreeSet<>();
		boolean addedNamed = false;
		for (int packed : added) {
			TropicalFishVariant v = TropicalFishVariant.unpack(packed);
			rowKeys.add(v.typeIndex() * TropicalFishVariant.COLORS + v.baseColor());
			addedNamed |= NamedVarieties.isNamed(packed);
		}

		List<Integer> types = new ArrayList<>();
		List<TropicalFishVariant> rows = new ArrayList<>();
		int checkedType = -1;
		for (int key : rowKeys) {
			int type = key / TropicalFishVariant.COLORS;
			if (type != checkedType) { // keys are sorted, so each type is checked once
				checkedType = type;
				if (typeComplete(type, collected)) {
					types.add(type);
				}
			}
			int base = key % TropicalFishVariant.COLORS;
			if (!types.contains(type) && rowComplete(type, base, collected)) {
				rows.add(cell(type, base, 0));
			}
		}
		return new Milestones(List.copyOf(rows), List.copyOf(types),
				addedNamed && collected.containsAll(NamedVarieties.PACKED),
				!added.isEmpty() && collected.size() >= TropicalFishVariant.TOTAL);
	}

	private static boolean typeComplete(int type, Set<Integer> collected) {
		for (int base = 0; base < TropicalFishVariant.COLORS; base++) {
			if (!rowComplete(type, base, collected)) {
				return false;
			}
		}
		return true;
	}

	private static boolean rowComplete(int type, int base, Set<Integer> collected) {
		for (int pattern = 0; pattern < TropicalFishVariant.COLORS; pattern++) {
			if (!collected.contains(cell(type, base, pattern).pack())) {
				return false;
			}
		}
		return true;
	}

	private static TropicalFishVariant cell(int type, int base, int patternColor) {
		return new TropicalFishVariant(type / TropicalFishVariant.PATTERNS, type % TropicalFishVariant.PATTERNS,
				base, patternColor);
	}
}
