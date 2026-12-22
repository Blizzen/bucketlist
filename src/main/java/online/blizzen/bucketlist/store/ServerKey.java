package online.blizzen.bucketlist.store;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Identity of one collection (one server or one world), and the file it lives in.
 *
 * @param id          stable, human-readable identity; also written into the save file
 * @param legacyFiles file names earlier builds used for the same place; adopted once by
 *                    {@link CollectionStore}
 */
public record ServerKey(String id, List<String> legacyFiles) {

	private static final String DEFAULT_PORT = ":25565";
	private static final int MAX_NAME = 80;

	/** A normal server. {@code Example.com}, {@code example.com} and {@code example.com:25565}
	 *  are all the same place. */
	public static ServerKey multiplayer(String address) {
		String raw = address.trim();
		String id = raw.toLowerCase(Locale.ROOT);
		if (id.endsWith(DEFAULT_PORT)) {
			String host = id.substring(0, id.length() - DEFAULT_PORT.length());
			// Leave a bare IPv6 address such as "fe80::25565" alone.
			if (!host.isEmpty() && (host.indexOf(':') < 0 || host.endsWith("]"))) {
				id = host;
			}
		}
		Set<String> legacy = new LinkedHashSet<>();
		legacy.add(legacyFile(address));
		legacy.add(legacyFile(raw));
		legacy.add(legacyFile(id));
		legacy.add(legacyFile(id + DEFAULT_PORT));
		return new ServerKey(id, new ArrayList<>(legacy));
	}

	/** A local world, identified by its save folder: two worlds may share a display name. */
	public static ServerKey singleplayer(String folder, String levelName) {
		return new ServerKey("singleplayer/" + folder, List.of(legacyFile("singleplayer/" + levelName)));
	}

	/** Realms hand out a different address per session, so use the realm's name. */
	public static ServerKey realm(String name) {
		return new ServerKey("realm/" + name, List.of());
	}

	/** LAN worlds pick a random port each time, so use the advertised "Owner - World" name. */
	public static ServerKey lan(String motd) {
		return new ServerKey("lan/" + motd, List.of());
	}

	/** File name for this collection. Characters that are unsafe in file names become
	 *  {@code _}, plus a short hash so that different places never share a file. */
	public String fileName() {
		String safe = sanitize(id);
		if (safe.equals(id) && id.length() <= MAX_NAME) {
			return safe + ".json";
		}
		return safe.substring(0, Math.min(safe.length(), MAX_NAME)) + "-" + hash(id) + ".json";
	}

	private static String legacyFile(String key) {
		return sanitize(key) + ".json";
	}

	private static String sanitize(String key) {
		return key.replaceAll("[^a-zA-Z0-9._-]", "_");
	}

	private static String hash(String s) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest, 0, 4);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e); // every JRE ships SHA-256
		}
	}
}
