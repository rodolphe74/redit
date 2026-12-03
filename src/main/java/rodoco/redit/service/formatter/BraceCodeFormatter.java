package rodoco.redit.service.formatter;

import java.util.ArrayList;
import java.util.List;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;

public class BraceCodeFormatter extends AbstractCodeFormatter {

	@Override
	protected List<String> formatLines(List<String> rawLines, IndentationPolicy policy, FormattingOptions options) {
		List<String> lines = options.breakAfterBlockOpener() ? expandBlockOpeners(rawLines, policy) : rawLines;
		List<String> output = new ArrayList<>(lines.size());
		int indentLevel = 0;

		for (String rawLine : lines) {
			String stripped = stripHorizontalWhitespace(rawLine);
			if (stripped.isEmpty()) {
				output.add("");
				continue;
			}

			int leadingDedent = (!stripped.isEmpty() && policy.dedentRules().containsKey(stripped.charAt(0))) ? 1 : 0;
			indentLevel = Math.max(0, indentLevel - leadingDedent);

			appendIndentedLine(output, stripped, indentLevel, options);

			int delta = computeIndentDelta(stripped, policy);
			indentLevel = Math.max(0, indentLevel + delta);
		}

		return output;
	}

	private List<String> expandBlockOpeners(List<String> lines, IndentationPolicy policy) {
		if (policy.blockOpeners().isEmpty()) {
			return lines;
		}
		List<String> result = new ArrayList<>(lines.size());
		for (String line : lines) {
			result.addAll(splitLineOnBlockOpeners(line, policy));
		}
		return result;
	}

	private List<String> splitLineOnBlockOpeners(String line, IndentationPolicy policy) {
		List<String> parts = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean inBlockComment = false;

		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);

			if (inBlockComment) {
				current.append(c);
				if (c == '*' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
					current.append('/');
					i++;
					inBlockComment = false;
				}
				continue;
			}

			if (c == '"' || c == '\'') {
				char quote = c;
				current.append(c);
				i++;
				while (i < line.length()) {
					char qc = line.charAt(i);
					current.append(qc);
					if (qc == '\\' && i + 1 < line.length()) {
						i++;
						current.append(line.charAt(i));
					} else if (qc == quote) {
						break;
					}
					i++;
				}
				continue;
			}

			if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
				current.append(line.substring(i));
				break;
			}

			if (c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
				current.append("/*");
				i++;
				inBlockComment = true;
				continue;
			}

			String opener = matchBlockOpenerAt(line, i, policy);
			if (opener != null) {
				current.append(opener);
				i += opener.length() - 1;

				String remainder = line.substring(i + 1).stripLeading();
				if (!remainder.isEmpty()) {
					parts.add(current.toString().stripTrailing());
					current.setLength(0);
					line = remainder;
					i = -1;
				}
				continue;
			}

			if (c == '}' && policy.dedentRules().containsKey('}')) {
				String before = current.toString().stripTrailing();
				if (!before.isEmpty()) {
					parts.add(before);
					current.setLength(0);
				}
				current.append('}');
				continue;
			}

			current.append(c);
		}

		if (current.length() > 0 || parts.isEmpty()) {
			parts.add(current.toString());
		}
		return parts;
	}

	private String matchBlockOpenerAt(String line, int index, IndentationPolicy policy) {
		for (String opener : policy.blockOpeners()) {
			if (opener != null && !opener.isEmpty() && line.startsWith(opener, index)) {
				return opener;
			}
		}
		return null;
	}

	private int computeIndentDelta(String line, IndentationPolicy policy) {
		String trimmed = line.stripTrailing();
		int delta = 0;
		boolean hasBraces = policy.blockOpeners().contains("{");
		boolean hasBrackets = policy.blockOpeners().contains("[");

		for (int i = 0; i < trimmed.length(); i++) {
			char c = trimmed.charAt(i);
			if (c == '"' || c == '\'') {
				char quote = c;
				i++;
				while (i < trimmed.length()) {
					if (trimmed.charAt(i) == '\\') {
						i++;
					} else if (trimmed.charAt(i) == quote) {
						break;
					}
					i++;
				}
				continue;
			}
			if (c == '/' && i + 1 < trimmed.length() && trimmed.charAt(i + 1) == '/') {
				break;
			}

			if (hasBraces) {
				if (c == '{') {
					delta++;
				} else if (c == '}' && i > 0) {
					delta--;
				}
			}
			if (hasBrackets) {
				if (c == '[') {
					delta++;
				} else if (c == ']' && i > 0) {
					delta--;
				}
			}
		}

		return delta;
	}
}