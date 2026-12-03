package rodoco.redit.service.formatter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;

public class CmakeCodeFormatter extends AbstractCodeFormatter {

	private static final List<String> CLOSING_KEYWORDS = List.of(
			"endif",
			"endfunction",
			"endmacro",
			"endforeach",
			"endwhile",
			"endblock",
			"else",
			"elseif"
	);

	private static final List<String> OPENING_KEYWORDS = List.of(
			"if",
			"elseif",
			"else",
			"function",
			"macro",
			"foreach",
			"while",
			"block"
	);

	@Override
	protected List<String> formatLines(
			List<String> rawLines,
			IndentationPolicy policy,
			FormattingOptions options) {
		List<String> output = new ArrayList<>(rawLines.size());
		int blockIndentLevel = 0;
		int parenDepth = 0;

		for (String rawLine : rawLines) {
			String stripped = stripHorizontalWhitespace(rawLine);
			if (stripped.isEmpty()) {
				output.add("");
				continue;
			}

			String lower = stripped.toLowerCase(Locale.ROOT);
			int leadingParenBalance = countParenthesesOutsideStrings(stripped);

			if (parenDepth == 0 && isClosingKeyword(lower)) {
				blockIndentLevel = Math.max(0, blockIndentLevel - 1);
			}

			// Si la ligne courante ferme des parenthèses ouvertes sur des lignes précédentes
			if (parenDepth > 0 && leadingParenBalance < 0) {
				parenDepth = Math.max(0, parenDepth + leadingParenBalance);
				appendIndentedLine(output, stripped, blockIndentLevel + parenDepth, options);
				continue;
			}

			int effectiveLevel = blockIndentLevel + parenDepth;
			appendIndentedLine(output, stripped, effectiveLevel, options);

			if (parenDepth == 0 && isOpeningKeyword(lower)) {
				blockIndentLevel++;
			}

			parenDepth = Math.max(0, parenDepth + leadingParenBalance);
		}

		return output;
	}

	private boolean isClosingKeyword(String lower) {
		for (String kw : CLOSING_KEYWORDS) {
			if (matchesCommandKeyword(lower, kw)) {
				return true;
			}
		}
		return false;
	}

	private boolean isOpeningKeyword(String lower) {
		for (String kw : OPENING_KEYWORDS) {
			if (matchesCommandKeyword(lower, kw)) {
				return true;
			}
		}
		return false;
	}

	private boolean matchesCommandKeyword(String lower, String keyword) {
		if (!lower.startsWith(keyword)) {
			return false;
		}
		int i = keyword.length();
		while (i < lower.length() && Character.isWhitespace(lower.charAt(i))) {
			i++;
		}
		return i < lower.length() && lower.charAt(i) == '(';
	}

	private int countParenthesesOutsideStrings(String line) {
		int delta = 0;
		boolean inQuotes = false;

		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c == '\\' && inQuotes && i + 1 < line.length()) {
				i++;
				continue;
			}
			if (c == '"') {
				inQuotes = !inQuotes;
				continue;
			}
			if (inQuotes) {
				continue;
			}
			if (c == '#') {
				break;
			}
			if (c == '(') {
				delta++;
			} else if (c == ')') {
				delta--;
			}
		}

		return delta;
	}
}