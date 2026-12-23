package online.blizzen.bucketlist.toast;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.text.Text;
import online.blizzen.bucketlist.store.CollectionStore;
import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;

import java.util.List;

/**
 * Tiered + coalesced toast feedback. Each collection event shows at most two toasts:
 *
 * <ul>
 *   <li>what was collected: the single new variant (by its vanilla name if it has one), or one
 *       "+N" toast for a bulk discovery such as opening a stash</li>
 *   <li>the biggest goal it completed, if any: everything, all 22 named, a type, or a row</li>
 * </ul>
 *
 * Uses vanilla {@link SystemToast} (no custom rendering), a new one each time: updating one that
 * is showing would keep its width, however long the new text is. The toast type is our own, so
 * vanilla and other mods never update ours.
 */
public final class ToastQueue {

	private static final SystemToast.Type TYPE = new SystemToast.Type();

	private ToastQueue() {}

	/** @param store the active collection, already including {@code added} */
	public static void onCollected(MinecraftClient client, List<Integer> added, CollectionStore store) {
		if (added.isEmpty()) {
			return;
		}
		Text total = Text.translatable("bucketlist.progress.global", store.count(), TropicalFishVariant.TOTAL);

		if (added.size() == 1) {
			int variant = added.get(0);
			TropicalFishVariant fish = TropicalFishVariant.unpack(variant);
			String nameKey = NamedVarieties.nameKey(variant);
			Text title = nameKey == null
					? Text.translatable("bucketlist.toast.new_variant")
					: Text.translatable("bucketlist.toast.named", Text.translatable(nameKey));
			show(client, title, Text.translatable("bucketlist.toast.variant",
					TropicalFishVariant.typeName(fish.typeIndex()), TropicalFishVariant.colorName(fish.baseColor()),
					TropicalFishVariant.colorName(fish.patternColor())));
		} else {
			show(client, Text.translatable("bucketlist.toast.bulk", added.size()), total);
		}

		Milestones done = Milestones.of(added, store.collectedVariants());
		if (done.all()) {
			show(client, Text.translatable("bucketlist.toast.challenge"), total);
		} else if (done.named()) {
			show(client, Text.translatable("bucketlist.toast.named_complete"), total);
		} else if (!done.types().isEmpty()) {
			Text title = done.types().size() == 1
					? Text.translatable("bucketlist.toast.type_complete", TropicalFishVariant.typeName(done.types().get(0)))
					: Text.translatable("bucketlist.toast.types_complete", done.types().size());
			show(client, title, total);
		} else if (!done.rows().isEmpty()) {
			TropicalFishVariant row = done.rows().get(0);
			Text title = done.rows().size() == 1
					? Text.translatable("bucketlist.toast.row_complete", TropicalFishVariant.typeName(row.typeIndex()),
							TropicalFishVariant.colorName(row.baseColor()))
					: Text.translatable("bucketlist.toast.rows_complete", done.rows().size());
			show(client, title, total);
		}
	}

	private static void show(MinecraftClient client, Text title, Text line) {
		ToastManager toasts = client.getToastManager();
		// A toast is as wide as its text plus 30. In some languages the names are too long for a small
		// window; vanilla's other kind of toast wraps the line.
		if (client.textRenderer.getWidth(line) + 30 > client.getWindow().getScaledWidth()) {
			toasts.add(SystemToast.create(client, TYPE, title, line));
		} else {
			SystemToast.add(toasts, TYPE, title, line);
		}
	}
}
