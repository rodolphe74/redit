package rodoco.redit.model;

import java.io.File;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.swing.undo.UndoManager;

import org.eclipse.lsp4j.Diagnostic;

import rodoco.redit.lsp.LspController;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.ui.SpecialCharsTextPane;

public class EditorTab {

	private final SpecialCharsTextPane textPane;
	private final File virtualFile;
	private LspController lspController;
	private final Integer untitledIndex;
	private File file;
	private List<Diagnostic> diagnostics = List.of();
	private LanguageDefinition language;
	private boolean manualLanguageOverride = false;
	private Charset charset = StandardCharsets.UTF_8;
	private boolean dirty = false;
	private final UndoManager undoManager = new UndoManager();

	public EditorTab(SpecialCharsTextPane textPane, File file, File virtualFile, LspController lspController,
			Integer untitledIndex) {
		this.textPane = textPane;
		this.file = file;
		this.virtualFile = virtualFile;
		this.lspController = lspController;
		this.untitledIndex = untitledIndex;
		this.language = LanguageDefinition.fromFile(file);
	}

	public SpecialCharsTextPane getTextPane() {
		return textPane;
	}

	public File getFile() {
		return file;
	}

	public void setFile(File file) {
		this.file = file;
		if (!manualLanguageOverride) {
			this.language = LanguageDefinition.fromFile(file);
		}
	}

	public void resetLanguageFromFile() {
		this.manualLanguageOverride = false;
		this.language = LanguageDefinition.fromFile(this.file);
	}

	public File getVirtualFile() {
		return virtualFile;
	}

	public LspController getLspController() {
		return lspController;
	}

	public void setLspController(LspController lspController) {
		this.lspController = lspController;
	}

	public String getTitle() {
		if (file != null) {
			return file.getName();
		}
		return untitledIndex != null ? "Nouveau document " + untitledIndex : "Nouveau document";
	}

	public List<Diagnostic> getDiagnostics() {
		return diagnostics;
	}

	public void setDiagnostics(List<Diagnostic> diagnostics) {
		this.diagnostics = diagnostics != null ? List.copyOf(diagnostics) : List.of();
	}

	public LanguageDefinition getLanguage() {
		return language != null ? language : LanguageDefinition.PLAINTEXT;
	}

	public void setLanguage(LanguageDefinition language) {
		this.language = language != null ? language : LanguageDefinition.PLAINTEXT;
		this.manualLanguageOverride = true;
	}

	public String getLanguageId() {
		return getLanguage().getId();
	}

	public void setLanguageId(String languageId) {
		setLanguage(LanguageDefinition.fromId(languageId));
	}

	public Charset getCharset() {
		return charset;
	}

	public void setCharset(Charset charset) {
		this.charset = charset != null ? charset : StandardCharsets.UTF_8;
	}

	public boolean isDirty() {
		return dirty;
	}

	public void setDirty(boolean dirty) {
		this.dirty = dirty;
	}

	public UndoManager getUndoManager() {
		return undoManager;
	}

	public String getDisplayTitle() {
		return dirty ? "*" + getTitle() : getTitle();
	}
}