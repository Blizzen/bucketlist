package online.blizzen.bucketlist.store;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerKeyTest {

	private static ServerKey server(String host) {
		return ServerKey.multiplayer(host, host, 25565);
	}

	private static ServerKey world(String folder, long seed) {
		return ServerKey.singleplayer(folder, seed, "New World", 1_000_000);
	}

	@Test
	void plainHostKeepsTheFileOfV010() {
		assertEquals("example.com.json", server("example.com").fileName());
		assertEquals("example.com.json", server("Example.com").fileName());
		assertEquals("127.0.0.1.json", server("127.0.0.1").fileName());
	}

	@Test
	void portsAndIpv6() {
		assertEquals("example.com:25566", ServerKey.multiplayer("Example.com:25566", "Example.com", 25566).id());
		assertEquals("::1", ServerKey.multiplayer("[::1]:25565", "::1", 25565).id());
		assertEquals("[::1]:25566", ServerKey.multiplayer("[::1]:25566", "::1", 25566).id());
	}

	@Test
	void differentPlacesDifferentFiles() {
		// Also where upper and lower case are the same file, and once unsafe characters are replaced.
		ServerKey[] places = {world("World", 1), world("world", 1), world("World", 2), world("A B", 1), world("A_B", 1),
				world("\u4e16\u754c", 1), world("\u65e5\u672c", 1), ServerKey.realm("World", null), ServerKey.lan("World", null),
				server("host_1"), ServerKey.multiplayer("host:1", "host", 1), server("con"), server("_con")};
		for (ServerKey a : places) {
			for (ServerKey b : places) {
				if (a != b) {
					assertNotEquals(a.fileName().toLowerCase(Locale.ROOT), b.fileName().toLowerCase(Locale.ROOT));
				}
			}
		}
	}

	@Test
	void fileNamesAreSafe() {
		for (ServerKey key : new ServerKey[] {
				ServerKey.multiplayer("[2001:db8::1]:4000", "2001:db8::1", 4000),
				server("../../evil"),
				world("x".repeat(255), 1),
				ServerKey.realm("My/Realm", null),
				ServerKey.lan("Steve - World: \"One\"", null)}) {
			assertTrue(key.fileName().matches("[a-zA-Z0-9._-]{1,100}"), key.fileName());
			assertTrue(key.fileName().endsWith(".json"));
		}
	}

	@Test
	void noWindowsDeviceNames() {
		for (String host : new String[] {"con", "nul", "aux.example.com", "com1.example.net", "prn", "LPT9"}) {
			String file = server(host).fileName();
			assertFalse(file.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)\\..*"), file);
		}
		assertEquals("console.example.com.json", server("console.example.com").fileName());
	}
}
