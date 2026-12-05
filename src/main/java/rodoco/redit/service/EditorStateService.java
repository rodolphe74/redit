package rodoco.redit.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class EditorStateService {

	private static final Logger LOGGER = LoggerFactory.getLogger(EditorStateService.class);

	private static final String KEY_WIDTH = "window.width";
	private static final String KEY_HEIGHT = "window.height";
	private static final String KEY_X = "window.x";
	private static final String KEY_Y = "window.y";
	private static final String KEY_TAB_SIZE = "editor.tabSize";
	private static final String KEY_SHOW_SPECIAL_CHARS = "editor.showSpecialChars";
	private static final String KEY_LSP_ENABLED = "editor.lspEnabled";
	private static final String KEY_EXPAND_TABS = "editor.expandTabs";

	private static final String KEY_CLANGD_BINARY = "binary.clangd";
	private static final String KEY_PYLSP_BINARY = "binary.pylsp";
	private static final String KEY_POVRAY_BINARY = "binary.povray";
	private static final String KEY_POVRAY_ARGS = "args.povray";

	private static final int DEFAULT_WIDTH = 750;
	private static final int DEFAULT_HEIGHT = 520;
	private static final int DEFAULT_TAB_SIZE = 4;
	private static final boolean DEFAULT_SHOW_SPECIAL_CHARS = false;
	private static final boolean DEFAULT_LSP_ENABLED = true;
	private static final boolean DEFAULT_EXPAND_TABS = true;

	private final Path stateFilePath;
	private final Properties props = new Properties();

	public EditorStateService() {
		this(Paths.get(System.getProperty("user.home"), ".redit", "state.properties"));
	}

	public EditorStateService(Path stateFilePath) {
		this.stateFilePath = stateFilePath;
		load();
	}

	public void load() {
		props.clear();
		if (!Files.exists(stateFilePath)) {
			return;
		}
		try (InputStream in = Files.newInputStream(stateFilePath)) {
			props.load(in);
		} catch (IOException ex) {
			LOGGER.warn("Impossible de charger l'état depuis {}", stateFilePath, ex);
		}
	}

	public void save(EditorState state) {
		try {
			props.setProperty(KEY_WIDTH, Integer.toString(state.width()));
			props.setProperty(KEY_HEIGHT, Integer.toString(state.height()));
			if (state.x() != null && state.y() != null) {
				props.setProperty(KEY_X, Integer.toString(state.x()));
				props.setProperty(KEY_Y, Integer.toString(state.y()));
			}
			props.setProperty(KEY_TAB_SIZE, Integer.toString(state.tabSize()));
			props.setProperty(KEY_SHOW_SPECIAL_CHARS, Boolean.toString(state.showSpecialChars()));
			props.setProperty(KEY_LSP_ENABLED, Boolean.toString(state.lspEnabled()));
			props.setProperty(KEY_EXPAND_TABS, Boolean.toString(state.expandTabs()));

			storeProperties("Redit last session state");
		} catch (IOException ex) {
			LOGGER.warn("Impossible de sauvegarder l'état dans {}", stateFilePath, ex);
		}
	}

	public ToolBinaries getToolBinaries() {
		return new ToolBinaries(getTrimmedProperty(KEY_CLANGD_BINARY), getTrimmedProperty(KEY_PYLSP_BINARY),
				getTrimmedProperty(KEY_POVRAY_BINARY), getTrimmedProperty(KEY_POVRAY_ARGS));
	}

	public void saveToolBinaries(ToolBinaries binaries) throws IOException {
		setOrRemoveProperty(KEY_CLANGD_BINARY, binaries != null ? binaries.clangd() : "");
		setOrRemoveProperty(KEY_PYLSP_BINARY, binaries != null ? binaries.pylsp() : "");
		setOrRemoveProperty(KEY_POVRAY_BINARY, binaries != null ? binaries.povray() : "");
		setOrRemoveProperty(KEY_POVRAY_ARGS, binaries != null ? binaries.povrayArgs() : "");
		storeProperties("Redit last session state");
	}

	private void storeProperties(String comment) throws IOException {
		Path parent = stateFilePath.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		try (OutputStream out = Files.newOutputStream(stateFilePath)) {
			props.store(out, comment);
		}
	}

	private String getTrimmedProperty(String key) {
		String val = props.getProperty(key);
		return val != null ? val.trim() : "";
	}

	private void setOrRemoveProperty(String key, String value) {
		String cleaned = value != null ? value.trim() : "";
		if (cleaned.isEmpty()) {
			props.remove(key);
		} else {
			props.setProperty(key, cleaned);
		}
	}

	public EditorState getState() {
		int width = parseIntOrDefault(props.getProperty(KEY_WIDTH), DEFAULT_WIDTH);
		int height = parseIntOrDefault(props.getProperty(KEY_HEIGHT), DEFAULT_HEIGHT);
		if (width < 200) {
			width = DEFAULT_WIDTH;
		}
		if (height < 150) {
			height = DEFAULT_HEIGHT;
		}

		Integer x = parseNullableInt(props.getProperty(KEY_X));
		Integer y = parseNullableInt(props.getProperty(KEY_Y));

		int tabSize = parseIntOrDefault(props.getProperty(KEY_TAB_SIZE), DEFAULT_TAB_SIZE);
		if (tabSize < 1 || tabSize > 16) {
			tabSize = DEFAULT_TAB_SIZE;
		}

		boolean showSpecialChars = Boolean
				.parseBoolean(props.getProperty(KEY_SHOW_SPECIAL_CHARS, Boolean.toString(DEFAULT_SHOW_SPECIAL_CHARS)));

		boolean lspEnabled = Boolean
				.parseBoolean(props.getProperty(KEY_LSP_ENABLED, Boolean.toString(DEFAULT_LSP_ENABLED)));

		boolean expandTabs = Boolean
				.parseBoolean(props.getProperty(KEY_EXPAND_TABS, Boolean.toString(DEFAULT_EXPAND_TABS)));

		return new EditorState(width, height, x, y, tabSize, showSpecialChars, lspEnabled, expandTabs);
	}

	private int parseIntOrDefault(String raw, int defaultValue) {
		if (raw == null || raw.isBlank()) {
			return defaultValue;
		}
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException ex) {
			return defaultValue;
		}
	}

	private Integer parseNullableInt(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			return Integer.parseInt(raw.trim());
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	public record EditorState(int width, int height, Integer x, Integer y, int tabSize, boolean showSpecialChars,
			boolean lspEnabled, boolean expandTabs) {
	}

	public record ToolBinaries(String clangd, String pylsp, String povray, String povrayArgs) {
	}
}