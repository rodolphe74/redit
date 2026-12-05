
package rodoco.redit.controller;

import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.DocumentFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.lsp.LspController;
import rodoco.redit.model.EditorTab;
import rodoco.redit.service.CodeFormattingService;
import rodoco.redit.service.CodeLexerIndentationService;
import rodoco.redit.service.DocumentFileService;
import rodoco.redit.service.EditorStateService;
import rodoco.redit.service.EditorStateService.ToolBinaries;
import rodoco.redit.service.JFlexSyntaxHighlightingService;
import rodoco.redit.service.PovrayRenderService;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.syntax.LanguageDefinition.CompletionStrategy;
import rodoco.redit.ui.EditorFrame;
import rodoco.redit.ui.SettingsDialog;
import rodoco.redit.ui.SpecialCharsTextPane;

public class EditorController {

	private static final Logger LOGGER = LoggerFactory.getLogger(EditorController.class);

	private final EditorFrame frame;
	private final DocumentFileService fileService;
	private final CodeLexerIndentationService indentationService;
	private final CodeFormattingService formattingService;
	private final EditorStateService stateService;
	private final JFlexSyntaxHighlightingService syntaxService;
	private final StatusBarUpdater statusBarUpdater;
	private final FullTextUndoController undoRedoController;
	private final LspSessionManager lspManager;
	private final PovrayRenderService povrayRenderService;

	private final List<EditorTab> tabs = new ArrayList<>();
	private int currentTabSize;
	private boolean currentShowSpecialChars;
	private boolean lspEnabled;
	private boolean expandTabs = true;
	private int nextUntitledIndex = 1;

	public EditorController(EditorFrame frame, DocumentFileService fileService,
			CodeLexerIndentationService indentationService, EditorStateService stateService,
			EditorStateService.EditorState initialState) {
		this.frame = frame;
		this.fileService = fileService;
		this.indentationService = indentationService;
		this.formattingService = new CodeFormattingService(indentationService);
		this.stateService = stateService;
		this.syntaxService = new JFlexSyntaxHighlightingService();
		this.currentTabSize = initialState.tabSize();
		this.currentShowSpecialChars = initialState.showSpecialChars();
		this.lspEnabled = initialState.lspEnabled();
		this.povrayRenderService = new PovrayRenderService(stateService);

		this.statusBarUpdater = new StatusBarUpdater(frame);
		this.lspManager = new LspSessionManager(frame, fileService, stateService, this::getActiveTab, () -> lspEnabled,
				this::isLspSupported, this::syncTabDocument);
		this.undoRedoController = new FullTextUndoController(frame, syntaxService, this::getActiveTab,
				this::setTabDirty, this::syncTabDocument, statusBarUpdater::update, lspManager::hidePopups);
		this.lspManager.setUndoRedoController(this.undoRedoController);
		this.lspManager.setOnCompletionApplied(this::onCompletionApplied);

		frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		bindFrameActions();

		frame.setShowSpecialCharsSelected(currentShowSpecialChars);
		frame.setLspEnabledSelected(lspEnabled);
		setExpandTabs(initialState.expandTabs());
		frame.setExpandTabsSelected(expandTabs);
		refreshTabUi(getActiveTab());
	}

	private void onCompletionApplied(EditorTab tab) {
		if (tab == null) {
			return;
		}
		setTabDirty(tab, true);
		scheduleSyntaxHighlight(tab);
		if (getActiveTab() == tab) {
			statusBarUpdater.update(tab);
		}
	}

	private void bindFrameActions() {
		frame.setOnNewTabRequested(() -> openNewTab(null, ""));
		frame.setOnOpenRequested(this::openFileDialog);
		frame.setOnSaveRequested(this::saveActiveTab);
		frame.setOnCloseTabRequested(this::closeTab);
		frame.setOnTabChanged(this::onTabChanged);
		frame.setOnSpecialCharsToggled(this::toggleSpecialCharsForAllTabs);
		frame.setOnLspToggled(this::toggleLspForAllTabs);
		frame.setOnExpandTabsToggled(this::setExpandTabs);
		frame.setOnEncodingSelected(this::handleEncodingSelected);
		frame.setOnLanguageSelected(this::handleLanguageSelected);
		frame.setOnUndoRequested(undoRedoController::undoActiveTab);
		frame.setOnRedoRequested(undoRedoController::redoActiveTab);
		frame.setOnPovrayRenderRequested(this::launchPovrayRender);
		frame.setOnPovraySnippetRequested(this::insertPovraySnippet);
		frame.setOnFormatRequested(this::formatActiveTab);
		frame.setOnSettingsRequested(this::openSettingsDialog);

		frame.addWindowFocusListener(new WindowFocusListener() {
			@Override
			public void windowGainedFocus(WindowEvent e) {
			}

			@Override
			public void windowLostFocus(WindowEvent e) {
				lspManager.hidePopups();
			}
		});

		frame.addWindowListener(new WindowAdapter() {
			@Override
			public void windowClosing(WindowEvent e) {
				lspManager.hidePopups();
				for (EditorTab tab : new ArrayList<>(tabs)) {
					if (tab != null && !confirmSaveIfDirty(tab)) {
						return;
					}
				}
				saveCurrentState();
				for (EditorTab tab : tabs) {
					if (tab != null) {
						lspManager.stopForTab(tab, false);
					}
				}
				frame.dispose();
				System.exit(0);
			}
		});
	}

	private void openSettingsDialog() {
		lspManager.hidePopups();
		SettingsDialog dialog = new SettingsDialog(frame, stateService);
		dialog.setVisible(true);
		if (dialog.isSaved()) {
			applyUpdatedToolBinaries();
		}
	}

	private void applyUpdatedToolBinaries() {
		if (!lspEnabled) {
			return;
		}
		for (EditorTab tab : tabs) {
			if (tab == null) {
				continue;
			}
			if (tab.getLspController() != null) {
				lspManager.stopForTab(tab, true);
			}
			if (usesExternalLsp(tab)) {
				lspManager.startForTab(tab);
			}
		}
	}

	public void openNewTab(File file, String content) {
		openNewTab(file, content, StandardCharsets.UTF_8);
	}

	public void openNewTab(File file, String content, Charset charset) {
		try {
			lspManager.hidePopups();

			String initialContent = (content != null) ? content : "";
			SpecialCharsTextPane textPane = createTextPane(initialContent);

			File virtualFile = fileService.createVirtualFile();
			Integer untitledIdx = (file == null) ? nextUntitledIndex++ : null;

			EditorTab tab = new EditorTab(textPane, file, virtualFile, null, untitledIdx);
			tab.setCharset(charset != null ? charset : StandardCharsets.UTF_8);
			tab.setDirty(false);

			if (usesExternalLsp(tab)) {
				lspManager.attachAndStart(tab, initialContent);
			}
			tabs.add(tab);

			installHistoryDocumentFilter(tab);
			bindTabListeners(tab);
			undoRedoController.clearHistory(tab);

			int idx = frame.addEditorTab(tab.getDisplayTitle(), textPane);
			frame.setSelectedTabIndex(idx);
			refreshTabUi(tab);

			highlightTab(tab);

			if (lspEnabled && !tab.getDiagnostics().isEmpty()) {
				lspManager.refreshMarginDiagnostics(tab);
			}

			SwingUtilities.invokeLater(textPane::requestFocusInWindow);
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de la création de l'onglet pour {}", file, ex);
			showError("Impossible d'ouvrir l'onglet : " + ex.getMessage(), "Erreur");
		}
	}

	private SpecialCharsTextPane createTextPane(String content) {
		SpecialCharsTextPane textPane = new SpecialCharsTextPane();
		textPane.setFont(new Font("Monospaced", Font.PLAIN, 13));
		textPane.setFocusTraversalKeysEnabled(false);
		textPane.setTabSize(currentTabSize);
		textPane.setShowSpecialChars(currentShowSpecialChars);
		textPane.setText(content);
		textPane.setCaretPosition(0);
		return textPane;
	}

	private void installHistoryDocumentFilter(EditorTab tab) {
		SpecialCharsTextPane textPane = tab.getTextPane();
		Document doc = textPane.getDocument();
		if (!(doc instanceof AbstractDocument abstractDoc)) {
			return;
		}

		abstractDoc.setDocumentFilter(new DocumentFilter() {
			@Override
			public void insertString(FilterBypass fb, int offset, String string, AttributeSet attr)
					throws BadLocationException {
				if (string == null || string.isEmpty()) {
					return;
				}
				int caretBefore = textPane.getCaretPosition();
				super.insertString(fb, offset, string, attr);

				if (!isDocumentMutationIgnored(textPane)) {
					int caretAfter = textPane.getCaretPosition();
					undoRedoController.recordInsert(tab, offset, string, caretBefore, caretAfter);
				}
			}

			@Override
			public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
					throws BadLocationException {
				int caretBefore = textPane.getCaretPosition();
				String deleted = (length > 0) ? fb.getDocument().getText(offset, length) : "";
				String inserted = (text != null) ? text : "";

				super.replace(fb, offset, length, text, attrs);

				if (!isDocumentMutationIgnored(textPane)) {
					int caretAfter = textPane.getCaretPosition();
					undoRedoController.recordReplacement(tab, offset, deleted, inserted, caretBefore, caretAfter);
				}
			}

			@Override
			public void remove(FilterBypass fb, int offset, int length) throws BadLocationException {
				if (length <= 0) {
					return;
				}
				int caretBefore = textPane.getCaretPosition();
				String deleted = fb.getDocument().getText(offset, length);

				super.remove(fb, offset, length);

				if (!isDocumentMutationIgnored(textPane) && !deleted.isEmpty()) {
					int caretAfter = textPane.getCaretPosition();
					undoRedoController.recordRemove(tab, offset, deleted, caretBefore, caretAfter);
				}
			}
		});
	}

	private boolean isDocumentMutationIgnored(SpecialCharsTextPane textPane) {
		return undoRedoController.isApplyingUndoRedo() || undoRedoController.isBulkEditing()
				|| syntaxService.isApplyingStyles() || indentationService.isModifyingIndentation()
				|| textPane.isUpdatingTabSize() || lspManager.isInsertingCompletion();
	}

	private void handleEncodingSelected(Charset newCharset) {
		EditorTab active = getActiveTab();
		if (active == null || newCharset == null || newCharset.equals(active.getCharset())) {
			return;
		}

		if (active.getFile() != null && active.getFile().isFile() && !active.isDirty()) {
			try {
				byte[] bytes = Files.readAllBytes(active.getFile().toPath());
				String reloaded = new String(bytes, newCharset);
				active.setCharset(newCharset);
				active.getTextPane().setText(reloaded);
				active.getTextPane().setCaretPosition(0);
				undoRedoController.clearHistory(active);
				setTabDirty(active, false);
				highlightTab(active);
				syncTabDocument(active);
				refreshTabUi(active);
				return;
			} catch (Exception ex) {
				LOGGER.error("Erreur lors de la relecture de {} en {}", active.getFile(), newCharset, ex);
				showError("Impossible de relire le fichier avec " + newCharset.name() + " : " + ex.getMessage(),
						"Erreur d'encodage");
			}
		}

		active.setCharset(newCharset);
		setTabDirty(active, true);
		statusBarUpdater.update(active);
	}

	private void handleLanguageSelected(LanguageDefinition newLanguage) {
		EditorTab active = getActiveTab();
		if (active == null || newLanguage == null || newLanguage == active.getLanguage()) {
			return;
		}

		active.setLanguage(newLanguage);
		highlightTab(active);

		if (usesExternalLsp(active)) {
			LspController existing = active.getLspController();
			if (existing == null) {
				lspManager.startForTab(active);
			} else {
				String currentCmd = getLspCommand(existing.getLanguage());
				String nextCmd = getLspCommand(newLanguage);
				if (currentCmd != null && !currentCmd.equals(nextCmd)) {
					lspManager.hidePopups();
					lspManager.stopForTab(active, true);
					lspManager.startForTab(active);
				} else {
					syncTabDocument(active);
				}
			}
		} else if (active.getLspController() != null) {
			lspManager.hidePopups();
			lspManager.stopForTab(active, true);
		}

		SwingUtilities.invokeLater(() -> refreshTabUi(getActiveTab()));
	}

	private String getLspCommand(LanguageDefinition lang) {
		if (lang == null) {
			return null;
		}
		ToolBinaries binaries = stateService.getToolBinaries();
		CompletionStrategy strategy = lang.resolveCompletionStrategy(binaries);
		if (strategy instanceof CompletionStrategy.LspServer lsp) {
			return lsp.command();
		}
		return lang.resolveLspCommand(binaries);
	}

	public void formatActiveTab() {
		EditorTab active = getActiveTab();
		if (active == null) {
			return;
		}
		SpecialCharsTextPane textPane = active.getTextPane();
		Document doc = textPane.getDocument();
		if (doc == null) {
			return;
		}

		String currentText = textPane.getText();
		String formatted = formattingService.format(currentText, active.getLanguage());
		if (formatted == null || formatted.equals(currentText)) {
			return;
		}

		int caretBefore = textPane.getCaretPosition();
		try {
			undoRedoController.runCompoundEdit(active, caretBefore, () -> {
				doc.remove(0, doc.getLength());
				doc.insertString(0, formatted, null);
				textPane.setCaretPosition(Math.min(caretBefore, doc.getLength()));
			});
			finalizeDocumentEdit(active, textPane);
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors du formatage du document", ex);
			showError("Impossible de formater le document : " + ex.getMessage(), "Formatage");
		}
	}

	private void insertPovraySnippet(String template) {
		EditorTab active = getActiveTab();
		if (active == null || active.getLanguage() != LanguageDefinition.POVRAY || template == null) {
			return;
		}

		SpecialCharsTextPane textPane = active.getTextPane();
		Document doc = textPane.getDocument();
		int start = Math.min(textPane.getSelectionStart(), textPane.getSelectionEnd());
		int end = Math.max(textPane.getSelectionStart(), textPane.getSelectionEnd());
		int caretBefore = textPane.getCaretPosition();

		try {
			undoRedoController.runCompoundEdit(active, caretBefore, () -> {
				if (end > start) {
					doc.remove(start, end - start);
				}
				doc.insertString(start, template, null);
				textPane.setCaretPosition(start + template.length());
			});
			finalizeDocumentEdit(active, textPane);
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur insertion snippet POV-Ray", ex);
			showError("Impossible d'insérer le snippet : " + ex.getMessage(), "Erreur");
		}
	}

	private void finalizeDocumentEdit(EditorTab tab, SpecialCharsTextPane textPane) {
		setTabDirty(tab, true);
		scheduleSyntaxHighlight(tab);
		syncTabDocument(tab);
		if (getActiveTab() == tab) {
			statusBarUpdater.update(tab);
		}
		textPane.requestFocusInWindow();
	}

	private boolean runCompoundIndentation(EditorTab tab, SpecialCharsTextPane textPane, BooleanSupplier action) {
		if (tab == null || action == null) {
			return false;
		}
		AtomicBoolean result = new AtomicBoolean(false);
		try {
			undoRedoController.runCompoundEdit(tab, textPane.getCaretPosition(),
					() -> result.set(action.getAsBoolean()));
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors de l'indentation", ex);
		}
		return result.get();
	}

	private void launchPovrayRender() {
		EditorTab active = getActiveTab();
		if (active == null || active.getLanguage() != LanguageDefinition.POVRAY) {
			return;
		}

		if (active.getFile() != null && active.isDirty()) {
			if (!saveTab(active)) {
				return;
			}
		}

		File targetFile = active.getFile();
		try {
			if (targetFile == null) {
				targetFile = active.getVirtualFile();
				if (targetFile == null) {
					targetFile = fileService.createVirtualFile();
				}
				Files.writeString(targetFile.toPath(), active.getTextPane().getText(), active.getCharset());
			}
		} catch (Exception ex) {
			LOGGER.error("Erreur préparation fichier POV-Ray pour le rendu", ex);
			showError("Impossible de préparer le fichier pour le rendu : " + ex.getMessage(), "Rendu POV-Ray");
			return;
		}

		File sceneFile = targetFile;
		File workDirFile = (sceneFile.getParentFile() != null && sceneFile.getParentFile().isDirectory())
				? sceneFile.getParentFile()
				: fileService.resolveWorkDir(active.getFile());

		Path workDirPath = (workDirFile != null) ? workDirFile.toPath() : null;

		povrayRenderService
				.renderAsync(sceneFile.toPath(), workDirPath, active.getCharset(),
						line -> LOGGER.info("[POVRAY] {}", line))
				.whenComplete((result, throwable) -> SwingUtilities.invokeLater(() -> {
					if (throwable != null) {
						Throwable cause = (throwable.getCause() != null) ? throwable.getCause() : throwable;
						LOGGER.error("Erreur lors du lancement du rendu POV-Ray", cause);
						showError("Échec du lancement de POV-Ray : " + cause.getMessage(), "Rendu POV-Ray");
						return;
					}

					if (result.isSuccess()) {
						if (result.outputImage() != null && Files.isRegularFile(result.outputImage())) {
							Path outputPath = result.outputImage();
							String tabTitle = outputPath.getFileName().toString();
							tabs.add(null);
							int imgIdx = frame.addImageTab(tabTitle, outputPath);
							frame.setSelectedTabIndex(imgIdx);
							frame.setTitle("Redit — " + tabTitle);
						} else {
							JOptionPane.showMessageDialog(frame, "Rendu terminé pour " + sceneFile.getName(),
									"Rendu POV-Ray", JOptionPane.INFORMATION_MESSAGE);
						}
					} else {
						showError("POV-Ray s'est terminé avec le code " + result.exitCode(), "Rendu POV-Ray");
					}
				}));
	}

	private void closeTab(int index) {
		if (index < 0 || index >= tabs.size()) {
			return;
		}
		EditorTab candidate = tabs.get(index);
		if (candidate == null) {
			lspManager.hidePopups();
			tabs.remove(index);
			frame.removeEditorTab(index);
			if (tabs.isEmpty()) {
				openNewTab(null, "");
			} else {
				onTabChanged(frame.getSelectedTabIndex());
			}
			return;
		}

		if (!confirmSaveIfDirty(candidate)) {
			return;
		}
		lspManager.hidePopups();
		EditorTab removed = tabs.remove(index);
		lspManager.stopForTab(removed, false);
		frame.removeEditorTab(index);

		if (tabs.isEmpty()) {
			openNewTab(null, "");
		} else {
			onTabChanged(frame.getSelectedTabIndex());
		}
	}

	private void onTabChanged(int index) {
		lspManager.hidePopups();
		if (index >= 0 && index < tabs.size()) {
			EditorTab active = tabs.get(index);
			refreshTabUi(active);
			if (active != null) {
				lspManager.refreshMarginDiagnostics(active);
				SwingUtilities.invokeLater(() -> active.getTextPane().requestFocusInWindow());
			}
		} else {
			refreshTabUi(null);
		}
	}

	private void openFileDialog() {
		EditorTab active = getActiveTab();
		File startDir = (active != null && active.getFile() != null) ? active.getFile().getParentFile()
				: new File(System.getProperty("user.dir"));

		JFileChooser chooser = new JFileChooser(startDir);
		if (chooser.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) {
			return;
		}

		File chosen = chooser.getSelectedFile();
		for (int i = 0; i < tabs.size(); i++) {
			EditorTab existingTab = tabs.get(i);
			if (existingTab == null) {
				continue;
			}
			File existing = existingTab.getFile();
			if (existing != null && existing.getAbsoluteFile().equals(chosen.getAbsoluteFile())) {
				frame.setSelectedTabIndex(i);
				return;
			}
		}

		try {
			DocumentFileService.LoadedContent loaded = fileService.readContentWithCharset(chosen);
			openNewTab(chosen, loaded.content(), loaded.charset());
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de l'ouverture de {}", chosen, ex);
			showError("Impossible d'ouvrir le fichier : " + ex.getMessage(), "Erreur");
		}
	}

	private void saveActiveTab() {
		EditorTab active = getActiveTab();
		if (active != null) {
			saveTab(active);
		}
	}

	private boolean saveTab(EditorTab tab) {
		if (tab == null) {
			return false;
		}
		File target = tab.getFile();
		boolean isFirstSave = (target == null);

		if (isFirstSave) {
			JFileChooser chooser = new JFileChooser(new File(System.getProperty("user.dir")));
			if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION) {
				return false;
			}
			target = chooser.getSelectedFile();
		}

		try {
			LOGGER.debug("Charset onglet à la sauvegarde : {}", tab.getCharset());

			String content = tab.getTextPane().getText();
			Files.writeString(target.toPath(), content, tab.getCharset());
			tab.setFile(target);
			setTabDirty(tab, false);
			refreshTabTitle(tab);

			if (getActiveTab() == tab) {
				updateWindowTitle(tab);
				updateLspToggleAvailability(tab);
				statusBarUpdater.update(tab);
			}
			highlightTab(tab);

			if (usesExternalLsp(tab)) {
				if (tab.getLspController() == null) {
					lspManager.startForTab(tab);
				} else if (isFirstSave) {
					tab.getLspController().switchDocument(target, content);
				}
			} else if (tab.getLspController() != null) {
				lspManager.hidePopups();
				lspManager.stopForTab(tab, true);
			}
			return true;
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de la sauvegarde de {}", target, ex);
			showError("Impossible de sauvegarder le fichier : " + ex.getMessage(), "Erreur");
			return false;
		}
	}

	private boolean confirmSaveIfDirty(EditorTab tab) {
		if (tab == null || !tab.isDirty()) {
			return true;
		}
		int choice = JOptionPane.showConfirmDialog(frame,
				"Le document \"" + tab.getTitle() + "\" a été modifié. Voulez-vous l'enregistrer ?",
				"Enregistrer les modifications", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);

		if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) {
			return false;
		}
		if (choice == JOptionPane.YES_OPTION) {
			return saveTab(tab);
		}
		return true;
	}

	private void toggleSpecialCharsForAllTabs(boolean selected) {
		this.currentShowSpecialChars = selected;
		for (EditorTab tab : tabs) {
			if (tab != null) {
				tab.getTextPane().setShowSpecialChars(selected);
			}
		}
	}

	private void setExpandTabs(boolean expand) {
		this.expandTabs = expand;
		indentationService.setExpandTabs(expand);
		formattingService.setExpandTabs(expand);
	}

	private void toggleLspForAllTabs(boolean enabled) {
		this.lspEnabled = enabled;
		if (!enabled) {
			lspManager.hidePopups();
			for (EditorTab tab : tabs) {
				if (tab != null) {
					lspManager.stopForTab(tab, true);
				}
			}
		} else {
			for (EditorTab tab : tabs) {
				if (tab != null && usesExternalLsp(tab) && tab.getLspController() == null) {
					lspManager.startForTab(tab);
				}
			}
		}
	}

	private void syncTabDocument(EditorTab tab) {
		if (tab != null && usesExternalLsp(tab) && tab.getLspController() != null) {
			tab.getLspController().updateDocument(tab.getTextPane().getText());
		}
	}

	private void bindTabListeners(EditorTab tab) {
		SpecialCharsTextPane textPane = tab.getTextPane();
		var completionPopup = lspManager.getCompletionPopup();
		var signaturePopup = lspManager.getSignaturePopup();

		textPane.addCaretListener(e -> {
			if (getActiveTab() == tab) {
				statusBarUpdater.update(tab);
			}
		});

		textPane.getDocument().addDocumentListener(new DocumentListener() {
			@Override
			public void insertUpdate(DocumentEvent e) {
				onDocumentModified(tab, textPane, true);
			}

			@Override
			public void removeUpdate(DocumentEvent e) {
				onDocumentModified(tab, textPane, false);
			}

			@Override
			public void changedUpdate(DocumentEvent e) {
			}
		});

		bindKeyAction(textPane, "control SPACE", "lsp-complete", () -> lspManager.triggerCompletion(tab));

		bindKeyAction(textPane, EditorFrame.menuShortcut(KeyEvent.VK_Z), "redit-undo",
				undoRedoController::undoActiveTab);
		bindKeyAction(textPane, EditorFrame.menuShortcut(KeyEvent.VK_Y), "redit-redo",
				undoRedoController::redoActiveTab);

		textPane.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("TAB"), "indent-right");
		textPane.getActionMap().put("indent-right", new AbstractAction() {
			@Override
			public void actionPerformed(ActionEvent e) {
				if (completionPopup.isShowing()) {
					completionPopup.confirmSelection();
				} else {
					triggerIndentation(tab, true);
				}
			}
		});

		bindKeyAction(textPane, "shift TAB", "indent-left", () -> triggerIndentation(tab, false));

		textPane.addKeyListener(new KeyAdapter() {
			@Override
			public void keyPressed(KeyEvent e) {
				if (completionPopup.handleKeyPressed(e)) {
					e.consume();
					return;
				}
				if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
					signaturePopup.hidePopup();
					return;
				}
				if (e.getKeyCode() == KeyEvent.VK_ENTER && !e.isShiftDown() && !e.isControlDown() && !e.isAltDown()) {
					if (runCompoundIndentation(tab, textPane, () -> indentationService.handleEnter(textPane,
							tab.getLanguageId(),
							(edits, caretBefore, caretAfter) -> undoRedoController.recordBatch(tab, edits.stream()
									.map(edit -> new FullTextUndoController.TextEdit(edit.offset(), edit.deleted(),
											edit.inserted(), edit.caretBefore(), edit.caretAfter()))
									.toList(), caretBefore, caretAfter),
							() -> syncTabDocument(tab)))) {
						e.consume();
					}
				}
			}

			@Override
			public void keyTyped(KeyEvent e) {
				char ch = e.getKeyChar();
				if (ch == '}' || ch == ']' || ch == '/' || ch == ')') {
					if (runCompoundIndentation(tab, textPane, () -> indentationService.handleClosingToken(textPane,
							tab.getLanguageId(), ch,
							(edits, caretBefore, caretAfter) -> undoRedoController.recordBatch(tab, edits.stream()
									.map(edit -> new FullTextUndoController.TextEdit(edit.offset(), edit.deleted(),
											edit.inserted(), edit.caretBefore(), edit.caretAfter()))
									.toList(), caretBefore, caretAfter),
							() -> syncTabDocument(tab)))) {
						e.consume();
					}
				}
			}
		});

		textPane.addFocusListener(new FocusAdapter() {
			@Override
			public void focusLost(FocusEvent e) {
				lspManager.hidePopups();
			}
		});
	}

	private void bindKeyAction(JComponent target, String keyStroke, String actionName, Runnable action) {
		target.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(keyStroke), actionName);
		target.getActionMap().put(actionName, new AbstractAction() {
			@Override
			public void actionPerformed(ActionEvent e) {
				action.run();
			}
		});
	}

	private void bindKeyAction(JComponent target, KeyStroke keyStroke, String actionName, Runnable action) {
		target.getInputMap(JComponent.WHEN_FOCUSED).put(keyStroke, actionName);
		target.getActionMap().put(actionName, new AbstractAction() {
			@Override
			public void actionPerformed(ActionEvent e) {
				action.run();
			}
		});
	}

	private void onDocumentModified(EditorTab tab, SpecialCharsTextPane textPane, boolean inserted) {
		if (isDocumentMutationIgnored(textPane)) {
			return;
		}
		setTabDirty(tab, true);
		scheduleSyntaxHighlight(tab);
		syncTabDocument(tab);
		if (getActiveTab() == tab) {
			statusBarUpdater.update(tab);
			if (inserted) {
				lspManager.handleTextInserted(tab, textPane);
			} else {
				lspManager.handleTextRemoved(textPane);
			}
		}
	}

	private void scheduleSyntaxHighlight(EditorTab tab) {
		Timer existing = (Timer) tab.getTextPane().getClientProperty("syntaxTimer");
		if (existing != null) {
			existing.restart();
			return;
		}
		Timer timer = new Timer(50,
				e -> syntaxService.highlight(tab.getTextPane().getStyledDocument(), tab.getLanguage()));
		timer.setRepeats(false);
		tab.getTextPane().putClientProperty("syntaxTimer", timer);
		timer.start();
	}

	private void triggerIndentation(EditorTab tab, boolean indentRight) {
		SpecialCharsTextPane textPane = tab.getTextPane();
		if (indentRight && !expandTabs && textPane.getSelectionStart() == textPane.getSelectionEnd()) {
			try {
				textPane.getDocument().insertString(textPane.getCaretPosition(), "\t", null);
				syncTabDocument(tab);
			} catch (BadLocationException ex) {
				LOGGER.error("Erreur insertion tabulation", ex);
			}
			return;
		}
		runCompoundIndentation(tab, textPane, () -> {
			indentationService.indentSelectionOrLine(textPane, indentRight,
					(edits, caretBefore, caretAfter) -> undoRedoController.recordBatch(tab,
							edits.stream()
									.map(e -> new FullTextUndoController.TextEdit(e.offset(), e.deleted(), e.inserted(),
											e.caretBefore(), e.caretAfter()))
									.toList(),
							caretBefore, caretAfter),
					() -> syncTabDocument(tab));
			return true;
		});
	}

	private void highlightTab(EditorTab tab) {
		syntaxService.highlight(tab.getTextPane().getStyledDocument(), tab.getLanguage());
	}

	private void refreshTabUi(EditorTab tab) {
		if (tab == null) {
			updateLspToggleAvailability(null);
			frame.setPovrayMenuEnabled(false);
			frame.setFormatEnabled(false);
			undoRedoController.updateState(null);
			statusBarUpdater.update(null);
			return;
		}
		updateWindowTitle(tab);
		updateLspToggleAvailability(tab);
		frame.setPovrayMenuEnabled(tab.getLanguage() == LanguageDefinition.POVRAY);
		frame.setFormatEnabled(tab.getLanguage() != LanguageDefinition.PLAINTEXT);
		undoRedoController.updateState(tab);
		statusBarUpdater.update(tab);
	}

	private void refreshTabTitle(EditorTab tab) {
		int idx = tabs.indexOf(tab);
		if (idx >= 0) {
			frame.updateTabTitle(idx, tab.getDisplayTitle());
		}
	}

	private void showError(String message, String title) {
		JOptionPane.showMessageDialog(frame, message, title, JOptionPane.ERROR_MESSAGE);
	}

	private EditorTab getActiveTab() {
		int idx = frame.getSelectedTabIndex();
		return (idx >= 0 && idx < tabs.size()) ? tabs.get(idx) : null;
	}

	private void updateWindowTitle(EditorTab tab) {
		frame.setTitle("Redit — " + tab.getDisplayTitle());
	}

	private void saveCurrentState() {
		Integer x = frame.isShowing() ? frame.getX() : null;
		Integer y = frame.isShowing() ? frame.getY() : null;
		stateService.save(new EditorStateService.EditorState(frame.getWidth(), frame.getHeight(), x, y, currentTabSize,
				currentShowSpecialChars, lspEnabled, expandTabs));
	}

	private boolean isLspSupported(EditorTab tab) {
		return tab != null && tab.getLanguage().isLspSupported();
	}

	private boolean usesExternalLsp(EditorTab tab) {
		if (!lspEnabled || !isLspSupported(tab)) {
			return false;
		}
		CompletionStrategy strategy = tab.getLanguage().resolveCompletionStrategy(stateService.getToolBinaries());
		return strategy instanceof CompletionStrategy.LspServer;
	}

	private void updateLspToggleAvailability(EditorTab activeTab) {
		frame.setLspToggleEnabled(isLspSupported(activeTab));
	}

	private void setTabDirty(EditorTab tab, boolean dirty) {
		if (tab == null || tab.isDirty() == dirty) {
			return;
		}
		tab.setDirty(dirty);
		refreshTabTitle(tab);
		if (getActiveTab() == tab) {
			updateWindowTitle(tab);
		}
	}
}
