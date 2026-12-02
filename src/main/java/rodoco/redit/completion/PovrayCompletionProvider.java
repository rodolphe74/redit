package rodoco.redit.completion;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.eclipse.lsp4j.CompletionItem;
import org.eclipse.lsp4j.CompletionItemKind;
import org.eclipse.lsp4j.MarkupContent;
import org.eclipse.lsp4j.MarkupKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.completion.PovrayInsertMenu.SnippetEntry;

public class PovrayCompletionProvider {

	private static final Logger LOGGER = LoggerFactory.getLogger(PovrayCompletionProvider.class);
	private static final String DEFAULT_ZIP_PROPERTY = "redit.povray.insertMenuZip";
	private static final String CLASSPATH_ZIP = "/PovraySnippets.zip";
	private static final String DEFAULT_ZIP_PATH = "PovraySnippets.zip";

	private static final List<CompletionItem> BUILTIN_ITEMS = buildBuiltinItems();
	private static volatile List<SnippetEntry> cachedSnippets;

	private final List<CompletionItem> allItems;

	public PovrayCompletionProvider() {
		this(getOrLoadDefaultSnippets());
	}

	public PovrayCompletionProvider(List<SnippetEntry> snippets) {
		this.allItems = mergeItems(BUILTIN_ITEMS, snippets);
	}

	public static String extractPrefixBeforeCaret(String linePrefix) {
		if (linePrefix == null || linePrefix.isEmpty()) {
			return "";
		}
		int start = linePrefix.length();
		while (start > 0) {
			char ch = linePrefix.charAt(start - 1);
			if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '#') {
				start--;
			} else {
				break;
			}
		}
		return linePrefix.substring(start);
	}

	public List<CompletionItem> getAllItems() {
		return allItems;
	}

	public List<CompletionItem> suggest(String prefix) {
		if (allItems.isEmpty()) {
			return List.of();
		}
		if (prefix == null || prefix.isBlank()) {
			return allItems;
		}

		String normalizedPrefix = prefix.trim()
			.toLowerCase(Locale.ROOT);
		List<CompletionItem> startsWith = new ArrayList<>();
		List<CompletionItem> contains = new ArrayList<>();

		for (CompletionItem item : allItems) {
			String labelLower = item.getLabel()
				.toLowerCase(Locale.ROOT);
			String insertStart = item.getInsertText() != null ? item.getInsertText()
				.stripLeading()
				.toLowerCase(Locale.ROOT) : "";

			if (labelLower.startsWith(normalizedPrefix) || insertStart.startsWith(normalizedPrefix)) {
				startsWith.add(item);
			} else if (labelLower.contains(normalizedPrefix)) {
				contains.add(item);
			}
		}

		Comparator<CompletionItem> byLabel = Comparator.comparing(CompletionItem::getLabel,
				String.CASE_INSENSITIVE_ORDER);
		startsWith.sort(byLabel);
		contains.sort(byLabel);

		List<CompletionItem> result = new ArrayList<>(startsWith.size() + contains.size());
		result.addAll(startsWith);
		result.addAll(contains);
		return result;
	}

	private static List<CompletionItem> mergeItems(List<CompletionItem> builtins, List<SnippetEntry> snippets) {
		Map<String, CompletionItem> merged = new LinkedHashMap<>();
		for (CompletionItem item : builtins) {
			merged.put(item.getLabel(), item);
		}
		if (snippets != null) {
			for (SnippetEntry entry : snippets) {
				merged.putIfAbsent(entry.label(), toLspCompletionItem(entry));
			}
		}
		return List.copyOf(merged.values());
	}

	private static CompletionItem toLspCompletionItem(SnippetEntry entry) {
		CompletionItem item = new CompletionItem(entry.label());
		item.setKind(CompletionItemKind.Snippet);
		item.setDetail(entry.categoryPath());
		item.setInsertText(entry.code());
		item.setFilterText(entry.label());

		MarkupContent doc = new MarkupContent();
		doc.setKind(MarkupKind.MARKDOWN);
		doc.setValue("```povray\n" + entry.code()
			.trim() + "\n```");
		item.setDocumentation(doc);

		return item;
	}

	private static List<CompletionItem> buildBuiltinItems() {
		Map<String, CompletionItem> map = new LinkedHashMap<>();

		// Directives SDL (#...)
		add(map, "#include", "#include \"\"\n", CompletionItemKind.Keyword);
		add(map, "#declare", "#declare  = ;\n", CompletionItemKind.Keyword);
		add(map, "#local", "#local  = ;\n", CompletionItemKind.Keyword);
		add(map, "#undef", "#undef \n", CompletionItemKind.Keyword);
		add(map, "#if", "#if ()\n    \n#end\n", CompletionItemKind.Snippet);
		add(map, "#ifdef", "#ifdef ()\n    \n#end\n", CompletionItemKind.Snippet);
		add(map, "#ifndef", "#ifndef ()\n    \n#end\n", CompletionItemKind.Snippet);
		add(map, "#else", "#else\n    \n", CompletionItemKind.Keyword);
		add(map, "#elseif", "#elseif ()\n    \n", CompletionItemKind.Keyword);
		add(map, "#end", "#end\n", CompletionItemKind.Keyword);
		add(map, "#while", "#while ()\n    \n#end\n", CompletionItemKind.Snippet);
		add(map, "#for", "#for (i, 0, 10)\n    \n#end\n", CompletionItemKind.Snippet);
		add(map, "#break", "#break\n", CompletionItemKind.Keyword);
		add(map, "#macro", "#macro ()\n    \n#end\n", CompletionItemKind.Snippet);
		add(map, "#debug", "#debug concat(\"\", \"\\n\")\n", CompletionItemKind.Keyword);
		add(map, "#warning", "#warning \"\"\n", CompletionItemKind.Keyword);
		add(map, "#error", "#error \"\"\n", CompletionItemKind.Keyword);
		add(map, "v", "<0, 0, 0>", CompletionItemKind.Snippet);

		// Blocs principaux de scène
		add(map, "camera", "camera {\n    location <0, 2, -5>\n    look_at <0, 0, 0>\n}\n", CompletionItemKind.Snippet);
		add(map, "light_source", "light_source {\n    <10, 20, -10>\n    color rgb <1, 1, 1>\n}\n",
				CompletionItemKind.Snippet);
		add(map, "background", "background { color rgb <0, 0, 0> }\n", CompletionItemKind.Snippet);
		add(map, "sky_sphere",
				"sky_sphere {\n    pigment {\n        gradient y\n        color_map {\n            [0.0 color rgb <0.6, 0.7, 1.0>]\n            [1.0 color rgb <0.1, 0.2, 0.6>]\n        }\n    }\n}\n",
				CompletionItemKind.Snippet);
		add(map, "fog", "fog {\n    distance 50\n    color rgb <0.7, 0.7, 0.7>\n}\n", CompletionItemKind.Snippet);
		add(map, "global_settings", "global_settings {\n    assumed_gamma 1.0\n}\n", CompletionItemKind.Snippet);

		// Primitives & CSG
		add(map, "sphere", "sphere {\n    <0, 0, 0>, 1.0\n}\n", CompletionItemKind.Snippet);
		add(map, "box", "box {\n    <-1, -1, -1>, <1, 1, 1>\n}\n", CompletionItemKind.Snippet);
		add(map, "cylinder", "cylinder {\n    <0, -1, 0>, <0, 1, 0>, 1.0\n}\n", CompletionItemKind.Snippet);
		add(map, "cone", "cone {\n    <0, 0, 0>, 1.0, <0, 2, 0>, 0.0\n}\n", CompletionItemKind.Snippet);
		add(map, "plane", "plane {\n    y, 0\n}\n", CompletionItemKind.Snippet);
		add(map, "torus", "torus {\n    1.0, 0.25\n}\n", CompletionItemKind.Snippet);
		add(map, "union", "union {\n    \n}\n", CompletionItemKind.Snippet);
		add(map, "difference", "difference {\n    \n}\n", CompletionItemKind.Snippet);
		add(map, "intersection", "intersection {\n    \n}\n", CompletionItemKind.Snippet);
		add(map, "merge", "merge {\n    \n}\n", CompletionItemKind.Snippet);

		// Textures, pigments, finitions, normales, color_map
		add(map, "texture", "texture {\n    pigment { color rgb <1, 1, 1> }\n}\n", CompletionItemKind.Snippet);
		add(map, "pigment", "pigment {\n    color rgb <1, 1, 1>\n}\n", CompletionItemKind.Snippet);
		add(map, "finish", "finish {\n    ambient 0.1\n    diffuse 0.6\n    specular 0.4\n    roughness 0.05\n}\n",
				CompletionItemKind.Snippet);
		add(map, "normal", "normal {\n    bumps 0.5\n    scale 0.1\n}\n", CompletionItemKind.Snippet);
		add(map, "interior", "interior {\n    ior 1.5\n}\n", CompletionItemKind.Snippet);
		add(map, "color_map", "color_map {\n    [0.0 color rgb <0, 0, 0>]\n    [1.0 color rgb <1, 1, 1>]\n}\n",
				CompletionItemKind.Snippet);

		// Mots-clés et propriétés courantes
		for (String kw : List.of("location", "look_at", "direction", "up", "right", "angle", "color", "colour", "rgb",
				"rgbf", "rgbt", "srgb", "srgbf", "srgbt", "transmit", "filter", "ambient", "diffuse", "specular",
				"roughness", "reflection", "phong", "phong_size", "ior", "caustics", "fade_distance", "fade_power",
				"translate", "rotate", "scale", "matrix", "clipped_by", "bounded_by", "inverse", "no_shadow", "hollow",
				"turbulence", "omega", "lambda", "octaves", "frequency", "phase", "gradient", "bozo", "granite",
				"leopard", "marble", "spotted", "wood", "waves", "ripples", "agate", "crackle", "cells", "checker",
				"hexagon", "onion", "radial", "spiral1", "spiral2", "function", "spline", "array", "true", "false",
				"yes", "no", "on", "off", "pi", "clock", "frame_number", "image_width", "image_height")) {
			add(map, kw, kw, CompletionItemKind.Keyword);
		}

		// Vecteurs & fonctions intégrées
		for (String fn : List.of("x", "y", "z", "t", "u", "v", "sin", "cos", "tan", "asin", "acos", "atan", "atan2",
				"sinh", "cosh", "tanh", "sqrt", "pow", "exp", "ln", "log", "abs", "ceil", "floor", "int", "mod", "div",
				"min", "max", "select", "vdot", "vcross", "vlength", "vnormalize", "vrotate", "vaxis_rotate", "vstr",
				"str", "concat", "substr", "strlen", "strcmp", "seed", "rand", "trace", "min_extent", "max_extent",
				"inside", "defined")) {
			add(map, fn, fn, CompletionItemKind.Function);
		}

		return List.copyOf(map.values());
	}

	private static void add(Map<String, CompletionItem> map, String label, String insertText, CompletionItemKind kind) {
		CompletionItem ci = new CompletionItem(label);
		ci.setKind(kind);
		ci.setFilterText(label);
		ci.setInsertText(insertText != null ? insertText : label);
		map.putIfAbsent(label, ci);
	}

	private static List<SnippetEntry> getOrLoadDefaultSnippets() {
		List<SnippetEntry> current = cachedSnippets;
		if (current != null) {
			return current;
		}
		synchronized (PovrayCompletionProvider.class) {
			if (cachedSnippets == null) {
				cachedSnippets = loadDefaultSnippets();
			}
			return cachedSnippets;
		}
	}
	
	public static List<SnippetEntry> getDefaultSnippets() {
		return getOrLoadDefaultSnippets();
	}

	private static List<SnippetEntry> loadDefaultSnippets() {
		String configured = System.getProperty(DEFAULT_ZIP_PROPERTY);
		if (configured != null && !configured.isBlank()) {
			Path customPath = Path.of(configured.trim());
			if (Files.isRegularFile(customPath)) {
				return loadFromPathQuietly(customPath);
			}
		}

		try (InputStream resourceStream = PovrayCompletionProvider.class.getResourceAsStream(CLASSPATH_ZIP)) {
			if (resourceStream != null) {
				return PovrayInsertMenu.loadFromStream(resourceStream);
			}
		} catch (IOException ex) {
			LOGGER.warn("Impossible de charger les snippets POV-Ray depuis le classpath ({})", CLASSPATH_ZIP, ex);
		}

		Path localCandidate = Path.of(DEFAULT_ZIP_PATH);
		if (Files.isRegularFile(localCandidate)) {
			return loadFromPathQuietly(localCandidate);
		}

		Path userConfig = Path.of(System.getProperty("user.home", "."), ".redit", "povray.properties");
		if (Files.isRegularFile(userConfig)) {
			Properties props = new Properties();
			try (InputStream in = Files.newInputStream(userConfig)) {
				props.load(in);
				String zipProp = props.getProperty("insertMenuZip");
				if (zipProp != null && !zipProp.isBlank()) {
					Path propPath = Path.of(zipProp.trim());
					if (Files.isRegularFile(propPath)) {
						return loadFromPathQuietly(propPath);
					}
				}
			} catch (IOException ex) {
				LOGGER.debug("Lecture impossible de {}", userConfig, ex);
			}
		}

		LOGGER.debug("Archive POV-Ray Insert Menu introuvable ({})", DEFAULT_ZIP_PATH);
		return List.of();
	}

	private static List<SnippetEntry> loadFromPathQuietly(Path zipPath) {
		try {
			return PovrayInsertMenu.loadFromZip(zipPath.toFile());
		} catch (IOException ex) {
			LOGGER.warn("Impossible de charger les snippets POV-Ray depuis {}", zipPath, ex);
			return List.of();
		}
	}
}