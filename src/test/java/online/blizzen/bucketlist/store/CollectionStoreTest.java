package online.blizzen.bucketlist.store;

import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.variant.NamedVarieties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionStoreTest {

	private static final ServerKey SERVER = server("example.com");

	@TempDir
	Path config;
	private Path dir;
	private Path file;
	private CollectionStore store;

	private static ServerKey server(String host) {
		return ServerKey.multiplayer(host, host, 25565);
	}

	private static ServerKey world(String folder, String levelName) {
		return ServerKey.singleplayer(folder, 42, levelName, 1_000_000);
	}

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
		collect(server("other.net"), 256);
		assertEquals(Set.of(0, 1), reopen(SERVER));
		assertEquals(Set.of(256), reopen(server("other.net")));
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
	void damagedFileIsKeptAndTheBackupUsed() throws IOException {
		collect(SERVER, 0, 1);
		store.open(SERVER);
		store.markCollected(256, 1);
		store.close(); // the backup now holds {0, 1}
		String whole = Files.readString(file);
		byte[] notUtf8 = whole.replace("example", "ex\u00e9mple").getBytes(StandardCharsets.ISO_8859_1);
		int n = 0;
		for (byte[] broken : new byte[][] {whole.substring(0, whole.length() / 2).getBytes(), {}, {0, 0, 0, 0},
				"{}".getBytes(), "not json".getBytes(), "[1,2]".getBytes(), "null".getBytes(), notUtf8}) {
			Files.write(file, broken);
			assertEquals(Set.of(0, 1), reopen(SERVER));
			assertArrayEquals(broken, Files.readAllBytes(
					dir.resolve("example.com.json.corrupt" + (n == 0 ? "" : "-" + n))));
			assertEquals(Set.of(0, 1), reopen(SERVER)); // restored on disk, not just in memory
			n++;
		}
	}

	@Test
	void mainFileAndBackupAreMerged() throws IOException {
		Files.writeString(file, "{ \"variants\": { \"0\": 50, \"1\": 60 } }");
		Files.writeString(dir.resolve("example.com.json.bak"), "{ \"variants\": { \"0\": 40, \"256\": 70 } }");
		assertEquals(Set.of(0, 1, 256), reopen(SERVER));
		assertTrue(Files.readString(file).contains("\"0\": 40"), "keeps the earliest catch");
	}

	@Test
	void aKnownVariantKeepsItsTime() throws IOException {
		collect(SERVER, 0);
		store.open(SERVER);
		assertFalse(store.markCollected(0, 5)); // the clock was set back
		store.close();
		assertTrue(Files.readString(file).contains("\"0\": 1000"));
	}

	@Test
	void keepsMembersItDoesNotKnow() throws IOException {
		Files.writeString(file, "{ \"notes\": { \"0\": \"first!\" }, \"variants\": { \"0\": 5 } }");
		collect(SERVER, 1);
		collect(SERVER, 256);
		String now = Files.readString(file);
		assertTrue(now.contains("first!") && now.contains("\"format\": 2"), now);
	}

	@Test
	void neverWritesAFileOfANewerVersion() throws IOException {
		for (String format : new String[] {"3", "2.5", "1e3", "99999999999999999999", "1e999999999",
				"\"3.0\"", "\"v3\"", "{\"major\":3}", "[3]", "null"}) {
			for (String content : new String[] {"\"variants\":{\"0\":5}", "\"fish\":[0]"}) {
				String newer = "{\"format\":" + format + "," + content + "}";
				for (String name : new String[] {"example.com.json", "example.com.json.bak"}) {
					Files.writeString(dir.resolve(name), newer);
					assertEquals(content.contains("variants") ? Set.of(0) : Set.of(), reopen(SERVER), newer);
					store.markCollected(1, 1);
					store.stop();
					try (Stream<Path> files = Files.list(dir)) {
						assertEquals(List.of(dir.resolve(name)), files.toList(), newer);
					}
					assertEquals(newer, Files.readString(dir.resolve(name)));
					Files.delete(dir.resolve(name));
				}
			}
		}
	}

	@Test
	void openingAnUnknownPlaceWritesNothing() throws IOException {
		collect(SERVER);
		assertFalse(Files.exists(file));
	}

	@Test
	void mergesTheFilesOfV010AndLeavesThemAlone() throws IOException {
		Files.writeString(file, "{ \"variants\": { \"0\": 50 } }");
		Path old = dir.resolve("example.com_25565.json");
		Files.writeString(old, "{ \"variants\": { \"0\": 40, \"1\": 60 } }");
		assertEquals(Set.of(0, 1), reopen(SERVER));
		assertTrue(Files.readString(file).contains("\"0\": 40"), "keeps the earliest catch");
		assertEquals("{ \"variants\": { \"0\": 40, \"1\": 60 } }", Files.readString(old));

		// Back to v0.1.0 for a while.
		Files.writeString(old, "{ \"variants\": { \"256\": 70 } }");
		assertEquals(Set.of(0, 1, 256), reopen(SERVER));
	}

	/** The game converts such an address, but v0.1.0 named the file after what had been typed. */
	@Test
	void findsTheOldFileOfAnAddressTheGameConverts() throws IOException {
		Files.writeString(dir.resolve("m_ller.de.json"), "{ \"variants\": { \"0\": 5 } }");
		Files.writeString(dir.resolve("m_ller.de_25566.json"), "{ \"variants\": { \"1\": 5 } }");
		assertEquals(Set.of(0), reopen(ServerKey.multiplayer("m\u00fcller.de", "xn--mller-kva.de", 25565)));
		assertEquals(Set.of(1), reopen(ServerKey.multiplayer("m\u00fcller.de:25566", "xn--mller-kva.de", 25566)));
	}

	@Test
	void everyWorldThatSharedAnOldFileGetsIt() throws IOException {
		Files.writeString(dir.resolve("singleplayer_New_World.json"), "{ \"variants\": { \"0\": 5 } }");
		assertEquals(Set.of(0), reopen(world("New World", "New World")));
		assertEquals(Set.of(0), reopen(world("New World (1)", "New World")));
		// v0.1.0 replaced every non-Latin letter, so these shared a file as well.
		Files.writeString(dir.resolve("singleplayer___.json"), "{ \"variants\": { \"1\": 5 } }");
		assertEquals(Set.of(1), reopen(world("\u4e16\u754c", "\u4e16\u754c")));
		assertEquals(Set.of(1), reopen(world("\u65e5\u672c", "\u65e5\u672c")));
	}

	/** Unreleased builds after v0.1.0 named a world's file after its folder alone. */
	@Test
	void mergesTheFileOfAnUnreleasedBuild() throws IOException {
		Files.writeString(dir.resolve("singleplayer_New_World-99217b82.json"),
				"{ \"server\": \"singleplayer/New World\", \"variants\": { \"0\": 5 } }");
		assertEquals(Set.of(0), reopen(world("New World", "Renamed since")));
		assertEquals(Set.of(), reopen(world("New World (1)", "New World")));
	}

	@Test
	void aNewWorldDoesNotTakeOverAnOldFile() throws IOException {
		Path old = dir.resolve("singleplayer_New_World.json");
		Files.writeString(old, "{ \"variants\": { \"0\": 5 } }");
		assertEquals(Set.of(), reopen(ServerKey.singleplayer("New World (1)", 7, "New World", 100)));
		assertEquals(Set.of(), reopen(ServerKey.singleplayer("New World (1)", 7, "New World", 100_000)));
		assertEquals(Set.of(0), reopen(ServerKey.singleplayer("New World", 8, "New World", 100_000)));
		// Played with v0.1.0 since, perhaps in this world.
		Files.writeString(old, "{ \"variants\": { \"0\": 5, \"1\": 6 } }");
		assertEquals(Set.of(0, 1), reopen(ServerKey.singleplayer("New World (1)", 7, "New World", 100_000)));
	}

	@Test
	void findsOldServerFilesInAnyCase() throws IOException {
		Files.writeString(dir.resolve("Play.Example.com.json"), "{ \"variants\": { \"0\": 5 } }");
		Files.writeString(dir.resolve("PLAY.example.com_25565.json"), "{ \"variants\": { \"1\": 5 } }");
		assertEquals(Set.of(0, 1), reopen(server("play.example.com")));
		// But two worlds that differ in case were two files.
		Files.writeString(dir.resolve("singleplayer_World.json"), "{ \"variants\": { \"0\": 5 } }");
		if (!Files.exists(dir.resolve("SINGLEPLAYER_WORLD.JSON"))) {
			assertEquals(Set.of(), reopen(world("world", "world")));
		}
	}

	@Test
	void realmAndLanWorldsFindTheOldFileOfTheirAddress() throws IOException {
		Files.writeString(dir.resolve("203.0.113.7.json"), "{ \"variants\": { \"0\": 5 } }");
		Files.writeString(dir.resolve("192.168.1.5_50123.json"), "{ \"variants\": { \"1\": 5 } }");
		assertEquals(Set.of(0), reopen(ServerKey.realm("Our Realm", "203.0.113.7")));
		assertEquals(Set.of(1), reopen(ServerKey.lan("Steve - World", "192.168.1.5:50123")));
		assertEquals(Set.of(), reopen(ServerKey.lan("Alex - World", null)));
	}

	@Test
	void currentFileOfAServerIsNotAnOldFileOfARealm() {
		collect(server("203.0.113.7"), 0);
		assertEquals(Set.of(), reopen(ServerKey.realm("Our Realm", "203.0.113.7")));
	}

	@Test
	void ownFileIsNotAnOldFile() throws IOException {
		Files.writeString(file, "{ \"variants\": { \"0\": 5 } }"); // as v0.1.0 left it
		collect(SERVER, 1);
		assertFalse(Files.readString(file).contains("\"example.com.json\""), "listed among its own old files");
	}

	@Test
	void damagedOldFileIsIgnored() throws IOException {
		Path old = dir.resolve("example.com_25565.json");
		Files.writeString(old, "{");
		collect(SERVER, 0);
		assertEquals(Set.of(0), reopen(SERVER));
		assertEquals("{", Files.readString(old));
	}

	@Test
	void doesNotStealAnotherServersFile() {
		collect(server("host_1234"), 0); // file name an old "host:1234" would have used
		assertEquals(Set.of(), reopen(ServerKey.multiplayer("host:1234", "host", 1234)));
		assertEquals(Set.of(0), reopen(server("host_1234")));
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
