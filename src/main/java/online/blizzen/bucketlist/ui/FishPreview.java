package online.blizzen.bucketlist.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.TropicalFishEntity;
import net.minecraft.nbt.NbtCompound;
import online.blizzen.bucketlist.ui.ScreenLayout.Rect;
import online.blizzen.bucketlist.variant.TropicalFishVariant;
import org.apache.commons.lang3.ArrayUtils;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Draws live tropical fish on a screen: the one place in this mod that renders an entity.
 *
 * <p>Uses {@link InventoryScreen#drawEntity}, which flushes what was drawn before it, so the
 * fish ends up on top without further care. That method centres an entity on its hitbox, but all
 * tropical fish share one small hitbox while a large one with its fins is far taller. The fish
 * is therefore placed and scaled by the {@link Shape} of its model.
 */
final class FishPreview {

	/** How a fish is turned, in degrees: 180 yaw faces the viewer, 90 is broadside. */
	record Pose(float yaw, float pitch) {

		private static final Pose SIDE = new Pose(90, 0);

		/** The furthest a fish turns towards the mouse: 20 degrees times an arctangent. */
		private static final float MAX_TURN = (float) (20 * Math.PI / 2);

		// The poses that need the most room, for a fish that is broadside and for one that turns towards
		// the mouse: from looking down to looking up, facing the viewer and turned aside. A swimming
		// fish sways by another 4.3 degrees; with its swinging tail that takes as much room as 8.
		private static final List<Pose> BROADSIDE = List.of(SIDE, new Pose(90 + 4.3F, 0));
		private static final List<Pose> TURNING = IntStream.rangeClosed(-4, 4).boxed()
				.flatMap(step -> Stream.of(180.0F, 180 + MAX_TURN + 8).map(yaw -> new Pose(yaw, step / 4.0F * MAX_TURN)))
				.toList();

		/** Turned towards the mouse just as vanilla turns the player in the inventory screen. */
		static Pose of(Rect box, boolean side, int mouseX, int mouseY) {
			if (side) {
				return SIDE;
			}
			return new Pose((float) (180 + 20 * Math.atan((box.x() + box.w() / 2.0 - mouseX) / 40)),
					(float) (20 * Math.atan((box.y() + box.h() / 2.0 - mouseY) / 40)));
		}

		/** The part of the rotation that is not the entity's own yaw. */
		private Quaternionf view() {
			return new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(pitch));
		}
	}

	/** Space taken on the screen in units of the drawing scale, relative to the entity's position. */
	record Extent(Vector3f min, Vector3f max) {

		float width() {
			return max.x - min.x;
		}

		float height() {
			return max.y - min.y;
		}
	}

	/**
	 * The outline of a type's model, seen from the side.
	 *
	 * @param middle  height of the middle of the body above the entity's position
	 * @param outline corners as pairs: distance behind the middle of the body, height above it
	 */
	private record Shape(float middle, float... outline) {

		// In model pixels (1/16 block), read off the vanilla models and textures: fins and tails
		// are mostly transparent. All bodies are 6 long and 2 thick; small ones are 3 high, large ones 6.
		private static final Shape[] OF_TYPE = {
				small(6, -1.5F, 6, 1.5F, 2, 2.5F, -2, 2.5F), // Kob
				small(5, -1.5F, 6, -0.5F, 6, 1.5F, 2, 2.5F, -2, 2.5F), // Sunstreak
				small(6, -1.5F, 7, 0.5F, 7, 1.5F, 2, 3.5F, 0, 3.5F, -2, 2.5F), // Snooper
				small(7, -1.5F, 7, 1.5F, 2, 3.5F, 1, 3.5F, -2, 2.5F), // Dasher
				small(6, -1.5F, 6, 1.5F, 3, 3.5F, -1, 3.5F), // Brinely
				small(7, -1.5F, 7, 1.5F, 3, 3.5F, 0, 4.5F, -1, 4.5F, -2, 3.5F), // Spotty
				large(-2, -4, 0, -5, 2, -5, 7, -2, 7, 2, 2, 5, 1, 5, -2, 4), // Flopper
				large(-2, -4, 2, -4, 7, -2, 7, 2, 2, 5, -1, 5), // Stripey
				large(-2, -4, 2, -6, 3, -6, 8, -1, 8, 2, 3, 6, 1, 6), // Glitter
				large(-1, -5, 0, -5, 7, -2, 7, 3, 2, 5, 1, 5, -2, 4), // Blockfish
				large(-1, -5, 2, -5, 7, -3, 7, 3, 2, 5, 0, 5, -2, 4), // Betty
				large(0, -6, 1, -6, 7, -3, 7, 3, 1, 6, 0, 6), // Clayfish
		};

		/** @param finsAndTail the outline without the front of the head, which all small fish share */
		private static Shape small(float... finsAndTail) {
			return new Shape(2, ArrayUtils.addAll(finsAndTail, -3, -1.5F, -3, 1.5F));
		}

		private static Shape large(float... finsAndTail) {
			return new Shape(5, ArrayUtils.addAll(finsAndTail, -3, -3, -3, 3));
		}

		Extent extent(Pose pose) {
			Quaternionf turn = pose.view().rotateY((float) Math.toRadians(180 - pose.yaw));
			Extent extent = new Extent(new Vector3f(Float.POSITIVE_INFINITY), new Vector3f(Float.NEGATIVE_INFINITY));
			for (int i = 0; i < outline.length; i += 2) {
				for (int x = -1; x <= 1; x += 2) {
					Vector3f corner = turn.transform(new Vector3f(x, middle + outline[i + 1], outline[i]).div(16));
					extent.min.min(corner);
					extent.max.max(corner);
				}
			}
			return extent;
		}

		/** The largest scale at which the fish fits with a little air, however far it turns. (With a
		 *  scale for the current pose it would grow and shrink as the mouse moves.) */
		float scale(Rect box, boolean side) {
			float margin = Math.max(1, box.h() / 24);
			float scale = Float.POSITIVE_INFINITY;
			for (Pose pose : side ? Pose.BROADSIDE : Pose.TURNING) {
				Extent extent = extent(pose);
				scale = Math.min(scale, (box.w() - 2 * margin) / extent.width());
				scale = Math.min(scale, (box.h() - 2 * margin) / extent.height());
			}
			return scale;
		}
	}

	static Extent extent(int variant, Pose pose) {
		return shape(variant).extent(pose);
	}

	static float scale(int variant, Rect box, boolean side) {
		return shape(variant).scale(box, side);
	}

	private static Shape shape(int variant) {
		return Shape.OF_TYPE[TropicalFishVariant.unpack(variant).typeIndex()];
	}

	// One entity for every fish drawn; it changes its variant as needed.
	private TropicalFishEntity fish;
	private int variant = Integer.MIN_VALUE;

	/** Draws a fish as large as {@code box} allows, broadside or turned towards the mouse. */
	void draw(DrawContext context, int variant, Rect box, boolean side, int mouseX, int mouseY) {
		if (!prepare(variant)) {
			return;
		}
		Pose pose = Pose.of(box, side, mouseX, mouseY);
		fish.bodyYaw = pose.yaw;
		Extent extent = extent(variant, pose);
		// The middle of the fish goes to the middle of the box, and all of it in front of the box.
		Vector3f offset = new Vector3f(extent.min).add(extent.max).div(-2);
		offset.z = -extent.max.z;
		context.enableScissor(box.x(), box.y(), box.right(), box.bottom());
		InventoryScreen.drawEntity(context, box.x() + box.w() / 2.0F, box.y() + box.h() / 2.0F,
				scale(variant, box, side), offset, pose.view(), null, fish);
		context.disableScissor();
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
}
