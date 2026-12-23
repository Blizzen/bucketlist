package online.blizzen.bucketlist;

import online.blizzen.bucketlist.store.JsonFiles;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Optional settings in {@code config/bucketlist.json}. Created with defaults on first start;
 *  a missing entry keeps its default. */
public final class Settings {

	/** Show toasts for new variants and completed goals. */
	public boolean toasts = true;
	/** Append each find to {@code config/bucketlist/diagnostic/scan.jsonl}. */
	public boolean diagnostics = false;
	/** Collection screen: hide collected variants. */
	public boolean missingOnly = false;
	/** Collection screen: lock fish to a broadside pose. */
	public boolean sideView = false;

	private transient Path file; // null if the file must be left alone

	private Settings() {}

	public static Settings load(Path configDir) {
		Path file = configDir.resolve(Bucketlist.MOD_ID + ".json");
		try {
			Settings settings = JsonFiles.read(file, Settings.class);
			settings.file = file;
			return settings;
		} catch (NoSuchFileException e) {
			// the first start
		} catch (JsonFiles.DamagedException e) {
			Bucketlist.LOGGER.warn("{} is damaged; using default settings", file, e);
			try {
				JsonFiles.setAside(file);
			} catch (IOException e2) {
				Bucketlist.LOGGER.warn("Could not move {} aside", file, e2);
				file = null;
			}
		} catch (IOException e) {
			// It may well be fine, so do not replace it with the defaults.
			Bucketlist.LOGGER.warn("Could not read {}; using default settings until the next start", file, e);
			file = null;
		}
		Settings settings = new Settings();
		settings.file = file;
		settings.save();
		return settings;
	}

	public void save() {
		if (file == null) {
			return;
		}
		try {
			JsonFiles.write(file, this);
		} catch (IOException e) {
			Bucketlist.LOGGER.warn("Could not save {}", file, e);
		}
	}
}
