package online.blizzen.bucketlist;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.WorldSavePath;
import online.blizzen.bucketlist.detect.CollectionScanner;
import online.blizzen.bucketlist.detect.Diagnostics;
import online.blizzen.bucketlist.detect.ScanResult;
import online.blizzen.bucketlist.store.CollectionStore;
import online.blizzen.bucketlist.store.ServerKey;
import online.blizzen.bucketlist.toast.ToastQueue;
import online.blizzen.bucketlist.ui.BucketlistScreen;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Client entrypoint. Bucketlist watches what you collect locally, persists progress
 * per-server, and shows it in its own screen with its own toasts — all without anything on
 * the server. This class wires scan -> store -> toast; see docs/DESIGN.md.
 */
public class BucketlistClient implements ClientModInitializer {

	private static final int SCAN_INTERVAL_TICKS = 20; // ~1s

	private static CollectionStore store;
	private static Settings settings;
	private final CollectionScanner scanner = new CollectionScanner();
	private static KeyBinding openKey;
	private int tickCounter;
	private Path configDir;
	private String currentServer = "unknown";
	private ClientPlayNetworkHandler currentHandler; // the connection the open store belongs to

	// Toast debounce: accumulate newly-collected variants and emit ONE coalesced toast once
	// collection goes quiet for a scan (or the burst gets large), instead of one per scan.
	private final List<Integer> pendingToast = new ArrayList<>();
	private static final int TOAST_FLUSH_SIZE = 64;

	/** The active per-server collection store (may be closed when not in a world). */
	public static CollectionStore store() {
		return store;
	}

	public static Settings settings() {
		return settings;
	}

	/** Whether a key press is the user's "Open Bucketlist" key (which also closes the screen). */
	public static boolean isOpenKey(int keyCode, int scanCode) {
		return openKey != null && openKey.matchesKey(keyCode, scanCode);
	}

	@Override
	public void onInitializeClient() {
		configDir = FabricLoader.getInstance().getConfigDir();
		settings = Settings.load(configDir);
		store = new CollectionStore(configDir);

		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.bucketlist.open",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_UNKNOWN, // unbound by default; the user binds it in the Controls menu
				"key.categories.bucketlist"
		));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			ServerKey key = serverKey(client);
			pendingToast.clear();
			currentServer = key.id();
			currentHandler = handler;
			store.open(key);
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> store.close());
		ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
		// A chest can be opened and closed between two periodic scans, so look once more at what
		// it held as it closes.
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof HandledScreen<?>) {
				ScreenEvents.remove(screen).register(closing -> record(client, scanner.scan(client, closing)));
			}
		});
	}

	private void onClientTick(MinecraftClient client) {
		while (openKey.wasPressed()) {
			client.setScreen(new BucketlistScreen());
		}

		// Leaving is noticed here rather than in Fabric's DISCONNECT event: that can fire on the
		// network thread, while the store belongs to this one, and the game drops tasks queued
		// from there when it disconnects.
		if (currentHandler != null && client.getNetworkHandler() != currentHandler) {
			currentHandler = null;
			pendingToast.clear();
			store.close();
		}
		if (client.world == null || client.player == null || !store.isOpen()) {
			return;
		}
		if (++tickCounter % SCAN_INTERVAL_TICKS != 0) {
			return;
		}

		boolean foundNew = record(client, scanner.scan(client));
		store.saveIfDirty(); // normally a no-op; retries a failed write
		if (!foundNew && !pendingToast.isEmpty()) {
			// One quiet scan after a burst -> emit a single coalesced toast.
			flushToast(client);
		}
	}

	/** Stores what a scan found. Returns true if any of it was new. */
	private boolean record(MinecraftClient client, ScanResult scan) {
		if (!store.isOpen()) {
			return false;
		}
		long now = System.currentTimeMillis();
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
			Diagnostics.writeScanEvent(configDir, now, currentServer, scan, added, store.count());
		}
		Bucketlist.LOGGER.info("+{} new variant(s); scan found {} distinct from {} bucket stack(s); {} total",
				added.size(), scan.variants().size(), scan.sourceStacks(), store.count());

		pendingToast.addAll(added);
		if (pendingToast.size() >= TOAST_FLUSH_SIZE) {
			flushToast(client);
		}
		return true;
	}

	private void flushToast(MinecraftClient client) {
		if (settings.toasts) {
			ToastQueue.onCollected(client, List.copyOf(pendingToast), store);
		}
		pendingToast.clear();
	}

	private static ServerKey serverKey(MinecraftClient client) {
		ServerInfo info = client.getCurrentServerEntry();
		if (info != null) {
			if (info.isRealm()) {
				return ServerKey.realm(info.name);
			}
			if (info.isLocal()) {
				return ServerKey.lan(info.name);
			}
			if (info.address != null && !info.address.isBlank()) {
				return ServerKey.multiplayer(info.address);
			}
		}
		if (client.getServer() != null) {
			Path world = client.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
			return ServerKey.singleplayer(world.getFileName().toString(),
					client.getServer().getSaveProperties().getLevelName());
		}
		return ServerKey.multiplayer("unknown");
	}
}
