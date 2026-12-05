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
import javax.swing.text.Document;
import javax.swing.text.Element;

import org.eclipse.lsp4j.CompletionItem;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.completion.PovrayCompletionProvider;
import rodoco.redit.lsp.LspController;
import rodoco.redit.model.EditorTab;
import rodoco.redit.service.DocumentFileService;
import rodoco.redit.service.EditorStateService;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.ui.CompletionPopup;
import rodoco.redit.ui.DiagnosticMargin;
import rodoco.redit.ui.SignaturePopup;
import rodoco.redit.ui.SpecialCharsTextPane;

public class LspSessionManager {

	private static final Logger LOGGER = LoggerFactory.getLogger(LspSessionManager.class);

	private final DocumentFileService fileService;
	private final EditorStateService stateService;
	private final Supplier<EditorTab> activeTabSupplier;
	private final BooleanSupplier lspEnabledSupplier;
	private final Predicate<EditorTab> lspSupportedPredicate;
	private final Consumer<EditorTab> syncDocumentCallback;
	private final CompletionPopup completionPopup;
	private final SignaturePopup signaturePopup;

	private FullTextUndoController undoRedoController;
	private Consumer<EditorTab> onCompletionApplied;
	private boolean insertingCompletion = false;

	public LspSessionManager(JFrame owner, DocumentFileService fileService, Supplier<EditorTab> activeTabSupplier,
			BooleanSupplier lspEnabledSupplier, Predicate<EditorTab> lspSupportedPredicate,
			Consumer<EditorTab> syncDocumentCallback) {
		this(owner, fileService, null, activeTabSupplier, lspEnabledSupplier, lspSupportedPredicate,
				syncDocumentCallback);
	}

	public LspSessionManager(JFrame owner, DocumentFileService fileService, EditorStateService stateService,
			Supplier<EditorTab> activeTabSupplier, BooleanSupplier lspEnabledSupplier,
			Predicate<EditorTab> lspSupportedPredicate, Consumer<EditorTab> syncDocumentCallback) {
		this.fileService = fileService;
		this.stateService = stateService;
		this.activeTabSupplier = activeTabSupplier;
		this.lspEnabledSupplier = lspEnabledSupplier;
		this.lspSupportedPredicate = lspSupportedPredicate;
		this.syncDocumentCallback = syncDocumentCallback;
		this.completionPopup = new CompletionPopup(this::insertCompletion);
		this.signaturePopup = new SignaturePopup(owner);
	}

	public void setUndoRedoController(FullTextUndoController undoRedoController) {
		this.undoRedoController = undoRedoController;
	}

	public void setOnCompletionApplied(Consumer<EditorTab> onCompletionApplied) {
		this.onCompletionApplied = onCompletionApplied;
	}

	public boolean isInsertingCompletion() {
		return insertingCompletion;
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
		EditorStateService.ToolBinaries binaries = stateService != null ? stateService.getToolBinaries() : null;
		LspController lspController = new LspController(activeLspFile, workDir, tab.getLanguage(), binaries);
		tab.setLspController(lspController);

		lspController.setDiagnosticsListener(params -> applyDiagnosticsToTab(tab, lspController, params));
		lspController.start(content);
	}

	public void startForTab(EditorTab tab) {
		try {
			attachAndStart(tab, tab.getTextPane().getText());
		} catch (Exception ex) {
			LOGGER.error("Impossible de démarrer le serveur LSP pour {}", tab.getTitle(), ex);
		}
	}

	public void stopForTab(EditorTab tab, boolean clearDiagnostics) {
		if (tab == null) {
			return;
		}
		if (tab.getLspController() != null) {
			tab.getLspController().stop();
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
		if (insertingCompletion || tab == null || !lspEnabledSupplier.getAsBoolean()) {
			return;
		}

		EditorStateService.ToolBinaries binaries = stateService != null ? stateService.getToolBinaries() : null;
		LanguageDefinition.CompletionStrategy strategy = tab.getLanguage().resolveCompletionStrategy(binaries);

		if (strategy instanceof LanguageDefinition.CompletionStrategy.LspServer) {
			if (!lspSupportedPredicate.test(tab) || tab.getLspController() == null) {
				return;
			}
			try {
				SpecialCharsTextPane textPane = tab.getTextPane();
				int caretPos = textPane.getCaretPosition();
				Element root = textPane.getDocument().getDefaultRootElement();
				int line = root.getElementIndex(caretPos);
				int col = caretPos - root.getElement(line).getStartOffset();

				tab.getLspController().requestCompletion(line, col)
						.thenAccept(items -> SwingUtilities.invokeLater(() -> {
							if (!insertingCompletion && activeTabSupplier.get() == tab) {
								showCompletionPopup(tab, textPane, items);
							}
						}));
			} catch (Exception ex) {
				LOGGER.error("Erreur lors du déclenchement de la complétion LSP", ex);
			}
		} else if (strategy instanceof LanguageDefinition.CompletionStrategy.LocalProvider localProvider) {
			try {
				SpecialCharsTextPane textPane = tab.getTextPane();
				String beforeCaret = getCurrentLinePrefix(textPane);
				if (isIncludeLinePrefix(beforeCaret)) {
					completionPopup.setVisible(false);
					return;
				}
				String prefix = PovrayCompletionProvider.extractPrefixBeforeCaret(beforeCaret);
				if (prefix.isBlank()) {
					completionPopup.setVisible(false);
					return;
				}

				Supplier<PovrayCompletionProvider> supplier = localProvider.factory();
				List<CompletionItem> items = supplier.get().suggest(prefix);

				SwingUtilities.invokeLater(() -> {
					if (!insertingCompletion && activeTabSupplier.get() == tab) {
						showCompletionPopup(tab, textPane, items);
					}
				});
			} catch (Exception ex) {
				LOGGER.error("Erreur lors du déclenchement de la complétion locale", ex);
			}
		}
	}

	public void triggerSignatureHelp(EditorTab tab) {
		if (insertingCompletion || tab == null || !lspEnabledSupplier.getAsBoolean() || !lspSupportedPredicate.test(tab)
				|| tab.getLspController() == null) {
			return;
		}
		try {
			SpecialCharsTextPane textPane = tab.getTextPane();
			int caretPos = textPane.getCaretPosition();
			Element root = textPane.getDocument().getDefaultRootElement();
			int line = root.getElementIndex(caretPos);
			int col = caretPos - root.getElement(line).getStartOffset();

			tab.getLspController().requestSignatureHelp(line, col)
					.thenAccept(sigHelp -> SwingUtilities.invokeLater(() -> {
						if (!insertingCompletion && activeTabSupplier.get() == tab) {
							signaturePopup.showSignature(textPane, sigHelp);
						}
					}));
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de la demande de signatureHelp", ex);
		}
	}

	public void handleTextInserted(EditorTab tab, SpecialCharsTextPane textPane) {
		if (insertingCompletion) {
			return;
		}
		SwingUtilities.invokeLater(() -> {
			if (insertingCompletion) {
				return;
			}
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
					String word = getCompletionPrefix(tab, textPane);
					if (word.isEmpty()) {
						completionPopup.setVisible(false);
					} else {
						completionPopup.filter(word);
					}
				}
			} catch (Exception ex) {
				LOGGER.error("Erreur lecture préfixe", ex);
			}
		});
	}

	public void handleTextRemoved(SpecialCharsTextPane textPane) {
		if (insertingCompletion) {
			return;
		}
		SwingUtilities.invokeLater(() -> {
			if (insertingCompletion) {
				return;
			}
			if (completionPopup.isShowing()) {
				EditorTab active = activeTabSupplier.get();
				String word = getCompletionPrefix(active, textPane);
				if (word.isEmpty()) {
					completionPopup.setVisible(false);
				} else {
					completionPopup.filter(word);
				}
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
			List<String> summary = StreamSupport.stream(diags.spliterator(), false).map(d -> String
					.format("[%s L%d] %s", d.getSeverity(), d.getRange().getStart().getLine() + 1, d.getMessage()))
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

	private void showCompletionPopup(EditorTab tab, SpecialCharsTextPane textPane, List<CompletionItem> items) {
		if (items == null || items.isEmpty() || !textPane.isShowing()) {
			return;
		}
		String prefix = getCompletionPrefix(tab, textPane);
		if (prefix.isEmpty()) {
			completionPopup.setVisible(false);
			return;
		}

		completionPopup.setItems(items);
		completionPopup.filter(prefix);

		if (completionPopup.isEmpty()) {
			completionPopup.setVisible(false);
			return;
		}

		try {
			int docLen = textPane.getDocument().getLength();
			int pos = Math.max(0, Math.min(textPane.getCaretPosition(), docLen));
			Rectangle2D rect = textPane.modelToView2D(pos);
			if (rect != null) {
				completionPopup.show(textPane, (int) rect.getX(), (int) (rect.getY() + rect.getHeight()));
			}
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur affichage popup complétion", ex);
		}
	}

	private String getCompletionPrefix(EditorTab tab, SpecialCharsTextPane textPane) {
		if (tab != null && tab.getLanguage()
				.getCompletionStrategy() instanceof LanguageDefinition.CompletionStrategy.LocalProvider) {
			String linePrefix = getCurrentLinePrefix(textPane);
			if (isIncludeLinePrefix(linePrefix)) {
				return "";
			}
			return PovrayCompletionProvider.extractPrefixBeforeCaret(linePrefix);
		}
		return getCurrentWordPrefix(textPane);
	}

	private String getCurrentLinePrefix(SpecialCharsTextPane textPane) {
		try {
			Document doc = textPane.getDocument();
			int caretPos = Math.max(0, Math.min(textPane.getCaretPosition(), doc.getLength()));
			Element root = doc.getDefaultRootElement();
			int line = Math.max(0, Math.min(root.getElementIndex(caretPos), root.getElementCount() - 1));
			int lineStart = root.getElement(line).getStartOffset();
			int safeStart = Math.max(0, Math.min(lineStart, caretPos));
			return doc.getText(safeStart, caretPos - safeStart);
		} catch (BadLocationException ex) {
			return "";
		}
	}

	private String getCurrentWordPrefix(SpecialCharsTextPane textPane) {
		try {
			Document doc = textPane.getDocument();
			int caretPos = Math.max(0, Math.min(textPane.getCaretPosition(), doc.getLength()));
			Element root = doc.getDefaultRootElement();
			int line = Math.max(0, Math.min(root.getElementIndex(caretPos), root.getElementCount() - 1));
			int lineStart = root.getElement(line).getStartOffset();
			int safeStart = Math.max(0, Math.min(lineStart, caretPos));

			String linePrefix = doc.getText(safeStart, caretPos - safeStart);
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
		if (text == null || insertingCompletion) {
			return;
		}
		EditorTab active = activeTabSupplier.get();
		if (active == null) {
			return;
		}

		Runnable applyInsert = () -> {
			if (insertingCompletion) {
				return;
			}
			insertingCompletion = true;
			boolean applied = false;
			try {
				hidePopups();
				SpecialCharsTextPane textPane = active.getTextPane();
				Document doc = textPane.getDocument();
				int docLen = doc.getLength();
				int caretBefore = Math.max(0, Math.min(textPane.getCaretPosition(), docLen));
				String prefix = getCompletionPrefix(active, textPane);
				int wordStart = Math.max(0, Math.min(caretBefore - prefix.length(), docLen));
				int replaceLen = Math.max(0, Math.min(caretBefore - wordStart, docLen - wordStart));

				String deleted = (replaceLen > 0) ? doc.getText(wordStart, replaceLen) : "";

				if (replaceLen > 0) {
					doc.remove(wordStart, replaceLen);
				}
				doc.insertString(wordStart, text, null);

				int newCaretPos = Math.max(0, Math.min(wordStart + text.length(), doc.getLength()));
				textPane.setCaretPosition(newCaretPos);

				if (undoRedoController != null) {
					undoRedoController.recordReplacement(active, wordStart, deleted, text, caretBefore, newCaretPos);
				}

				if (syncDocumentCallback != null) {
					syncDocumentCallback.accept(active);
				}
				applied = true;
			} catch (BadLocationException ex) {
				LOGGER.error("Erreur insertion complétion", ex);
			} finally {
				insertingCompletion = false;
			}
			if (applied && onCompletionApplied != null) {
				onCompletionApplied.accept(active);
			}
		};

		if (SwingUtilities.isEventDispatchThread()) {
			applyInsert.run();
		} else {
			SwingUtilities.invokeLater(applyInsert);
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
			return URI.create(receivedUri).normalize().equals(URI.create(expectedUri).normalize());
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
