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
import java.util.ArrayList;
import java.util.List;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.model.EditorTab;
import rodoco.redit.service.CodeIndentationService;
import rodoco.redit.service.DocumentFileService;
import rodoco.redit.service.EditorStateService;
import rodoco.redit.service.JFlexSyntaxHighlightingService;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.ui.EditorFrame;
import rodoco.redit.ui.SpecialCharsTextPane;

public class EditorController {

	private static final Logger LOGGER = LoggerFactory.getLogger(EditorController.class);

	private final EditorFrame frame;
	private final DocumentFileService fileService;
	private final CodeIndentationService indentationService;
	private final EditorStateService stateService;
	private final JFlexSyntaxHighlightingService syntaxService;
	private final StatusBarUpdater statusBarUpdater;
	private final UndoRedoController undoRedoController;
	private final LspSessionManager lspManager;

	private final List<EditorTab> tabs = new ArrayList<>();
	private int currentTabSize;
	private boolean currentShowSpecialChars;
	private boolean lspEnabled;
	private boolean expandTabs = true;
	private int nextUntitledIndex = 1;

	public EditorController(EditorFrame frame, DocumentFileService fileService,
			CodeIndentationService indentationService, EditorStateService stateService,
			EditorStateService.EditorState initialState) {
		this.frame = frame;
		this.fileService = fileService;
		this.indentationService = indentationService;
		this.stateService = stateService;
		this.syntaxService = new JFlexSyntaxHighlightingService();
		this.currentTabSize = initialState.tabSize();
		this.currentShowSpecialChars = initialState.showSpecialChars();
		this.lspEnabled = initialState.lspEnabled();

		this.statusBarUpdater = new StatusBarUpdater(frame);
		this.lspManager = new LspSessionManager(frame, fileService, this::getActiveTab, () -> lspEnabled,
				this::isLspSupported, this::syncTabDocument);
		this.undoRedoController = new UndoRedoController(frame, syntaxService, indentationService, this::getActiveTab,
				this::setTabDirty, this::syncTabDocument, statusBarUpdater::update, lspManager::hidePopups);

		frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
		bindFrameActions();

		frame.setShowSpecialCharsSelected(currentShowSpecialChars);
		frame.setLspEnabledSelected(lspEnabled);
		setExpandTabs(initialState.expandTabs());
		frame.setExpandTabsSelected(expandTabs);
		updateLspToggleAvailability(getActiveTab());
		undoRedoController.updateState(getActiveTab());
		statusBarUpdater.update(getActiveTab());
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
					if (!confirmSaveIfDirty(tab)) {
						return;
					}
				}
				saveCurrentState();
				for (EditorTab tab : tabs) {
					lspManager.stopForTab(tab, false);
				}
				frame.dispose();
				System.exit(0);
			}
		});
	}

	public void openNewTab(File file, String content) {
		openNewTab(file, content, StandardCharsets.UTF_8);
	}

	public void openNewTab(File file, String content, Charset charset) {
		try {
			lspManager.hidePopups();

			SpecialCharsTextPane textPane = new SpecialCharsTextPane();
			textPane.setFont(new Font("Monospaced", Font.PLAIN, 13));
			textPane.setFocusTraversalKeysEnabled(false);
			textPane.setTabSize(currentTabSize);
			textPane.setShowSpecialChars(currentShowSpecialChars);
			textPane.setText(content != null ? content : "");
			textPane.setCaretPosition(0);

			File virtualFile = fileService.createVirtualFile();
			Integer untitledIdx = (file == null) ? nextUntitledIndex++ : null;

			EditorTab tab = new EditorTab(textPane, file, virtualFile, null, untitledIdx);
			tab.setCharset(charset != null ? charset : StandardCharsets.UTF_8);
			tab.setDirty(false);

			if (lspEnabled && isLspSupported(tab)) {
				lspManager.attachAndStart(tab, content != null ? content : "");
			}

			tabs.add(tab);

			bindTabListeners(tab);
			undoRedoController.attachListener(tab);

			int idx = frame.addEditorTab(tab.getDisplayTitle(), textPane);
			frame.setSelectedTabIndex(idx);
			updateWindowTitle(tab);
			updateLspToggleAvailability(tab);
			undoRedoController.updateState(tab);
			statusBarUpdater.update(tab);

			syntaxService.highlight(textPane.getStyledDocument(), tab.getLanguage());

			if (lspEnabled && !tab.getDiagnostics()
				.isEmpty()) {
				lspManager.refreshMarginDiagnostics(tab);
			}

			SwingUtilities.invokeLater(textPane::requestFocusInWindow);
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de la création de l'onglet pour {}", file, ex);
			JOptionPane.showMessageDialog(frame, "Impossible d'ouvrir l'onglet : " + ex.getMessage(), "Erreur",
					JOptionPane.ERROR_MESSAGE);
		}
	}

	private void handleEncodingSelected(Charset newCharset) {
		EditorTab active = getActiveTab();
		if (active == null || newCharset == null || newCharset.equals(active.getCharset())) {
			return;
		}

		if (active.getFile() != null && active.getFile()
			.isFile() && !active.isDirty()) {
			try {
				byte[] bytes = Files.readAllBytes(active.getFile()
					.toPath());
				String reloaded = new String(bytes, newCharset);
				active.setCharset(newCharset);
				active.getTextPane()
					.setText(reloaded);
				active.getTextPane()
					.setCaretPosition(0);
				active.getUndoManager()
					.discardAllEdits();
				setTabDirty(active, false);
				syntaxService.highlight(active.getTextPane()
					.getStyledDocument(), active.getLanguage());
				syncTabDocument(active);
				undoRedoController.updateState(active);
				statusBarUpdater.update(active);
				return;
			} catch (Exception ex) {
				LOGGER.error("Erreur lors de la relecture de {} en {}", active.getFile(), newCharset, ex);
				JOptionPane.showMessageDialog(frame,
						"Impossible de relire le fichier avec " + newCharset.name() + " : " + ex.getMessage(),
						"Erreur d'encodage", JOptionPane.ERROR_MESSAGE);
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
		syntaxService.highlight(active.getTextPane()
			.getStyledDocument(), active.getLanguage());
		updateLspToggleAvailability(active);
		statusBarUpdater.update(active);

		if (isLspSupported(active)) {
			if (lspEnabled && active.getLspController() == null) {
				lspManager.startForTab(active);
			} else {
				syncTabDocument(active);
			}
		} else if (active.getLspController() != null) {
			lspManager.hidePopups();
			lspManager.stopForTab(active, true);
		}
	}

	private void closeTab(int index) {
		if (index < 0 || index >= tabs.size()) {
			return;
		}
		EditorTab candidate = tabs.get(index);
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
			EditorTab active = getActiveTab();
			if (active != null) {
				updateWindowTitle(active);
				updateLspToggleAvailability(active);
				undoRedoController.updateState(active);
				statusBarUpdater.update(active);
				active.getTextPane()
					.requestFocusInWindow();
			}
		}
	}

	private void onTabChanged(int index) {
		lspManager.hidePopups();
		if (index >= 0 && index < tabs.size()) {
			EditorTab active = tabs.get(index);
			updateWindowTitle(active);
			updateLspToggleAvailability(active);
			undoRedoController.updateState(active);
			statusBarUpdater.update(active);
			lspManager.refreshMarginDiagnostics(active);
			SwingUtilities.invokeLater(() -> active.getTextPane()
				.requestFocusInWindow());
		} else {
			undoRedoController.updateState(null);
		}
	}

	private void openFileDialog() {
		EditorTab active = getActiveTab();
		File startDir = (active != null && active.getFile() != null) ? active.getFile()
			.getParentFile() : new File(System.getProperty("user.dir"));

		JFileChooser chooser = new JFileChooser(startDir);
		if (chooser.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) {
			return;
		}

		File chosen = chooser.getSelectedFile();
		for (int i = 0; i < tabs.size(); i++) {
			File existing = tabs.get(i)
				.getFile();
			if (existing != null && existing.getAbsoluteFile()
				.equals(chosen.getAbsoluteFile())) {
				frame.setSelectedTabIndex(i);
				return;
			}
		}

		try {
			DocumentFileService.LoadedContent loaded = fileService.readContentWithCharset(chosen);
			openNewTab(chosen, loaded.content(), loaded.charset());
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de l'ouverture de {}", chosen, ex);
			JOptionPane.showMessageDialog(frame, "Impossible d'ouvrir le fichier : " + ex.getMessage(), "Erreur",
					JOptionPane.ERROR_MESSAGE);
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

			String content = tab.getTextPane()
				.getText();
			Files.writeString(target.toPath(), content, tab.getCharset());
			tab.setFile(target);
			setTabDirty(tab, false);

			int idx = tabs.indexOf(tab);
			if (idx >= 0) {
				frame.updateTabTitle(idx, tab.getDisplayTitle());
			}
			if (getActiveTab() == tab) {
				updateWindowTitle(tab);
				updateLspToggleAvailability(tab);
				statusBarUpdater.update(tab);
			}
			syntaxService.highlight(tab.getTextPane()
				.getStyledDocument(), tab.getLanguage());

			if (isLspSupported(tab)) {
				if (lspEnabled && tab.getLspController() == null) {
					lspManager.startForTab(tab);
				} else if (isFirstSave && tab.getLspController() != null) {
					tab.getLspController()
						.switchDocument(target, content);
				}
			} else if (tab.getLspController() != null) {
				lspManager.hidePopups();
				lspManager.stopForTab(tab, true);
			}
			return true;
		} catch (Exception ex) {
			LOGGER.error("Erreur lors de la sauvegarde de {}", target, ex);
			JOptionPane.showMessageDialog(frame, "Impossible de sauvegarder le fichier : " + ex.getMessage(), "Erreur",
					JOptionPane.ERROR_MESSAGE);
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
			tab.getTextPane()
				.setShowSpecialChars(selected);
		}
	}

	private void setExpandTabs(boolean expand) {
		this.expandTabs = expand;
		indentationService.setExpandTabs(expand);
	}

	private void toggleLspForAllTabs(boolean enabled) {
		this.lspEnabled = enabled;
		if (!enabled) {
			lspManager.hidePopups();
			for (EditorTab tab : tabs) {
				lspManager.stopForTab(tab, true);
			}
		} else {
			for (EditorTab tab : tabs) {
				if (isLspSupported(tab) && tab.getLspController() == null) {
					lspManager.startForTab(tab);
				}
			}
		}
	}

	private void syncTabDocument(EditorTab tab) {
		if (lspEnabled && isLspSupported(tab) && tab.getLspController() != null) {
			tab.getLspController()
				.updateDocument(tab.getTextPane()
					.getText());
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

		textPane.getDocument()
			.addDocumentListener(new DocumentListener() {
				@Override
				public void insertUpdate(DocumentEvent e) {
					if (undoRedoController.isApplyingUndoRedo() || syntaxService.isApplyingStyles()
							|| indentationService.isModifyingIndentation()) {
						return;
					}
					setTabDirty(tab, true);
					undoRedoController.scheduleSyntaxHighlight(tab);
					syncTabDocument(tab);
					if (getActiveTab() != tab) {
						return;
					}
					statusBarUpdater.update(tab);
					lspManager.handleTextInserted(tab, textPane);
				}

				@Override
				public void removeUpdate(DocumentEvent e) {
					if (undoRedoController.isApplyingUndoRedo() || syntaxService.isApplyingStyles()
							|| indentationService.isModifyingIndentation()) {
						return;
					}
					setTabDirty(tab, true);
					undoRedoController.scheduleSyntaxHighlight(tab);
					syncTabDocument(tab);
					if (getActiveTab() == tab) {
						statusBarUpdater.update(tab);
						lspManager.handleTextRemoved(textPane);
					}
				}

				@Override
				public void changedUpdate(DocumentEvent e) {
				}
			});

		textPane.getInputMap(JComponent.WHEN_FOCUSED)
			.put(KeyStroke.getKeyStroke("control Z"), "redit-undo");
		textPane.getActionMap()
			.put("redit-undo", new AbstractAction() {
				@Override
				public void actionPerformed(ActionEvent e) {
					undoRedoController.undoActiveTab();
				}
			});

		textPane.getInputMap(JComponent.WHEN_FOCUSED)
			.put(KeyStroke.getKeyStroke("control Y"), "redit-redo");
		textPane.getActionMap()
			.put("redit-redo", new AbstractAction() {
				@Override
				public void actionPerformed(ActionEvent e) {
					undoRedoController.redoActiveTab();
				}
			});

		textPane.getInputMap(JComponent.WHEN_FOCUSED)
			.put(KeyStroke.getKeyStroke("TAB"), "indent-right");
		textPane.getActionMap()
			.put("indent-right", new AbstractAction() {
				@Override
				public void actionPerformed(ActionEvent e) {
					if (completionPopup.isShowing()) {
						completionPopup.confirmSelection();
					} else if (!expandTabs && textPane.getSelectionStart() == textPane.getSelectionEnd()) {
						insertTabCharacter(tab);
					} else {
						indentationService.indentSelectionOrLine(textPane, true, () -> syncTabDocument(tab));
					}
				}
			});

		textPane.getInputMap(JComponent.WHEN_FOCUSED)
			.put(KeyStroke.getKeyStroke("shift TAB"), "indent-left");
		textPane.getActionMap()
			.put("indent-left", new AbstractAction() {
				@Override
				public void actionPerformed(ActionEvent e) {
					indentationService.indentSelectionOrLine(textPane, false, () -> syncTabDocument(tab));
				}
			});

		textPane.getInputMap(JComponent.WHEN_FOCUSED)
			.put(KeyStroke.getKeyStroke("control SPACE"), "lsp-complete");
		textPane.getActionMap()
			.put("lsp-complete", new AbstractAction() {
				@Override
				public void actionPerformed(ActionEvent e) {
					lspManager.triggerCompletion(tab);
				}
			});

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
					if (indentationService.handleEnter(textPane, tab.getLanguageId(), () -> syncTabDocument(tab))) {
						e.consume();
					}
				}
			}

			@Override
			public void keyTyped(KeyEvent e) {
				char ch = e.getKeyChar();
				if (ch == '}' || ch == ']' || ch == '/' || ch == ')') {
					if (indentationService.handleClosingToken(textPane, tab.getLanguageId(), ch,
							() -> syncTabDocument(tab))) {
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

	private void insertTabCharacter(EditorTab tab) {
		SpecialCharsTextPane textPane = tab.getTextPane();
		try {
			textPane.getDocument()
				.insertString(textPane.getCaretPosition(), "\t", null);
			syncTabDocument(tab);
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur insertion tabulation", ex);
		}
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
		return tab != null && tab.getLanguage()
			.isLspSupported();
	}

	private void updateLspToggleAvailability(EditorTab activeTab) {
		frame.setLspToggleEnabled(isLspSupported(activeTab));
	}

	private void setTabDirty(EditorTab tab, boolean dirty) {
		if (tab == null || tab.isDirty() == dirty) {
			return;
		}
		tab.setDirty(dirty);
		int idx = tabs.indexOf(tab);
		if (idx >= 0) {
			frame.updateTabTitle(idx, tab.getDisplayTitle());
		}
		if (getActiveTab() == tab) {
			updateWindowTitle(tab);
		}
	}
}