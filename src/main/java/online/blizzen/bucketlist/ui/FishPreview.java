package online.blizzen.bucketlist.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.nbt.NbtCompound;
import online.blizzen.bucketlist.ui.ScreenLayout.Rect;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws live tropical fish on a screen: the one place in this mod that renders an entity.
 *
 * <p>Uses {@link InventoryScreen#drawEntity}, which flushes what was drawn before it, so the
 * fish ends up on top without further care.
 */
final class FishPreview {

	private static final float SIDE_YAW = 90.0F; // broadside

	// One entity for every fish drawn; it changes its variant as needed.
	private TropicalFishEntity fish;
	private int variant = Integer.MIN_VALUE;

	/** Draws a fish in {@code box}, broadside or turned towards the mouse. */
	void draw(DrawContext context, int variant, Rect box, int size, boolean side, int mouseX, int mouseY) {
		if (!prepare(variant)) {
			return;
		}
		if (side) {
			drawSide(context, box, size);
		} else {
			InventoryScreen.drawEntity(context, box.x(), box.y(), box.right(), box.bottom(), size, 0.0F, mouseX, mouseY, fish);
		}
	}

	private boolean prepare(int variant) {
		ClientWorld world = MinecraftClient.getInstance().world;
		if (world == null) {
			return false;
		}
		if (fish == null) {
			// Report as in-water so the renderer skips its "flopping on land" 90deg Z-rotation
			// (TropicalFishEntityRenderer.setupTransforms) and shows the upright swimming pose.
			fish = new TropicalFishEntity(EntityType.TROPICAL_FISH, world) {
				@Override
				public boolean isTouchingWater() {
					return true;
				}
			};
		}
		if (this.variant != variant) {
			NbtCompound nbt = new NbtCompound();
			nbt.putInt(TropicalFishEntity.BUCKET_VARIANT_TAG_KEY, variant);
			fish.copyDataFromNbt(nbt);
			this.variant = variant;
		}
		// Drive the swim animation from world time (the entity isn't ticked in the GUI).
		fish.age = (int) world.getTime();
		return true;
	}

	private void drawSide(DrawContext context, Rect box, float size) {
		fish.bodyYaw = SIDE_YAW;
		fish.setYaw(SIDE_YAW);
		fish.setPitch(0.0F);
		fish.headYaw = SIDE_YAW;
		fish.prevHeadYaw = SIDE_YAW;
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
		Vector3f translation = new Vector3f(0.0F, fish.getHeight() / 2.0F, 0.0F);
		context.enableScissor(box.x(), box.y(), box.right(), box.bottom());
		InventoryScreen.drawEntity(context, box.x() + box.w() / 2.0F, box.y() + box.h() / 2.0F, size / fish.getScale(),
				translation, rotation, null, fish);
		context.disableScissor();
	}
}
