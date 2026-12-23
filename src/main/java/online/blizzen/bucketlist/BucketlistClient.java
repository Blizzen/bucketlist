package online.blizzen.bucketlist;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.WorldSavePath;
import net.minecraft.world.SaveProperties;
import online.blizzen.bucketlist.detect.CollectionScanner;
import online.blizzen.bucketlist.store.CollectionStore;
import online.blizzen.bucketlist.store.ServerKey;
import online.blizzen.bucketlist.toast.ToastQueue;
import online.blizzen.bucketlist.ui.BucketlistScreen;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;

/**
 * Client entrypoint. Bucketlist watches what you collect locally, persists progress
 * per-server, and shows it in its own screen with its own toasts — all without anything on
 * the server. This class only connects the game's events to {@link CollectionTracker}; see
 * docs/DESIGN.md.
 */
public class BucketlistClient implements ClientModInitializer {

	private static final int SCAN_INTERVAL_TICKS = 20; // ~1s

	private static CollectionStore store;
	private static Settings settings;
	private static KeyBinding openKey;
	private final CollectionScanner scanner = new CollectionScanner();
	private CollectionTracker tracker;
	private int tickCounter;
	private ClientPlayNetworkHandler currentHandler; // the connection the open store belongs to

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
		Path configDir = FabricLoader.getInstance().getConfigDir();
		settings = Settings.load(configDir);
		store = new CollectionStore(configDir);
		tracker = new CollectionTracker(configDir, settings, store,
				added -> ToastQueue.onCollected(MinecraftClient.getInstance(), added, store));

		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
				"key.bucketlist.open",
				InputUtil.Type.KEYSYM,
				GLFW.GLFW_KEY_UNKNOWN, // unbound by default; the user binds it in the Controls menu
				"key.categories.bucketlist"
		));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			currentHandler = handler;
			tracker.enter(serverKey(client));
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			record(client, client.currentScreen); // a chest that is still open
			tracker.stop();
		});
		ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
		// A chest can be opened and closed between two periodic scans, so look once more at what
		// it held as it closes.
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof HandledScreen<?>) {
				ScreenEvents.remove(screen).register(closing -> record(client, closing));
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
			tracker.leave();
		}
		if (++tickCounter % SCAN_INTERVAL_TICKS == 0) {
			tracker.tick(scanner.scan(client), System.currentTimeMillis());
		}
	}

	private void record(MinecraftClient client, Screen screen) {
		tracker.record(scanner.scan(client, screen), System.currentTimeMillis());
	}

	private static ServerKey serverKey(MinecraftClient client) {
		// After a transfer to another server this is still the entry the player chose: to them, a
		// network is one place.
		ServerInfo info = client.getCurrentServerEntry();
		if (info != null) {
			if (info.isRealm()) {
				return ServerKey.realm(info.name, info.address);
			}
			if (info.isLocal()) {
				return ServerKey.lan(info.name, info.address);
			}
			if (info.address != null && !info.address.isBlank()) {
				return serverKey(info.address);
			}
		}
		if (client.getServer() != null) {
			Path world = client.getServer().getSavePath(WorldSavePath.ROOT).toAbsolutePath().normalize();
			SaveProperties save = client.getServer().getSaveProperties();
			return ServerKey.singleplayer(world.getFileName().toString(), save.getGeneratorOptions().getSeed(),
					save.getLevelName(), save.getMainWorldProperties().getTime());
		}
		return serverKey("unknown");
	}

	static ServerKey serverKey(String address) {
		String typed = address.trim();
		ServerAddress parsed = ServerAddress.parse(typed);
		return ServerAddress.isValid(typed)
				? ServerKey.multiplayer(address, parsed.getAddress(), parsed.getPort())
				: ServerKey.multiplayer(address, typed, 25565);
	}
}
