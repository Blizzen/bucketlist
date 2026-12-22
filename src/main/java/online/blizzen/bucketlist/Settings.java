package online.blizzen.bucketlist;

import online.blizzen.bucketlist.store.JsonFiles;

import java.io.IOException;
import java.nio.file.Files;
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

	private transient Path file;

	private Settings() {}

	public static Settings load(Path configDir) {
		Path file = configDir.resolve(Bucketlist.MOD_ID + ".json");
		Settings settings = null;
		if (Files.exists(file)) {
			try {
				settings = JsonFiles.read(file, Settings.class);
			} catch (IOException e) {
				Bucketlist.LOGGER.warn("Could not read {}; using default settings", file, e);
				try {
					JsonFiles.setAside(file);
				} catch (IOException e2) {
					Bucketlist.LOGGER.warn("Could not move {} aside", file, e2);
				}
			}
		}
		if (settings == null) {
			settings = new Settings();
			settings.file = file;
			settings.save();
		}
		settings.file = file;
		return settings;
	}

	public void save() {
		try {
			JsonFiles.write(file, this);
		} catch (IOException e) {
			Bucketlist.LOGGER.warn("Could not save {}", file, e);
		}
	}
}
