package online.blizzen.bucketlist.ui;

import online.blizzen.bucketlist.ui.ScreenLayout.Rect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScreenLayoutTest {

	/** Minecraft never picks a GUI scale that leaves less than 320x240, if the window allows it. */
	@Test
	void everythingFitsAtEverySize() {
		for (int w = 320; w <= 1000; w++) {
			for (int h = 240; h <= 600; h++) {
				ScreenLayout l = ScreenLayout.of(w, h);
				List<Rect> header = new ArrayList<>(List.of(l.overviewButton(), l.showButton(), l.sideButton()));
				header.addAll(l.tabs());

				List<Rect> grid = new ArrayList<>(header);
				grid.add(l.grid());
				grid.add(l.panel());
				check(grid, w, h);

				List<Rect> overview = new ArrayList<>(header);
				overview.addAll(l.cards());
				check(overview, w, h);

				String at = w + "x" + h;
				assertTrue(l.cell() >= 10, at);
				assertTrue(l.panel().w() >= 116 && l.panel().h() >= 160, at);
				assertTrue(l.cards().get(0).h() >= 52 && l.cards().get(0).w() >= 70, at);
			}
		}
	}

	@Test
	void fullSizeWhenThereIsRoom() {
		ScreenLayout l = ScreenLayout.of(960, 540);
		assertEquals(12, l.cell());
		assertEquals(56, l.tabs().get(0).w());
		assertEquals(78, l.cards().get(0).h());
	}

	@Test
	void tinyWindowDoesNotThrow() {
		ScreenLayout.of(1, 1);
	}

	private static void check(List<Rect> rects, int w, int h) {
		for (int i = 0; i < rects.size(); i++) {
			Rect a = rects.get(i);
			if (a.x() < 0 || a.y() < 0 || a.right() > w || a.bottom() > h) {
				throw new AssertionError(a + " leaves the " + w + "x" + h + " window");
			}
			for (int j = i + 1; j < rects.size(); j++) {
				Rect b = rects.get(j);
				if (a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom()) {
					throw new AssertionError(a + " overlaps " + b + " at " + w + "x" + h);
				}
			}
		}
	}
}
