package rodoco.redit.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;
import rodoco.redit.syntax.LanguageDefinition;

public class CodeFormattingService {

	private static final String SPACES_INDENT_UNIT = "    ";
	private static final String TAB_INDENT_UNIT = "\t";

	private final CodeLexerIndentationService indentationService;
	private boolean expandTabs = true;
	private boolean breakAfterBlockOpener = true;
	private int maxLineLength = 0; // 0 = pas de coupure par largeur

	public CodeFormattingService(CodeLexerIndentationService indentationService) {
		this.indentationService = indentationService;
		if (indentationService != null) {
			this.expandTabs = indentationService.isExpandTabs();
		}
	}

	public void setExpandTabs(boolean expandTabs) {
		this.expandTabs = expandTabs;
		if (indentationService != null) {
			indentationService.setExpandTabs(expandTabs);
		}
	}

	public boolean isExpandTabs() {
		return expandTabs;
	}

	public void setBreakAfterBlockOpener(boolean breakAfterBlockOpener) {
		this.breakAfterBlockOpener = breakAfterBlockOpener;
	}

	public boolean isBreakAfterBlockOpener() {
		return breakAfterBlockOpener;
	}

	public void setMaxLineLength(int maxLineLength) {
		this.maxLineLength = Math.max(0, maxLineLength);
	}

	public int getMaxLineLength() {
		return maxLineLength;
	}

	public String getIndentUnit() {
		return expandTabs ? SPACES_INDENT_UNIT : TAB_INDENT_UNIT;
	}

	public String format(String source, LanguageDefinition language) {
		if (source == null || source.isEmpty()) {
			return source;
		}

		IndentationPolicy policy = (indentationService != null) ? indentationService.policyFor(language)
				: IndentationPolicy.NONE;

		String lineSep = detectLineSeparator(source);
		List<String> rawLines = expandBlockOpeners(splitLinesPreservingEmpty(source), language, policy);
		List<String> output = new ArrayList<>(rawLines.size());

		int indentLevel = 0;

		for (String rawLine : rawLines) {
			String stripped = stripHorizontalWhitespace(rawLine);
			if (stripped.isEmpty()) {
				output.add("");
				continue;
			}

			int leadingDedent = computeLeadingDedent(stripped, language, policy);
			indentLevel = Math.max(0, indentLevel - leadingDedent);

			String currentIndent = indentString(indentLevel);
			if (maxLineLength > 0) {
				output.addAll(wrapLine(stripped, currentIndent, indentLevel + 1));
			} else {
				output.add(currentIndent + stripped);
			}

			int delta = computeIndentDelta(stripped, language, policy);
			indentLevel = Math.max(0, indentLevel + delta);
		}

		return String.join(lineSep, output);
	}

	private List<String> expandBlockOpeners(List<String> lines, LanguageDefinition language, IndentationPolicy policy) {
		if (!breakAfterBlockOpener || policy.blockOpeners()
			.isEmpty()) {
			return lines;
		}
		boolean supportsSlashComments = (language != LanguageDefinition.PYTHON && language != LanguageDefinition.CMAKE);
		List<String> result = new ArrayList<>(lines.size());

		for (String line : lines) {
			result.addAll(splitLineOnBlockOpeners(line, policy, supportsSlashComments));
		}
		return result;
	}

	private List<String> splitLineOnBlockOpeners(String line, IndentationPolicy policy, boolean supportsSlashComments) {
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

			if (supportsSlashComments && c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '/') {
				current.append(line.substring(i));
				break;
			}

			if (supportsSlashComments && c == '/' && i + 1 < line.length() && line.charAt(i + 1) == '*') {
				current.append("/*");
				i++;
				inBlockComment = true;
				continue;
			}

			String opener = matchBlockOpenerAt(line, i, policy);
			if (opener != null) {
				current.append(opener);
				i += opener.length() - 1;

				String remainder = line.substring(i + 1)
					.stripLeading();
				if (!remainder.isEmpty()) {
					parts.add(current.toString()
						.stripTrailing());
					current.setLength(0);
					line = remainder;
					i = -1;
				}
				continue;
			}

			if (c == '}' && policy.dedentRules()
				.containsKey('}')) {
				String before = current.toString()
					.stripTrailing();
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

	private int computeLeadingDedent(String line, LanguageDefinition language, IndentationPolicy policy) {
		if (language == LanguageDefinition.CMAKE) {
			String lower = line.toLowerCase(Locale.ROOT);
			if (lower.startsWith("endif(") || lower.startsWith("endfunction(") || lower.startsWith("endmacro(")
					|| lower.startsWith("endforeach(") || lower.startsWith("endwhile(") || lower.startsWith("else(")
					|| lower.startsWith("elseif(")) {
				return 1;
			}
			return 0;
		}

		if (language == LanguageDefinition.XML) {
			if (line.startsWith("</")) {
				return 1;
			}
			return 0;
		}

		if (!line.isEmpty() && policy.dedentRules()
			.containsKey(line.charAt(0))) {
			return 1;
		}
		return 0;
	}

	private int computeIndentDelta(String line, LanguageDefinition language, IndentationPolicy policy) {
		String trimmed = line.stripTrailing();

		if (language == LanguageDefinition.CMAKE) {
			String lower = trimmed.toLowerCase(Locale.ROOT);
			if (lower.startsWith("if(") || lower.startsWith("elseif(") || lower.startsWith("else(")
					|| lower.startsWith("function(") || lower.startsWith("macro(") || lower.startsWith("foreach(")
					|| lower.startsWith("while(") || lower.startsWith("block(")) {
				return 1;
			}
			return 0;
		}

		if (language == LanguageDefinition.XML) {
			return isOpeningXmlTagLine(trimmed) ? 1 : 0;
		}

		if (language == LanguageDefinition.PYTHON) {
			return (policy.indentOnColon() && trimmed.endsWith(":")) ? 1 : 0;
		}

		int delta = 0;
		boolean hasBraces = policy.blockOpeners()
			.contains("{");
		boolean hasBrackets = policy.blockOpeners()
			.contains("[");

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

	private boolean isOpeningXmlTagLine(String line) {
		if (!line.startsWith("<") || line.startsWith("</") || line.startsWith("<?") || line.startsWith("<!")) {
			return false;
		}
		if (!line.endsWith(">") || line.endsWith("/>")) {
			return false;
		}
		return !line.contains("</");
	}

	private List<String> wrapLine(String content, String baseIndent, int continuationLevel) {
		List<String> lines = new ArrayList<>();
		if (baseIndent.length() + content.length() <= maxLineLength) {
			lines.add(baseIndent + content);
			return lines;
		}

		String contIndent = indentString(continuationLevel);
		String remaining = content;
		String prefix = baseIndent;

		while (!remaining.isEmpty()) {
			int available = Math.max(10, maxLineLength - prefix.length());
			if (remaining.length() <= available) {
				lines.add(prefix + remaining);
				break;
			}

			int cut = findBreakIndex(remaining, available);
			String part = remaining.substring(0, cut)
				.stripTrailing();
			remaining = remaining.substring(cut)
				.stripLeading();

			if (part.isEmpty()) {
				cut = Math.min(available, remaining.length());
				part = remaining.substring(0, cut);
				remaining = remaining.substring(cut)
					.stripLeading();
			}

			lines.add(prefix + part);
			prefix = contIndent;
		}

		return lines;
	}

	private int findBreakIndex(String text, int maxLen) {
		int limit = Math.min(maxLen, text.length());
		for (int i = limit - 1; i > 0; i--) {
			char c = text.charAt(i);
			if (c == ' ' || c == '\t' || c == ',') {
				return i + 1;
			}
		}
		return limit;
	}

	public String indentString(int level) {
		if (level <= 0) {
			return "";
		}
		return getIndentUnit().repeat(level);
	}

	private String stripHorizontalWhitespace(String s) {
		int start = 0;
		int end = s.length();
		while (start < end && (s.charAt(start) == ' ' || s.charAt(start) == '\t')) {
			start++;
		}
		while (end > start && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '\t')) {
			end--;
		}
		return s.substring(start, end);
	}

	private List<String> splitLinesPreservingEmpty(String text) {
		List<String> lines = new ArrayList<>();
		int start = 0;
		for (int i = 0; i < text.length(); i++) {
			if (text.charAt(i) == '\n') {
				int end = (i > start && text.charAt(i - 1) == '\r') ? i - 1 : i;
				lines.add(text.substring(start, end));
				start = i + 1;
			}
		}
		lines.add(text.substring(start));
		return lines;
	}

	private String detectLineSeparator(String text) {
		return text.contains("\r\n") ? "\r\n" : "\n";
	}
}
