package online.blizzen.bucketlist.ui;

import online.blizzen.bucketlist.ui.FishPreview.Extent;
import online.blizzen.bucketlist.ui.FishPreview.Pose;
import online.blizzen.bucketlist.ui.ScreenLayout.Rect;
import online.blizzen.bucketlist.variant.TropicalFishVariant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The arithmetic of fitting a fish into its box. That the drawn fish has the assumed shape is
 *  checked by the client game test, on real pixels. */
class FishPreviewTest {

	private static final int[][] WINDOWS = {{320, 240}, {427, 240}, {480, 270}, {960, 540}};

	@Test
	void everyFishFitsItsBoxWhereverTheMouseIs() {
		for (int[] window : WINDOWS) {
			ScreenLayout layout = ScreenLayout.of(window[0], window[1]);
			for (int type = 0; type < TropicalFishVariant.TYPES; type++) {
				check(type, ScreenLayout.fishInCard(layout.cards().get(type)), window);
				check(type, layout.fishInPanel(), window);
				check(type, ScreenLayout.fishInRow(layout.named().get(type)), window);
			}
		}
	}

	private static void check(int type, Rect box, int[] window) {
		fits(type, box, Pose.of(box, true, 0, 0), true);
		for (int x = 0; x <= window[0]; x += window[0] / 20) {
			for (int y = 0; y <= window[1]; y += window[1] / 20) {
				fits(type, box, Pose.of(box, false, x, y), false);
			}
		}
	}

	private static void fits(int type, Rect box, Pose pose, boolean side) {
		int variant = new TropicalFishVariant(type / 6, type % 6, 0, 0).pack();
		float scale = FishPreview.scale(variant, box, side);
		Extent extent = FishPreview.extent(variant, pose);
		float w = extent.width() * scale;
		float h = extent.height() * scale;
		// Within half a pixel of the margin, which is at least one.
		assertTrue(w <= box.w() - 1.5 && h <= box.h() - 1.5, TropicalFishVariant.TYPE_NAMES[type] + " is " + w + "x" + h + " in " + box);
		// Broadside, it reaches from one margin to the other.
		assertTrue(!side || w > box.w() * 0.84 || h > box.h() * 0.84, TropicalFishVariant.TYPE_NAMES[type] + " is only " + w + "x" + h + " in " + box);
	}
}
