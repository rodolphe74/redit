package rodoco.redit.syntax;

import java.io.File;
import java.io.StringReader;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

import rodoco.redit.completion.PovrayCompletionProvider;
import rodoco.redit.service.EditorStateService.ToolBinaries;
import rodoco.redit.syntax.generated.CmakeLexer;
import rodoco.redit.syntax.generated.CppLexer;
import rodoco.redit.syntax.generated.JsonLexer;
import rodoco.redit.syntax.generated.PovrayLexer;
import rodoco.redit.syntax.generated.PythonLexer;
import rodoco.redit.syntax.generated.XmlLexer;

public enum LanguageDefinition {

	PLAINTEXT("plaintext", "Texte", Set.of("txt", "md", "log"), false, null, CompletionStrategy.none()),
	C("c", "C source file", Set.of("c", "h"), true, () -> new CppLexer(new StringReader("")),
			CompletionStrategy.lsp("clangd")),
	CPP("cpp", "C++ source file", Set.of("cpp", "cc", "cxx", "hpp", "hh", "hxx"), true,
			() -> new CppLexer(new StringReader("")), CompletionStrategy.lsp("clangd")),
	PYTHON("python", "Python source file", Set.of("py"), true, () -> new PythonLexer(new StringReader("")),
			CompletionStrategy.lsp("pylsp.bat")),
	XML("xml", "XML document", Set.of("xml", "xsd", "xsl", "xslt", "svg", "pom"), false,
			() -> new XmlLexer(new StringReader("")), CompletionStrategy.none()),
	JSON("json", "JSON document", Set.of("json"), false, () -> new JsonLexer(new StringReader("")),
			CompletionStrategy.none()),
	POVRAY("povray", "POV-Ray scene", Set.of("pov", "inc"), true, () -> new PovrayLexer(new StringReader("")),
			CompletionStrategy.local(PovrayCompletionProvider::new)),
	CMAKE("cmake", "CMake script", Set.of("cmake"), false, () -> new CmakeLexer(new StringReader("")),
			CompletionStrategy.none());

	public sealed interface CompletionStrategy
			permits CompletionStrategy.None, CompletionStrategy.LspServer, CompletionStrategy.LocalProvider {
		record None() implements CompletionStrategy {
		}

		record LspServer(String command) implements CompletionStrategy {
		}

		record LocalProvider(Supplier<PovrayCompletionProvider> factory) implements CompletionStrategy {
		}

		static CompletionStrategy none() {
			return new None();
		}

		static CompletionStrategy lsp(String command) {
			return new LspServer(command);
		}

		static CompletionStrategy local(Supplier<PovrayCompletionProvider> factory) {
			return new LocalProvider(factory);
		}
	}

	private final String id;
	private final String displayName;
	private final Set<String> extensions;
	private final boolean lspSupported;
	private final Supplier<SyntaxLexer> lexerFactory;
	private final CompletionStrategy completionStrategy;

	LanguageDefinition(String id, String displayName, Set<String> extensions, boolean lspSupported,
			Supplier<SyntaxLexer> lexerFactory, CompletionStrategy completionStrategy) {
		this.id = id;
		this.displayName = displayName;
		this.extensions = extensions;
		this.lspSupported = lspSupported;
		this.lexerFactory = lexerFactory;
		this.completionStrategy = completionStrategy != null ? completionStrategy : CompletionStrategy.none();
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

	public CompletionStrategy getCompletionStrategy() {
		return completionStrategy;
	}

	public CompletionStrategy resolveCompletionStrategy(ToolBinaries binaries) {
		if (completionStrategy instanceof CompletionStrategy.LspServer lsp) {
			String resolved = resolveLspCommand(binaries);
			if (resolved != null && !resolved.equals(lsp.command())) {
				return CompletionStrategy.lsp(resolved);
			}
		}
		return completionStrategy;
	}

	public String resolveLspCommand(ToolBinaries binaries) {
		if (!(completionStrategy instanceof CompletionStrategy.LspServer lsp)) {
			return null;
		}
		if (binaries != null) {
			String configured = switch (this) {
			case C, CPP -> binaries.clangd();
			case PYTHON -> binaries.pylsp();
			default -> "";
			};
			if (configured != null && !configured.isBlank()) {
				return configured.trim();
			}
		}
		return lsp.command();
	}

	public static String resolvePovrayCommand(ToolBinaries binaries) {
		if (binaries != null && binaries.povray() != null && !binaries.povray().isBlank()) {
			return binaries.povray().trim();
		}
		return "povray";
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
		String normalized = id.trim().toLowerCase(Locale.ROOT);
		if ("c++".equals(normalized)) {
			return CPP;
		}
		if ("pov".equals(normalized)) {
			return POVRAY;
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
		String name = file.getName().toLowerCase(Locale.ROOT);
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
