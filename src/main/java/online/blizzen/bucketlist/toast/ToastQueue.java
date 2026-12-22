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
 * Uses vanilla {@link SystemToast} (no custom rendering), with its own toast types so that it
 * never replaces a vanilla or other mod's toast.
 */
public final class ToastQueue {

	private static final SystemToast.Type COLLECTED = new SystemToast.Type();
	private static final SystemToast.Type COMPLETED = new SystemToast.Type();

	private ToastQueue() {}

	/** @param store the active collection, already including {@code added} */
	public static void onCollected(MinecraftClient client, List<Integer> added, CollectionStore store) {
		if (added.isEmpty()) {
			return;
		}
		ToastManager toasts = client.getToastManager();
		Text total = Text.translatable("bucketlist.progress.global", store.count(), TropicalFishVariant.TOTAL);

		if (added.size() == 1) {
			int variant = added.get(0);
			String nameKey = NamedVarieties.nameKey(variant);
			Text title = nameKey == null
					? Text.translatable("bucketlist.toast.new_variant")
					: Text.translatable("bucketlist.toast.named", Text.translatable(nameKey));
			SystemToast.show(toasts, COLLECTED, title, Text.literal(TropicalFishVariant.unpack(variant).describe()));
		} else {
			SystemToast.show(toasts, COLLECTED, Text.translatable("bucketlist.toast.bulk", added.size()), total);
		}

		Milestones done = Milestones.of(added, store.collectedVariants());
		if (done.all()) {
			SystemToast.show(toasts, COMPLETED, Text.translatable("bucketlist.toast.challenge"), total);
		} else if (done.named()) {
			SystemToast.show(toasts, COMPLETED, Text.translatable("bucketlist.toast.named_complete"), total);
		} else if (!done.types().isEmpty()) {
			Text title = done.types().size() == 1
					? Text.translatable("bucketlist.toast.type_complete", TropicalFishVariant.TYPE_NAMES[done.types().get(0)])
					: Text.translatable("bucketlist.toast.types_complete", done.types().size());
			SystemToast.show(toasts, COMPLETED, title, total);
		} else if (!done.rows().isEmpty()) {
			TropicalFishVariant row = done.rows().get(0);
			Text title = done.rows().size() == 1
					? Text.translatable("bucketlist.toast.row_complete", TropicalFishVariant.TYPE_NAMES[row.typeIndex()]
							+ " · " + TropicalFishVariant.COLOR_NAMES[row.baseColor()])
					: Text.translatable("bucketlist.toast.rows_complete", done.rows().size());
			SystemToast.show(toasts, COMPLETED, title, total);
		}
	}
}
