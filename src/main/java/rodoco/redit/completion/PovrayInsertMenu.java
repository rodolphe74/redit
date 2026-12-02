package rodoco.redit.completion;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

public final class PovrayInsertMenu {

	public record SnippetEntry(String categoryPath, String label, String code, Path previewImage) {
	}

	private PovrayInsertMenu() {
	}

	public static List<SnippetEntry> loadFromDirectory(Path rootDir) throws IOException {
		List<SnippetEntry> entries = new ArrayList<>();
		if (rootDir == null || !Files.isDirectory(rootDir)) {
			return entries;
		}
		try (var stream = Files.walk(rootDir)) {
			stream.filter(Files::isRegularFile)
				.filter(p -> p.getFileName()
					.toString()
					.toLowerCase()
					.endsWith(".txt"))
				.sorted(Comparator.comparing(Path::toString))
				.forEach(txtPath -> {
					String content = readUtf8Quietly(txtPath);
					if (content.isBlank()) {
						return;
					}
					String fileName = stripExtension(txtPath.getFileName()
						.toString());
					String category = rootDir.relativize(txtPath.getParent())
						.toString()
						.replace('\\', '/');
					Path jpgPath = txtPath.getParent()
						.resolve(fileName + ".jpg");
					entries.add(new SnippetEntry(category, cleanLabel(fileName), content,
							Files.isRegularFile(jpgPath) ? jpgPath : null));
				});
		}
		return entries;
	}

	public static List<SnippetEntry> loadFromZip(File zipFile) throws IOException {
		List<SnippetEntry> entries = new ArrayList<>();
		if (zipFile == null || !zipFile.isFile()) {
			return entries;
		}
		try (ZipFile zip = new ZipFile(zipFile, StandardCharsets.UTF_8)) {
			Enumeration<? extends ZipEntry> enumeration = zip.entries();
			while (enumeration.hasMoreElements()) {
				ZipEntry entry = enumeration.nextElement();
				if (entry.isDirectory() || !entry.getName()
					.toLowerCase()
					.endsWith(".txt")) {
					continue;
				}
				String content = readZipEntry(zip, entry);
				if (content.isBlank()) {
					continue;
				}
				String normalized = entry.getName()
					.replace('\\', '/');
				int lastSlash = normalized.lastIndexOf('/');
				String folder = lastSlash >= 0 ? normalized.substring(0, lastSlash) : "";
				String rawName = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
				String label = cleanLabel(stripExtension(rawName));
				entries.add(new SnippetEntry(folder, label, content, null));
			}
		}
		entries.sort(Comparator.comparing(SnippetEntry::categoryPath)
			.thenComparing(SnippetEntry::label));
		return entries;
	}
	
	
	public static List<SnippetEntry> loadFromStream(InputStream inputStream) throws IOException {
		List<SnippetEntry> entries = new ArrayList<>();
		if (inputStream == null) {
			return entries;
		}
		try (ZipInputStream zipIn = new ZipInputStream(inputStream, StandardCharsets.UTF_8)) {
			ZipEntry entry;
			while ((entry = zipIn.getNextEntry()) != null) {
				if (entry.isDirectory() || !entry.getName().toLowerCase().endsWith(".txt")) {
					continue;
				}
				String content = new String(zipIn.readAllBytes(), StandardCharsets.UTF_8);
				if (content.isBlank()) {
					continue;
				}
				String normalized = entry.getName().replace('\\', '/');
				int lastSlash = normalized.lastIndexOf('/');
				String folder = lastSlash >= 0 ? normalized.substring(0, lastSlash) : "";
				String rawName = lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
				String label = cleanLabel(stripExtension(rawName));
				entries.add(new SnippetEntry(folder, label, content, null));
			}
		}
		entries.sort(Comparator.comparing(SnippetEntry::categoryPath).thenComparing(SnippetEntry::label));
		return entries;
	}

	private static String readUtf8Quietly(Path path) {
		try {
			return Files.readString(path, StandardCharsets.UTF_8);
		} catch (IOException ex) {
			return "";
		}
	}

	private static String readZipEntry(ZipFile zip, ZipEntry entry) throws IOException {
		try (InputStream in = zip.getInputStream(entry)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static String stripExtension(String name) {
		int dot = name.lastIndexOf('.');
		return dot > 0 ? name.substring(0, dot) : name;
	}

	private static String cleanLabel(String raw) {
		return raw.replaceFirst("^[0-9A-Za-z]+\\s*-\\s*", "")
			.trim();
	}
}