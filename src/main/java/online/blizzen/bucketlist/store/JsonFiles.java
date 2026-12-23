package online.blizzen.bucketlist.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import online.blizzen.bucketlist.Bucketlist;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/** Small helpers for the JSON files the mod owns: never leave a half-written file behind, and
 *  tell a file with broken content from one that cannot be read right now. */
public final class JsonFiles {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private JsonFiles() {}

	/** The file could be read, but what is in it is broken. Trying again will not help. */
	public static final class DamagedException extends IOException {
		DamagedException(String message, Throwable cause) {
			super(message, cause);
		}
	}

	/** Reads a file; never returns null.
	 *
	 *  @throws NoSuchFileException if there is no such file
	 *  @throws DamagedException    if its content is broken, truncated or empty
	 *  @throws IOException         if it cannot be read right now, e.g. because it is locked */
	public static <T> T read(Path file, Class<T> type) throws IOException {
		return parse(Files.readAllBytes(file), type);
	}

	static <T> T parse(byte[] content, Class<T> type) throws DamagedException {
		try {
			T value = GSON.fromJson(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString(), type);
			if (value == null) {
				throw new DamagedException("Empty JSON", null);
			}
			return value;
		} catch (CharacterCodingException | JsonParseException e) {
			throw new DamagedException("Malformed JSON", e);
		}
	}

	/** Replaces a file in one step, after its new content is on disk: whatever happens, the file
	 *  holds either the old or the new version. */
	public static void write(Path file, Object value) throws IOException {
		write(file, value, null);
	}

	/** As {@link #write(Path, Object)}, but keeps the old version as {@code backup}. It is renamed,
	 *  not copied, so its data has been on disk for long; a power cut can only hit the new file. */
	static void write(Path file, Object value, Path backup) throws IOException {
		Files.createDirectories(file.toAbsolutePath().getParent());
		// Another client may be using the same folder, so the name must be ours alone.
		Path tmp = file.resolveSibling(file.getFileName() + "." + ProcessHandle.current().pid() + ".tmp");
		try {
			try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.CREATE,
					StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
				ByteBuffer json = StandardCharsets.UTF_8.encode(GSON.toJson(value));
				while (json.hasRemaining()) {
					out.write(json);
				}
				out.force(true);
			}
			if (backup != null) {
				try {
					rename(file, backup);
				} catch (NoSuchFileException e) {
					// the first save
				} catch (IOException e) {
					Bucketlist.LOGGER.warn("Could not keep the previous {} as a backup", file, e);
				}
			}
			rename(tmp, file);
		} catch (IOException e) {
			try {
				Files.deleteIfExists(tmp);
			} catch (IOException e2) {
				e.addSuppressed(e2);
			}
			throw e;
		}
	}

	private static void rename(Path from, Path to) throws IOException {
		try {
			Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Moves a damaged file out of the way, keeping it for manual recovery. */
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
