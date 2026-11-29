package rodoco.redit.controller;

import java.nio.charset.StandardCharsets;

import javax.swing.text.BadLocationException;
import javax.swing.text.Element;

import rodoco.redit.model.EditorTab;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.ui.EditorFrame;
import rodoco.redit.ui.SpecialCharsTextPane;

public class StatusBarUpdater {

	private final EditorFrame frame;

	public StatusBarUpdater(EditorFrame frame) {
		this.frame = frame;
	}

	public void update(EditorTab tab) {
		if (tab == null) {
			frame.setStatusCharset(StandardCharsets.UTF_8);
			frame.setStatusLanguage(LanguageDefinition.PLAINTEXT);
			frame.setStatusDocumentStats(0, 1);
			frame.setStatusCaretPosition(1, 1, 1);
			frame.setStatusEolStyle("LF");
			return;
		}

		SpecialCharsTextPane textPane = tab.getTextPane();
		var doc = textPane.getDocument();
		int docLen = doc.getLength();
		Element root = doc.getDefaultRootElement();
		int lineCount = Math.max(1, root.getElementCount());

		int caretPos = Math.min(Math.max(0, textPane.getCaretPosition()), docLen);
		int lineIndex = root.getElementIndex(caretPos);
		int lineStart = root.getElement(lineIndex)
			.getStartOffset();
		int col = (caretPos - lineStart) + 1;
		int line = lineIndex + 1;

		String eol = "LF";
		try {
			String text = doc.getText(0, docLen);
			if (text.contains("\r\n")) {
				eol = "CRLF";
			}
		} catch (BadLocationException ignored) {
		}

		frame.setStatusCharset(tab.getCharset());
		frame.setStatusLanguage(tab.getLanguage());
		frame.setStatusDocumentStats(docLen, lineCount);
		frame.setStatusCaretPosition(line, col, caretPos + 1);
		frame.setStatusEolStyle(eol);
	}
}