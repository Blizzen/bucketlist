package online.blizzen.bucketlist.store;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import online.blizzen.bucketlist.store.JsonFiles.DamagedException;
import online.blizzen.bucketlist.variant.NamedVarieties;
import online.blizzen.bucketlist.variant.TropicalFishVariant;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a save file holds. A collection only ever grows and every variant has the time it was
 * first caught, so any files of one place can be merged: the variants of both, each with its
 * earliest time. Merging twice changes nothing.
 *
 * <p>JSON shape, of which v0.1.0 wrote only {@code variants}:
 * <pre>{ "format": 2, "server": "&lt;id>", "oldFiles": { "&lt;name>": "&lt;hash>" },
 *  "variants": { "&lt;packedInt>": &lt;epochMillis> } }</pre>
 */
final class SaveData {

	private static final int FORMAT = 2;
	private static final Set<String> KNOWN = Set.of("format", "server", "oldFiles", "variants");

	/** First-caught time by variant. Change it through {@link #add} only. */
	final Map<Integer, Long> variants = new HashMap<>();
	final int[] perType = new int[TropicalFishVariant.TYPES];
	int named;
	/** Files of v0.1.0 that were dealt with: their name, and a hash of what they held. */
	final Map<String, String> oldFiles = new HashMap<>();
	/** Members this version does not know. */
	private final JsonObject others = new JsonObject();
	private double format = FORMAT;

	static SaveData parse(byte[] content) throws DamagedException {
		JsonObject json = JsonFiles.parse(content, JsonObject.class);
		SaveData data = new SaveData();
		data.format = format(json.get("format"));
		if (json.get("variants") instanceof JsonObject variants) {
			variants.entrySet().forEach(e -> {
				try {
					data.add(Integer.parseInt(e.getKey()), number(e.getValue()));
				} catch (NumberFormatException ignored) {
					// not a variant
				}
			});
		} else if (!data.isNewer()) {
			throw new DamagedException("No \"variants\"", null);
		}
		if (json.get("oldFiles") instanceof JsonObject oldFiles) {
			oldFiles.entrySet().forEach(e -> {
				if (e.getValue() instanceof JsonPrimitive hash) {
					data.oldFiles.put(e.getKey(), hash.getAsString());
				}
			});
		}
		json.entrySet().stream().filter(e -> !KNOWN.contains(e.getKey()))
				.forEach(e -> data.others.add(e.getKey(), e.getValue()));
		return data;
	}

	/** v0.1.0 wrote none. We always write a number, so anything else comes from a later version. */
	private static double format(JsonElement e) {
		if (e == null) {
			return 0;
		}
		return e instanceof JsonPrimitive p && p.isNumber() ? p.getAsDouble() : Double.POSITIVE_INFINITY;
	}

	/** The number in {@code e}, or 0 if it is missing or something else. */
	private static long number(JsonElement e) {
		try {
			return e == null ? 0 : e.getAsLong();
		} catch (NumberFormatException | UnsupportedOperationException | IllegalStateException notANumber) {
			return 0;
		}
	}

	JsonObject toJson(String id) {
		JsonObject json = new JsonObject();
		json.addProperty("format", FORMAT);
		json.addProperty("server", id);
		others.entrySet().forEach(e -> json.add(e.getKey(), e.getValue()));
		JsonObject files = new JsonObject();
		new TreeMap<>(oldFiles).forEach(files::addProperty);
		json.add("oldFiles", files);
		JsonObject caught = new JsonObject();
		new TreeMap<>(variants).forEach((variant, when) -> caught.addProperty(variant.toString(), when));
		json.add("variants", caught);
		return json;
	}

	/** Written by a later version, which may mean something by it that this one would destroy. */
	boolean isNewer() {
		return format > FORMAT;
	}

	/** Written by v0.1.0. */
	boolean isOld() {
		return format < FORMAT;
	}

	/** Records a catch. Returns true if the variant is new. Impossible variants (hand-made
	 *  items) are ignored. */
	boolean add(int variant, long epochMillis) {
		if (!TropicalFishVariant.isValid(variant)) {
			return false;
		}
		Long known = variants.get(variant);
		if (known == null || epochMillis < known) {
			variants.put(variant, epochMillis);
		}
		if (known != null) {
			return false;
		}
		perType[TropicalFishVariant.unpack(variant).typeIndex()]++;
		if (NamedVarieties.isNamed(variant)) {
			named++;
		}
		return true;
	}

	/** Takes in all of {@code other}. Where only one of the two can be kept, this one's stays. */
	void merge(SaveData other) {
		other.variants.forEach(this::add);
		other.oldFiles.forEach(oldFiles::putIfAbsent);
		other.others.entrySet().stream().filter(e -> !others.has(e.getKey()))
				.forEach(e -> others.add(e.getKey(), e.getValue()));
	}

	/** Whether writing {@code other}, which includes this, would add anything. A different hash of
	 *  an old file does not count: two clients that know different ones would take turns writing
	 *  theirs for ever. The next start then merges that file once more, which changes nothing. */
	boolean hasAllOf(SaveData other) {
		return variants.equals(other.variants) && oldFiles.keySet().containsAll(other.oldFiles.keySet());
	}
}
