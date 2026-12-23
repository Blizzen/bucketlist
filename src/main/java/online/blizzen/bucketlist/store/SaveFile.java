package online.blizzen.bucketlist.store;

import online.blizzen.bucketlist.Bucketlist;
import online.blizzen.bucketlist.store.JsonFiles.DamagedException;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The collection of one place, in memory and on disk. {@link #sync} brings the two together; it
 * never chooses between files but merges all of them, so it can stop anywhere and be repeated
 * without losing anything.
 *
 * <p>Two clients may use the same folder. If both save in the same instant, one can replace what
 * the other has just written. So a save is looked at again until a second later, and repeated if
 * it is gone. What remains: a catch can be lost if its client stops before that, or if the other
 * one's disk stalls for a second in the middle of saving.
 */
final class SaveFile {

	final SaveData data = new SaveData();
	private final ServerKey key;
	private final Path file;
	private final Path backup;
	private boolean allRead; // main file, backup and old files, each at least once
	private int looks; // how often to look again whether our last save is still there
	private boolean unsaved; // the file lacks something that is in memory
	private final Set<String> reported = new HashSet<>();

	SaveFile(Path dir, ServerKey key) {
		this.key = key;
		this.file = dir.resolve(key.fileName());
		this.backup = dir.resolve(key.fileName() + ".bak");
	}

	/** Whether there is nothing to do until the next catch. */
	boolean isDone() {
		return allRead && isSafe();
	}

	/** Whether all that is in memory is on disk to stay, so that a place that was left can be
	 *  forgotten. What could not be read is for the next visit, except in a new world: by then
	 *  nobody can tell that an old file is not about it. */
	boolean isSafe() {
		return !unsaved && looks == 0 && (allRead || !key.justCreated());
	}

	boolean isUnsaved() {
		return unsaved;
	}

	Path file() {
		return file;
	}

	boolean add(int variant, long epochMillis) {
		// A known variant keeps its time, even if the clock was set back since.
		if (data.variants.containsKey(variant) || !data.add(variant, epochMillis)) {
			return false;
		}
		unsaved = true;
		return true;
	}

	/** The regular {@link #sync}, about once a second. */
	void tick() {
		if (sync() && looks > 0) {
			looks--;
		}
	}

	/** Merges what is on disk into memory and, if the main file then lacks anything, writes it.
	 *  What cannot be done right now is left for the next call. Returns whether the main file
	 *  already had everything. */
	boolean sync() {
		// Another client may have written since we last looked, so always read first.
		SaveData main = read(file);
		SaveData previous = read(backup);
		if (previous != null) {
			data.merge(previous);
		}
		if (main == null) {
			return false; // never write over a file that was not read
		}
		data.merge(main); // last, so that where they differ the current file counts
		if (main.isNewer() || previous != null && previous.isNewer()) {
			report(file, "was written by a newer version of Bucketlist, so new catches are not saved", null);
			unsaved = false;
			allRead = true;
			return true;
		}
		if (!allRead && previous != null) { // main and previous say which old files to skip
			allRead = mergeOldFiles();
		}
		unsaved = !main.sameProgress(data);
		if (!unsaved) {
			return true;
		}
		try {
			JsonFiles.write(file, data.toJson(key.id()), previous == null ? null : backup);
			unsaved = false;
			looks = 2; // the first may follow at once, the second is a second later
		} catch (IOException e) {
			report(file, "could not be saved; will keep trying", e);
			allRead = false; // what was noted about the old files is not saved either
		}
		return false;
	}

	/** Returns null if the file cannot be read right now, and nothing if it is missing or was
	 *  damaged, in which case it is set aside. */
	private SaveData read(Path path) {
		try {
			return SaveData.parse(Files.readAllBytes(path));
		} catch (NoSuchFileException e) {
			return new SaveData();
		} catch (DamagedException e) {
			try {
				Bucketlist.LOGGER.warn("{} is damaged; kept it as {}", path, JsonFiles.setAside(path), e);
				return new SaveData();
			} catch (IOException e2) {
				report(path, "is damaged and could not be moved aside; will keep trying", e2);
				return null;
			}
		} catch (IOException e) {
			report(path, "could not be read; will keep trying", e);
			return null;
		}
	}

	/** Merges the files that v0.1.0 wrote for this place, unless they have not changed since the
	 *  last time. They stay as they are, for other places that share them and for going back to
	 *  v0.1.0. Returns false if some could not be read right now. */
	private boolean mergeOldFiles() {
		boolean all = true;
		try {
			for (Path old : findOldFiles()) {
				String name = old.getFileName().toString();
				try {
					byte[] content = Files.readAllBytes(old);
					String hash = ServerKey.hash(content, 16);
					if (hash.equals(data.oldFiles.get(name))) {
						continue;
					}
					SaveData found = SaveData.parse(content);
					if (!found.isOld()) {
						continue; // the current file of another place
					}
					if (!key.justCreated()) {
						data.merge(found);
						if (reported.add(old + hash)) { // it is merged again as long as the result cannot be saved
							Bucketlist.LOGGER.info("Merged {} variants from {} into {}", found.variants.size(), old, file);
						}
					}
					data.oldFiles.put(name, hash);
				} catch (NoSuchFileException e) {
					// nothing to merge
				} catch (DamagedException e) {
					report(old, "is damaged; ignoring it", e);
				} catch (IOException e) {
					report(old, "could not be read; will keep trying", e);
					all = false;
				}
			}
		} catch (IOException e) {
			report(file.getParent(), "could not be listed; will keep trying", e);
			all = false;
		}
		return all;
	}

	private List<Path> findOldFiles() throws IOException {
		List<Path> found = new ArrayList<>();
		if (key.anyCase()) {
			try (DirectoryStream<Path> all = Files.newDirectoryStream(file.getParent())) {
				for (Path path : all) {
					if (key.oldFiles().stream().anyMatch(path.getFileName().toString()::equalsIgnoreCase)) {
						found.add(path);
					}
				}
			} catch (NoSuchFileException e) {
				// nothing was ever saved
			} catch (DirectoryIteratorException e) {
				throw e.getCause();
			}
		} else {
			key.oldFiles().forEach(name -> found.add(file.resolveSibling(name)));
		}
		found.remove(file);
		return found;
	}

	/** Failures repeat every second, so each is logged once per visit. */
	private void report(Path path, String problem, IOException e) {
		if (reported.add(path + problem)) {
			Bucketlist.LOGGER.warn("{} {}", path, problem, e);
		}
	}
}
