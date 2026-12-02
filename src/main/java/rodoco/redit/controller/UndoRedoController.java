package rodoco.redit.controller;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.model.EditorTab;
import rodoco.redit.service.JFlexSyntaxHighlightingService;
import rodoco.redit.ui.EditorFrame;
import rodoco.redit.ui.SpecialCharsTextPane;

public class UndoRedoController {

	private static final Logger LOGGER = LoggerFactory.getLogger(UndoRedoController.class);
	private static final int MAX_HISTORY_SIZE = 300;

	public record TextEdit(int offset, String deleted, String inserted, int caretBefore, int caretAfter) {
	}

	private record HistoryEntry(List<TextEdit> edits, int caretBefore, int caretAfter) {
		HistoryEntry(TextEdit single) {
			this(List.of(single), single.caretBefore(), single.caretAfter());
		}
	}

	private static final class TabHistory {
		final Deque<HistoryEntry> undoStack = new ArrayDeque<>();
		final Deque<HistoryEntry> redoStack = new ArrayDeque<>();
		boolean compoundActive = false;
		int compoundStartOffset = -1;
		int compoundCaretBefore = 0;
		final StringBuilder compoundDeleted = new StringBuilder();
		final StringBuilder compoundInserted = new StringBuilder();
	}

	private final EditorFrame frame;
	private final JFlexSyntaxHighlightingService syntaxService;
	private final Supplier<EditorTab> activeTabSupplier;
	private final BiConsumer<EditorTab, Boolean> dirtySetter;
	private final Consumer<EditorTab> syncDocumentCallback;
	private final Consumer<EditorTab> statusBarCallback;
	private final Runnable hidePopupsCallback;

	private final WeakHashMap<EditorTab, TabHistory> histories = new WeakHashMap<>();
	private boolean applyingUndoRedo = false;

	public UndoRedoController(EditorFrame frame, JFlexSyntaxHighlightingService syntaxService,
			Supplier<EditorTab> activeTabSupplier, BiConsumer<EditorTab, Boolean> dirtySetter,
			Consumer<EditorTab> syncDocumentCallback, Consumer<EditorTab> statusBarCallback,
			Runnable hidePopupsCallback) {
		this.frame = frame;
		this.syntaxService = syntaxService;
		this.activeTabSupplier = activeTabSupplier;
		this.dirtySetter = dirtySetter;
		this.syncDocumentCallback = syncDocumentCallback;
		this.statusBarCallback = statusBarCallback;
		this.hidePopupsCallback = hidePopupsCallback;
	}

	private TabHistory historyOf(EditorTab tab) {
		return histories.computeIfAbsent(tab, ignored -> new TabHistory());
	}

	public boolean isApplyingUndoRedo() {
		return applyingUndoRedo;
	}

	public void clearHistory(EditorTab tab) {
		if (tab == null) {
			return;
		}
		TabHistory h = historyOf(tab);
		h.undoStack.clear();
		h.redoStack.clear();
		h.compoundActive = false;
		h.compoundDeleted.setLength(0);
		h.compoundInserted.setLength(0);
		if (activeTabSupplier.get() == tab) {
			updateState(tab);
		}
	}

	public void beginCompoundEdit(EditorTab tab, int caretBefore) {
		if (tab == null || applyingUndoRedo) {
			return;
		}
		TabHistory h = historyOf(tab);
		h.compoundActive = true;
		h.compoundStartOffset = -1;
		h.compoundCaretBefore = caretBefore;
		h.compoundDeleted.setLength(0);
		h.compoundInserted.setLength(0);
	}

	public void endCompoundEdit(EditorTab tab, int caretAfter) {
		if (tab == null) {
			return;
		}
		TabHistory h = historyOf(tab);
		if (!h.compoundActive) {
			return;
		}
		h.compoundActive = false;
		if (h.compoundStartOffset >= 0 && (!h.compoundDeleted.isEmpty() || !h.compoundInserted.isEmpty())) {
			pushEntry(tab, new HistoryEntry(new TextEdit(h.compoundStartOffset, h.compoundDeleted.toString(),
					h.compoundInserted.toString(), h.compoundCaretBefore, caretAfter)));
		}
		h.compoundDeleted.setLength(0);
		h.compoundInserted.setLength(0);
	}

	public void recordInsert(EditorTab tab, int offset, String inserted, int caretBefore, int caretAfter) {
		if (tab == null || applyingUndoRedo || inserted == null || inserted.isEmpty()) {
			return;
		}
		TabHistory h = historyOf(tab);
		if (h.compoundActive) {
			if (h.compoundStartOffset < 0) {
				h.compoundStartOffset = offset;
			}
			h.compoundInserted.append(inserted);
			return;
		}
		pushEntry(tab, new HistoryEntry(new TextEdit(offset, "", inserted, caretBefore, caretAfter)));
	}

	public void recordRemove(EditorTab tab, int offset, String deleted, int caretBefore, int caretAfter) {
		if (tab == null || applyingUndoRedo || deleted == null || deleted.isEmpty()) {
			return;
		}
		TabHistory h = historyOf(tab);
		if (h.compoundActive) {
			if (h.compoundStartOffset < 0 || offset < h.compoundStartOffset) {
				h.compoundStartOffset = offset;
			}
			h.compoundDeleted.insert(0, deleted);
			return;
		}
		pushEntry(tab, new HistoryEntry(new TextEdit(offset, deleted, "", caretBefore, caretAfter)));
	}

	public void recordBatch(EditorTab tab, List<TextEdit> edits, int caretBefore, int caretAfter) {
		if (tab == null || applyingUndoRedo || edits == null || edits.isEmpty()) {
			return;
		}
		List<TextEdit> validEdits = new ArrayList<>(edits.size());
		for (TextEdit edit : edits) {
			if (edit == null) {
				continue;
			}
			boolean hasDel = edit.deleted() != null && !edit.deleted()
				.isEmpty();
			boolean hasIns = edit.inserted() != null && !edit.inserted()
				.isEmpty();
			if (hasDel || hasIns) {
				validEdits.add(new TextEdit(edit.offset(), hasDel ? edit.deleted() : "", hasIns ? edit.inserted() : "",
						edit.caretBefore(), edit.caretAfter()));
			}
		}
		if (!validEdits.isEmpty()) {
			pushEntry(tab, new HistoryEntry(List.copyOf(validEdits), caretBefore, caretAfter));
		}
	}

	private void pushEntry(EditorTab tab, HistoryEntry entry) {
		TabHistory h = historyOf(tab);
		h.redoStack.clear();
		h.undoStack.addLast(entry);
		while (h.undoStack.size() > MAX_HISTORY_SIZE) {
			h.undoStack.removeFirst();
		}
		if (activeTabSupplier.get() == tab) {
			updateState(tab);
		}
		LOGGER.debug("PUSH entry={} undoSize={}", entry, h.undoStack.size() + 1);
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

	private void stopSyntaxTimer(EditorTab tab) {
		Object prop = tab.getTextPane()
			.getClientProperty("syntaxTimer");
		if (prop instanceof Timer timer) {
			timer.stop();
		}
	}

	public void undoActiveTab() {
		EditorTab active = activeTabSupplier.get();
		if (active == null) {
			return;
		}
		TabHistory h = historyOf(active);
		if (h.undoStack.isEmpty()) {
			return;
		}

		hidePopupsCallback.run();
		stopSyntaxTimer(active);

		HistoryEntry entry = h.undoStack.removeLast();
		SpecialCharsTextPane textPane = active.getTextPane();
		Document doc = textPane.getDocument();

		applyingUndoRedo = true;
		try {
			List<TextEdit> edits = entry.edits();
			for (int i = edits.size() - 1; i >= 0; i--) {
				TextEdit edit = edits.get(i);
				int safeOffset = Math.max(0, Math.min(edit.offset(), doc.getLength()));
				if (!edit.inserted()
					.isEmpty()) {
					int removeLen = Math.min(edit.inserted()
						.length(), Math.max(0, doc.getLength() - safeOffset));
					if (removeLen > 0) {
						doc.remove(safeOffset, removeLen);
					}
				}
				if (!edit.deleted()
					.isEmpty()) {
					doc.insertString(safeOffset, edit.deleted(), null);
					LOGGER.debug("UNDO edit={} docLenBefore={}", edit, doc.getLength());
				}
			}
			h.redoStack.addLast(entry);

			int safeCaret = Math.max(0, Math.min(entry.caretBefore(), doc.getLength()));
			textPane.setCaretPosition(safeCaret);

			afterUndoRedo(active);
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors de l'undo sur {}", active.getTitle(), ex);
		} finally {
			applyingUndoRedo = false;
		}
	}

	public void redoActiveTab() {
		EditorTab active = activeTabSupplier.get();
		if (active == null) {
			return;
		}
		TabHistory h = historyOf(active);
		if (h.redoStack.isEmpty()) {
			return;
		}

		hidePopupsCallback.run();
		stopSyntaxTimer(active);

		HistoryEntry entry = h.redoStack.removeLast();
		SpecialCharsTextPane textPane = active.getTextPane();
		Document doc = textPane.getDocument();

		applyingUndoRedo = true;
		try {
			for (TextEdit edit : entry.edits()) {
				int safeOffset = Math.max(0, Math.min(edit.offset(), doc.getLength()));
				if (!edit.deleted()
					.isEmpty()) {
					int removeLen = Math.min(edit.deleted()
						.length(), Math.max(0, doc.getLength() - safeOffset));
					if (removeLen > 0) {
						doc.remove(safeOffset, removeLen);
					}
				}
				if (!edit.inserted()
					.isEmpty()) {
					doc.insertString(safeOffset, edit.inserted(), null);
				}
			}
			h.undoStack.addLast(entry);

			int safeCaret = Math.max(0, Math.min(entry.caretAfter(), doc.getLength()));
			textPane.setCaretPosition(safeCaret);

			afterUndoRedo(active);
		} catch (BadLocationException ex) {
			LOGGER.error("Erreur lors du redo sur {}", active.getTitle(), ex);
		} finally {
			applyingUndoRedo = false;
		}
	}

	public void updateState(EditorTab tab) {
		if (tab == null) {
			frame.setUndoRedoEnabled(false, false);
			return;
		}
		TabHistory h = historyOf(tab);
		frame.setUndoRedoEnabled(!h.undoStack.isEmpty(), !h.redoStack.isEmpty());
	}

	private void afterUndoRedo(EditorTab tab) {
		dirtySetter.accept(tab, true);
		syncDocumentCallback.accept(tab);
		statusBarCallback.accept(tab);
		updateState(tab);

		SwingUtilities.invokeLater(() -> {
			if (activeTabSupplier.get() == tab) {
				syntaxService.highlight(tab.getTextPane()
					.getStyledDocument(), tab.getLanguage());
				tab.getTextPane()
					.revalidate();
				tab.getTextPane()
					.repaint();
			}
		});
	}

	public void recordReplacement(EditorTab tab, int offset, String deleted, String inserted, int caretBefore,
			int caretAfter) {
		if (tab == null || applyingUndoRedo) {
			return;
		}
		boolean hasDeleted = deleted != null && !deleted.isEmpty();
		boolean hasInserted = inserted != null && !inserted.isEmpty();
		if (!hasDeleted && !hasInserted) {
			return;
		}
		if (hasDeleted && hasInserted) {
			beginCompoundEdit(tab, caretBefore);
			recordRemove(tab, offset, deleted, caretBefore, caretAfter);
			recordInsert(tab, offset, inserted, caretBefore, caretAfter);
			endCompoundEdit(tab, caretAfter);
		} else if (hasDeleted) {
			recordRemove(tab, offset, deleted, caretBefore, caretAfter);
		} else {
			recordInsert(tab, offset, inserted, caretBefore, caretAfter);
		}
	}
}