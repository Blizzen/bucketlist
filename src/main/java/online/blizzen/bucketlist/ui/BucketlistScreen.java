package online.blizzen.bucketlist.ui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.text.Text;
import online.blizzen.bucketlist.BucketlistClient;
import online.blizzen.bucketlist.Settings;
import online.blizzen.bucketlist.fish.FishCatalog;
import online.blizzen.bucketlist.store.CollectionStore;
import online.blizzen.bucketlist.ui.ScreenLayout.Rect;
import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Set;

/**
 * Collection screen: a Pokédex-style grid per fish type plus a live procedural fish preview.
 *
 * <p>The overview shows all 12 types; tabs select one. The grid is that type's 16x16
 * base/pattern-color matrix (collected = full color, uncollected = dimmed). Hovering a cell
 * renders the actual tropical fish for that variant via {@link InventoryScreen#drawEntity}
 * (which brackets its own {@code context.draw()} flushes — the overlay-flush requirement is
 * handled by vanilla). {@link ScreenLayout} decides where things go.
 */
public class BucketlistScreen extends Screen {

	// ARGB swatches for the 16 dye colors (white=0 .. black=15).
	private static final int[] DYE_RGB = {
			0xFFF9FFFE, 0xFFF9801D, 0xFFC74EBD, 0xFF3AB3DA, 0xFFFED83D, 0xFF80C71F, 0xFFF38BAA, 0xFF474F52,
			0xFF9D9D97, 0xFF169C9C, 0xFF8932B8, 0xFF3C44AA, 0xFF835432, 0xFF5E7C16, 0xFFB02E26, 0xFF1D1D21
	};

	private static final int TYPE_MAX = TropicalFishVariant.COLORS * TropicalFishVariant.COLORS; // 256
	private static final float SIDE_YAW = 90.0F; // broadside facing for the Side view

	// Distinctive representative (baseColor, patternColor) per type for the overview icons —
	// each type's iconic named-variety colours, indexed by type (Kob..Clayfish).
	private static final int[] REP_BASE = {1, 11, 7, 9, 5, 6, 0, 1, 0, 10, 14, 0};
	private static final int[] REP_PATTERN = {0, 7, 14, 6, 3, 3, 4, 7, 7, 4, 0, 14};

	private final Settings settings = BucketlistClient.settings();
	private ScreenLayout layout = ScreenLayout.of(320, 240); // replaced by init()

	private int selectedType = -1; // -1 == Overview
	private int hoveredVariant = -1;

	// Reused preview entity; re-variant it only when the shown variant changes.
	private TropicalFishEntity previewFish;
	private int previewVariant = Integer.MIN_VALUE;

	public BucketlistScreen() {
		super(Text.translatable("bucketlist.screen.title"));
	}

	@Override
	protected void init() {
		layout = ScreenLayout.of(this.width, this.height);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);

		CollectionStore store = BucketlistClient.store();

		// Header.
		int cx = this.width / 2;
		int lineY = layout.compact() ? 5 : 8;
		if (!layout.compact()) {
			context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, lineY, 0xFFFFFF);
			lineY += 12;
		}
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.translatable("bucketlist.progress.global", store.count(), FishCatalog.totalVariants()), cx, lineY, 0x55FFFF);
		context.drawCenteredTextWithShadow(this.textRenderer,
				Text.translatable("bucketlist.progress.named", store.namedCount(), FishCatalog.namedTotal()), cx, lineY + 11, 0xFFD55F);

		drawButton(context, layout.overviewButton(), Text.translatable("bucketlist.screen.overview"),
				mouseX, mouseY, selectedType < 0, 0xFFFFFFFF);
		drawButton(context, layout.showButton(),
				Text.translatable(settings.missingOnly ? "bucketlist.screen.show_missing" : "bucketlist.screen.show_all"),
				mouseX, mouseY, settings.missingOnly, 0xFF55AAFF);
		drawButton(context, layout.sideButton(),
				Text.translatable(settings.sideView ? "bucketlist.screen.side_on" : "bucketlist.screen.side_off"),
				mouseX, mouseY, settings.sideView, 0xFF55AAFF);
		drawTabs(context, mouseX, mouseY, store);

		if (selectedType < 0) {
			drawOverview(context, mouseX, mouseY, store);
			return;
		}
		hoveredVariant = -1;
		drawGrid(context, mouseX, mouseY, store.collectedVariants());
		drawPreview(context, mouseX, mouseY, store);
	}

	private void drawButton(DrawContext context, Rect r, Text label, int mouseX, int mouseY, boolean on, int onBorder) {
		context.fill(r.x(), r.y(), r.right(), r.bottom(), r.contains(mouseX, mouseY) ? 0xFF333333 : 0xFF222222);
		context.drawBorder(r.x(), r.y(), r.w(), r.h(), on ? onBorder : 0xFF000000);
		drawFitted(context, label, r.centerX(), r.y() + (r.h() - 8) / 2, r.w() - 4, 0xFFFFFF);
	}

	/** Centered text, scaled down if it is wider than {@code maxWidth}. */
	private void drawFitted(DrawContext context, Text text, int centerX, int y, int maxWidth, int color) {
		int w = this.textRenderer.getWidth(text);
		if (w <= maxWidth) {
			context.drawCenteredTextWithShadow(this.textRenderer, text, centerX, y, color);
			return;
		}
		float scale = maxWidth / (float) w;
		context.getMatrices().push();
		context.getMatrices().translate(centerX, y + 4 * (1 - scale), 0);
		context.getMatrices().scale(scale, scale, 1);
		context.drawCenteredTextWithShadow(this.textRenderer, text, 0, 0, color);
		context.getMatrices().pop();
	}

	private static void drawProgressBar(DrawContext context, int x, int y, int w, int count) {
		context.fill(x, y, x + w, y + 3, 0xFF101010);
		int fill = Math.round(w * (count / (float) TYPE_MAX));
		if (fill > 0) {
			context.fill(x, y, x + fill, y + 3, count >= TYPE_MAX ? 0xFF55FF55 : 0xFF55AAFF);
		}
	}

	private void drawFish(DrawContext context, int variant, int x1, int y1, int x2, int y2, int size, int mouseX, int mouseY) {
		ensurePreviewFish(variant);
		if (previewFish == null) {
			return;
		}
		if (settings.sideView) {
			renderFishSide(context, x1, y1, x2, y2, size, previewFish);
		} else {
			InventoryScreen.drawEntity(context, x1, y1, x2, y2, size, 0.0F, mouseX, mouseY, previewFish);
		}
	}

	private void drawOverview(DrawContext context, int mouseX, int mouseY, CollectionStore store) {
		for (int i = 0; i < TropicalFishVariant.TYPES; i++) {
			Rect r = layout.cards().get(i);
			int count = store.typeCount(i);
			boolean hover = r.contains(mouseX, mouseY);
			boolean complete = count >= TYPE_MAX;
			context.fill(r.x(), r.y(), r.right(), r.bottom(), hover ? 0xFF2A2A2A : 0xFF1A1A1A);
			context.drawBorder(r.x(), r.y(), r.w(), r.h(), complete ? 0xFF55FF55 : (hover ? 0xFFFFFFFF : 0xFF000000));

			// Name + count, centered at the top.
			context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(TropicalFishVariant.TYPE_NAMES[i]),
					r.centerX(), r.y() + 4, complete ? 0x55FF55 : 0xFFFFFF);
			context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(count + " / " + TYPE_MAX),
					r.centerX(), r.y() + 14, 0xC0C0C0);

			// Big centered representative fish (the type's iconic colours).
			int variant = new TropicalFishVariant(i / TropicalFishVariant.PATTERNS, i % TropicalFishVariant.PATTERNS,
					REP_BASE[i], REP_PATTERN[i]).pack();
			int fishTop = r.y() + 24;
			int fishBottom = r.bottom() - 8;
			int size = Math.min(70, (fishBottom - fishTop) * 5 / 3);
			drawFish(context, variant, r.x() + 8, fishTop, r.right() - 8, fishBottom, size, mouseX, mouseY);

			drawProgressBar(context, r.x() + 6, r.bottom() - 6, r.w() - 12, count);
		}
	}

	private void drawTabs(DrawContext context, int mouseX, int mouseY, CollectionStore store) {
		for (int i = 0; i < TropicalFishVariant.TYPES; i++) {
			Rect r = layout.tabs().get(i);
			int count = store.typeCount(i);
			boolean sel = i == selectedType;
			int bg = sel ? 0xFF4A4A4A : (r.contains(mouseX, mouseY) ? 0xFF333333 : 0xFF222222);
			context.fill(r.x(), r.y(), r.right(), r.bottom(), bg);
			context.drawBorder(r.x(), r.y(), r.w(), r.h(), sel ? 0xFFFFFFFF : 0xFF000000);
			drawFitted(context, Text.literal(TropicalFishVariant.TYPE_NAMES[i]), r.centerX(), r.y() + (r.h() - 12) / 2, r.w() - 4,
					sel ? 0xFFFFFF : (count >= TYPE_MAX ? 0x55FF55 : 0xC0C0C0));
			drawProgressBar(context, r.x() + 3, r.bottom() - 5, r.w() - 6, count);
		}
	}

	private void drawGrid(DrawContext context, int mouseX, int mouseY, Set<Integer> collected) {
		int cell = layout.cell();
		int inset = Math.max(1, cell / 4);
		for (FishCatalog.Leaf leaf : FishCatalog.types().get(selectedType).leaves()) {
			int x = layout.grid().x() + leaf.patternColor() * cell;
			int y = layout.grid().y() + leaf.baseColor() * cell;
			boolean got = collected.contains(leaf.variant());

			if (settings.missingOnly && got) {
				// In the missing-only view, collected variants become empty slots.
				context.fill(x, y, x + cell, y + cell, 0xFF181818);
			} else {
				context.fill(x, y, x + cell, y + cell, DYE_RGB[leaf.baseColor()]);
				context.fill(x + inset, y + inset, x + cell - inset, y + cell - inset, DYE_RGB[leaf.patternColor()]);
				if (!settings.missingOnly && !got) {
					context.fill(x, y, x + cell, y + cell, 0xC8101010); // dim uncollected in the full view
				}
				if (leaf.named()) {
					context.fill(x + cell - 4, y + 1, x + cell - 1, y + 4, 0xFFFFD700); // gold corner = named variety
				}
			}

			if (mouseX >= x && mouseX < x + cell && mouseY >= y && mouseY < y + cell) {
				hoveredVariant = leaf.variant();
				context.drawBorder(x, y, cell, cell, 0xFFFFFFFF);
			}
		}
	}

	/** The box beside the grid: type progress, the live fish, and what it is. */
	private void drawPreview(DrawContext context, int mouseX, int mouseY, CollectionStore store) {
		Rect r = layout.panel();
		context.fill(r.x(), r.y(), r.right(), r.bottom(), 0xC0000000);
		context.drawBorder(r.x(), r.y(), r.w(), r.h(), 0xFF555555);

		int count = store.typeCount(selectedType);
		int textW = r.w() - 6;
		drawFitted(context, Text.literal(TropicalFishVariant.TYPE_NAMES[selectedType] + " — " + count + " / " + TYPE_MAX),
				r.centerX(), r.y() + 5, textW, count >= TYPE_MAX ? 0x55FF55 : 0xFFFFFF);

		int shown = hoveredVariant >= 0 ? hoveredVariant
				: FishCatalog.types().get(selectedType).leaves().get(0).variant();
		int linesY = r.bottom() - 46;
		drawFish(context, shown, r.x() + 6, r.y() + 16, r.right() - 6, linesY - 2, 80, mouseX, mouseY);

		TropicalFishVariant tv = TropicalFishVariant.unpack(shown);
		String nameKey = NamedVarieties.nameKey(shown);
		if (nameKey != null) {
			drawFitted(context, Text.translatable(nameKey), r.centerX(), linesY, textW, 0xFFD55F);
		}
		drawFitted(context, Text.translatable("bucketlist.screen.base", TropicalFishVariant.COLOR_NAMES[tv.baseColor()]),
				r.centerX(), linesY + 11, textW, 0xC0C0C0);
		drawFitted(context, Text.translatable("bucketlist.screen.pattern", TropicalFishVariant.COLOR_NAMES[tv.patternColor()]),
				r.centerX(), linesY + 22, textW, 0xC0C0C0);
		boolean got = store.collectedVariants().contains(shown);
		drawFitted(context, Text.translatable(got ? "bucketlist.screen.collected" : "bucketlist.screen.not_collected"),
				r.centerX(), linesY + 33, textW, got ? 0x55FF55 : 0x808080);
	}

	private void ensurePreviewFish(int variant) {
		if (this.client == null || this.client.world == null) {
			previewFish = null;
			return;
		}
		if (previewFish == null) {
			// Report as in-water so the renderer skips its "flopping on land" 90deg Z-rotation
			// (TropicalFishEntityRenderer.setupTransforms) and shows the upright swimming pose.
			previewFish = new TropicalFishEntity(EntityType.TROPICAL_FISH, this.client.world) {
				@Override
				public boolean isTouchingWater() {
					return true;
				}
			};
		}
		if (previewVariant != variant) {
			NbtCompound nbt = new NbtCompound();
			nbt.putInt(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY, variant);
			previewFish.copyDataFromNbt(nbt);
			previewVariant = variant;
		}
		// Drive the swim animation from world time (the entity isn't ticked in the GUI).
		previewFish.age = (int) this.client.world.getTime();
	}

	/** Renders the fish at a fixed broadside yaw (no mouse tracking) via the low-level
	 *  entity-render path, so its full shape is exposed. Swim animation still runs (age). */
	private void renderFishSide(DrawContext context, int x1, int y1, int x2, int y2, float size, TropicalFishEntity fish) {
		float gx = (x1 + x2) / 2.0F;
		float gy = (y1 + y2) / 2.0F;
		fish.bodyYaw = SIDE_YAW;
		fish.setYaw(SIDE_YAW);
		fish.setPitch(0.0F);
		fish.headYaw = SIDE_YAW;
		fish.prevHeadYaw = SIDE_YAW;
		float scale = fish.getScale();
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		Vector3f translation = new Vector3f(0.0F, fish.getHeight() / 2.0F, 0.0F);
		context.enableScissor(x1, y1, x2, y2);
		InventoryScreen.drawEntity(context, gx, gy, size / scale, translation, rotation, null, fish);
		context.disableScissor();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (layout.showButton().contains(mouseX, mouseY)) {
			settings.missingOnly = !settings.missingOnly;
			settings.save();
			return true;
		}
		if (layout.sideButton().contains(mouseX, mouseY)) {
			settings.sideView = !settings.sideView;
			settings.save();
			return true;
		}
		if (layout.overviewButton().contains(mouseX, mouseY)) {
			selectedType = -1;
			return true;
		}
		for (int i = 0; i < TropicalFishVariant.TYPES; i++) {
			if (layout.tabs().get(i).contains(mouseX, mouseY)
					|| (selectedType < 0 && layout.cards().get(i).contains(mouseX, mouseY))) {
				selectedType = i;
				return true;
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (BucketlistClient.isOpenKey(keyCode, scanCode)) {
			this.close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
