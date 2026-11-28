package io.github.apaceproject.creatormod;

import io.github.apaceproject.creatormod.util.SupportedBlocks;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint of the Apace Creator Mod.
 *
 * <p>The mod registers nothing up front: all features hang off the game menu
 * (see {@code GameMenuScreenMixin}) and load their data lazily. The supported
 * block set is warmed up here so a missing or broken resource shows up in the
 * log immediately instead of during the first export.
 */
public class ApaceCreatorModClient implements ClientModInitializer {
	public static final String MOD_ID = "apace_creator";
	public static final Logger LOGGER = LoggerFactory.getLogger("ApaceCreatorMod");

	@Override
	public void onInitializeClient() {
		LOGGER.info("Apace Creator Mod initialized ({} supported block ids)", SupportedBlocks.get().size());
	}
}
