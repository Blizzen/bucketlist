package online.blizzen.bucketlist.store;

import online.blizzen.bucketlist.Bucketlist;
import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Per-server collection persistence.
 *
 * <p>One JSON file per {@link ServerKey} under {@code config/bucketlist/}, with a
 * first-collected timestamp (epoch millis) per variant. The mod creates and manages these
 * files itself; the user never authors them.
 *
 * <p>Progress is never thrown away: writes are atomic, the previous version is kept as
 * {@code .bak}, and a file that cannot be read is set aside as {@code .corrupt} (and the
 * backup used instead) rather than overwritten.
 *
 * <p>Not thread-safe; use it from the client thread only.
 */
public final class CollectionStore {

	private final Path dir;
	private Path activeFile;
	private String activeId;
	private final Map<Integer, Long> collected = new HashMap<>();
	private final int[] perType = new int[TropicalFishVariant.TYPES];
	private int named;
	private boolean dirty;
	private boolean saveFailed;
	private boolean readOnly;

	public CollectionStore(Path configDir) {
		this.dir = configDir.resolve(Bucketlist.MOD_ID);
	}

	/** Switch to a server's collection, flushing any previous one. */
	public void open(ServerKey key) {
		close();
		this.activeFile = dir.resolve(key.fileName());
		this.activeId = key.id();
		load();
		adoptLegacyFiles(key);
		saveIfDirty();
	}

	public void close() {
		saveIfDirty();
		activeFile = null;
		activeId = null;
		collected.clear();
		Arrays.fill(perType, 0);
		named = 0;
		dirty = false;
		saveFailed = false;
		readOnly = false;
	}

	public boolean isOpen() {
		return activeFile != null;
	}

	public Set<Integer> collectedVariants() {
		return Collections.unmodifiableSet(collected.keySet());
	}

	public int count() {
		return collected.size();
	}

	/** How many of the 22 named varieties are collected. */
	public int namedCount() {
		return named;
	}

	/** How many of a type's 256 variants are collected. */
	public int typeCount(int typeIndex) {
		return perType[typeIndex];
	}

	/** Records a variant if not already present. Returns true the first time it is seen.
	 *  Impossible variants (hand-made items) are ignored. */
	public boolean markCollected(int variant, long epochMillis) {
		if (!add(variant, epochMillis)) {
			return false;
		}
		dirty = true;
		return true;
	}

	private boolean add(int variant, long epochMillis) {
		if (!TropicalFishVariant.isValid(variant) || collected.containsKey(variant)) {
			return false;
		}
		collected.put(variant, epochMillis);
		perType[TropicalFishVariant.unpack(variant).typeIndex()]++;
		if (NamedVarieties.isNamed(variant)) {
			named++;
		}
		return true;
	}

	/** Writes the active file if something changed. A failed write is retried on the next call. */
	public void saveIfDirty() {
		if (activeFile == null || !dirty || readOnly) {
			return;
		}
		StoreData data = new StoreData();
		data.server = activeId;
		data.variants = new TreeMap<>();
		collected.forEach((k, v) -> data.variants.put(String.valueOf(k), v));
		try {
			if (Files.exists(activeFile)) {
				Files.copy(activeFile, backupOf(activeFile), StandardCopyOption.REPLACE_EXISTING);
			}
			JsonFiles.write(activeFile, data);
			dirty = false;
			saveFailed = false;
		} catch (IOException e) {
			if (!saveFailed) { // retried every scan: report a streak of failures once
				Bucketlist.LOGGER.warn("Failed to save collection {}; will keep trying", activeFile, e);
			}
			saveFailed = true;
		}
	}

	private void load() {
		if (!Files.exists(activeFile)) {
			return;
		}
		try {
			addAll(readVariants(activeFile));
			return;
		} catch (IOException e) {
			Bucketlist.LOGGER.warn("Could not read collection {}", activeFile, e);
		}

		try {
			Path aside = JsonFiles.setAside(activeFile);
			Bucketlist.LOGGER.warn("Kept the unreadable collection as {}", aside);
		} catch (IOException e) {
			readOnly = true;
			Bucketlist.LOGGER.error("Could not move {} aside; progress will not be saved this session", activeFile, e);
		}

		Path backup = backupOf(activeFile);
		if (Files.exists(backup)) {
			try {
				addAll(readVariants(backup));
				dirty = true;
				Bucketlist.LOGGER.warn("Restored {} variants from {}", collected.size(), backup);
			} catch (IOException e) {
				Bucketlist.LOGGER.warn("Could not read backup {}", backup, e);
			}
		}
	}

	/** Merges files written by earlier builds, whose names could differ for the same server,
	 *  then renames them to {@code .migrated} so this happens once. */
	private void adoptLegacyFiles(ServerKey key) {
		for (String name : key.legacyFiles()) {
			Path legacy = dir.resolve(name);
			try {
				// On case-insensitive file systems a legacy name can be the active file itself.
				if (!Files.exists(legacy) || (Files.exists(activeFile) && Files.isSameFile(legacy, activeFile))
						|| legacy.equals(activeFile)) {
					continue;
				}
				StoreData data = JsonFiles.read(legacy, StoreData.class);
				if (data.server != null || data.variants == null) {
					continue; // written by this format, so it belongs to another key
				}
				addAll(data.variants);
				dirty = true;
				saveIfDirty();
				if (!dirty) { // only once the merged progress is safely on disk
					Files.move(legacy, legacy.resolveSibling(name + ".migrated"), StandardCopyOption.REPLACE_EXISTING);
					Bucketlist.LOGGER.info("Merged earlier collection file {} into {}", legacy, activeFile);
				}
			} catch (IOException e) {
				Bucketlist.LOGGER.warn("Could not merge earlier collection file {}", legacy, e);
			}
		}
	}

	private static Map<String, Long> readVariants(Path file) throws IOException {
		StoreData data = JsonFiles.read(file, StoreData.class);
		if (data.variants == null) {
			throw new IOException("No \"variants\" in " + file);
		}
		return data.variants;
	}

	private void addAll(Map<String, Long> variants) {
		variants.forEach((k, v) -> {
			try {
				int variant = Integer.parseInt(k);
				long when = v == null ? 0L : v;
				if (!add(variant, when) && collected.containsKey(variant)) {
					collected.merge(variant, when, Math::min); // keep the earliest catch
				}
			} catch (NumberFormatException ignored) {
				// skip malformed keys
			}
		});
	}

	private static Path backupOf(Path file) {
		return file.resolveSibling(file.getFileName() + ".bak");
	}

	/** JSON shape: {@code { "server": "<id>", "variants": { "<packedInt>": <epochMillis> } }}. */
	private static final class StoreData {
		String server;
		Map<String, Long> variants;
	}
}
