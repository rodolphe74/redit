package rodoco.redit.service.formatter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;

public class PythonCodeFormatter extends AbstractCodeFormatter {

	private static final int TAB_WIDTH = 4;

	private static final Set<String> BLOCK_OPENERS = Set.of("def", "class", "if", "elif", "else", "for", "while", "try",
			"except", "finally", "with", "match", "case");

	private static final Set<String> BLOCK_CONTINUATIONS = Set.of("elif", "else", "except", "finally", "case");

	private static final Set<String> TERMINAL_KEYWORDS = Set.of("return", "break", "continue", "raise", "pass");

	@Override
	protected List<String> formatLines(List<String> rawLines, IndentationPolicy policy, FormattingOptions options) {
		List<String> output = new ArrayList<>(rawLines.size());

		// Pile des colonnes d'indentation (en espaces logiques) des blocs ouverts.
		// La base 0 représente le niveau racine du fichier.
		Deque<Integer> blockColumns = new ArrayDeque<>();
		blockColumns.push(0);

		boolean expectBlockAfterColon = false;
		boolean afterTerminalStatement = false;

		for (String rawLine : rawLines) {
			String stripped = stripHorizontalWhitespace(rawLine);
			if (stripped.isEmpty()) {
				output.add("");
				continue;
			}

			String code = stripPythonComment(stripped).stripTrailing();
			if (code.isEmpty()) {
				int commentLevel = Math.max(0, blockColumns.size() - 1) + (expectBlockAfterColon ? 1 : 0);
				appendIndentedLine(output, stripped, commentLevel, options);
				continue;
			}

			int sourceColumn = measureIndentColumns(rawLine);
			String firstKeyword = extractLeadingKeyword(code);
			boolean isContinuationKeyword = BLOCK_CONTINUATIONS.contains(firstKeyword);

			if (expectBlockAfterColon) {
				if (sourceColumn > blockColumns.peek()) {
					blockColumns.push(sourceColumn);
				} else if (isContinuationKeyword && blockColumns.size() > 1) {
					// Ex. : `if cond:` suivi immédiatement de `else:` ou `elif ...:`
					blockColumns.pop();
				}
				expectBlockAfterColon = false;
			} else {
				while (blockColumns.size() > 1 && sourceColumn < blockColumns.peek()) {
					blockColumns.pop();
				}

				// Si une ligne d'entrée était collée à colonne 0 après un mot-clé terminal
				// (return, break, continue, raise, pass) ou un mot-clé de continuation (else,
				// elif, except, finally)
				if (sourceColumn == 0 && blockColumns.size() > 1 && (isContinuationKeyword || afterTerminalStatement)) {
					blockColumns.pop();
				}

				// Si la ligne remonte au-delà de la colonne d'entrée d'origine
				if (sourceColumn > blockColumns.peek()) {
					blockColumns.push(sourceColumn);
				}
			}

			int indentLevel = Math.max(0, blockColumns.size() - 1);
			appendIndentedLine(output, stripped, indentLevel, options);

			boolean opensBlock = policy.indentOnColon() && code.endsWith(":")
					&& (firstKeyword.isEmpty() || BLOCK_OPENERS.contains(firstKeyword) || code.startsWith("async "));

			expectBlockAfterColon = opensBlock;
			afterTerminalStatement = !opensBlock && TERMINAL_KEYWORDS.contains(firstKeyword);
		}

		return output;
	}

	private int measureIndentColumns(String line) {
		int cols = 0;
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c == ' ') {
				cols++;
			} else if (c == '\t') {
				cols += TAB_WIDTH - (cols % TAB_WIDTH);
			} else {
				break;
			}
		}
		return cols;
	}

	private String extractLeadingKeyword(String code) {
		int i = 0;
		while (i < code.length() && Character.isLetter(code.charAt(i))) {
			i++;
		}
		if (i == 0) {
			return "";
		}
		if (i < code.length() && !Character.isWhitespace(code.charAt(i)) && code.charAt(i) != ':') {
			return "";
		}
		return code.substring(0, i);
	}

	private String stripPythonComment(String line) {
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;
		boolean inTripleSingle = false;
		boolean inTripleDouble = false;

		for (int i = 0; i < line.length(); i++) {
			if (line.startsWith("\"\"\"", i) && !inSingleQuote && !inTripleSingle) {
				inTripleDouble = !inTripleDouble;
				i += 2;
				continue;
			}
			if (line.startsWith("'''", i) && !inDoubleQuote && !inTripleDouble) {
				inTripleSingle = !inTripleSingle;
				i += 2;
				continue;
			}
			if (inTripleDouble || inTripleSingle) {
				continue;
			}

			char c = line.charAt(i);
			if (c == '\\' && i + 1 < line.length()) {
				i++;
				continue;
			}
			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			} else if (c == '#' && !inSingleQuote && !inDoubleQuote) {
				return line.substring(0, i);
			}
		}

		return line;
	}
}