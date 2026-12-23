package online.blizzen.bucketlist.ui;

import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Where everything on the collection screen goes for a given window size. Pure arithmetic, so
 * it can be checked for every size without the game.
 *
 * <p>Minecraft picks GUI scales that leave at least 320x240 scaled pixels — and often little
 * more: a 1920x1080 window at the default scale is 480x270. The layout therefore tightens the
 * header and shrinks the grid cells, overview cards and named rows until everything fits.
 *
 * @param compact short window: no title line, tighter header
 * @param named   one row per named variety, in the order of {@link NamedVarieties#PACKED}
 * @param cell    side of one variant cell in the grid
 * @param panel   the preview box to the right of the grid
 */
record ScreenLayout(boolean compact, Rect overviewButton, Rect namedButton, Rect showButton, Rect sideButton,
		List<Rect> tabs, List<Rect> cards, List<Rect> named, int cell, Rect grid, Rect panel) {

	record Rect(int x, int y, int w, int h) {
		boolean contains(double px, double py) {
			return px >= x && px < right() && py >= y && py < bottom();
		}

		int right() {
			return x + w;
		}

		int bottom() {
			return y + h;
		}

		int centerX() {
			return x + w / 2;
		}
	}

	private static final int COLORS = TropicalFishVariant.COLORS;
	private static final int TYPES = TropicalFishVariant.TYPES;
	private static final int MAX_CELL = 12;
	private static final int MIN_CELL = 4;
	private static final int MIN_PANEL = 116; // fits "Pattern: Light Gray" unscaled
	private static final int MARGIN = 6;
	private static final int TABS_PER_ROW = 6;
	private static final int CARDS_PER_ROW = 4;
	private static final int CARD_ROWS = TYPES / CARDS_PER_ROW;
	private static final int MIN_NAMED_W = 130; // fits a fish and the longest vanilla name almost unscaled

	/** Height from which a named row has room for a second line under the name. */
	static final int TWO_LINE_ROW = 20;

	/** Height from which the roomy header and a full-size grid both fit. */
	private static final int ROOMY_HEIGHT = 286;

	static ScreenLayout of(int width, int height) {
		boolean compact = height < ROOMY_HEIGHT;

		int buttonH = compact ? 12 : 14;
		int buttonTop = compact ? 2 : MARGIN;
		int buttonGap = compact ? 2 : 4;
		Rect overviewButton = new Rect(MARGIN, buttonTop, 78, buttonH);
		Rect namedButton = new Rect(MARGIN, overviewButton.bottom() + buttonGap, 78, buttonH);
		Rect showButton = new Rect(width - 92 - MARGIN, buttonTop, 92, buttonH);
		Rect sideButton = new Rect(showButton.x, showButton.bottom() + buttonGap, 92, buttonH);

		int tabGap = compact ? 1 : 2;
		int tabH = compact ? 16 : 18;
		int tabW = Math.min(56, (width - 4 + tabGap) / TABS_PER_ROW - tabGap);
		int tabTop = compact ? 30 : 44;
		int tabLeft = (width - TABS_PER_ROW * (tabW + tabGap) + tabGap) / 2;
		List<Rect> tabs = IntStream.range(0, TYPES)
				.mapToObj(i -> new Rect(tabLeft + i % TABS_PER_ROW * (tabW + tabGap),
						tabTop + i / TABS_PER_ROW * (tabH + tabGap), tabW, tabH))
				.toList();

		int top = tabs.get(TYPES - 1).bottom() + (compact ? 4 : 6);
		int bottom = height - (compact ? 4 : MARGIN);

		int cardGap = compact ? 3 : 6;
		int cardW = Math.min(86, (width - 2 * MARGIN + cardGap) / CARDS_PER_ROW - cardGap);
		int cardH = Math.min(78, (bottom - top + cardGap) / CARD_ROWS - cardGap);
		int cardLeft = (width - CARDS_PER_ROW * (cardW + cardGap) + cardGap) / 2;
		List<Rect> cards = IntStream.range(0, TYPES)
				.mapToObj(i -> new Rect(cardLeft + i % CARDS_PER_ROW * (cardW + cardGap),
						top + i / CARDS_PER_ROW * (cardH + cardGap), cardW, cardH))
				.toList();

		// Named rows read top to bottom, in two columns, or in three if only that leaves room for two lines.
		int namedRowGap = compact ? 1 : 2;
		int namedColGap = 6;
		int namedCount = NamedVarieties.total();
		boolean lowRows = (bottom - top + namedRowGap) / Math.ceilDiv(namedCount, 2) - namedRowGap < TWO_LINE_ROW;
		int namedCols = lowRows && (width - 2 * MARGIN + namedColGap) / 3 - namedColGap >= MIN_NAMED_W ? 3 : 2;
		int namedRows = Math.ceilDiv(namedCount, namedCols);
		int namedW = Math.min(204, (width - 2 * MARGIN + namedColGap) / namedCols - namedColGap);
		int namedH = Math.min(26, (bottom - top + namedRowGap) / namedRows - namedRowGap);
		int namedLeft = (width - namedCols * (namedW + namedColGap) + namedColGap) / 2;
		List<Rect> named = IntStream.range(0, namedCount)
				.mapToObj(i -> new Rect(namedLeft + i / namedRows * (namedW + namedColGap),
						top + i % namedRows * (namedH + namedRowGap), namedW, namedH))
				.toList();

		int panelGap = 8;
		int gridRoom = Math.min(bottom - top, width - 2 * MARGIN - panelGap - MIN_PANEL);
		int cell = Math.clamp(gridRoom / COLORS, MIN_CELL, MAX_CELL);
		int gridSide = cell * COLORS;
		int panelW = Math.min(132, width - 2 * MARGIN - gridSide - panelGap);
		int gridLeft = (width - gridSide - panelGap - panelW) / 2;
		Rect grid = new Rect(gridLeft, top, gridSide, gridSide);
		Rect panel = new Rect(grid.right() + panelGap, top, panelW, gridSide);

		return new ScreenLayout(compact, overviewButton, namedButton, showButton, sideButton,
				tabs, cards, named, cell, grid, panel);
	}

	/** The grid cell of a variant. */
	Rect cell(int baseColor, int patternColor) {
		return new Rect(grid.x + patternColor * cell, grid.y + baseColor * cell, cell, cell);
	}

	/** The part of an overview card for the fish: below the two lines of text, above the progress bar. */
	static Rect fishInCard(Rect card) {
		return new Rect(card.x + 6, card.y + 23, card.w - 12, card.h - 30);
	}

	/** The part of a named row for the fish: its left end. */
	static Rect fishInRow(Rect row) {
		return new Rect(row.x + 2, row.y, Math.max(22, row.h + 4), row.h);
	}

	/** The part of the preview panel for the fish: between the title and the four lines about it. */
	Rect fishInPanel() {
		return new Rect(panel.x + 6, panel.y + 16, panel.w - 12, panel.h - 64);
	}

	/** Filled pixels of a progress bar: at least one once anything is collected, all of them only
	 *  when everything is. */
	static int barFill(int width, int count, int total) {
		return Math.max(count > 0 ? 1 : 0, width * count / total);
	}
}
