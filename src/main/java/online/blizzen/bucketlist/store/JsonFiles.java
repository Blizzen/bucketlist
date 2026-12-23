package online.blizzen.bucketlist.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Small helpers for the JSON files the mod owns: never leave a half-written file behind,
 *  and never overwrite one that could not be read. */
public final class JsonFiles {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private JsonFiles() {}

	/** Reads a file. Broken, truncated or empty JSON is an {@link IOException}, never null. */
	public static <T> T read(Path file, Class<T> type) throws IOException {
		try (Reader r = Files.newBufferedReader(file)) {
			T value = GSON.fromJson(r, type);
			if (value == null) {
				throw new IOException("Empty JSON file: " + file);
			}
			return value;
		} catch (JsonParseException e) {
			throw new IOException("Malformed JSON file: " + file, e);
		}
	}

	/** Writes to a temporary sibling first, then swaps it in, so a crash mid-write leaves the
	 *  previous version intact. */
	public static void write(Path file, Object value) throws IOException {
		Files.createDirectories(file.toAbsolutePath().getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		try (Writer w = Files.newBufferedWriter(tmp)) {
			GSON.toJson(value, w);
		} catch (JsonParseException e) {
			throw new IOException("Could not write " + tmp, e);
		}
		try {
			Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Moves an unreadable file out of the way, keeping it for manual recovery. */
	public static Path setAside(Path file) throws IOException {
		Path target;
		int n = 0;
		do {
			target = file.resolveSibling(file.getFileName() + ".corrupt" + (n == 0 ? "" : "-" + n));
			n++;
		} while (Files.exists(target));
		return Files.move(file, target);
	}
}
