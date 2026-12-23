package online.blizzen.bucketlist;

import online.blizzen.bucketlist.detect.Diagnostics;
import online.blizzen.bucketlist.detect.ScanResult;
import online.blizzen.bucketlist.store.CollectionStore;
import online.blizzen.bucketlist.store.ServerKey;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Turns scans into saved progress and announcements. Knows nothing of the game, so it can be
 * tested without it; {@link BucketlistClient} tells it what happens there.
 *
 * <p>Finds are saved at once, but announced together: after the first scan that finds nothing
 * new, or when {@value #FLUSH_SIZE} have piled up.
 */
public final class CollectionTracker {

	static final int FLUSH_SIZE = 64;

	private final Path configDir;
	private final Settings settings;
	private final CollectionStore store;
	private final Consumer<List<Integer>> announcer;
	private final Map<Integer, Long> pending = new LinkedHashMap<>(); // caught but not announced yet
	private ServerKey place;

	/** @param announcer shows newly collected variants; the store already has them */
	public CollectionTracker(Path configDir, Settings settings, CollectionStore store,
			Consumer<List<Integer>> announcer) {
		this.configDir = configDir;
		this.settings = settings;
		this.store = store;
		this.announcer = announcer;
	}

	/** The player joined a place. Proxies send the join packet again for the one we are in. */
	public void enter(ServerKey key) {
		if (place != null && place.id().equals(key.id())) {
			return;
		}
		leave();
		place = key;
		store.open(key);
	}

	/** The player left. Does nothing if there is no open place. */
	public void leave() {
		announcePending();
		place = null;
		store.close();
	}

	/** The game stops. */
	public void stop() {
		pending.clear(); // nobody would see it
		place = null;
		store.stop();
	}

	/** The regular scan, about once a second. In the menus it finds nothing. */
	public void tick(ScanResult scan, long now) {
		if (!record(scan, now)) {
			// Normally a no-op. It also looks whether the last save is still there, so there is no
			// point in calling it right after one.
			store.saveIfDirty();
			announcePending();
		}
	}

	/** Stores what a scan found. Returns true if any of it was new. */
	public boolean record(ScanResult scan, long now) {
		if (place == null) {
			return false;
		}
		List<Integer> added = new ArrayList<>();
		for (int variant : scan.variants()) {
			if (store.markCollected(variant, now)) {
				added.add(variant);
			}
		}
		if (added.isEmpty()) {
			return false;
		}
		store.saveIfDirty();
		if (settings.diagnostics) {
			Diagnostics.writeScanEvent(configDir, now, place.id(), scan, added, store.count());
		}
		Bucketlist.LOGGER.info("+{} new variant(s); scan found {} distinct from {} bucket stack(s); {} total",
				added.size(), scan.variants().size(), scan.sourceStacks(), store.count());

		added.forEach(variant -> pending.put(variant, now));
		if (pending.size() >= FLUSH_SIZE) {
			announcePending();
		}
		return true;
	}

	private void announcePending() {
		// If the save file could not be read until now, it may know a "new" variant already.
		pending.entrySet().removeIf(e -> store.knewBefore(e.getKey(), e.getValue()));
		if (settings.toasts && !pending.isEmpty()) {
			announcer.accept(List.copyOf(pending.keySet()));
		}
		pending.clear();
	}
}
