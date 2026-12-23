package online.blizzen.bucketlist.store;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tries to lose progress: kills the game at, or fails, every single file operation. */
class CollectionStoreFaultTest {

	private static final ServerKey SERVER = server("example.com");
	/** 256 valid variants: small kobs. */
	private static final Set<Integer> MONTHS = IntStream.range(0, 256)
			.mapToObj(i -> (i / 16) << 16 | (i % 16) << 24).collect(Collectors.toUnmodifiableSet());
	private static final int NEW_A = 1, NEW_B = 256, NEW_C = 257;

	@TempDir
	Path root;
	private Path config;
	private Path dir;
	private Path main;
	private Path bak;
	private FaultFs fs;

	private static ServerKey server(String host) {
		return ServerKey.multiplayer(host, host, 25565);
	}

	@BeforeEach
	void setUp() throws IOException {
		fresh();
	}

	private void fresh() throws IOException {
		config = Files.createTempDirectory(root, "cfg");
		dir = Files.createDirectory(config.resolve("bucketlist"));
		main = dir.resolve("example.com.json");
		bak = dir.resolve("example.com.json.bak");
		fs = new FaultFs();
	}

	private interface Setup {
		void prepare() throws IOException;
	}

	private void ordinary() throws IOException {
		Files.writeString(main, json(2, MONTHS));
		Files.writeString(bak, json(2, MONTHS));
	}

	private void upgraded() throws IOException {
		Files.writeString(main, json(0, MONTHS));
	}

	private void damaged() throws IOException {
		Files.writeString(main, "\0\0\0\0");
		Files.writeString(bak, json(2, MONTHS));
	}

	private void oldFiles() throws IOException {
		Files.writeString(dir.resolve("example.com_25565.json"), json(0, MONTHS));
		Files.writeString(main, json(0, Set.of(NEW_C)));
	}

	private static String json(int format, Set<Integer> variants) {
		return "{" + (format == 0 ? "" : "\"format\":" + format + ",") + "\"variants\":{"
				+ new TreeSet<>(variants).stream().map(v -> "\"" + v + "\":1000").collect(Collectors.joining(",")) + "}}";
	}

	/** Join, catch, leave. Adds each catch to {@code saved} once the store has had its turn. */
	private void play(CollectionStore store, Set<Integer> saved) {
		store.open(SERVER);
		for (int fish : new int[] {NEW_A, NEW_B}) {
			store.markCollected(fish, 2000);
			store.saveIfDirty();
			saved.add(fish);
		}
		store.close();
	}

	private Set<Integer> nextSession() {
		CollectionStore store = new CollectionStore(config);
		store.open(SERVER);
		return new TreeSet<>(store.collectedVariants());
	}

	private String files() throws IOException {
		try (Stream<Path> f = Files.list(dir)) {
			return f.map(p -> p.getFileName() + " " + p.toFile().length()).sorted().toList().toString();
		}
	}

	private static Set<Integer> minus(Set<Integer> a, Set<Integer> b) {
		Set<Integer> r = new TreeSet<>(a);
		r.removeAll(b);
		return r;
	}

	private void check(List<String> lost, String when, Set<Integer> expected) throws IOException {
		String after = files();
		for (int session = 1; session <= 2; session++) {
			Set<Integer> missing = minus(expected, nextSession());
			if (!missing.isEmpty()) {
				lost.add("\n  " + when + ", leaving " + after + ": session " + session + " is missing " + missing.size());
			}
		}
	}

	/** Kills the game at every file operation, and then the next game at every one of its own. */
	private void killEverywhere(Setup setup) throws IOException {
		List<String> lost = new ArrayList<>();
		for (int first = 0, second = 0; ; ) {
			fresh();
			setup.prepare();
			Set<Integer> saved = new HashSet<>(MONTHS);
			String when = "killed at ";
			boolean firstDone = true;
			boolean secondDone = true;
			fs.kill(first);
			try {
				play(new CollectionStore(fs.wrap(config)), saved);
			} catch (FaultFs.Killed e) {
				firstDone = false;
				when += first + " [" + e.getMessage() + "]";
			}
			fs = new FaultFs();
			fs.kill(second);
			try {
				play(new CollectionStore(fs.wrap(config)), saved);
			} catch (FaultFs.Killed e) {
				secondDone = false;
				when += " and " + second + " [" + e.getMessage() + "]";
			}
			check(lost, when, saved);
			if (!secondDone) {
				second++;
			} else if (!firstDone) {
				first++;
				second = 0;
			} else {
				assertTrue(first > 10, "nothing was tested");
				break;
			}
		}
		assertEquals("[]", lost.toString());
	}

	@Test
	void killedDuringOrdinarySaves() throws IOException {
		killEverywhere(this::ordinary);
	}

	@Test
	void killedDuringTheFirstSaveAfterUpgrading() throws IOException {
		killEverywhere(this::upgraded);
	}

	@Test
	void killedWhileRecoveringFromTheBackup() throws IOException {
		killEverywhere(this::damaged);
	}

	@Test
	void killedWhileMergingOldFiles() throws IOException {
		killEverywhere(this::oldFiles);
	}

	private void failEverywhere(Setup setup) throws IOException {
		List<String> lost = new ArrayList<>();
		for (int step = 0; ; step++) {
			fresh();
			setup.prepare();
			fs.failOnce(step);
			CollectionStore store = new CollectionStore(fs.wrap(config));
			Set<Integer> expected = new HashSet<>(MONTHS);
			play(store, expected);
			store.saveIfDirty(); // a second later, in the menus
			if (fs.log.size() <= step) {
				assertTrue(step > 10, "nothing was tested");
				break;
			}
			check(lost, "failed at " + step + " [" + fs.log.get(step) + "]", expected);
		}
		assertEquals("[]", lost.toString());
	}

	@Test
	void anyOperationFailsOnce() throws IOException {
		failEverywhere(this::ordinary);
		failEverywhere(this::upgraded);
		failEverywhere(this::damaged);
		failEverywhere(this::oldFiles);
	}

	/** Windows: a virus scanner or backup program holds the file for a moment. */
	@Test
	void fileLockedWhileJoining() throws IOException {
		Files.writeString(main, json(2, MONTHS));
		fs.broken = (op, p) -> op.equals("read") && p.getFileName().toString().equals("example.com.json");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		store.open(SERVER);
		store.markCollected(NEW_A, 2000);
		store.saveIfDirty();
		assertEquals(json(2, MONTHS), Files.readString(main));
		assertEquals(Set.of(NEW_A), store.collectedVariants());
		fs.broken = (op, p) -> false;
		store.saveIfDirty();
		assertEquals(257, store.count());
		assertEquals(257, nextSession().size());
	}

	/** The disk is full when the player leaves, in two places, and one is visited again. */
	@Test
	void savedLaterAlthoughThePlayerLeft() throws IOException {
		ServerKey other = server("other.net");
		Files.writeString(main, json(2, MONTHS));
		fs.broken = (op, p) -> op.equals("write");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		store.open(SERVER);
		store.markCollected(NEW_A, 2000);
		store.open(other);
		store.markCollected(NEW_B, 2000);
		store.close();
		store.saveIfDirty();
		assertEquals(256, nextSession().size());

		store.open(SERVER);
		assertEquals(257, store.count());
		fs.broken = (op, p) -> false;
		store.saveIfDirty();
		assertEquals(257, nextSession().size());
		assertTrue(Files.readString(dir.resolve("other.net.json")).contains("\"" + NEW_B + "\": 2000"));
		int steps = fs.log.size();
		store.saveIfDirty();
		assertEquals(steps, fs.log.size(), "nothing is left to do");
	}

	/** The last attempt, when the game stops. */
	@Test
	void savedWhenTheGameStops() {
		fs.broken = (op, p) -> op.equals("write");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		store.open(SERVER);
		store.markCollected(NEW_A, 2000);
		store.close();
		fs.broken = (op, p) -> false;
		store.stop();
		assertEquals(Set.of(NEW_A), nextSession());
	}

	@Test
	void fullDiskDuringRecovery() throws IOException {
		damaged();
		fs.broken = (op, p) -> op.equals("write");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		store.open(SERVER);
		assertEquals(MONTHS, store.collectedVariants());
		store.stop();
		assertEquals(MONTHS, nextSession());
	}

	/** Only the backup cannot be read. That must not stop the saving, nor may it be overwritten. */
	@Test
	void unreadableBackup() throws IOException {
		Files.writeString(main, json(2, Set.of(NEW_C)));
		Files.writeString(bak, json(2, MONTHS));
		fs.broken = (op, p) -> op.equals("read") && p.getFileName().toString().endsWith(".bak");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		store.open(SERVER);
		store.markCollected(NEW_A, 2000);
		store.saveIfDirty();
		assertEquals(json(2, MONTHS), Files.readString(bak));
		assertTrue(Files.readString(main).contains("\"" + NEW_A + "\": 2000"));
		fs.broken = (op, p) -> false;
		store.saveIfDirty();
		assertEquals(258, store.count());
	}

	/** Making the backup fails although it could be read. */
	@Test
	void savesWithoutABackupIfItMust() throws IOException {
		ordinary();
		fs.broken = (op, p) -> op.equals("move") && p.getFileName().toString().equals("example.com.json");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		store.open(SERVER);
		store.markCollected(NEW_A, 2000);
		store.saveIfDirty();
		assertTrue(Files.readString(main).contains("\"" + NEW_A + "\": 2000"));
	}

	@Test
	void twoClientsOnOneFolder() throws IOException {
		Files.writeString(main, json(2, MONTHS));
		CollectionStore first = new CollectionStore(config);
		CollectionStore second = new CollectionStore(config);
		first.open(SERVER);
		second.open(SERVER);
		first.markCollected(NEW_A, 1);
		first.saveIfDirty();
		second.markCollected(NEW_B, 1);
		second.saveIfDirty();
		assertEquals(258, second.count());
		assertEquals(258, nextSession().size());

		// The worst timing: the second client replaced what the first one had just written.
		Files.writeString(main, json(2, MONTHS));
		Files.delete(bak);
		first.close();
		assertEquals(Set.of(), minus(Set.of(NEW_A), nextSession()));
	}

	@Test
	void bothFilesDamagedKeepsBoth() throws IOException {
		Files.writeString(main, "\0\0\0\0");
		String oneByteShort = json(2, MONTHS).substring(0, json(2, MONTHS).length() - 1);
		Files.writeString(bak, oneByteShort);
		CollectionStore store = new CollectionStore(config);
		play(store, new HashSet<>());
		assertEquals("\0\0\0\0", Files.readString(dir.resolve("example.com.json.corrupt")));
		assertEquals(oneByteShort, Files.readString(dir.resolve("example.com.json.bak.corrupt")));
		assertEquals(Set.of(NEW_A, NEW_B), nextSession());
	}

	@Test
	void leavesNoTemporaryFiles() throws IOException {
		fs.broken = (op, p) -> op.equals("write");
		CollectionStore store = new CollectionStore(fs.wrap(config));
		play(store, new HashSet<>());
		assertEquals("[]", files());
		fs.broken = (op, p) -> false;
		store.stop();
		assertFalse(files().contains(".tmp"), files());
	}
}
