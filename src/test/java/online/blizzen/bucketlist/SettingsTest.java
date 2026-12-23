package online.blizzen.bucketlist;

import online.blizzen.bucketlist.store.FaultFs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {

	@TempDir
	Path config;

	@Test
	void createsDefaultsAndRemembersChanges() {
		Settings s = Settings.load(config);
		assertTrue(Files.exists(config.resolve("bucketlist.json")));
		assertTrue(s.toasts);
		assertFalse(s.diagnostics);
		s.sideView = true;
		s.save();
		assertTrue(Settings.load(config).sideView);
	}

	@Test
	void unreadableFileIsLeftAlone() throws IOException {
		Path file = config.resolve("bucketlist.json");
		Files.writeString(file, "{ \"toasts\": false }");
		FaultFs fs = new FaultFs();
		fs.broken = (op, p) -> op.equals("read");
		Settings settings = Settings.load(fs.wrap(config));
		assertTrue(settings.toasts);
		settings.save();
		assertEquals("{ \"toasts\": false }", Files.readString(file));
		assertFalse(Files.exists(config.resolve("bucketlist.json.corrupt")));
	}

	@Test
	void strangeFilesAreKeptAndNeverThrow() throws IOException {
		Path file = config.resolve("bucketlist.json");
		int n = 0;
		for (String broken : new String[] {"", "null", "[]", "{", "\0\0", "{\"toasts\":[]}", "[".repeat(50_000)}) {
			Files.writeString(file, broken);
			assertTrue(Settings.load(config).toasts);
			assertEquals(broken, Files.readString(config.resolve("bucketlist.json.corrupt" + (n == 0 ? "" : "-" + n))));
			n++;
		}
		Files.writeString(file, "\uFEFF// by hand\n{toasts: false, other: 1}");
		assertFalse(Settings.load(config).toasts);
	}

	@Test
	void missingEntriesKeepDefaultsAndBrokenFileIsKept() throws IOException {
		Path file = config.resolve("bucketlist.json");
		Files.writeString(file, "{ \"diagnostics\": true }");
		assertTrue(Settings.load(config).diagnostics);
		assertTrue(Settings.load(config).toasts);

		Files.writeString(file, "{ \"toasts\": fal");
		assertTrue(Settings.load(config).toasts);
		assertEquals("{ \"toasts\": fal", Files.readString(config.resolve("bucketlist.json.corrupt")));
	}
}
