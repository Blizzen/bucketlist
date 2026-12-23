package online.blizzen.bucketlist;

import online.blizzen.bucketlist.detect.ScanResult;
import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.store.CollectionStore;
import online.blizzen.bucketlist.store.ServerKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionTrackerTest {

	private static final ServerKey HOME = server("home.net");
	private static final ServerKey AWAY = server("away.net");

	@TempDir
	Path config;
	private Settings settings;
	private CollectionStore store;
	private CollectionTracker tracker;
	private final List<Set<Integer>> announced = new ArrayList<>();

	private static ServerKey server(String host) {
		return ServerKey.multiplayer(host, host, 25565);
	}

	@BeforeEach
	void setUp() {
		settings = Settings.load(config);
		store = new CollectionStore(config);
		tracker = new CollectionTracker(config, settings, store, added -> announced.add(Set.copyOf(added)));
	}

	private static ScanResult scan(Integer... variants) {
		return new ScanResult(Set.of(variants), variants.length);
	}

	private Set<Integer> onDisk(ServerKey key) {
		CollectionStore other = new CollectionStore(config);
		other.open(key);
		return Set.copyOf(other.collectedVariants());
	}

	@Test
	void savesAtOnceAndAnnouncesABurstTogether() {
		tracker.enter(HOME);
		tracker.tick(scan(0), 1);
		assertEquals(Set.of(0), onDisk(HOME));
		tracker.record(scan(0, 1), 2); // a chest closing between two regular scans
		tracker.tick(scan(0, 256), 3);
		assertEquals(List.of(), announced);
		tracker.tick(scan(0, 256), 4);
		tracker.tick(scan(0, 256), 5);
		assertEquals(List.of(Set.of(0, 1, 256)), announced);
	}

	@Test
	void announcesALargeFindWithoutWaiting() {
		List<Integer> all = FishCatalog.types().get(0).leaves().stream().map(FishCatalog.Leaf::variant).toList();
		tracker.enter(HOME);
		tracker.tick(new ScanResult(Set.copyOf(all.subList(0, 63)), 63), 1);
		assertEquals(0, announced.size());
		tracker.tick(new ScanResult(Set.copyOf(all.subList(0, 64)), 64), 2);
		assertEquals(List.of(all.stream().limit(64).collect(Collectors.toSet())), announced);
	}

	@Test
	void joiningTheSamePlaceAgainChangesNothing() {
		tracker.enter(HOME);
		tracker.tick(scan(0), 1);
		tracker.enter(ServerKey.multiplayer("Home.net:25565", "Home.net", 25565));
		assertEquals(1, store.count());
		assertEquals(List.of(), announced);
		tracker.tick(scan(0), 2);
		assertEquals(List.of(Set.of(0)), announced);
	}

	@Test
	void leavingAnnouncesWhatIsPending() {
		tracker.enter(HOME);
		tracker.tick(scan(0), 1);
		tracker.leave();
		assertFalse(store.isOpen());
		assertEquals(List.of(Set.of(0)), announced);
		tracker.tick(scan(1), 2);
		assertFalse(tracker.record(scan(1), 2)); // nowhere to store it
		assertEquals(1, announced.size());
	}

	@Test
	void switchingPlacesKeepsThemApart() {
		tracker.enter(HOME);
		tracker.tick(scan(0), 1);
		tracker.enter(AWAY); // without a leave in between
		assertEquals(List.of(Set.of(0)), announced);
		tracker.tick(scan(1), 2);
		assertEquals(Set.of(0), onDisk(HOME));
		assertEquals(Set.of(1), onDisk(AWAY));
	}

	@Test
	void catchWhileTheFileCannotBeRead() throws IOException {
		tracker.enter(HOME);
		tracker.record(scan(0), 1);
		tracker.leave();
		announced.clear();
		// Something that cannot be read, on any system: a directory.
		Path file = config.resolve("bucketlist/home.net.json");
		Path real = Files.move(file, config.resolve("real"));
		Files.createDirectory(file);

		tracker.enter(HOME);
		tracker.tick(scan(0, 1), 2); // 0 looks new
		Files.delete(file);
		Files.move(real, file);
		tracker.tick(scan(0, 1), 3);
		assertEquals(List.of(Set.of(1)), announced);
		assertEquals(Set.of(0, 1), onDisk(HOME));
	}

	@Test
	void toastsCanBeTurnedOff() {
		settings.toasts = false;
		tracker.enter(HOME);
		assertTrue(tracker.record(scan(0), 1));
		tracker.leave();
		assertEquals(List.of(), announced);
	}
}
