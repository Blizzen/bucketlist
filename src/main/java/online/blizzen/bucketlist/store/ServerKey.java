package online.blizzen.bucketlist.store;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Identity of one collection (one server or one world), and the file it lives in.
 *
 * @param id          stable, human-readable identity; also written into the save file
 * @param oldFiles    names of the files earlier builds may have written for the same place;
 *                    {@link SaveFile} merges them
 * @param anyCase     whether old files are to be found whatever the case of their name
 * @param justCreated whether the place is too new for v0.1.0 to have known it, so that an old
 *                    file of that name belongs to others
 */
public record ServerKey(String id, List<String> oldFiles, boolean anyCase, boolean justCreated) {

	private static final int DEFAULT_PORT = 25565;
	private static final int MAX_NAME = 80;
	private static final int NEW_WORLD_TICKS = 20 * 60;
	/** Windows keeps these names for devices, whatever follows the first dot. */
	private static final Pattern DEVICE = Pattern.compile("(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?",
			Pattern.CASE_INSENSITIVE);

	/** A normal server. All spellings of an address the game connects to the same way are the
	 *  same place.
	 *
	 *  @param typed the address as the player entered it
	 *  @param host  the host the game found in it, without brackets around an IPv6 address
	 *  @param port  the port the game found in it, or the default one */
	public static ServerKey multiplayer(String typed, String host, int port) {
		String bracketed = host.contains(":") ? "[" + host + "]" : host;
		String id = port == DEFAULT_PORT ? host : bracketed + ":" + port;
		// v0.1.0 used whatever had been typed.
		Stream<String> spellings = port == DEFAULT_PORT
				? Stream.of(typed, host, bracketed, bracketed + ":" + port)
				: Stream.of(typed, id);
		return new ServerKey(id.toLowerCase(Locale.ROOT),
				spellings.map(ServerKey::oldFile).distinct().toList(), true, false);
	}

	/** A local world. Two worlds may share a display name, so it is identified by its save
	 *  folder; and a new world can get the folder name of a deleted one, so by its seed as well.
	 *
	 *  @param age how long the world has existed, in ticks */
	public static ServerKey singleplayer(String folder, long seed, String levelName, long age) {
		// Unreleased builds after v0.1.0 went by the folder alone.
		String withoutSeed = new ServerKey("singleplayer/" + folder, List.of(), false, false).fileName();
		// Only a hash of the seed: players share their files, but not always their seeds.
		return new ServerKey("singleplayer/" + folder + "/" + hash(Long.toString(seed)),
				List.of(oldFile("singleplayer/" + levelName), withoutSeed), false, age < NEW_WORLD_TICKS);
	}

	/** Realms hand out a different address per session, so use the realm's name. Realms with the
	 *  same name share a file: the game does not tell them apart for us. */
	public static ServerKey realm(String name, String address) {
		return named("realm/" + name, address);
	}

	/** LAN worlds pick a random port each time, so use the advertised "Owner - World" name. As
	 *  with realms, worlds with the same name share a file. */
	public static ServerKey lan(String motd, String address) {
		return named("lan/" + motd, address);
	}

	private static ServerKey named(String id, String address) {
		return new ServerKey(id, address == null ? List.of() : List.of(oldFile(address)), true, false);
	}

	/** File name for this collection. Characters that are unsafe in file names become {@code _},
	 *  and names with a {@code _} get a short hash so that different places never share a file. */
	public String fileName() {
		String safe = sanitize(DEVICE.matcher(id).matches() ? "_" + id : id);
		if (safe.indexOf('_') < 0 && safe.length() <= MAX_NAME) {
			return safe + ".json";
		}
		return safe.substring(0, Math.min(safe.length(), MAX_NAME)) + "-" + hash(id) + ".json";
	}

	/** The file name v0.1.0 used. */
	private static String oldFile(String key) {
		return sanitize(key) + ".json";
	}

	private static String sanitize(String key) {
		return key.replaceAll("[^a-zA-Z0-9._-]", "_");
	}

	private static String hash(String s) {
		return hash(s.getBytes(StandardCharsets.UTF_8), 4);
	}

	/** The first bytes of the SHA-256 of {@code content}, in hexadecimal. */
	static String hash(byte[] content, int bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content), 0, bytes);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e); // every JRE ships SHA-256
		}
	}
}
