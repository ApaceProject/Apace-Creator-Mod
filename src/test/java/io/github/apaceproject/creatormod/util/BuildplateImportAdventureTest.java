package io.github.apaceproject.creatormod.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.apaceproject.creatormod.adventure.AdventureJson;
import io.github.apaceproject.creatormod.adventure.AdventureSpec;
import io.github.apaceproject.creatormod.util.BuildplateExporterAdventureTest;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The {@code adventure.json} half of the import flow: the entry is read from
 * real buildplate ZIPs and parses back into the exact spec the export wrote —
 * so an imported plate can be re-playtested with {@code /adventure start} and
 * re-exported with its adventure intact. ZIPs without the entry import as
 * plain plates (null).
 */
class BuildplateImportAdventureTest {
	/** Writes a ZIP with the given entries (name → content). */
	private static Path zipWith(Path dir, String name, java.util.Map<String, String> entries)
			throws IOException {
		Path zipPath = dir.resolve(name);
		try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath), StandardCharsets.UTF_8)) {
			for (java.util.Map.Entry<String, String> entry : entries.entrySet()) {
				zip.putNextEntry(new ZipEntry(entry.getKey()));
				zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		return zipPath;
	}

	private static String readEntry(Path zipPath, String entryName) throws IOException {
		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			ZipEntry entry = zip.getEntry(entryName);
			if (entry == null) {
				return null;
			}
			try (var in = zip.getInputStream(entry)) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
	}

	@Test
	void readsAdventureJsonFromAZipAndRoundTripsIt(@TempDir Path tempDir) throws IOException {
		String json = AdventureJson.write(BuildplateExporterAdventureTest.leverCellarSpec());
		Path zipPath = zipWith(tempDir, "lever_cellar.buildplate", java.util.Map.of(
				"buildplate_metadata.json", "{\"version\":1,\"size\":16,\"offset\":63,\"night\":false}",
				AdventureJson.ZIP_ENTRY, json));

		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			String read = BuildplateImport.readAdventureJson(zip);
			assertEquals(json, read, "the raw adventure.json text comes back byte for byte");
			AdventureSpec parsed = AdventureJson.parse(read);
			assertEquals("The Lever Cellar", parsed.name());
			assertEquals("rare", parsed.rarity().id());
			assertEquals(1, parsed.rules().size());
			assertEquals(new io.github.apaceproject.creatormod.adventure.Pos(-2, 64, -2), parsed.chest().pos());
			assertEquals("minecraft:polished_andesite", parsed.chest().carrier().toString());
		}
	}

	@Test
	void returnsNullWhenTheZipHasNoAdventure(@TempDir Path tempDir) throws IOException {
		Path zipPath = zipWith(tempDir, "plain.buildplate", java.util.Map.of(
				"buildplate_metadata.json", "{\"version\":1,\"size\":16,\"offset\":63,\"night\":false}"));
		try (ZipFile zip = new ZipFile(zipPath.toFile(), StandardCharsets.UTF_8)) {
			assertNull(BuildplateImport.readAdventureJson(zip));
		}
		assertNull(readEntry(zipPath, AdventureJson.ZIP_ENTRY));
	}
}
