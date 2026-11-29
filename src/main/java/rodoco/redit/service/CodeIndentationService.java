package rodoco.redit.service;

import java.util.Locale;

import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CodeIndentationService {

	private static final Logger LOGGER = LoggerFactory.getLogger(CodeIndentationService.class);
	private static final String SPACES_INDENT_UNIT = "    ";
	private static final String TAB_INDENT_UNIT = "\t";

	private boolean modifyingIndentation = false;
	private boolean expandTabs = true;

	public boolean isModifyingIndentation() {
		return modifyingIndentation;
	}

	public void setExpandTabs(boolean expandTabs) {
		this.expandTabs = expandTabs;
	}

	public boolean isExpandTabs() {
		return expandTabs;
	}

	public String getIndentUnit() {
		return expandTabs ? SPACES_INDENT_UNIT : TAB_INDENT_UNIT;
	}

	public void indentSelectionOrLine(JTextComponent editor, boolean right, Runnable onDocumentChanged) {
		if (editor == null) {
			return;
		}
		Document doc = editor.getDocument();
		if (doc == null) {
			return;
		}
		int docLen = doc.getLength();
		Element root = doc.getDefaultRootElement();
		if (root == null || root.getElementCount() == 0) {
			return;
		}

		int selStart = clampOffset(Math.min(editor.getSelectionStart(), editor.getSelectionEnd()), docLen);
		int selEnd = clampOffset(Math.max(editor.getSelectionStart(), editor.getSelectionEnd()), docLen);
		boolean hasSelection = selStart != selEnd;

		int firstLine = clampLineIndex(root.getElementIndex(selStart), root);
		int lastLine = hasSelection ? clampLineIndex(root.getElementIndex(Math.max(selStart, selEnd - 1)), root)
				: firstLine;

		String indentUnit = getIndentUnit();

		modifyingIndentation = true;
		try {
			for (int lineIdx = lastLine; lineIdx >= firstLine; lineIdx--) {
				Element lineElem = root.getElement(lineIdx);
				if (lineElem == null) {
					continue;
				}
				int currentDocLen = doc.getLength();
				int lineStart = clampOffset(lineElem.getStartOffset(), currentDocLen);
				int lineEnd = getLineContentEndOffset(lineElem, lineIdx, root, currentDocLen);
				int lineLen = Math.max(0, lineEnd - lineStart);
				String lineText = lineLen > 0 ? doc.getText(lineStart, lineLen) : "";

				if (right) {
					doc.insertString(lineStart, indentUnit, null);
				} else {
					int removeCount = Math.min(getLeadingIndentRemoveCount(lineText),
							Math.max(0, doc.getLength() - lineStart));
					if (removeCount > 0) {
						doc.remove(lineStart, removeCount);
					}
				}
			}

			int updatedDocLen = doc.getLength();
			if (!hasSelection) {
				Element firstElem = root.getElement(firstLine);
				if (firstElem != null) {
					int lineStart = clampOffset(firstElem.getStartOffset(), updatedDocLen);
					if (editor.getCaretPosition() == lineStart && right) {
						editor.setCaretPosition(clampOffset(lineStart + indentUnit.length(), updatedDocLen));
					}
				}
			}
			if (onDocumentChanged != null) {
				onDocumentChanged.run();
			}
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors du décalage d'indentation", ex);
		} finally {
			modifyingIndentation = false;
		}
	}

	public boolean handleEnter(JTextComponent editor, String languageId, Runnable onDocumentChanged) {
		if (editor == null) {
			return false;
		}
		Document doc = editor.getDocument();
		if (doc == null) {
			return false;
		}
		Element root = doc.getDefaultRootElement();
		if (root == null || root.getElementCount() == 0) {
			return false;
		}

		String lang = languageId != null ? languageId.toLowerCase(Locale.ROOT) : "";

		try {
			int docLen = doc.getLength();
			int caretPos = clampOffset(editor.getCaretPosition(), docLen);
			int lineIdx = clampLineIndex(root.getElementIndex(caretPos), root);
			Element lineElem = root.getElement(lineIdx);
			if (lineElem == null) {
				return false;
			}

			int lineStart = clampOffset(lineElem.getStartOffset(), docLen);
			int lineEnd = getLineContentEndOffset(lineElem, lineIdx, root, docLen);
			int safeCaret = Math.max(lineStart, Math.min(caretPos, lineEnd));

			String beforeCaret = safeCaret > lineStart ? doc.getText(lineStart, safeCaret - lineStart) : "";
			String afterCaret = lineEnd > safeCaret ? doc.getText(safeCaret, lineEnd - safeCaret) : "";
			String baseIndent = extractLeadingWhitespace(beforeCaret);

			IndentTrigger trigger = detectOpenTrigger(lang, beforeCaret, afterCaret);
			if (!trigger.opensBlock()) {
				String nextIndent = baseIndent;
				if ("cmake".equals(lang) && isCmakeBlockStart(beforeCaret)) {
					nextIndent = baseIndent + getIndentUnit();
				}
				if (!nextIndent.isEmpty()) {
					modifyingIndentation = true;
					try {
						String insertion = "\n" + nextIndent;
						doc.insertString(safeCaret, insertion, null);
						editor.setCaretPosition(clampOffset(safeCaret + insertion.length(), doc.getLength()));
						if (onDocumentChanged != null) {
							onDocumentChanged.run();
						}
					} finally {
						modifyingIndentation = false;
					}
					return true;
				}
				return false;
			}

			String innerIndent = baseIndent + getIndentUnit();
			String trimmedAfter = afterCaret.stripLeading();
			boolean hasMatchingCloserRightAfter = trigger.closerPrefix() != null
					&& trimmedAfter.startsWith(trigger.closerPrefix());

			modifyingIndentation = true;
			try {
				if (hasMatchingCloserRightAfter) {
					int removeLen = Math.min(afterCaret.length(), Math.max(0, doc.getLength() - safeCaret));
					if (removeLen > 0) {
						doc.remove(safeCaret, removeLen);
					}
					String insertion = "\n" + innerIndent + "\n" + baseIndent + trimmedAfter;
					doc.insertString(safeCaret, insertion, null);
					int targetCaret = safeCaret + 1 + innerIndent.length();
					editor.setCaretPosition(clampOffset(targetCaret, doc.getLength()));
				} else {
					String insertion = "\n" + innerIndent;
					doc.insertString(safeCaret, insertion, null);
					editor.setCaretPosition(clampOffset(safeCaret + insertion.length(), doc.getLength()));
				}
				if (onDocumentChanged != null) {
					onDocumentChanged.run();
				}
			} finally {
				modifyingIndentation = false;
			}
			return true;
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors de l'indentation sur Entrée", ex);
			return false;
		}
	}

	public boolean handleEnterAfterBrace(JTextComponent editor, Runnable onDocumentChanged) {
		return handleEnter(editor, "cpp", onDocumentChanged);
	}

	public boolean handleClosingToken(JTextComponent editor, String languageId, char typedChar,
			Runnable onDocumentChanged) {
		if (editor == null) {
			return false;
		}
		Document doc = editor.getDocument();
		if (doc == null) {
			return false;
		}
		Element root = doc.getDefaultRootElement();
		if (root == null || root.getElementCount() == 0) {
			return false;
		}

		String lang = languageId != null ? languageId.toLowerCase(Locale.ROOT) : "";
		boolean shouldDedent = switch (lang) {
		case "python" -> false;
		case "json" -> typedChar == '}' || typedChar == ']';
		case "xml" -> typedChar == '/';
		case "cmake" -> typedChar == ')';
		default -> typedChar == '}';
		};
		if (!shouldDedent) {
			return false;
		}

		try {
			int docLen = doc.getLength();
			int caretPos = clampOffset(editor.getCaretPosition(), docLen);
			int lineIdx = clampLineIndex(root.getElementIndex(caretPos), root);
			Element lineElem = root.getElement(lineIdx);
			if (lineElem == null) {
				return false;
			}

			int lineStart = clampOffset(lineElem.getStartOffset(), docLen);
			int safeCaret = Math.max(lineStart, caretPos);
			String beforeCaret = safeCaret > lineStart ? doc.getText(lineStart, safeCaret - lineStart) : "";

			boolean isXmlSlash = "xml".equals(lang) && typedChar == '/';
			if (isXmlSlash) {
				String stripped = beforeCaret.stripLeading();
				if (!"<".equals(stripped)) {
					return false;
				}
			} else if ("cmake".equals(lang)) {
				String stripped = beforeCaret.stripLeading()
					.toLowerCase(Locale.ROOT);
				if (!stripped.startsWith("endif(") && !stripped.startsWith("endfunction(")
						&& !stripped.startsWith("endmacro(") && !stripped.startsWith("endforeach(")
						&& !stripped.startsWith("endwhile(")) {
					return false;
				}
			} else {
				if (beforeCaret.isEmpty() || !beforeCaret.chars()
					.allMatch(c -> c == ' ' || c == '\t')) {
					return false;
				}
			}

			int removeCount = Math.min(getLeadingIndentRemoveCount(beforeCaret),
					Math.max(0, doc.getLength() - lineStart));
			modifyingIndentation = true;
			try {
				if (removeCount > 0) {
					doc.remove(lineStart, removeCount);
					safeCaret = Math.max(lineStart, safeCaret - removeCount);
				}
				int insertPos = clampOffset(safeCaret, doc.getLength());
				if (isXmlSlash) {
					String lineAfterRemove = doc.getText(lineStart, Math.max(0, safeCaret - lineStart));
					int ltIdx = lineAfterRemove.lastIndexOf('<');
					insertPos = ltIdx >= 0 ? clampOffset(lineStart + ltIdx + 1, doc.getLength())
							: clampOffset(safeCaret, doc.getLength());
				}
				String inserted = String.valueOf(typedChar);
				doc.insertString(insertPos, inserted, null);
				editor.setCaretPosition(clampOffset(insertPos + inserted.length(), doc.getLength()));
				if (onDocumentChanged != null) {
					onDocumentChanged.run();
				}
			} finally {
				modifyingIndentation = false;
			}
			return true;
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors du retrait sur '{}'", typedChar, ex);
		}
		return false;
	}

	public boolean handleClosingBrace(JTextComponent editor, Runnable onDocumentChanged) {
		return handleClosingToken(editor, "cpp", '}', onDocumentChanged);
	}

	private IndentTrigger detectOpenTrigger(String lang, String beforeCaret, String afterCaret) {
		String trimmedBefore = beforeCaret.stripTrailing();
		return switch (lang) {
		case "python" -> {
			String withoutComment = stripPythonComment(trimmedBefore).stripTrailing();
			if (withoutComment.endsWith(":")) {
				yield new IndentTrigger(true, null);
			}
			yield new IndentTrigger(false, null);
		}
		case "json" -> {
			if (trimmedBefore.endsWith("{")) {
				yield new IndentTrigger(true, "}");
			}
			if (trimmedBefore.endsWith("[")) {
				yield new IndentTrigger(true, "]");
			}
			yield new IndentTrigger(false, null);
		}
		case "xml" -> {
			String openTag = extractLastOpeningTag(beforeCaret);
			if (openTag != null) {
				yield new IndentTrigger(true, "</" + openTag);
			}
			yield new IndentTrigger(false, null);
		}
		case "cmake" -> new IndentTrigger(false, null);
		default -> {
			if (trimmedBefore.endsWith("{")) {
				yield new IndentTrigger(true, "}");
			}
			yield new IndentTrigger(false, null);
		}
		};
	}

	private String stripPythonComment(String line) {
		if (line == null || line.isEmpty()) {
			return "";
		}
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;
		boolean escaped = false;
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (escaped) {
				escaped = false;
				continue;
			}
			if (c == '\\' && (inSingleQuote || inDoubleQuote)) {
				escaped = true;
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

	private String extractLastOpeningTag(String beforeCaret) {
		if (beforeCaret == null || beforeCaret.isEmpty()) {
			return null;
		}
		int lastGt = beforeCaret.lastIndexOf('>');
		if (lastGt < 0) {
			return null;
		}
		int lastLt = beforeCaret.lastIndexOf('<', lastGt);
		if (lastLt < 0) {
			return null;
		}

		String rawTag = beforeCaret.substring(lastLt + 1, lastGt)
			.trim();
		if (rawTag.isEmpty() || rawTag.startsWith("/") || rawTag.startsWith("!") || rawTag.startsWith("?")
				|| rawTag.endsWith("/")) {
			return null;
		}

		int endName = 0;
		while (endName < rawTag.length()) {
			char c = rawTag.charAt(endName);
			if (Character.isWhitespace(c) || c == '/') {
				break;
			}
			endName++;
		}
		return endName > 0 ? rawTag.substring(0, endName) : null;
	}

	private boolean isCmakeBlockStart(String beforeCaret) {
		String s = beforeCaret.trim()
			.toLowerCase(Locale.ROOT);
		return s.startsWith("if(") || s.startsWith("elseif(") || s.startsWith("else(") || s.startsWith("function(")
				|| s.startsWith("macro(") || s.startsWith("foreach(") || s.startsWith("while(")
				|| s.startsWith("block(");
	}

	private record IndentTrigger(boolean opensBlock, String closerPrefix) {
	}

	private int getLineContentEndOffset(Element lineElem, int lineIdx, Element root, int docLen) {
		int rawEnd = lineElem.getEndOffset();
		boolean hasNewlineAfter = lineIdx < root.getElementCount() - 1;
		int withoutNewline = hasNewlineAfter ? Math.max(lineElem.getStartOffset(), rawEnd - 1) : rawEnd;
		return clampOffset(withoutNewline, docLen);
	}

	private int clampOffset(int offset, int docLen) {
		if (offset < 0) {
			return 0;
		}
		return Math.min(offset, Math.max(0, docLen));
	}

	private int clampLineIndex(int lineIdx, Element root) {
		int count = root.getElementCount();
		if (count <= 0) {
			return 0;
		}
		if (lineIdx < 0) {
			return 0;
		}
		return Math.min(lineIdx, count - 1);
	}

	private int getLeadingIndentRemoveCount(String lineText) {
		if (lineText == null || lineText.isEmpty()) {
			return 0;
		}
		String indentUnit = getIndentUnit();
		if (lineText.startsWith(indentUnit)) {
			return indentUnit.length();
		}
		if (lineText.startsWith(SPACES_INDENT_UNIT)) {
			return SPACES_INDENT_UNIT.length();
		}
		if (lineText.startsWith(TAB_INDENT_UNIT)) {
			return 1;
		}
		int spaces = 0;
		while (spaces < lineText.length() && spaces < SPACES_INDENT_UNIT.length() && lineText.charAt(spaces) == ' ') {
			spaces++;
		}
		return spaces;
	}

	private String extractLeadingWhitespace(String s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		int i = 0;
		while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
			i++;
		}
		return s.substring(0, i);
	}
}