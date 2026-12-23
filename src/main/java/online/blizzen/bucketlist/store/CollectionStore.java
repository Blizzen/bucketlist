package online.blizzen.bucketlist.store;

import online.blizzen.bucketlist.Bucketlist;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Per-server collection persistence.
 *
 * <p>One JSON file per {@link ServerKey} under {@code config/bucketlist/}, with a
 * first-collected timestamp (epoch millis) per variant. The mod creates and manages these
 * files itself; the user never authors them.
 *
 * <p>Progress is never thrown away. {@link SaveFile} does the reading and writing of one place;
 * this class knows which place is active and remembers those left before their progress was safe.
 *
 * <p>Not thread-safe; use it from the client thread only.
 */
public final class CollectionStore {

	private static final SaveData NOTHING = new SaveData();

	private final Path dir;
	private SaveFile active;
	/** Places that were left before their progress was safe, by file name. */
	private final Map<String, SaveFile> unfinished = new HashMap<>();

	public CollectionStore(Path configDir) {
		this.dir = configDir.resolve(Bucketlist.MOD_ID);
	}

	/** Switch to a server's collection, saving any previous one. */
	public void open(ServerKey key) {
		close();
		active = unfinished.remove(key.fileName());
		if (active == null) {
			active = new SaveFile(dir, key);
		}
		active.sync();
	}

	public void close() {
		if (active == null) {
			return;
		}
		active.sync(); // even if all is saved: another client may have replaced the file
		if (!active.isSafe()) {
			unfinished.put(active.file().getFileName().toString(), active);
		}
		active = null;
	}

	/** The game stops: the last attempt to save. */
	public void stop() {
		close();
		saveIfDirty();
		unfinished.values().stream().filter(SaveFile::isUnsaved).forEach(s -> Bucketlist.LOGGER.error(
				"The latest catches could not be saved to {} before the game stopped and are lost", s.file()));
	}

	/** Does whatever is still to be done, for places already left too: save a new catch, try
	 *  again what failed, look whether the last save is still there. Call it after a catch, and
	 *  about once a second. */
	public void saveIfDirty() {
		if (active != null && !active.isDone()) {
			active.tick();
		}
		unfinished.values().removeIf(s -> {
			s.tick();
			return s.isSafe();
		});
	}

	public boolean isOpen() {
		return active != null;
	}

	private SaveData data() {
		return active == null ? NOTHING : active.data;
	}

	public Set<Integer> collectedVariants() {
		return Collections.unmodifiableSet(data().variants.keySet());
	}

	public int count() {
		return data().variants.size();
	}

	/** How many of the 22 named varieties are collected. */
	public int namedCount() {
		return data().named;
	}

	/** How many of a type's 256 variants are collected. */
	public int typeCount(int typeIndex) {
		return data().perType[typeIndex];
	}

	/** Whether a variant was already caught before the given time. */
	public boolean knewBefore(int variant, long epochMillis) {
		Long when = data().variants.get(variant);
		return when != null && when < epochMillis;
	}

	/** Records a variant if not already present. Returns true the first time it is seen.
	 *  Impossible variants (hand-made items) are ignored. */
	public boolean markCollected(int variant, long epochMillis) {
		return active != null && active.add(variant, epochMillis);
	}
}
