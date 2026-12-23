package online.blizzen.bucketlist.store;

import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.variant.NamedVarieties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionStoreTest {

	private static final ServerKey SERVER = ServerKey.multiplayer("example.com");

	@TempDir
	Path config;
	private Path dir;
	private Path file;
	private CollectionStore store;

	@BeforeEach
	void setUp() throws IOException {
		dir = Files.createDirectories(config.resolve("bucketlist"));
		file = dir.resolve("example.com.json");
		store = new CollectionStore(config);
	}

	private void collect(ServerKey key, int... variants) {
		store.open(key);
		for (int v : variants) {
			store.markCollected(v, 1000L + v);
		}
		store.close();
	}

	private Set<Integer> reopen(ServerKey key) {
		store = new CollectionStore(config);
		store.open(key);
		return Set.copyOf(store.collectedVariants());
	}

	@Test
	void savesPerServer() {
		collect(SERVER, 0, 1);
		collect(ServerKey.multiplayer("other.net"), 256);
		assertEquals(Set.of(0, 1), reopen(SERVER));
		assertEquals(Set.of(256), reopen(ServerKey.multiplayer("other.net")));
	}

	@Test
	void countsAndRejects() {
		store.open(SERVER);
		int named = NamedVarieties.PACKED.get(0); // a Stripey
		assertTrue(store.markCollected(named, 1));
		assertFalse(store.markCollected(named, 2));
		assertFalse(store.markCollected(2, 1)); // not a real variant
		assertEquals(1, store.count());
		assertEquals(1, store.namedCount());
		assertEquals(1, store.typeCount(7));
		store.close();
		assertEquals(0, store.count());
		assertEquals(0, store.namedCount());
		assertEquals(0, store.typeCount(7));
	}

	@Test
	void readsFilesFromEarlierBuilds() throws IOException {
		Files.writeString(file, "{ \"variants\": { \"0\": 5, \"junk\": 6, \"99\": 7, \"1\": null } }");
		assertEquals(Set.of(0, 1), reopen(SERVER));
	}

	@Test
	void truncatedFileIsKeptAndBackupRestored() throws IOException {
		collect(SERVER, 0, 1);
		collect(SERVER, 256); // the backup now holds {0, 1}
		String whole = Files.readString(file);
		String broken = whole.substring(0, whole.length() / 2);
		Files.writeString(file, broken);

		assertEquals(Set.of(0, 1), reopen(SERVER));
		assertEquals(broken, Files.readString(dir.resolve("example.com.json.corrupt")));
		assertEquals(Set.of(0, 1), reopen(SERVER)); // restored on disk, not just in memory
	}

	@Test
	void unreadableFileWithoutBackupIsNeverOverwritten() throws IOException {
		int n = 0;
		for (String broken : new String[] {"", "\0\0\0\0", "{}", "not json", "[1,2]"}) {
			Files.writeString(file, broken);
			assertEquals(Set.of(), reopen(SERVER), broken);
			store.markCollected(0, 1);
			store.close();
			Path kept = dir.resolve("example.com.json.corrupt" + (n == 0 ? "" : "-" + n));
			assertEquals(broken, Files.readString(kept));
			assertEquals(Set.of(0), reopen(SERVER));
			store.close();
			Files.deleteIfExists(dir.resolve("example.com.json.bak"));
			n++;
		}
	}

	@Test
	void failedSaveIsRetried() throws IOException {
		store.open(SERVER);
		store.markCollected(0, 1);
		Path blocker = Files.createDirectory(dir.resolve("example.com.json.tmp")); // the write must fail
		store.saveIfDirty();
		assertFalse(Files.exists(file));
		Files.delete(blocker);
		store.saveIfDirty();
		assertEquals(Set.of(0), reopen(SERVER));
	}

	@Test
	void mergesFilesTheSameServerHadBefore() throws IOException {
		Files.writeString(file, "{ \"variants\": { \"0\": 50 } }");
		Path withPort = dir.resolve("example.com_25565.json");
		Files.writeString(withPort, "{ \"variants\": { \"0\": 40, \"1\": 60 } }");

		assertEquals(Set.of(0, 1), reopen(SERVER));
		assertFalse(Files.exists(withPort));
		assertTrue(Files.exists(dir.resolve("example.com_25565.json.migrated")));
		assertTrue(Files.readString(file).contains("\"0\": 40"), "keeps the earliest catch");
	}

	@Test
	void legacyWorldFileGoesToOneWorldOnly() throws IOException {
		Files.writeString(dir.resolve("singleplayer_New_World.json"), "{ \"variants\": { \"0\": 5 } }");
		assertEquals(Set.of(0), reopen(ServerKey.singleplayer("New World", "New World")));
		assertEquals(Set.of(), reopen(ServerKey.singleplayer("New World (1)", "New World")));
	}

	@Test
	void doesNotStealAnotherServersFile() {
		collect(ServerKey.multiplayer("host_1234"), 0); // file name an old "host:1234" would have used
		assertEquals(Set.of(), reopen(ServerKey.multiplayer("host:1234")));
		assertEquals(Set.of(0), reopen(ServerKey.multiplayer("host_1234")));
	}

	@Test
	void fullCollectionRoundTrips() {
		store.open(SERVER);
		FishCatalog.types().forEach(t -> t.leaves().forEach(l -> store.markCollected(l.variant(), 1)));
		store.close();
		assertEquals(FishCatalog.totalVariants(), reopen(SERVER).size());
		assertEquals(22, store.namedCount());
	}
}
