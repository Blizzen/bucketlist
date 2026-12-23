package online.blizzen.bucketlist;

import net.minecraft.client.network.ServerAddress;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BucketlistClientTest {

	/** Whatever the game treats as one address must be one place, and the reverse. */
	@Test
	void agreesWithTheGameAboutAddresses() {
		String[] spellings = {"example.com", "Example.COM", "example.com:25565", " example.com ", "example.com:",
				"example.com:025565", "example.com:25566", "example.com:2556", "example.com.", "::1", "[::1]",
				"[::1]:25565", "[::1]:25566", "::1:25565", "b\u00fccher.example", "xn--bcher-kva.example",
				"B\u00dcCHER.example", "127.0.0.1", "127.0.0.1:25565", "host_1", "host:1", "con", "_con"};
		for (String a : spellings) {
			for (String b : spellings) {
				ServerAddress x = ServerAddress.parse(a.trim());
				ServerAddress y = ServerAddress.parse(b.trim());
				boolean same = x.getAddress().equalsIgnoreCase(y.getAddress()) && x.getPort() == y.getPort();
				assertEquals(same, BucketlistClient.serverKey(a).id().equals(BucketlistClient.serverKey(b).id()), a + " | " + b);
				assertEquals(same, BucketlistClient.serverKey(a).fileName().equals(BucketlistClient.serverKey(b).fileName()),
						a + " | " + b);
			}
		}
	}

	@Test
	void addressTheGameRejects() {
		assertEquals("example.com:port", BucketlistClient.serverKey(" Example.com:port").id());
		assertEquals("unknown.json", BucketlistClient.serverKey("unknown").fileName());
	}
}
