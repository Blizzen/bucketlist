package online.blizzen.bucketlist.toast;

import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MilestonesTest {

	private static List<Integer> type(int t) {
		return FishCatalog.types().get(t).leaves().stream().map(FishCatalog.Leaf::variant).toList();
	}

	@Test
	void rowCompletesOnItsLastVariant() {
		List<Integer> row = type(7).subList(16, 32); // Stripey, orange base
		assertEquals(List.of(), Milestones.of(row.subList(0, 15), Set.copyOf(row.subList(0, 15))).rows());
		Milestones m = Milestones.of(List.of(row.get(15)), Set.copyOf(row));
		assertEquals(List.of(new TropicalFishVariant(1, 1, 1, 0)), m.rows());
		assertEquals(List.of(), m.types());
	}

	@Test
	void rowFinishedEarlierIsNotReportedAgain() {
		Set<Integer> collected = new HashSet<>(type(0).subList(0, 16));
		collected.add(type(0).get(16));
		assertEquals(List.of(), Milestones.of(List.of(type(0).get(16)), collected).rows());
	}

	@Test
	void typeReplacesItsRows() {
		Set<Integer> collected = new HashSet<>(type(3));
		collected.addAll(type(4).subList(0, 16));
		Milestones m = Milestones.of(collected, collected);
		assertEquals(List.of(3), m.types());
		assertEquals(1, m.rows().size()); // only the other type's row
		assertFalse(m.named());
		assertFalse(m.all());
	}

	@Test
	void namedCompletesOnlyWithANamedCatch() {
		Set<Integer> collected = new HashSet<>(NamedVarieties.PACKED);
		assertTrue(Milestones.of(List.of(NamedVarieties.PACKED.get(3)), collected).named());
		collected.add(0);
		assertFalse(Milestones.of(List.of(0), collected).named());
	}

	@Test
	void everything() {
		Set<Integer> all = new HashSet<>();
		for (int t = 0; t < TropicalFishVariant.TYPES; t++) {
			all.addAll(type(t));
		}
		assertTrue(Milestones.of(List.of(0), all).all());
		all.remove(1);
		assertFalse(Milestones.of(List.of(0), all).all());
	}

	@Test
	void everyGoalIsReportedOnceWhateverTheOrder() {
		List<Integer> all = new ArrayList<>();
		FishCatalog.types().forEach(t -> t.leaves().forEach(l -> all.add(l.variant())));
		Random random = new Random(1);
		for (int run = 0; run < 10; run++) {
			Collections.shuffle(all, random);
			Set<Integer> collected = new HashSet<>();
			List<Object> reported = new ArrayList<>();
			for (int i = 0; i < all.size(); ) {
				List<Integer> batch = all.subList(i, Math.min(all.size(), i + 1 + random.nextInt(80)));
				i += batch.size();
				collected.addAll(batch);
				Milestones m = Milestones.of(batch, collected);
				reported.addAll(m.rows());
				reported.addAll(m.types());
				if (m.named()) {
					reported.add("named");
				}
				if (m.all()) {
					reported.add("all");
				}
			}
			assertEquals(Set.copyOf(reported).size(), reported.size());
			assertTrue(reported.containsAll(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, "named", "all")));
		}
	}
}
