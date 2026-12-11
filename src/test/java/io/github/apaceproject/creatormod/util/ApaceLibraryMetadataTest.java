package io.github.apaceproject.creatormod.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.apaceproject.creatormod.PlateMetadata;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The metadata JSON half of the import path (see {@link ApaceLibrary}): the
 * v1 core still parses exactly as before, the optional community fields
 * (name, description, tags, type, price) parse back when present, and
 * absent, wrong-typed or unknown fields are ignored — never a parse error —
 * so plain v1 files and foreign files (e.g. the bot's {@code author})
 * import unchanged.
 */
class ApaceLibraryMetadataTest {
	/** Writes a ZIP with the given entries (name → content). */
	private static Path zipWith(Path dir, String name, Map<String, String> entries) throws IOException {
		Path zipPath = dir.resolve(name);
		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath), StandardCharsets.UTF_8)) {
			for (Map.Entry<String, String> entry : entries.entrySet()) {
				zip.putNextEntry(new ZipEntry(entry.getKey()));
				zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		return zipPath;
	}

	private static ApaceLibrary.Metadata parse(String json) {
		ApaceLibrary.Metadata metadata = ApaceLibrary.parseMetadata(json);
		assertNotNull(metadata, "the metadata parses: " + json);
		return metadata;
	}

	@Test
	void v1MetadataWithoutTheNewFieldsStillParses() {
		ApaceLibrary.Metadata metadata = parse("{\"version\":1,\"size\":16,\"offset\":63,\"night\":false}");
		assertEquals(16, metadata.size());
		assertEquals(63, metadata.offset());
		assertEquals(false, metadata.night());
		assertTrue(metadata.plate().isEmpty(), "a v1 file carries no community metadata");
		assertEquals(PlateMetadata.EMPTY, metadata.plate());
	}

	@Test
	void v2MetadataWithAllFieldsParsesBack() {
		ApaceLibrary.Metadata metadata = parse("{\"version\":1,\"size\":32,\"offset\":10,\"night\":true,"
				+ "\"name\":\"The Ruined Shrine\","
				+ "\"description\":\"A short atmospheric adventure in an overgrown shrine.\","
				+ "\"tags\":[\"adventure\",\"exploration\"],"
				+ "\"type\":\"adventure\","
				+ "\"price\":120}");
		assertEquals(32, metadata.size());
		assertTrue(metadata.night());
		assertEquals(new PlateMetadata("The Ruined Shrine",
				"A short atmospheric adventure in an overgrown shrine.",
				java.util.List.of("adventure", "exploration"), PlateMetadata.Type.ADVENTURE, 120),
				metadata.plate());
	}

	@Test
	void unknownAndWrongTypedFieldsAreIgnored() {
		// Wrong types for every new field, plus the bot's future fields —
		// none of it may break the parse, and none of it is kept.
		ApaceLibrary.Metadata metadata = parse("{\"version\":1,\"size\":8,\"offset\":0,\"night\":false,"
				+ "\"name\":7,\"description\":[],\"tags\":\"nope\",\"type\":5,\"price\":\"120\","
				+ "\"author\":{\"name\":\"KotPasztet\",\"discordId\":\"1\",\"avatarUrl\":\"https://x\"},"
				+ "\"schemaVersion\":2}");
		assertEquals(8, metadata.size());
		assertTrue(metadata.plate().isEmpty(), "wrong-typed fields read as unset");
	}

	@Test
	void unknownTypeValueReadsAsUnsetNotAsAnError() {
		ApaceLibrary.Metadata metadata = parse("{\"version\":1,\"size\":8,\"offset\":0,\"night\":false,"
				+ "\"type\":\"weird\"}");
		assertNull(metadata.plate().type());
	}

	@Test
	void priceOutsideIntRangeIsIgnoredNotFatal() {
		ApaceLibrary.Metadata metadata = parse("{\"version\":1,\"size\":8,\"offset\":0,\"night\":false,"
				+ "\"price\":999999999999999999}");
		assertEquals(8, metadata.size());
		assertNull(metadata.plate().price());
	}

	@Test
	void invalidCoreIsStillRejected() {
		assertNull(ApaceLibrary.parseMetadata("{\"version\":2,\"size\":16,\"offset\":0,\"night\":false}"));
		assertNull(ApaceLibrary.parseMetadata("{\"version\":1,\"size\":12,\"offset\":0,\"night\":false}"));
		assertNull(ApaceLibrary.parseMetadata("{\"version\":1,\"size\":16,\"offset\":-1,\"night\":false}"));
		assertNull(ApaceLibrary.parseMetadata("{\"version\":1,\"size\":16,\"offset\":0}"));
		assertNull(ApaceLibrary.parseMetadata("not json"));
	}

	@Test
	void v1ZipWithoutTheNewFieldsStillReads(@TempDir Path tempDir) throws IOException {
		Path zipPath = zipWith(tempDir, "v1.buildplate", Map.of(
				"buildplate_metadata.json", "{\"version\":1,\"size\":16,\"offset\":63,\"night\":false}"));
		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			ApaceLibrary.Metadata metadata = ApaceLibrary.readMetadata(zip);
			assertNotNull(metadata);
			assertEquals(16, metadata.size());
			assertTrue(metadata.plate().isEmpty());
		}
	}

	@Test
	void v2ZipWithBotInjectedAuthorReads(@TempDir Path tempDir) throws IOException {
		// The Discord bot injects an author object at approval time (spec §2):
		// the import must read the file like any other v2 plate.
		Map<String, String> entries = new LinkedHashMap<>();
		entries.put("buildplate_metadata.json", "{\"version\":1,\"size\":16,\"offset\":63,\"night\":false,"
				+ "\"name\":\"Shrine\",\"description\":\"Overgrown.\",\"tags\":[\"parkour\"],"
				+ "\"type\":\"both\",\"price\":45,"
				+ "\"author\":{\"name\":\"KotPasztet\",\"discordId\":\"1\",\"avatarUrl\":\"https://x\"}}");
		Path zipPath = zipWith(tempDir, "v2.buildplate", entries);
		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			ApaceLibrary.Metadata metadata = ApaceLibrary.readMetadata(zip);
			assertNotNull(metadata);
			assertEquals("Shrine", metadata.plate().name());
			assertEquals(PlateMetadata.Type.BOTH, metadata.plate().type());
		}
	}
}
