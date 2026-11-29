package rodoco.redit.controller;

import java.awt.geom.Rectangle2D;
import java.io.File;
import java.net.URI;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.StreamSupport;

import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;

import org.eclipse.lsp4j.CompletionItem;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.lsp.LspController;
import rodoco.redit.model.EditorTab;
import rodoco.redit.service.DocumentFileService;
import rodoco.redit.ui.CompletionPopup;
import rodoco.redit.ui.DiagnosticMargin;
import rodoco.redit.ui.SignaturePopup;
import rodoco.redit.ui.SpecialCharsTextPane;

public class LspSessionManager {

	private static final Logger LOGGER = LoggerFactory.getLogger(LspSessionManager.class);

	private final DocumentFileService fileService;
	private final Supplier<EditorTab> activeTabSupplier;
	private final BooleanSupplier lspEnabledSupplier;
	private final Predicate<EditorTab> lspSupportedPredicate;
	private final Consumer<EditorTab> syncDocumentCallback;
	private final CompletionPopup completionPopup;
	private final SignaturePopup signaturePopup;

	public LspSessionManager(JFrame owner, DocumentFileService fileService, Supplier<EditorTab> activeTabSupplier,
			BooleanSupplier lspEnabledSupplier, Predicate<EditorTab> lspSupportedPredicate,
			Consumer<EditorTab> syncDocumentCallback) {
		this.fileService = fileService;
		this.activeTabSupplier = activeTabSupplier;
		this.lspEnabledSupplier = lspEnabledSupplier;
		this.lspSupportedPredicate = lspSupportedPredicate;
		this.syncDocumentCallback = syncDocumentCallback;
		this.completionPopup = new CompletionPopup(this::insertCompletion);
		this.signaturePopup = new SignaturePopup(owner);
	}

	public CompletionPopup getCompletionPopup() {
		return completionPopup;
	}

	public SignaturePopup getSignaturePopup() {
		return signaturePopup;
	}

	public void hidePopups() {
		signaturePopup.hidePopup();
		if (completionPopup.isVisible()) {
			completionPopup.setVisible(false);
		}
	}

	public void attachAndStart(EditorTab tab, String content) throws Exception {
		File activeLspFile = fileService.resolveActiveLspFile(tab.getFile(), tab.getVirtualFile());
		File workDir = fileService.resolveWorkDir(tab.getFile());
		LspController lspController = new LspController(activeLspFile, workDir);
		tab.setLspController(lspController);

		lspController.setDiagnosticsListener(params -> applyDiagnosticsToTab(tab, lspController, params));
		lspController.start(content);
	}

	public void startForTab(EditorTab tab) {
		try {
			attachAndStart(tab, tab.getTextPane()
				.getText());
		} catch (Exception ex) {
			LOGGER.error("Impossible de démarrer le serveur LSP pour {}", tab.getTitle(), ex);
		}
	}

	public void stopForTab(EditorTab tab, boolean clearDiagnostics) {
		if (tab == null) {
			return;
		}
		if (tab.getLspController() != null) {
			tab.getLspController()
				.stop();
			tab.setLspController(null);
		}
		if (clearDiagnostics) {
			clearDiagnosticsForTab(tab);
		}
	}

	public void clearDiagnosticsForTab(EditorTab tab) {
		tab.setDiagnostics(List.of());
		DiagnosticMargin margin = findDiagnosticMargin(tab);
		if (margin != null) {
			margin.setDiagnostics(List.of());
		}
	}

	public void refreshMarginDiagnostics(EditorTab tab) {
		DiagnosticMargin margin = findDiagnosticMargin(tab);
		if (margin != null) {
			margin.setDiagnostics(lspEnabledSupplier.getAsBoolean() ? tab.getDiagnostics() : List.of());
		}
	}

	public void triggerCompletion(EditorTab tab) {
		if (!lspEnabledSupplier.getAsBoolean() || !lspSupportedPredicate.test(tab) || tab.getLspController() == null) {
			return;
		}
		try {
			SpecialCharsTextPane textPane = tab.getTextPane();
			int caretPos = textPane.getCaretPosition();
			Element root = textPane.getDocument()
				.getDefaultRootElement();
			int line = root.getElementIndex(caretPos);
			int col = caretPos - root.getElement(line)
				.getStartOffset();

			tab.getLspController()
				.requestCompletion(line, col)
				.thenAccept(items -> SwingUtilities.invokeLater(() -> {
					if (activeTabSupplier.get() == tab) {
						showCompletionPopup(textPane, items);
					}
				}));
		} catch (Exception ex) {
			LOGGER.error("Erreur lors du déclenchement de la complétion", ex);
		}
	}

	public void triggerSignatureHelp(EditorTab tab) {
		if (!lspEnabledSupplier.getAsBoolean() || !lspSupportedPredicate.test(tab) || tab.getLspController() == null) {
			return;
		}
		try {
			SpecialCharsTextPane textPane = tab.getTextPane();
			int caretPos = textPane.getCaretPosition();
			Element root = textPane.getDocument()
				.getDefaultRootElement();
			int line = root.getElementIndex(caretPos);
			int col = caretPos - root.getElement(line)
				.getStartOffset();

			tab.getLspController()
				.requestSignatureHelp(line, col)
				.thenAccept(sigHelp -> SwingUtilities.invokeLater(() -> {
					if (activeTabSupplier.get() == tab) {
						signaturePopup.showSignature(textPane, sigHelp);
					}
				}));
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de la demande de signatureHelp", ex);
		}
	}

	public void handleTextInserted(EditorTab tab, SpecialCharsTextPane textPane) {
		SwingUtilities.invokeLater(() -> {
			try {
				String prefix = getCurrentLinePrefix(textPane);
				if (prefix.endsWith(".") || prefix.endsWith("->") || prefix.endsWith("::")) {
					signaturePopup.hidePopup();
					triggerCompletion(tab);
					return;
				}
				if (prefix.endsWith("(") || prefix.endsWith(",")) {
					triggerSignatureHelp(tab);
				} else if (prefix.endsWith(")")) {
					signaturePopup.hidePopup();
				}
				if (completionPopup.isShowing()) {
					String word = getCurrentWordPrefix(textPane);
					if (word.isEmpty()) {
						completionPopup.setVisible(false);
					} else {
						completionPopup.filter(word);
					}
				}
			} catch (BadLocationException ex) {
				LOGGER.error("Erreur lecture préfixe", ex);
			}
		});
	}

	public void handleTextRemoved(SpecialCharsTextPane textPane) {
		SwingUtilities.invokeLater(() -> {
			if (completionPopup.isShowing()) {
				completionPopup.filter(getCurrentWordPrefix(textPane));
			}
		});
	}

	private void applyDiagnosticsToTab(EditorTab tab, LspController lspController, PublishDiagnosticsParams params) {
		if (params == null || !isSameUri(params.getUri(), lspController.getDocumentUri())) {
			return;
		}
		List<org.eclipse.lsp4j.Diagnostic> diags = params.getDiagnostics() != null ? params.getDiagnostics()
				: List.of();

		if (LOGGER.isDebugEnabled()) {
			List<String> summary = StreamSupport.stream(diags.spliterator(), false)
				.map(d -> String.format("[%s L%d] %s", d.getSeverity(), d.getRange()
					.getStart()
					.getLine() + 1, d.getMessage()))
				.toList();
			LOGGER.debug("Diagnostics ({}) : {}", summary.size(), summary);
		}

		SwingUtilities.invokeLater(() -> {
			tab.setDiagnostics(diags);
			DiagnosticMargin margin = findDiagnosticMargin(tab);
			if (margin != null) {
				margin.setDiagnostics(diags);
			}
		});
	}

	private DiagnosticMargin findDiagnosticMargin(EditorTab tab) {
		return DiagnosticMargin
			.findInScrollPane(SwingUtilities.getAncestorOfClass(JScrollPane.class, tab.getTextPane()));
	}

	private void showCompletionPopup(SpecialCharsTextPane textPane, List<CompletionItem> items) {
		if (items == null || items.isEmpty()) {
			return;
		}
		completionPopup.setItems(items);
		completionPopup.filter(getCurrentWordPrefix(textPane));

		if (completionPopup.isEmpty()) {
			completionPopup.setVisible(false);
			return;
		}

		try {
			Rectangle2D rect = textPane.modelToView2D(textPane.getCaretPosition());
			if (rect != null) {
				completionPopup.show(textPane, (int) rect.getX(), (int) (rect.getY() + rect.getHeight()));
			}
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur affichage popup complétion", ex);
		}
	}

	private String getCurrentLinePrefix(SpecialCharsTextPane textPane) throws BadLocationException {
		int caretPos = textPane.getCaretPosition();
		var doc = textPane.getDocument();
		Element root = doc.getDefaultRootElement();
		int line = root.getElementIndex(caretPos);
		int lineStart = root.getElement(line)
			.getStartOffset();
		return doc.getText(lineStart, caretPos - lineStart);
	}

	private String getCurrentWordPrefix(SpecialCharsTextPane textPane) {
		try {
			int caretPos = textPane.getCaretPosition();
			var doc = textPane.getDocument();
			Element root = doc.getDefaultRootElement();
			int line = root.getElementIndex(caretPos);
			int lineStart = root.getElement(line)
				.getStartOffset();

			String linePrefix = doc.getText(lineStart, caretPos - lineStart);
			boolean includeContext = isIncludeLinePrefix(linePrefix);
			int i = linePrefix.length() - 1;
			while (i >= 0 && isPrefixChar(linePrefix.charAt(i), includeContext)) {
				i--;
			}
			return linePrefix.substring(i + 1);
		} catch (BadLocationException ex) {
			return "";
		}
	}

	private void insertCompletion(String text) {
		EditorTab active = activeTabSupplier.get();
		if (active == null) {
			return;
		}
		SpecialCharsTextPane textPane = active.getTextPane();
		try {
			int caretPos = textPane.getCaretPosition();
			var doc = textPane.getDocument();
			Element root = doc.getDefaultRootElement();
			int line = root.getElementIndex(caretPos);
			int lineStart = root.getElement(line)
				.getStartOffset();

			String linePrefix = doc.getText(lineStart, caretPos - lineStart);
			boolean includeContext = isIncludeLinePrefix(linePrefix);
			int i = linePrefix.length() - 1;
			while (i >= 0 && isPrefixChar(linePrefix.charAt(i), includeContext)) {
				i--;
			}

			int wordStart = lineStart + i + 1;
			int replaceLen = caretPos - wordStart;

			doc.remove(wordStart, replaceLen);
			doc.insertString(wordStart, text, null);
			syncDocumentCallback.accept(active);
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur insertion complétion", ex);
		}
	}

	private boolean isSameUri(String receivedUri, String expectedUri) {
		if (receivedUri == null || expectedUri == null) {
			return false;
		}
		if (receivedUri.equals(expectedUri)) {
			return true;
		}
		try {
			return URI.create(receivedUri)
				.normalize()
				.equals(URI.create(expectedUri)
					.normalize());
		} catch (IllegalArgumentException ex) {
			return receivedUri.equalsIgnoreCase(expectedUri);
		}
	}

	private boolean isIncludeLinePrefix(String linePrefix) {
		String trimmed = linePrefix.stripLeading();
		return trimmed.startsWith("#include");
	}

	private boolean isPrefixChar(char c, boolean includeContext) {
		if (Character.isLetterOrDigit(c) || c == '_' || c == '~') {
			return true;
		}
		return includeContext && (c == '.' || c == '/' || c == '-');
	}
}