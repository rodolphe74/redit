package rodoco.redit.service.formatter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;

public class XmlCodeFormatter extends AbstractCodeFormatter {

	@Override
	protected List<String> formatLines(List<String> rawLines, IndentationPolicy policy, FormattingOptions options) {
		List<String> output = new ArrayList<>(rawLines.size());
		Deque<String> tagStack = new ArrayDeque<>();
		boolean inOpenTag = false;
		boolean inXmlComment = false;
		boolean inCdata = false;

		for (String rawLine : rawLines) {
			String stripped = stripHorizontalWhitespace(rawLine);
			if (stripped.isEmpty()) {
				output.add("");
				continue;
			}

			if (inXmlComment) {
				appendIndentedLine(output, stripped, tagStack.size(), options);
				if (stripped.contains("-->")) {
					inXmlComment = false;
				}
				continue;
			}

			if (inCdata) {
				appendIndentedLine(output, stripped, tagStack.size(), options);
				if (stripped.contains("]]>")) {
					inCdata = false;
				}
				continue;
			}

			if (stripped.startsWith("<!--")) {
				appendIndentedLine(output, stripped, tagStack.size(), options);
				if (!stripped.contains("-->")) {
					inXmlComment = true;
				}
				continue;
			}

			if (stripped.startsWith("<![CDATA[")) {
				appendIndentedLine(output, stripped, tagStack.size(), options);
				if (!stripped.contains("]]>")) {
					inCdata = true;
				}
				continue;
			}

			if (!inOpenTag && stripped.startsWith("</")) {
				popMatchingTag(tagStack, extractClosingTagName(stripped));
			}

			int lineIndentLevel = tagStack.size();
			appendIndentedLine(output, stripped, lineIndentLevel, options);

			inOpenTag = updateXmlTagStack(stripped, inOpenTag, tagStack);
		}

		return output;
	}

	private boolean updateXmlTagStack(String line, boolean currentlyInOpenTag, Deque<String> tagStack) {
		boolean inOpenTag = currentlyInOpenTag;
		boolean inQuote = false;
		char quoteChar = 0;
		String pendingOpenTagName = null;
		boolean skipLeadingClose = !currentlyInOpenTag && line.startsWith("</");

		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);

			if (inQuote) {
				if (c == quoteChar) {
					inQuote = false;
				}
				continue;
			}

			if (inOpenTag && (c == '"' || c == '\'')) {
				inQuote = true;
				quoteChar = c;
				continue;
			}

			if (!inOpenTag && c == '<') {
				if (line.startsWith("<!--", i)) {
					int endComment = line.indexOf("-->", i + 4);
					if (endComment < 0) {
						break;
					}
					i = endComment + 2;
					continue;
				}

				if (i + 1 < line.length() && line.charAt(i + 1) == '/') {
					String closingName = extractTagNameAt(line, i + 2);
					if (skipLeadingClose) {
						skipLeadingClose = false;
					} else {
						popMatchingTag(tagStack, closingName);
					}
					int closeGt = line.indexOf('>', i + 2);
					if (closeGt < 0) {
						break;
					}
					i = closeGt;
					continue;
				}

				if (i + 1 < line.length() && (line.charAt(i + 1) == '?' || line.charAt(i + 1) == '!')) {
					int closeGt = line.indexOf('>', i + 2);
					if (closeGt < 0) {
						break;
					}
					i = closeGt;
					continue;
				}

				pendingOpenTagName = extractTagNameAt(line, i + 1);
				inOpenTag = true;
				continue;
			}

			if (inOpenTag && c == '>') {
				boolean selfClosing = (i > 0 && line.charAt(i - 1) == '/');
				inOpenTag = false;
				if (pendingOpenTagName != null && !pendingOpenTagName.isEmpty()) {
					if (!selfClosing) {
						tagStack.push(pendingOpenTagName);
					}
				} else if (selfClosing && !tagStack.isEmpty()) {
					tagStack.pop();
				}
				pendingOpenTagName = null;
			}
		}

		if (inOpenTag && pendingOpenTagName != null && !pendingOpenTagName.isEmpty()) {
			tagStack.push(pendingOpenTagName);
		}

		return inOpenTag;
	}

	private String extractTagNameAt(String line, int start) {
		int i = start;
		while (i < line.length()) {
			char c = line.charAt(i);
			if (Character.isWhitespace(c) || c == '>' || c == '/') {
				break;
			}
			i++;
		}
		return line.substring(start, i);
	}

	private String extractClosingTagName(String line) {
		if (!line.startsWith("</")) {
			return "";
		}
		return extractTagNameAt(line, 2);
	}

	private void popMatchingTag(Deque<String> tagStack, String closingName) {
		if (tagStack.isEmpty()) {
			return;
		}
		if (closingName == null || closingName.isEmpty()) {
			tagStack.pop();
			return;
		}
		if (tagStack.peek().equals(closingName)) {
			tagStack.pop();
			return;
		}
		if (tagStack.contains(closingName)) {
			while (!tagStack.isEmpty() && !tagStack.peek().equals(closingName)) {
				tagStack.pop();
			}
			if (!tagStack.isEmpty()) {
				tagStack.pop();
			}
		}
	}
}