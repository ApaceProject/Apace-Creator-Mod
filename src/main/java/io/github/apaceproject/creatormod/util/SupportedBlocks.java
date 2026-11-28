package io.github.apaceproject.creatormod.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * The set of block ids that Minecraft Earth clients can display, loaded once
 * from {@code /assets/apace_creator/mce_supported_blocks.json}.
 *
 * <p>Blocks outside this set are stripped out of an exported buildplate by the
 * consuming Apace server (they render as air in Minecraft Earth), so the
 * export screen warns about them.
 */
public final class SupportedBlocks {
	private static final String RESOURCE_PATH = "/assets/apace_creator/mce_supported_blocks.json";
	/** Minimal fallback used only if the bundled resource cannot be read. */
	private static final Set<String> FALLBACK = Set.of("minecraft:air", "minecraft:stone");

	private static volatile Set<String> loaded;

	private SupportedBlocks() {
	}

	public static Set<String> get() {
		Set<String> set = loaded;
		if (set == null) {
			synchronized (SupportedBlocks.class) {
				if (loaded == null) {
					loaded = load();
				}
				set = loaded;
			}
		}
		return set;
	}

	private static Set<String> load() {
		try (InputStream in = SupportedBlocks.class.getResourceAsStream(RESOURCE_PATH)) {
			if (in == null) {
				ApaceCreatorModClient.LOGGER.warn("{} is missing, falling back to a minimal block set", RESOURCE_PATH);
				return FALLBACK;
			}
			JsonArray array = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonArray();
			Set<String> blocks = new HashSet<>(array.size());
			for (JsonElement element : array) {
				blocks.add(element.getAsString());
			}
			ApaceCreatorModClient.LOGGER.info("Loaded {} supported block ids from {}", blocks.size(), RESOURCE_PATH);
			return Collections.unmodifiableSet(blocks);
		} catch (Exception e) {
			ApaceCreatorModClient.LOGGER.warn("Could not read {}, falling back to a minimal block set", RESOURCE_PATH, e);
			return FALLBACK;
		}
	}
}
