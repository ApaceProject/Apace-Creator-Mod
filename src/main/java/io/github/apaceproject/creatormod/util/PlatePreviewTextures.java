package io.github.apaceproject.creatormod.util;

import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * A small per-screen cache that loads the {@code preview.png} entry of a
 * buildplate ZIP into a {@link NativeImageBackedTexture} and hands out one
 * {@link Identifier} per ZIP file.
 *
 * <p>Screens own one cache, draw thumbnails through {@link #get}, and must
 * call {@link #close} when the screen goes away ({@code removed()} and before
 * every re-{@code init()}) — that releases the GL textures and their images,
 * so no leaks are left behind. Loading happens lazily and on the render
 * thread (screen init/render and {@code removed()} are all on it); a missing
 * or broken preview is cached as "none" so a broken ZIP never triggers a
 * re-read per frame.
 */
public final class PlatePreviewTextures {
	private final Map<Path, @Nullable Identifier> loaded = new HashMap<>();
	private int counter;

	/**
	 * The texture for the preview.png inside the given buildplate ZIP, loading
	 * it on first use; null when the ZIP has no preview or it cannot be read.
	 */
	public @Nullable Identifier get(Path zipFile) {
		Path key = zipFile.toAbsolutePath().normalize();
		if (this.loaded.containsKey(key)) {
			return this.loaded.get(key);
		}
		Identifier id = this.load(key);
		this.loaded.put(key, id);
		return id;
	}

	private @Nullable Identifier load(Path zipFile) {
		try (ZipFile zip = new ZipFile(zipFile.toFile(), StandardCharsets.UTF_8)) {
			ZipEntry entry = zip.getEntry(BuildplatePreview.ZIP_ENTRY);
			if (entry == null) {
				return null;
			}
			NativeImage image = NativeImage.read(zip.getInputStream(entry));
			NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
			// Identifiers only allow [a-z0-9_.-/] in the path — sanitize the
			// file name and keep it unique with a per-cache counter.
			Identifier id = new Identifier(ApaceCreatorModClient.MOD_ID,
					"preview/" + this.counter++ + "/" + ApaceLibrary.safeFileName(zipFile.getFileName().toString()));
			MinecraftClient.getInstance().getTextureManager().registerTexture(id, texture);
			return id;
		} catch (IOException | RuntimeException e) {
			ApaceCreatorModClient.LOGGER.warn(
					"Could not load the preview image from {}", zipFile, e);
			return null;
		}
	}

	/** Releases every texture this cache created (idempotent). */
	public void close() {
		TextureManager textureManager = MinecraftClient.getInstance().getTextureManager();
		Iterator<Map.Entry<Path, @Nullable Identifier>> it = this.loaded.entrySet().iterator();
		while (it.hasNext()) {
			Identifier id = it.next().getValue();
			if (id != null) {
				textureManager.destroyTexture(id);
			}
			it.remove();
		}
	}
}
