package rodoco.redit.syntax;

import java.io.File;
import java.io.StringReader;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

import rodoco.redit.syntax.generated.CmakeLexer;
import rodoco.redit.syntax.generated.CppLexer;
import rodoco.redit.syntax.generated.JsonLexer;
import rodoco.redit.syntax.generated.PythonLexer;
import rodoco.redit.syntax.generated.XmlLexer;

public enum LanguageDefinition {

	PLAINTEXT("plaintext", "Texte", Set.of("txt", "md", "log"), false, null),
	C("c", "C source file", Set.of("c", "h"), true, () -> new CppLexer(new StringReader(""))),
	CPP("cpp", "C++ source file", Set.of("cpp", "cc", "cxx", "hpp", "hh", "hxx"), true,
			() -> new CppLexer(new StringReader(""))),
	PYTHON("python", "Python source file", Set.of("py"), true, () -> new PythonLexer(new StringReader(""))),
	XML("xml", "XML document", Set.of("xml", "xsd", "xsl", "xslt", "svg", "pom"), false,
			() -> new XmlLexer(new StringReader(""))),
	JSON("json", "JSON document", Set.of("json"), false, () -> new JsonLexer(new StringReader(""))),
	CMAKE("cmake", "CMake script", Set.of("cmake"), false, () -> new CmakeLexer(new StringReader("")));

	private final String id;
	private final String displayName;
	private final Set<String> extensions;
	private final boolean lspSupported;
	private final Supplier<SyntaxLexer> lexerFactory;

	LanguageDefinition(String id, String displayName, Set<String> extensions, boolean lspSupported,
			Supplier<SyntaxLexer> lexerFactory) {
		this.id = id;
		this.displayName = displayName;
		this.extensions = extensions;
		this.lspSupported = lspSupported;
		this.lexerFactory = lexerFactory;
	}

	public String getId() {
		return id;
	}

	public String getDisplayName() {
		return displayName;
	}

	public Set<String> getExtensions() {
		return extensions;
	}

	public boolean isLspSupported() {
		return lspSupported;
	}

	public boolean hasSyntaxHighlighting() {
		return lexerFactory != null;
	}

	public SyntaxLexer createLexer() {
		return lexerFactory != null ? lexerFactory.get() : null;
	}

	public static List<LanguageDefinition> all() {
		return Arrays.asList(values());
	}

	public static LanguageDefinition fromId(String id) {
		if (id == null || id.isBlank()) {
			return PLAINTEXT;
		}
		String normalized = id.trim()
			.toLowerCase(Locale.ROOT);
		if ("c++".equals(normalized)) {
			return CPP;
		}
		for (LanguageDefinition lang : values()) {
			if (lang.id.equalsIgnoreCase(normalized)) {
				return lang;
			}
		}
		return PLAINTEXT;
	}

	public static LanguageDefinition fromFile(File file) {
		if (file == null) {
			return PLAINTEXT;
		}
		String name = file.getName()
			.toLowerCase(Locale.ROOT);
		if ("cmakelists.txt".equals(name)) {
			return CMAKE;
		}
		int dot = name.lastIndexOf('.');
		if (dot < 0 || dot == name.length() - 1) {
			return PLAINTEXT;
		}
		String ext = name.substring(dot + 1);
		for (LanguageDefinition lang : values()) {
			if (lang.extensions.contains(ext)) {
				return lang;
			}
		}
		return PLAINTEXT;
	}
}