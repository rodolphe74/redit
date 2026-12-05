package rodoco.redit.controller;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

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

public class FullTextUndoController {

	private static final Logger LOGGER = LoggerFactory.getLogger(FullTextUndoController.class);
	private static final int MAX_HISTORY_SIZE = 200;

	public record TextEdit(int offset, String deleted, String inserted, int caretBefore, int caretAfter) {
	}

	private record CompressedSnapshot(byte[] compressedUtf8, int rawBytes, int caretBefore, int caretAfter) {

		int compressedBytes() {
			return compressedUtf8.length;
		}

		double ratioPercent() {
			return (rawBytes > 0) ? (compressedUtf8.length * 100.0) / rawBytes : 100.0;
		}

		double compressionFactor() {
			return (compressedUtf8.length > 0 && rawBytes > 0) ? (double) rawBytes / compressedUtf8.length : 1.0;
		}

		static CompressedSnapshot capture(String text, int caretBefore, int caretAfter) {
			byte[] raw = (text != null ? text : "").getBytes(StandardCharsets.UTF_8);
			Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
			deflater.setInput(raw);
			deflater.finish();

			ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(raw.length + 16, 4096));
			byte[] buffer = new byte[1024];
			try {
				while (!deflater.finished()) {
					int count = deflater.deflate(buffer);
					out.write(buffer, 0, count);
				}
			} finally {
				deflater.end();
			}
			return new CompressedSnapshot(out.toByteArray(), raw.length, caretBefore, caretAfter);
		}

		String decompress() throws DataFormatException {
			Inflater inflater = new Inflater();
			inflater.setInput(compressedUtf8);

			ByteArrayOutputStream out = new ByteArrayOutputStream(compressedUtf8.length * 2 + 64);
			byte[] buffer = new byte[1024];
			try {
				while (!inflater.finished()) {
					int count = inflater.inflate(buffer);
					if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
						break;
					}
					out.write(buffer, 0, count);
				}
			} finally {
				inflater.end();
			}
			return out.toString(StandardCharsets.UTF_8);
		}
	}

	private static final class TabHistory {
		CompressedSnapshot baseSnapshot;
		final Deque<CompressedSnapshot> undoStack = new ArrayDeque<>();
		final Deque<CompressedSnapshot> redoStack = new ArrayDeque<>();
		boolean compoundActive = false;
		int compoundCaretBefore = 0;

		long totalCompressedBytes() {
			long total = (baseSnapshot != null) ? baseSnapshot.compressedBytes() : 0L;
			for (CompressedSnapshot snap : undoStack) {
				total += snap.compressedBytes();
			}
			for (CompressedSnapshot snap : redoStack) {
				total += snap.compressedBytes();
			}
			return total;
		}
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
	private boolean insertingSnippet = false;

	public FullTextUndoController(EditorFrame frame, JFlexSyntaxHighlightingService syntaxService,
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

	public boolean isInsertingSnippet() {
		return insertingSnippet;
	}

	public void setInsertingSnippet(boolean insertingSnippet) {
		this.insertingSnippet = insertingSnippet;
	}

	public long getTotalHistoryBytes() {
		long total = 0L;
		for (TabHistory h : histories.values()) {
			if (h != null) {
				total += h.totalCompressedBytes();
			}
		}
		return total;
	}

	public void clearHistory(EditorTab tab) {
		if (tab == null) {
			return;
		}
		TabHistory h = historyOf(tab);
		h.undoStack.clear();
		h.redoStack.clear();
		h.compoundActive = false;
		h.compoundCaretBefore = 0;

		String currentText = (tab.getTextPane() != null) ? tab.getTextPane().getText() : "";
		int caret = (tab.getTextPane() != null) ? tab.getTextPane().getCaretPosition() : 0;
		h.baseSnapshot = CompressedSnapshot.capture(currentText, caret, caret);

		if (activeTabSupplier.get() == tab) {
			updateState(tab);
		}
	}

	public void beginCompoundEdit(EditorTab tab, int caretBefore) {
		if (tab == null || applyingUndoRedo) {
			return;
		}
		TabHistory h = historyOf(tab);
		if (!h.compoundActive) {
			h.compoundActive = true;
			h.compoundCaretBefore = caretBefore;
		}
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
		captureSnapshot(tab, h.compoundCaretBefore, caretAfter);
	}

	public void cancelCompoundEdit(EditorTab tab) {
		if (tab == null) {
			return;
		}
		TabHistory h = historyOf(tab);
		h.compoundActive = false;
		h.compoundCaretBefore = 0;
	}

	public void recordInsert(EditorTab tab, int offset, String inserted, int caretBefore, int caretAfter) {
		if (tab == null || applyingUndoRedo || insertingSnippet || inserted == null || inserted.isEmpty()) {
			return;
		}
		if (historyOf(tab).compoundActive) {
			return;
		}
		captureSnapshot(tab, caretBefore, caretAfter);
	}

	public void recordRemove(EditorTab tab, int offset, String deleted, int caretBefore, int caretAfter) {
		if (tab == null || applyingUndoRedo || insertingSnippet || deleted == null || deleted.isEmpty()) {
			return;
		}
		if (historyOf(tab).compoundActive) {
			return;
		}
		captureSnapshot(tab, caretBefore, caretAfter);
	}

	public void recordReplacement(EditorTab tab, int offset, String deleted, String inserted, int caretBefore,
			int caretAfter) {
		if (tab == null || applyingUndoRedo || insertingSnippet) {
			return;
		}
		boolean hasDeleted = deleted != null && !deleted.isEmpty();
		boolean hasInserted = inserted != null && !inserted.isEmpty();
		if (!hasDeleted && !hasInserted) {
			return;
		}
		if (historyOf(tab).compoundActive) {
			return;
		}
		captureSnapshot(tab, caretBefore, caretAfter);
	}

	public void recordBatch(EditorTab tab, List<FullTextUndoController.TextEdit> edits, int caretBefore,
			int caretAfter) {
		if (tab == null || applyingUndoRedo || insertingSnippet || edits == null || edits.isEmpty()) {
			return;
		}
		if (historyOf(tab).compoundActive) {
			return;
		}
		captureSnapshot(tab, caretBefore, caretAfter);
	}

	private void captureSnapshot(EditorTab tab, int caretBefore, int caretAfter) {
		TabHistory h = historyOf(tab);
		String fullText = (tab.getTextPane() != null) ? tab.getTextPane().getText() : "";
		CompressedSnapshot snapshot = CompressedSnapshot.capture(fullText, caretBefore, caretAfter);

		h.redoStack.clear();
		h.undoStack.addLast(snapshot);
		while (h.undoStack.size() > MAX_HISTORY_SIZE) {
			h.undoStack.removeFirst();
		}

		if (activeTabSupplier.get() == tab) {
			updateState(tab);
		}

		long tabMem = h.totalCompressedBytes();
		LOGGER.debug("SNAPSHOT tab={} undo={}/{} redo={} raw={}B zip={}B ratio={}% ({}x) totalTabMem={}B ({} KB)",
				tab.getTitle(), h.undoStack.size(), MAX_HISTORY_SIZE, h.redoStack.size(), snapshot.rawBytes(),
				snapshot.compressedBytes(), String.format(Locale.ROOT, "%.1f", snapshot.ratioPercent()),
				String.format(Locale.ROOT, "%.2f", snapshot.compressionFactor()), tabMem,
				String.format(Locale.ROOT, "%.2f", tabMem / 1024.0));
	}

	public void scheduleSyntaxHighlight(EditorTab tab) {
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

	private void stopSyntaxTimer(EditorTab tab) {
		Object prop = tab.getTextPane().getClientProperty("syntaxTimer");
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

		SpecialCharsTextPane textPane = active.getTextPane();
		String currentText = textPane.getText();
		int currentCaret = textPane.getCaretPosition();

		CompressedSnapshot undoneState = h.undoStack.removeLast();
		CompressedSnapshot redoEntry = CompressedSnapshot.capture(currentText, currentCaret, undoneState.caretBefore());
		h.redoStack.addLast(redoEntry);

		CompressedSnapshot targetSnapshot = !h.undoStack.isEmpty() ? h.undoStack.peekLast() : h.baseSnapshot;
		if (targetSnapshot == null) {
			return;
		}

		try {
			String restoredText = targetSnapshot.decompress();
			int targetCaret = undoneState.caretBefore();
			applyTextSnapshot(active, restoredText, targetCaret);
			afterUndoRedo(active);
		} catch (DataFormatException | BadLocationException ex) {
			LOGGER.error("Erreur lors de l'undo sur {}", active.getTitle(), ex);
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

		SpecialCharsTextPane textPane = active.getTextPane();
		String currentText = textPane.getText();
		int currentCaret = textPane.getCaretPosition();

		CompressedSnapshot redoSnapshot = h.redoStack.removeLast();
		CompressedSnapshot currentAsUndo = CompressedSnapshot.capture(currentText, currentCaret,
				redoSnapshot.caretAfter());
		h.undoStack.addLast(currentAsUndo);
		while (h.undoStack.size() > MAX_HISTORY_SIZE) {
			h.undoStack.removeFirst();
		}

		try {
			String restoredText = redoSnapshot.decompress();
			applyTextSnapshot(active, restoredText, redoSnapshot.caretAfter());
			afterUndoRedo(active);
		} catch (DataFormatException | BadLocationException ex) {
			LOGGER.error("Erreur lors du redo sur {}", active.getTitle(), ex);
		}
	}

	private void applyTextSnapshot(EditorTab tab, String newText, int desiredCaret) throws BadLocationException {
		SpecialCharsTextPane textPane = tab.getTextPane();
		Document doc = textPane.getDocument();

		applyingUndoRedo = true;
		try {
			doc.remove(0, doc.getLength());
			if (newText != null && !newText.isEmpty()) {
				doc.insertString(0, newText, null);
			}
			int safeCaret = Math.max(0, Math.min(desiredCaret, doc.getLength()));
			textPane.setCaretPosition(safeCaret);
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
				syntaxService.highlight(tab.getTextPane().getStyledDocument(), tab.getLanguage());
				tab.getTextPane().revalidate();
				tab.getTextPane().repaint();
			}
		});
	}
}
