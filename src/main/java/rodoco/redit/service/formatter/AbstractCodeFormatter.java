package rodoco.redit.service.formatter;

import java.util.ArrayList;
import java.util.List;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;

public abstract class AbstractCodeFormatter {

	protected static final String SPACES_INDENT_UNIT = "    ";
	protected static final String TAB_INDENT_UNIT = "\t";

	public final String format(String source, IndentationPolicy policy, FormattingOptions options) {
		if (source == null || source.isEmpty()) {
			return source;
		}
		String lineSep = detectLineSeparator(source);
		List<String> lines = splitLinesPreservingEmpty(source);
		List<String> formatted = formatLines(lines, policy, options);
		return String.join(lineSep, formatted);
	}

	protected abstract List<String> formatLines(List<String> rawLines, IndentationPolicy policy,
			FormattingOptions options);

	protected void appendIndentedLine(List<String> output, String content, int indentLevel, FormattingOptions options) {
		String indent = indentString(indentLevel, options.expandTabs());
		if (options.maxLineLength() > 0) {
			output.addAll(wrapLine(content, indent, indentLevel + 1, options));
		} else {
			output.add(indent + content);
		}
	}

	protected List<String> wrapLine(String content, String baseIndent, int continuationLevel,
			FormattingOptions options) {
		int maxLineLength = options.maxLineLength();
		List<String> lines = new ArrayList<>();
		if (baseIndent.length() + content.length() <= maxLineLength) {
			lines.add(baseIndent + content);
			return lines;
		}

		String contIndent = indentString(continuationLevel, options.expandTabs());
		String remaining = content;
		String prefix = baseIndent;

		while (!remaining.isEmpty()) {
			int available = Math.max(10, maxLineLength - prefix.length());
			if (remaining.length() <= available) {
				lines.add(prefix + remaining);
				break;
			}

			int cut = findBreakIndex(remaining, available);
			String part = remaining.substring(0, cut).stripTrailing();
			remaining = remaining.substring(cut).stripLeading();

			if (part.isEmpty()) {
				cut = Math.min(available, remaining.length());
				part = remaining.substring(0, cut);
				remaining = remaining.substring(cut).stripLeading();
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

	public static String indentString(int level, boolean expandTabs) {
		if (level <= 0) {
			return "";
		}
		String unit = expandTabs ? SPACES_INDENT_UNIT : TAB_INDENT_UNIT;
		return unit.repeat(level);
	}

	protected String stripHorizontalWhitespace(String s) {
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

	protected List<String> splitLinesPreservingEmpty(String text) {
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

	protected String detectLineSeparator(String text) {
		return text.contains("\r\n") ? "\r\n" : "\n";
	}
}