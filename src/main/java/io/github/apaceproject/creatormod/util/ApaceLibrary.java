package io.github.apaceproject.creatormod.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import io.github.apaceproject.creatormod.ApaceCreatorModClient;
import io.github.apaceproject.creatormod.PlateMetadata;
import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

/**
 * The local buildplate library: {@code .minecraft/Apace-Creator/Buildplates/}.
 *
 * <p>Apace buildplate ZIPs dropped into this folder can be imported into a
 * freshly created Buildplate world via the library screen. Entries are listed
 * with their parsed metadata; a ZIP without valid metadata or missing region
 * files shows as "(invalid)" and cannot be imported.
 *
 * <p>This class also owns the dedicated exports folder
 * ({@code .minecraft/Apace-Creator/Exports/}, {@link #getExportsDir()}): the
 * single place every exported buildplate file is written into, kept as a
 * sibling of the import library so exported plates never mix with files dropped
 * there for import.
 *
 * <p>A buildplate file — whichever extension it carries — is a regular ZIP
 * with the same container format the export flow produces and the Apace server
 * consumes: four {@code region/r.X.Z.mca} files, four {@code entities/r.X.Z.mca}
 * files and a root {@code buildplate_metadata.json}
 * ({@code {"version":1,"size":<8|16|32>,"offset":<int>,"night":<bool>}} plus
 * the optional community fields — name, description, tags, type, price — see
 * {@link PlateMetadata}). Exports use {@link #BUILDPLATE_EXTENSION}; files
 * ending in {@link #ZIP_EXTENSION} are accepted as the same container so older
 * exports and third-party ZIPs keep importing.
 */
public final class ApaceLibrary {
	public static final String FOLDER_PATH = "Apace-Creator/Buildplates";
	/**
	 * Buildplate extension every export uses: a {@code .buildplate} file is a
	 * regular ZIP archive with the standard buildplate entries — only the
	 * name differs from a {@code .zip}.
	 */
	public static final String BUILDPLATE_EXTENSION = ".buildplate";
	/**
	 * Legacy container extension: a {@code .zip} file is accepted by import as
	 * the exact same container (checked by content, not by extension).
	 */
	public static final String ZIP_EXTENSION = ".zip";
	/**
	 * Short, game-dir-relative form of {@link #FOLDER_PATH} for UI text — the
	 * mod never renders absolute file-system paths on screen.
	 */
	public static final String DISPLAY_PATH = ".minecraft/" + FOLDER_PATH;
	/**
	 * The dedicated exports folder every exported buildplate file is written
	 * into: {@code .minecraft/Apace-Creator/Exports/}, a sibling of the import
	 * library ({@link #FOLDER_PATH}). Defined once here — {@link BuildplateExporter}
	 * writes into it and the export screen names it.
	 */
	public static final String EXPORTS_FOLDER_PATH = "Apace-Creator/Exports";
	/**
	 * Short, game-dir-relative form of {@link #EXPORTS_FOLDER_PATH} for UI text —
	 * the mod never renders absolute file-system paths on screen.
	 */
	public static final String EXPORTS_DISPLAY_PATH = ".minecraft/" + EXPORTS_FOLDER_PATH;
	public static final String METADATA_FILE = "buildplate_metadata.json";
	/** The eight region files every valid buildplate file must contain. */
	public static final Set<String> REGION_ENTRIES = Set.of(
			"region/r.-1.-1.mca", "region/r.-1.0.mca", "region/r.0.-1.mca", "region/r.0.0.mca",
			"entities/r.-1.-1.mca", "entities/r.-1.0.mca", "entities/r.0.-1.mca", "entities/r.0.0.mca");

	private static final String INVALID_MISSING_METADATA = "no metadata file";
	private static final String INVALID_BAD_METADATA = "unreadable file";
	private static final String INVALID_MISSING_REGIONS = "missing region files";

	/**
	 * Parsed buildplate metadata (same shape the Apace server reads): the v1
	 * core (size, offset, night) plus the optional community fields carried
	 * in {@link #plate} — empty for plain v1 files.
	 */
	public record Metadata(int size, int offset, boolean night, PlateMetadata plate) {
	}

	/** One library listing row. */
	public record Entry(Path file, String fileName, String plateName, @Nullable Metadata metadata, boolean valid,
			@Nullable String invalidReason, long bytes) {
		public String summary() {
			if (!this.valid || this.metadata == null) {
				return "Not a valid buildplate"
						+ (this.invalidReason == null ? "" : " — " + this.invalidReason);
			}
			Metadata metadata = this.metadata;
			return metadata.size() + "×" + metadata.size()
					+ " · ground Y=" + metadata.offset()
					+ " · " + (metadata.night() ? "night" : "daytime");
		}
	}

	private ApaceLibrary() {
	}

	/** The library folder, created on demand. */
	public static Path getDir() {
		Path dir = FabricLoader.getInstance().getGameDir().resolve(FOLDER_PATH);
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			ApaceCreatorModClient.LOGGER.warn("Could not create the buildplate library folder {}", dir, e);
		}
		return dir;
	}

	/**
	 * The dedicated exports folder every exported buildplate file is written
	 * into, created on demand — the sibling of the import library folder
	 * ({@link #getDir()}). The library's "Open folder" button opens the
	 * library folder next to it.
	 */
	public static Path getExportsDir() {
		Path dir = FabricLoader.getInstance().getGameDir().resolve(EXPORTS_FOLDER_PATH);
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			ApaceCreatorModClient.LOGGER.warn("Could not create the buildplate exports folder {}", dir, e);
		}
		return dir;
	}

	/**
	 * Whether "Open folder" buttons can work on this system. Prefers the
	 * system's own opener ({@code explorer}/{@code open}/{@code xdg-open} on
	 * PATH) because the AWT Desktop API's browse action is unreliable on
	 * Linux launchers: flatpak sandboxes (Modrinth App) ship JVMs without the
	 * GTK peer, so {@code Desktop.Action.BROWSE} reports unsupported and the
	 * buttons stayed hidden forever — the 0.3.5-and-earlier bug. Callers hide
	 * their button when this returns {@code false}.
	 */
	public static boolean canOpenFolders() {
		if (findSystemOpener() != null) {
			return true;
		}
		try {
			return Desktop.isDesktopSupported()
					&& Desktop.getDesktop().isSupported(Desktop.Action.BROWSE);
		} catch (Throwable t) {
			ApaceCreatorModClient.LOGGER.info("AWT Desktop API unavailable", t);
			return false;
		}
	}

	/** Opens the buildplate library folder in the system file manager. */
	public static boolean openFolder() {
		return openFolder(getDir());
	}

	/**
	 * Opens the given folder in the system file manager — the one
	 * implementation behind every "Open folder" button in the mod. Tries the
	 * system opener first (works inside flatpak sandboxes, where
	 * {@code xdg-open} routes through the desktop portal), falling back to the
	 * AWT Desktop API.
	 *
	 * @return {@code true} when the file manager was opened; {@code false} when
	 *         unsupported (already logged at info) or every opener failed
	 *         (already logged with the cause) — callers just hide the button.
	 */
	public static boolean openFolder(Path dir) {
		String opener = findSystemOpener();
		if (opener != null) {
			try {
				new ProcessBuilder(opener, dir.toAbsolutePath().toString()).start();
				return true;
			} catch (IOException e) {
				ApaceCreatorModClient.LOGGER.warn("System opener {} failed for {}", opener, dir, e);
			}
		}
		try {
			if (Desktop.isDesktopSupported()
					&& Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
				Desktop.getDesktop().browse(dir.toUri());
				return true;
			}
		} catch (Throwable t) {
			ApaceCreatorModClient.LOGGER.warn("AWT browse failed for {}", dir, t);
		}
		ApaceCreatorModClient.LOGGER.info("Cannot open folders on this system; folder at {}", dir);
		return false;
	}

	/**
	 * The system's folder-opener command for this OS, or {@code null} when
	 * none found on PATH. Checked with a filesystem scan (no process spawn) so
	 * it is safe to call from UI code on every screen refresh.
	 */
	@Nullable
	private static String findSystemOpener() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("win")) {
			return "explorer";
		}
		if (os.contains("mac") || os.contains("darwin")) {
			return "open";
		}
		return commandOnPath("xdg-open") ? "xdg-open" : null;
	}

	/** Whether the given command exists and is executable somewhere on PATH. */
	private static boolean commandOnPath(String command) {
		String path = System.getenv("PATH");
		if (path == null || path.isBlank()) {
			return false;
		}
		for (String dir : path.split(File.pathSeparator)) {
			if (Files.isExecutable(Path.of(dir, command))) {
				return true;
			}
		}
		return false;
	}

	/** Lists the *.zip and *.buildplate files in the library, sorted by file name. */
	public static List<Entry> list() {
		Path dir = getDir();
		List<Entry> entries = new ArrayList<>();
		if (!Files.isDirectory(dir)) {
			return entries;
		}
		try (var stream = Files.newDirectoryStream(dir, ApaceLibrary::isLibraryFile)) {
			for (Path file : stream) {
				entries.add(inspect(file));
			}
		} catch (IOException e) {
			ApaceCreatorModClient.LOGGER.warn("Could not list the buildplate library folder {}", dir, e);
		}
		entries.sort(Comparator.comparing(Entry::fileName, String.CASE_INSENSITIVE_ORDER));
		return entries;
	}

	/** Whether a file name is a library container: {@code .buildplate} or {@code .zip}. */
	private static boolean isLibraryFile(Path file) {
		String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
		return name.endsWith(BUILDPLATE_EXTENSION) || name.endsWith(ZIP_EXTENSION);
	}

	public static Entry inspect(Path file) {
		String fileName = file.getFileName().toString();
		String lowerName = fileName.toLowerCase(Locale.ROOT);
		String plateName = lowerName.endsWith(BUILDPLATE_EXTENSION)
				? fileName.substring(0, fileName.length() - BUILDPLATE_EXTENSION.length())
				: lowerName.endsWith(ZIP_EXTENSION)
						? fileName.substring(0, fileName.length() - ZIP_EXTENSION.length())
						: fileName;
		long bytes;
		try {
			bytes = Files.size(file);
		} catch (IOException e) {
			bytes = 0;
		}
		try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
			Metadata metadata = readMetadata(zip);
			if (metadata == null) {
				return new Entry(file, fileName, plateName, null, false, INVALID_MISSING_METADATA, bytes);
			}
			if (!hasAllRegionEntries(zip)) {
				return new Entry(file, fileName, plateName, metadata, false, INVALID_MISSING_REGIONS, bytes);
			}
			return new Entry(file, fileName, plateName, metadata, true, null, bytes);
		} catch (IOException e) {
			return new Entry(file, fileName, plateName, null, false, INVALID_BAD_METADATA, bytes);
		}
	}

	public static boolean hasAllRegionEntries(ZipFile zip) {
		for (String entryName : REGION_ENTRIES) {
			ZipEntry entry = zip.getEntry(entryName);
			if (entry == null) {
				return false;
			}
		}
		return true;
	}

	/** Reads and parses {@code buildplate_metadata.json} from an open ZIP; null when absent. */
	public static @Nullable Metadata readMetadata(ZipFile zip) throws IOException {
		ZipEntry entry = zip.getEntry(METADATA_FILE);
		if (entry == null) {
			return null;
		}
		try (InputStream in = zip.getInputStream(entry);
				InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
			StringBuilder builder = new StringBuilder();
			char[] buffer = new char[2048];
			int read;
			while ((read = reader.read(buffer)) >= 0) {
				builder.append(buffer, 0, read);
			}
			return parseMetadata(builder.toString());
		}
	}

	/**
	 * Parses the metadata JSON the same way the Apace server does (version 1,
	 * {@code size} of 8/16/32, integer {@code offset}, boolean
	 * {@code night}); returns null on any mismatch. The optional community
	 * fields (name, description, tags, type, price — see
	 * {@link PlateMetadata}) are read leniently: absent, wrong-typed or
	 * unknown values are simply ignored, never a parse error, so plain v1
	 * files and foreign files parse exactly as before.
	 */
	public static @Nullable Metadata parseMetadata(String json) {
		try {
			var element = JsonParser.parseString(json);
			if (!element.isJsonObject()) {
				return null;
			}
			JsonObject object = element.getAsJsonObject();
			if (!object.has("version") || object.get("version").getAsInt() != 1) {
				return null;
			}
			if (!object.has("size") || !object.has("offset") || !object.has("night")) {
				return null;
			}
			int size = object.get("size").getAsInt();
			if (size != 8 && size != 16 && size != 32) {
				return null;
			}
			int offset = object.get("offset").getAsInt();
			if (offset < 0) {
				return null;
			}
			boolean night = object.get("night").getAsBoolean();
			return new Metadata(size, offset, night, parsePlateMetadata(object));
		} catch (RuntimeException e) {
			return null;
		}
	}

	/**
	 * The optional community fields, read leniently: a field that is absent or
	 * not the expected JSON type is ignored (null / empty), never a parse
	 * error — unknown or future fields never break the import, and an unknown
	 * {@code type} value reads as unset.
	 */
	private static PlateMetadata parsePlateMetadata(JsonObject object) {
		String name = optionalString(object, "name");
		String description = optionalString(object, "description");
		List<String> tags = new ArrayList<>();
		if (object.get("tags") instanceof JsonArray tagArray) {
			for (JsonElement tag : tagArray) {
				if (tag.isJsonPrimitive() && tag.getAsJsonPrimitive().isString()) {
					tags.add(tag.getAsString());
				}
			}
		}
		String typeId = optionalString(object, "type");
		Integer price = null;
		if (object.get("price") instanceof JsonPrimitive primitive && primitive.isNumber()) {
			// Gson's getAsInt() silently wraps out-of-range values, so read it as
			// a double and keep it only when it lands inside the int range.
			double value = primitive.getAsDouble();
			if (Double.isFinite(value) && value >= 0 && value <= Integer.MAX_VALUE) {
				price = (int) value;
			}
		}
		List<PlateMetadata.RecommendedItem> recommendedItems = new ArrayList<>();
		if (object.get("recommendedItems") instanceof JsonArray recommendedArray) {
			// One malformed entry never breaks the whole import: entries with a
			// readable id and a sane count are kept, anything else is skipped.
			for (JsonElement element : recommendedArray) {
				if (!(element instanceof JsonObject entry)
						|| !(entry.get("id") instanceof JsonPrimitive idPrimitive && idPrimitive.isString())) {
					continue;
				}
				int count = 1;
				if (entry.get("count") instanceof JsonPrimitive countPrimitive && countPrimitive.isNumber()) {
					double value = countPrimitive.getAsDouble();
					if (Double.isFinite(value) && value >= 1 && value <= PlateMetadata.MAX_RECOMMENDED_COUNT) {
						count = (int) value;
					}
				}
				try {
					recommendedItems.add(new PlateMetadata.RecommendedItem(
							PlateMetadata.normalizeRecommendedItem(idPrimitive.getAsString()), count));
				} catch (IllegalArgumentException e) {
					// An unreadable id (a foreign namespace, a blank string) drops
					// this one entry — the rest of the metadata still imports.
				}
			}
		}
		return new PlateMetadata(name, description, tags, PlateMetadata.Type.tryParse(typeId), price, recommendedItems);
	}

	/** The string at {@code key}, or null when absent or not a string. */
	private static @Nullable String optionalString(JsonObject object, String key) {
		return object.get(key) instanceof JsonPrimitive primitive && primitive.isString()
				? primitive.getAsString() : null;
	}

	/** File-system-safe name for files derived from a plate name. */
	public static String safeFileName(String name) {
		String sanitized = name.replaceAll("[^A-Za-z0-9-_]", "_").toLowerCase(Locale.ROOT);
		if (sanitized.length() > 60) {
			sanitized = sanitized.substring(0, 60);
		}
		return sanitized.isEmpty() ? "buildplate" : sanitized;
	}
}
