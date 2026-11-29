package rodoco.redit.syntax;

import java.io.File;
import java.util.Locale;

public enum SyntaxLanguage {
	C("c"), CPP("cpp"), XML("xml"), CMAKE("cmake"), JSON("json"), PLAIN("plaintext");

	private final String languageId;

	SyntaxLanguage(String languageId) {
		this.languageId = languageId;
	}

	public String languageId() {
		return languageId;
	}

	public static SyntaxLanguage fromFile(File file) {
		if (file == null) {
			return PLAIN;
		}
		String name = file.getName();
		if ("CMakeLists.txt".equalsIgnoreCase(name)) {
			return CMAKE;
		}
		int dot = name.lastIndexOf('.');
		if (dot < 0) {
			return PLAIN;
		}
		String ext = name.substring(dot)
			.toLowerCase(Locale.ROOT);
		return switch (ext) {
		case ".c" -> C;
		case ".cpp", ".cc", ".cxx", ".hpp", ".hh", ".hxx", ".h" -> CPP;
		case ".xml" -> XML;
		case ".json" -> JSON;
		default -> PLAIN;
		};
	}

	public static SyntaxLanguage fromLanguageId(String languageId) {
		if (languageId == null || languageId.isBlank()) {
			return PLAIN;
		}
		return switch (languageId.trim()
			.toLowerCase(Locale.ROOT)) {
		case "c" -> C;
		case "cpp", "c++" -> CPP;
		case "xml" -> XML;
		case "cmake" -> CMAKE;
		case "json" -> JSON;
		default -> PLAIN;
		};
	}
}