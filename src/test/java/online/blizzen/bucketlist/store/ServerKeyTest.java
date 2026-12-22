package online.blizzen.bucketlist.store;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerKeyTest {

	@Test
	void sameServerSameKey() {
		assertEquals("example.com", ServerKey.multiplayer("Example.com").id());
		assertEquals("example.com", ServerKey.multiplayer(" example.com:25565 ").id());
		assertEquals("example.com:25566", ServerKey.multiplayer("example.com:25566").id());
		assertEquals("[::1]", ServerKey.multiplayer("[::1]:25565").id());
		assertEquals("fe80::25565", ServerKey.multiplayer("fe80::25565").id());
		assertEquals("example.com.json", ServerKey.multiplayer("example.com").fileName());
	}

	@Test
	void differentPlacesDifferentFiles() {
		// These pairs all became the same file name once unsafe characters were replaced.
		assertNotEquals(ServerKey.singleplayer("世界", "a").fileName(), ServerKey.singleplayer("日本", "a").fileName());
		assertNotEquals(ServerKey.singleplayer("A B", "a").fileName(), ServerKey.singleplayer("A_B", "a").fileName());
		assertNotEquals(ServerKey.multiplayer("host:1").fileName(), ServerKey.multiplayer("host_1").fileName());
		// Two worlds with one display name live in different folders.
		assertNotEquals(ServerKey.singleplayer("New World", "New World").fileName(),
				ServerKey.singleplayer("New World (1)", "New World").fileName());
	}

	@Test
	void fileNamesAreSafe() {
		for (ServerKey key : new ServerKey[] {
				ServerKey.multiplayer("[2001:db8::1]:4000"),
				ServerKey.multiplayer("../../evil"),
				ServerKey.singleplayer("x".repeat(255), "x"),
				ServerKey.realm("My/Realm"),
				ServerKey.lan("Steve - World: \"One\"")}) {
			assertTrue(key.fileName().matches("[a-zA-Z0-9._-]{1,100}"), key.fileName());
			assertTrue(key.fileName().endsWith(".json"));
		}
	}
}
