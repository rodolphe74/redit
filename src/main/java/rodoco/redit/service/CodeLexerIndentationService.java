package rodoco.redit.service;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.controller.UndoRedoController.TextEdit;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

public class CodeLexerIndentationService {

	@FunctionalInterface
	public interface EditsRecorder {
		void recordEdits(List<TextEdit> edits, int caretBefore, int caretAfter);
	}

	private enum DedentMatchMode {
		INDENT_ONLY_LINE, AFTER_PREFIXES
	}

	private record BlockPrefixRule(Set<String> openPrefixes, boolean caseInsensitive) {

		static final BlockPrefixRule NONE = new BlockPrefixRule(Set.of(), false);

		boolean matchesOpen(String beforeCaret) {
			if (beforeCaret == null || openPrefixes.isEmpty()) {
				return false;
			}
			String candidate = beforeCaret.stripLeading();
			if (caseInsensitive) {
				candidate = candidate.toLowerCase(Locale.ROOT);
			}
			for (String prefix : openPrefixes) {
				String p = caseInsensitive ? prefix.toLowerCase(Locale.ROOT) : prefix;
				if (candidate.startsWith(p)) {
					return true;
				}
			}
			return false;
		}
	}

	private record DedentRule(DedentMatchMode mode, Set<String> prefixes, boolean caseInsensitive,
			boolean insertAfterLastOpenAngle) {

		static DedentRule indentOnly() {
			return new DedentRule(DedentMatchMode.INDENT_ONLY_LINE, Set.of(), false, false);
		}

		static DedentRule afterPrefixes(Set<String> prefixes, boolean caseInsensitive,
				boolean insertAfterLastOpenAngle) {
			return new DedentRule(DedentMatchMode.AFTER_PREFIXES, prefixes, caseInsensitive, insertAfterLastOpenAngle);
		}

		boolean matches(String beforeCaret) {
			if (beforeCaret == null) {
				return false;
			}
			return switch (mode) {
			case INDENT_ONLY_LINE -> !beforeCaret.isEmpty() && beforeCaret.chars()
				.allMatch(c -> c == ' ' || c == '\t');
			case AFTER_PREFIXES -> {
				String candidate = beforeCaret.stripLeading();
				if (caseInsensitive) {
					candidate = candidate.toLowerCase(Locale.ROOT);
				}
				for (String prefix : prefixes) {
					String p = caseInsensitive ? prefix.toLowerCase(Locale.ROOT) : prefix;
					if (candidate.startsWith(p) && (!insertAfterLastOpenAngle || candidate.equals(p))) {
						yield true;
					}
				}
				yield false;
			}
			};
		}
	}

	private record IndentationPolicy(boolean indentOnEnter, Set<String> blockOpeners, String matchingCloser,
			boolean indentOnColon, boolean indentOnOpeningXmlTag, BlockPrefixRule enterIndentRule,
			Map<Character, DedentRule> dedentRules) {

		static final IndentationPolicy NONE = new IndentationPolicy(false, Set.of(), null, false, false,
				BlockPrefixRule.NONE, Map.of());

		static final IndentationPolicy BRACES = new IndentationPolicy(true, Set.of("{"), "}", false, false,
				BlockPrefixRule.NONE, Map.of('}', DedentRule.indentOnly()));

		static final IndentationPolicy JSON = new IndentationPolicy(true, Set.of("{", "["), null, false, false,
				BlockPrefixRule.NONE, Map.of('}', DedentRule.indentOnly(), ']', DedentRule.indentOnly()));

		static final IndentationPolicy PYTHON = new IndentationPolicy(true, Set.of(), null, true, false,
				BlockPrefixRule.NONE, Map.of());

		static final IndentationPolicy XML = new IndentationPolicy(true, Set.of(), null, false, true,
				BlockPrefixRule.NONE, Map.of('/', DedentRule.afterPrefixes(Set.of("<"), false, true)));

		static final IndentationPolicy CMAKE = new IndentationPolicy(true, Set.of(), null, false, false,
				new BlockPrefixRule(
						Set.of("if(", "elseif(", "else(", "function(", "macro(", "foreach(", "while(", "block("), true),
				Map.of(')', DedentRule.afterPrefixes(
						Set.of("endif(", "endfunction(", "endmacro(", "endforeach(", "endwhile("), true, false)));
	}

	private record IndentTrigger(boolean opensBlock, String closerPrefix) {
	}

	private static final Logger LOGGER = LoggerFactory.getLogger(CodeLexerIndentationService.class);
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
		indentSelectionOrLine(editor, right, null, onDocumentChanged);
	}

	public void indentSelectionOrLine(JTextComponent editor, boolean right, EditsRecorder onEditsRecorded,
			Runnable onDocumentChanged) {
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
		int caretBefore = editor.getCaretPosition();
		List<TextEdit> recordedEdits = new ArrayList<>();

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
					recordedEdits.add(new TextEdit(lineStart, "", indentUnit, caretBefore, caretBefore));
				} else {
					int removeCount = Math.min(getLeadingIndentRemoveCount(lineText),
							Math.max(0, doc.getLength() - lineStart));
					if (removeCount > 0) {
						String removed = doc.getText(lineStart, removeCount);
						doc.remove(lineStart, removeCount);
						recordedEdits.add(new TextEdit(lineStart, removed, "", caretBefore, caretBefore));
					}
				}
			}

			int updatedDocLen = doc.getLength();
			int caretAfter = editor.getCaretPosition();
			if (!hasSelection) {
				Element firstElem = root.getElement(firstLine);
				if (firstElem != null) {
					int lineStart = clampOffset(firstElem.getStartOffset(), updatedDocLen);
					if (editor.getCaretPosition() == lineStart && right) {
						caretAfter = clampOffset(lineStart + indentUnit.length(), updatedDocLen);
						editor.setCaretPosition(caretAfter);
					}
				}
			}

			if (onEditsRecorded != null && !recordedEdits.isEmpty()) {
				List<TextEdit> ordered = new ArrayList<>(recordedEdits.size());
				for (int i = recordedEdits.size() - 1; i >= 0; i--) {
					ordered.add(recordedEdits.get(i));
				}
				onEditsRecorded.recordEdits(ordered, caretBefore, caretAfter);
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
		return handleEnter(editor, languageId, null, onDocumentChanged);
	}

	public boolean handleEnter(JTextComponent editor, String languageId, EditsRecorder onEditsRecorded,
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

		LanguageDefinition langDef = LanguageDefinition.fromId(languageId);
		IndentationPolicy policy = policyFor(langDef);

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

			boolean blockedByLexical = policy.indentOnEnter() && isNonCodeAtOffset(langDef, doc, safeCaret);

			IndentTrigger trigger = blockedByLexical ? new IndentTrigger(false, null)
					: detectOpenTrigger(policy, beforeCaret);

			if (!trigger.opensBlock()) {
				String nextIndent = baseIndent;
				if (!blockedByLexical && policy.enterIndentRule()
					.matchesOpen(beforeCaret)) {
					nextIndent = baseIndent + getIndentUnit();
				}
				if (!nextIndent.isEmpty()) {
					modifyingIndentation = true;
					try {
						String insertion = "\n" + nextIndent;
						doc.insertString(safeCaret, insertion, null);
						int targetCaret = clampOffset(safeCaret + insertion.length(), doc.getLength());
						editor.setCaretPosition(targetCaret);
						if (onEditsRecorded != null) {
							onEditsRecorded.recordEdits(
									List.of(new TextEdit(safeCaret, "", insertion, caretPos, targetCaret)), caretPos,
									targetCaret);
						}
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
					String removedText = removeLen > 0 ? doc.getText(safeCaret, removeLen) : "";
					if (removeLen > 0) {
						doc.remove(safeCaret, removeLen);
					}
					String insertion = "\n" + innerIndent + "\n" + baseIndent + trimmedAfter;
					doc.insertString(safeCaret, insertion, null);
					int targetCaret = clampOffset(safeCaret + 1 + innerIndent.length(), doc.getLength());
					editor.setCaretPosition(targetCaret);
					if (onEditsRecorded != null) {
						onEditsRecorded.recordEdits(
								List.of(new TextEdit(safeCaret, removedText, insertion, caretPos, targetCaret)),
								caretPos, targetCaret);
					}
				} else {
					String insertion = "\n" + innerIndent;
					doc.insertString(safeCaret, insertion, null);
					int targetCaret = clampOffset(safeCaret + insertion.length(), doc.getLength());
					editor.setCaretPosition(targetCaret);
					if (onEditsRecorded != null) {
						onEditsRecorded.recordEdits(
								List.of(new TextEdit(safeCaret, "", insertion, caretPos, targetCaret)), caretPos,
								targetCaret);
					}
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
		return handleClosingToken(editor, languageId, typedChar, null, onDocumentChanged);
	}

	public boolean handleClosingToken(JTextComponent editor, String languageId, char typedChar,
			EditsRecorder onEditsRecorded, Runnable onDocumentChanged) {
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

		LanguageDefinition langDef = LanguageDefinition.fromId(languageId);
		IndentationPolicy policy = policyFor(langDef);
		DedentRule rule = policy.dedentRules()
			.get(typedChar);
		if (rule == null) {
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

			if (!rule.matches(beforeCaret) || isNonCodeAtOffset(langDef, doc, safeCaret)) {
				return false;
			}

			int removeCount = Math.min(getLeadingIndentRemoveCount(beforeCaret),
					Math.max(0, doc.getLength() - lineStart));
			int caretBefore = caretPos;
			String removedIndent = "";

			modifyingIndentation = true;
			try {
				if (removeCount > 0) {
					removedIndent = doc.getText(lineStart, removeCount);
					doc.remove(lineStart, removeCount);
					safeCaret = Math.max(lineStart, safeCaret - removeCount);
				}
				int insertPos = clampOffset(safeCaret, doc.getLength());
				if (rule.insertAfterLastOpenAngle()) {
					String lineAfterRemove = doc.getText(lineStart, Math.max(0, safeCaret - lineStart));
					int ltIdx = lineAfterRemove.lastIndexOf('<');
					insertPos = ltIdx >= 0 ? clampOffset(lineStart + ltIdx + 1, doc.getLength())
							: clampOffset(safeCaret, doc.getLength());
				}
				String inserted = String.valueOf(typedChar);
				doc.insertString(insertPos, inserted, null);
				int caretAfter = clampOffset(insertPos + inserted.length(), doc.getLength());
				editor.setCaretPosition(caretAfter);

				if (onEditsRecorded != null) {
					List<TextEdit> edits = new ArrayList<>(2);
					if (removeCount > 0 && insertPos == lineStart) {
						edits.add(new TextEdit(lineStart, removedIndent, inserted, caretBefore, caretAfter));
					} else {
						if (removeCount > 0) {
							edits.add(new TextEdit(lineStart, removedIndent, "", caretBefore, safeCaret));
						}
						edits.add(new TextEdit(insertPos, "", inserted, safeCaret, caretAfter));
					}
					onEditsRecorded.recordEdits(edits, caretBefore, caretAfter);
				}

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

	private IndentationPolicy policyFor(LanguageDefinition langDef) {
		if (langDef == null) {
			return IndentationPolicy.NONE;
		}
		return switch (langDef) {
		case C, CPP, POVRAY -> IndentationPolicy.BRACES;
		case JSON -> IndentationPolicy.JSON;
		case PYTHON -> IndentationPolicy.PYTHON;
		case XML -> IndentationPolicy.XML;
		case CMAKE -> IndentationPolicy.CMAKE;
		case PLAINTEXT -> IndentationPolicy.NONE;
		};
	}

	private IndentTrigger detectOpenTrigger(IndentationPolicy policy, String beforeCaret) {
		if (!policy.indentOnEnter() || beforeCaret == null) {
			return new IndentTrigger(false, null);
		}
		String trimmedBefore = beforeCaret.stripTrailing();

		for (String opener : policy.blockOpeners()) {
			if (trimmedBefore.endsWith(opener)) {
				return new IndentTrigger(true, policy.matchingCloser());
			}
		}

		if (policy.indentOnColon() && trimmedBefore.endsWith(":")) {
			return new IndentTrigger(true, null);
		}

		if (policy.indentOnOpeningXmlTag()) {
			String openTag = extractLastOpeningTag(beforeCaret);
			if (openTag != null) {
				return new IndentTrigger(true, "</" + openTag);
			}
		}

		return new IndentTrigger(false, null);
	}

	private boolean isNonCodeAtOffset(LanguageDefinition langDef, Document doc, int offset) {
		if (langDef == null || !langDef.hasSyntaxHighlighting() || doc == null || doc.getLength() <= 0) {
			return false;
		}
		SyntaxLexer lexer = langDef.createLexer();
		if (lexer == null) {
			return false;
		}
		try {
			int len = doc.getLength();
			int clamped = clampOffset(offset, len);
			String fullText = doc.getText(0, len);
			lexer.yyreset(new StringReader(fullText));

			TokenSpan token;
			while ((token = lexer.nextToken()) != null) {
				TokenType type = token.type();
				if (type == TokenType.COMMENT || type == TokenType.STRING) {
					int start = token.offset();
					int end = start + token.length();
					if (clamped > start && clamped <= end) {
						return true;
					}
				}
			}
			return false;
		} catch (BadLocationException | IOException ex) {
			LOGGER.debug("Vérification lexicale ignorée pour {}", langDef.getId(), ex);
			return false;
		}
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