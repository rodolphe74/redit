package rodoco.redit.controller;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.Timer;
import javax.swing.undo.UndoManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.model.EditorTab;
import rodoco.redit.service.CodeIndentationService;
import rodoco.redit.service.JFlexSyntaxHighlightingService;
import rodoco.redit.ui.EditorFrame;

public class UndoRedoController {

	private static final Logger LOGGER = LoggerFactory.getLogger(UndoRedoController.class);

	private final EditorFrame frame;
	private final JFlexSyntaxHighlightingService syntaxService;
	private final CodeIndentationService indentationService;
	private final Supplier<EditorTab> activeTabSupplier;
	private final BiConsumer<EditorTab, Boolean> dirtySetter;
	private final Consumer<EditorTab> syncDocumentCallback;
	private final Consumer<EditorTab> statusBarCallback;
	private final Runnable hidePopupsCallback;

	private boolean applyingUndoRedo = false;

	public UndoRedoController(EditorFrame frame, JFlexSyntaxHighlightingService syntaxService,
			CodeIndentationService indentationService, Supplier<EditorTab> activeTabSupplier,
			BiConsumer<EditorTab, Boolean> dirtySetter, Consumer<EditorTab> syncDocumentCallback,
			Consumer<EditorTab> statusBarCallback, Runnable hidePopupsCallback) {
		this.frame = frame;
		this.syntaxService = syntaxService;
		this.indentationService = indentationService;
		this.activeTabSupplier = activeTabSupplier;
		this.dirtySetter = dirtySetter;
		this.syncDocumentCallback = syncDocumentCallback;
		this.statusBarCallback = statusBarCallback;
		this.hidePopupsCallback = hidePopupsCallback;
	}

	public boolean isApplyingUndoRedo() {
		return applyingUndoRedo;
	}

	public void attachListener(EditorTab tab) {
		tab.getTextPane()
			.getDocument()
			.addUndoableEditListener(e -> {
				if (applyingUndoRedo || syntaxService.isApplyingStyles()
						|| indentationService.isModifyingIndentation()) {
					return;
				}
				tab.getUndoManager()
					.addEdit(e.getEdit());
				if (activeTabSupplier.get() == tab) {
					updateState(tab);
				}
			});
	}

	public void scheduleSyntaxHighlight(EditorTab tab) {
		Timer existing = (Timer) tab.getTextPane()
			.getClientProperty("syntaxTimer");
		if (existing != null) {
			existing.restart();
			return;
		}
		Timer timer = new Timer(50, e -> syntaxService.highlight(tab.getTextPane()
			.getStyledDocument(), tab.getLanguage()));
		timer.setRepeats(false);
		tab.getTextPane()
			.putClientProperty("syntaxTimer", timer);
		timer.start();
	}

	public void undoActiveTab() {
		EditorTab active = activeTabSupplier.get();
		UndoManager um = active != null ? active.getUndoManager() : null;
		if (active == null || um == null || !um.canUndo()) {
			return;
		}
		hidePopupsCallback.run();
		var doc = active.getTextPane()
			.getDocument();
		String beforeText = "";
		try {
			beforeText = doc.getText(0, doc.getLength());
		} catch (javax.swing.text.BadLocationException ignored) {
		}
		LOGGER.debug("Avant undo : len={}, text={}", beforeText.length(), beforeText.replace("\n", "\\n"));
		LOGGER.debug("Undo presentation : {}", um.getUndoPresentationName());

		applyingUndoRedo = true;
		try {
			um.undo();
		} finally {
			applyingUndoRedo = false;
		}

		String afterText = "";
		try {
			afterText = doc.getText(0, doc.getLength());
		} catch (javax.swing.text.BadLocationException ignored) {
		}
		LOGGER.debug("Après undo : len={}, canUndo={}, text={}", afterText.length(), um.canUndo(),
				afterText.replace("\n", "\\n"));

		afterUndoRedo(active);
	}

	public void redoActiveTab() {
		EditorTab active = activeTabSupplier.get();
		if (active == null || !active.getUndoManager()
			.canRedo()) {
			return;
		}
		hidePopupsCallback.run();
		applyingUndoRedo = true;
		try {
			active.getUndoManager()
				.redo();
		} finally {
			applyingUndoRedo = false;
		}
		afterUndoRedo(active);
	}

	public void updateState(EditorTab tab) {
		if (tab == null) {
			frame.setUndoRedoEnabled(false, false);
			return;
		}
		UndoManager um = tab.getUndoManager();
		frame.setUndoRedoEnabled(um.canUndo(), um.canRedo());
	}

	private void afterUndoRedo(EditorTab tab) {
		dirtySetter.accept(tab, true);
		syntaxService.highlight(tab.getTextPane()
			.getStyledDocument(), tab.getLanguage());
		syncDocumentCallback.accept(tab);
		statusBarCallback.accept(tab);
		updateState(tab);
	}
}