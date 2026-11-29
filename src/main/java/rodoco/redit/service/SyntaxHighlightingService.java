package rodoco.redit.service;

import java.awt.Color;
import java.awt.Font;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.syntax.SyntaxLanguage;

public class SyntaxHighlightingService {

	private static final Logger LOGGER = LoggerFactory.getLogger(SyntaxHighlightingService.class);

	private static final Set<String> C_KEYWORDS = Set.of("auto", "break", "case", "char", "const", "continue",
			"default", "do", "double", "else", "enum", "extern", "float", "for", "goto", "if", "inline", "int", "long",
			"register", "restrict", "return", "short", "signed", "sizeof", "static", "struct", "switch", "typedef",
			"union", "unsigned", "void", "volatile", "while", "_Bool", "_Complex", "_Imaginary", "NULL", "true",
			"false", "size_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t", "int8_t", "int16_t", "int32_t",
			"int64_t");

	private static final Set<String> CPP_KEYWORDS = Set.of("alignas", "alignof", "and", "and_eq", "asm", "auto",
			"bitand", "bitor", "bool", "break", "case", "catch", "char", "char8_t", "char16_t", "char32_t", "class",
			"compl", "concept", "const", "consteval", "constexpr", "constinit", "const_cast", "continue", "co_await",
			"co_return", "co_yield", "decltype", "default", "delete", "do", "double", "dynamic_cast", "else", "enum",
			"explicit", "export", "extern", "false", "float", "for", "friend", "goto", "if", "inline", "int", "long",
			"mutable", "namespace", "new", "noexcept", "not", "not_eq", "nullptr", "operator", "or", "or_eq", "private",
			"protected", "public", "register", "reinterpret_cast", "requires", "return", "short", "signed", "sizeof",
			"static", "static_assert", "static_cast", "struct", "switch", "template", "this", "thread_local", "throw",
			"true", "try", "typedef", "typeid", "typename", "union", "unsigned", "using", "virtual", "void", "volatile",
			"wchar_t", "while", "xor", "xor_eq", "override", "final", "size_t", "uint8_t", "uint16_t", "uint32_t",
			"uint64_t", "int8_t", "int16_t", "int32_t", "int64_t");

	private static final Set<String> CMAKE_KEYWORDS = Set.of("cmake_minimum_required", "project", "add_executable",
			"add_library", "target_link_libraries", "target_include_directories", "target_compile_definitions",
			"target_compile_options", "include_directories", "link_directories", "add_subdirectory", "set", "unset",
			"option", "list", "string", "file", "find_package", "find_library", "find_path", "find_program", "include",
			"if", "elseif", "else", "endif", "foreach", "endforeach", "while", "endwhile", "function", "endfunction",
			"macro", "endmacro", "return", "message", "install", "configure_file", "enable_testing", "add_test",
			"set_property", "get_property", "set_target_properties");

	private static final Pattern C_CPP_PATTERN = Pattern.compile("(?<COMMENT>//[^\\n]*|/\\*[\\s\\S]*?\\*/)"
			+ "|(?<PREPROC>^[ \\t]*#[^\\n]*)" + "|(?<STRING>\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*')"
			+ "|(?<NUMBER>\\b(?:0[xX][0-9a-fA-F]+|0[bB][01]+|\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)[uUlLfF]*\\b)"
			+ "|(?<WORD>\\b[a-zA-Z_]\\w*\\b)", Pattern.MULTILINE);

	private static final Pattern XML_PATTERN = Pattern.compile("(?<COMMENT><!--[\\s\\S]*?-->)"
			+ "|(?<CDATA><!\\[CDATA\\[[\\s\\S]*?\\]\\]>)" + "|(?<TAG></?[a-zA-Z_][\\w:.-]*|/?>)"
			+ "|(?<ATTR>\\b[a-zA-Z_][\\w:.-]*(?=\\s*=))" + "|(?<STRING>\"[^\"]*\"|'[^']*')");

	private static final Pattern CMAKE_PATTERN = Pattern
		.compile("(?<COMMENT>#[^\\n]*)" + "|(?<STRING>\"(?:\\\\.|[^\"\\\\])*\")"
				+ "|(?<VAR>\\$\\{[^}\\n]+\\}|\\$ENV\\{[^}\\n]+\\})" + "|(?<WORD>\\b[a-zA-Z_][\\w-]*\\b)");

	private static final Pattern JSON_PATTERN = Pattern
		.compile("(?<KEY>\"(?:\\\\.|[^\"\\\\\\n])*\"(?=\\s*:))" + "|(?<STRING>\"(?:\\\\.|[^\"\\\\\\n])*\")"
				+ "|(?<NUMBER>-?\\b\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?\\b)" + "|(?<LITERAL>\\b(?:true|false|null)\\b)");

	private final AttributeSet defaultStyle;
	private final AttributeSet keywordStyle;
	private final AttributeSet stringStyle;
	private final AttributeSet commentStyle;
	private final AttributeSet numberStyle;
	private final AttributeSet preprocessorStyle;
	private final AttributeSet tagStyle;
	private final AttributeSet attributeStyle;

	private boolean applyingStyles = false;

	public SyntaxHighlightingService() {
		this.defaultStyle = createStyle(new Color(0xD4, 0xD4, 0xD4), false, false);
		this.keywordStyle = createStyle(new Color(0x56, 0x9C, 0xD6), true, false);
		this.stringStyle = createStyle(new Color(0xCE, 0x91, 0x78), false, false);
		this.commentStyle = createStyle(new Color(0x6A, 0x99, 0x55), false, true);
		this.numberStyle = createStyle(new Color(0xB5, 0xCE, 0xA8), false, false);
		this.preprocessorStyle = createStyle(new Color(0xC5, 0x86, 0xC0), false, false);
		this.tagStyle = createStyle(new Color(0x4E, 0xC9, 0xB0), true, false);
		this.attributeStyle = createStyle(new Color(0x9C, 0xDC, 0xFE), false, false);
	}

	public boolean isApplyingStyles() {
		return applyingStyles;
	}

	public void highlight(JTextComponent editor, String languageId) {
		if (editor == null || !(editor.getDocument() instanceof StyledDocument doc)) {
			return;
		}
		int len = doc.getLength();
		SyntaxLanguage lang = SyntaxLanguage.fromLanguageId(languageId);

		applyingStyles = true;
		try {
			SimpleAttributeSet base = new SimpleAttributeSet(defaultStyle);
			Font font = editor.getFont();
			if (font != null) {
				StyleConstants.setFontFamily(base, font.getFamily());
				StyleConstants.setFontSize(base, font.getSize());
			}
			doc.setCharacterAttributes(0, len, base, true);

			if (len == 0 || lang == SyntaxLanguage.PLAIN) {
				return;
			}

			String text = doc.getText(0, len);
			switch (lang) {
			case C -> highlightCCpp(doc, text, C_KEYWORDS);
			case CPP -> highlightCCpp(doc, text, CPP_KEYWORDS);
			case XML -> highlightXml(doc, text);
			case CMAKE -> highlightCmake(doc, text);
			case JSON -> highlightJson(doc, text);
			default -> {
			}
			}
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors de la coloration syntaxique ({})", languageId, ex);
		} finally {
			applyingStyles = false;
		}
	}

	private void highlightCCpp(StyledDocument doc, String text, Set<String> keywords) {
		Matcher m = C_CPP_PATTERN.matcher(text);
		while (m.find()) {
			if (m.group("COMMENT") != null) {
				applyTokenStyle(doc, m.start(), m.end(), commentStyle);
			} else if (m.group("PREPROC") != null) {
				applyTokenStyle(doc, m.start(), m.end(), preprocessorStyle);
			} else if (m.group("STRING") != null) {
				applyTokenStyle(doc, m.start(), m.end(), stringStyle);
			} else if (m.group("NUMBER") != null) {
				applyTokenStyle(doc, m.start(), m.end(), numberStyle);
			} else if (m.group("WORD") != null) {
				String word = m.group("WORD");
				if (keywords.contains(word)) {
					applyTokenStyle(doc, m.start(), m.end(), keywordStyle);
				}
			}
		}
	}

	private void highlightXml(StyledDocument doc, String text) {
		Matcher m = XML_PATTERN.matcher(text);
		while (m.find()) {
			if (m.group("COMMENT") != null) {
				applyTokenStyle(doc, m.start(), m.end(), commentStyle);
			} else if (m.group("CDATA") != null) {
				applyTokenStyle(doc, m.start(), m.end(), preprocessorStyle);
			} else if (m.group("TAG") != null) {
				applyTokenStyle(doc, m.start(), m.end(), tagStyle);
			} else if (m.group("ATTR") != null) {
				applyTokenStyle(doc, m.start(), m.end(), attributeStyle);
			} else if (m.group("STRING") != null) {
				applyTokenStyle(doc, m.start(), m.end(), stringStyle);
			}
		}
	}

	private void highlightCmake(StyledDocument doc, String text) {
		Matcher m = CMAKE_PATTERN.matcher(text);
		while (m.find()) {
			if (m.group("COMMENT") != null) {
				applyTokenStyle(doc, m.start(), m.end(), commentStyle);
			} else if (m.group("STRING") != null) {
				applyTokenStyle(doc, m.start(), m.end(), stringStyle);
			} else if (m.group("VAR") != null) {
				applyTokenStyle(doc, m.start(), m.end(), attributeStyle);
			} else if (m.group("WORD") != null) {
				String word = m.group("WORD")
					.toLowerCase();
				if (CMAKE_KEYWORDS.contains(word)) {
					applyTokenStyle(doc, m.start(), m.end(), keywordStyle);
				}
			}
		}
	}

	private void highlightJson(StyledDocument doc, String text) {
		Matcher m = JSON_PATTERN.matcher(text);
		while (m.find()) {
			if (m.group("KEY") != null) {
				applyTokenStyle(doc, m.start(), m.end(), attributeStyle);
			} else if (m.group("STRING") != null) {
				applyTokenStyle(doc, m.start(), m.end(), stringStyle);
			} else if (m.group("NUMBER") != null) {
				applyTokenStyle(doc, m.start(), m.end(), numberStyle);
			} else if (m.group("LITERAL") != null) {
				applyTokenStyle(doc, m.start(), m.end(), keywordStyle);
			}
		}
	}

	private void applyTokenStyle(StyledDocument doc, int start, int end, AttributeSet style) {
		int len = end - start;
		if (len > 0) {
			doc.setCharacterAttributes(start, len, style, false);
		}
	}

	private static AttributeSet createStyle(Color fg, boolean bold, boolean italic) {
		SimpleAttributeSet set = new SimpleAttributeSet();
		StyleConstants.setForeground(set, fg);
		StyleConstants.setBold(set, bold);
		StyleConstants.setItalic(set, italic);
		return set;
	}
}