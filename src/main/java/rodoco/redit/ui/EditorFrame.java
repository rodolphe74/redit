package rodoco.redit.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.Charset;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.UIManager;

import rodoco.redit.completion.PovrayCompletionProvider;
import rodoco.redit.completion.PovrayInsertMenu;
import rodoco.redit.syntax.LanguageDefinition;

public class EditorFrame extends JFrame {

	private static final long serialVersionUID = 1L;
	private static final boolean MAC_OS = System.getProperty("os.name", "").toLowerCase().contains("mac");

	private final JTabbedPane tabbedPane;
	private final StatusBar statusBar;
	private JCheckBoxMenuItem specialCharsMenuItem;
	private JToggleButton specialCharsToggle;
	private JCheckBoxMenuItem lspMenuItem;
	private JToggleButton lspToggle;
	private JCheckBoxMenuItem expandTabsMenuItem;
	private JToggleButton expandTabsToggle;
	private JMenuItem undoMenuItem;
	private JMenuItem redoMenuItem;
	private JButton undoButton;
	private JButton redoButton;
	private final JMenu povrayMenu = new JMenu("POV-Ray");
	private Consumer<String> onPovraySnippetRequested;
	private Runnable onPovrayRenderRequested;
	private Runnable onFormatRequested;
	private JMenuItem formatMenuItem;

	private boolean adjustingTabs = false;

	private Runnable onNewTabRequested = () -> {
	};
	private Runnable onOpenRequested = () -> {
	};
	private Runnable onSaveRequested = () -> {
	};
	private IntConsumer onCloseTabRequested = idx -> {
	};
	private IntConsumer onTabChanged = idx -> {
	};
	private Consumer<Boolean> onSpecialCharsToggled = selected -> {
	};
	private Consumer<Boolean> onLspToggled = enabled -> {
	};
	private Consumer<Boolean> onExpandTabsToggled = expand -> {
	};
	private Runnable onUndoRequested = () -> {
	};
	private Runnable onRedoRequested = () -> {
	};

	public EditorFrame() {
		setTitle("Redit — Nouveau document");
		setSize(750, 520);
		setDefaultCloseOperation(EXIT_ON_CLOSE);

		tabbedPane = new JTabbedPane();
		tabbedPane.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
		tabbedPane.addChangeListener(e -> {
			if (!adjustingTabs) {
				onTabChanged.accept(tabbedPane.getSelectedIndex());
			}
		});

		JButton addTabButton = new JButton("+");
		addTabButton.setToolTipText("Nouvel onglet (" + formatShortcutLabel(KeyEvent.VK_N, false, false) + ")");
		addTabButton.setFocusable(false);
		addTabButton.setMargin(new Insets(1, 7, 1, 7));
		addTabButton.addActionListener(e -> onNewTabRequested.run());
		tabbedPane.putClientProperty("JTabbedPane.trailingComponent", addTabButton);

		statusBar = new StatusBar();

		add(tabbedPane, BorderLayout.CENTER);
		add(statusBar, BorderLayout.SOUTH);
		initMenuAndToolbar();
		bindGlobalShortcuts();
	}

	private void initMenuAndToolbar() {
		KeyStroke newStroke = menuShortcut(KeyEvent.VK_N);
		Action newAction = new AbstractAction("Nouvel onglet") {
			@Override
			public void actionPerformed(ActionEvent e) {
				onNewTabRequested.run();
			}
		};
		newAction.putValue(Action.ACCELERATOR_KEY, newStroke);
		newAction.putValue(Action.SHORT_DESCRIPTION,
				"Nouvel onglet (" + formatShortcutLabel(KeyEvent.VK_N, false, false) + ")");

		KeyStroke openStroke = menuShortcut(KeyEvent.VK_O);
		Action openAction = new AbstractAction("Ouvrir") {
			@Override
			public void actionPerformed(ActionEvent e) {
				onOpenRequested.run();
			}
		};
		openAction.putValue(Action.ACCELERATOR_KEY, openStroke);
		openAction.putValue(Action.SHORT_DESCRIPTION,
				"Ouvrir un fichier (" + formatShortcutLabel(KeyEvent.VK_O, false, false) + ")");

		KeyStroke saveStroke = menuShortcut(KeyEvent.VK_S);
		Action saveAction = new AbstractAction("Sauvegarder") {
			@Override
			public void actionPerformed(ActionEvent e) {
				onSaveRequested.run();
			}
		};
		saveAction.putValue(Action.ACCELERATOR_KEY, saveStroke);
		saveAction.putValue(Action.SHORT_DESCRIPTION,
				"Sauvegarder (" + formatShortcutLabel(KeyEvent.VK_S, false, false) + ")");

		KeyStroke closeTabStroke = menuShortcut(KeyEvent.VK_W);
		Action closeTabAction = new AbstractAction("Fermer l'onglet") {
			@Override
			public void actionPerformed(ActionEvent e) {
				int idx = tabbedPane.getSelectedIndex();
				if (idx >= 0) {
					onCloseTabRequested.accept(idx);
				}
			}
		};
		closeTabAction.putValue(Action.ACCELERATOR_KEY, closeTabStroke);
		closeTabAction.putValue(Action.SHORT_DESCRIPTION,
				"Fermer l'onglet actif (" + formatShortcutLabel(KeyEvent.VK_W, false, false) + ")");

		specialCharsMenuItem = new JCheckBoxMenuItem("Caractères spéciaux");
		specialCharsMenuItem.setAccelerator(menuShortcutWithShift(KeyEvent.VK_I));

		specialCharsToggle = new JToggleButton("¶");
		specialCharsToggle
				.setToolTipText("Afficher/masquer les caractères spéciaux (espaces, tabulations, fins de ligne)");

		ActionListener toggleSpecialChars = e -> {
			boolean selected = e.getSource() instanceof AbstractButton btn && btn.isSelected();
			setShowSpecialCharsSelected(selected);
			onSpecialCharsToggled.accept(selected);
		};

		specialCharsMenuItem.addActionListener(toggleSpecialChars);
		specialCharsToggle.addActionListener(toggleSpecialChars);

		lspMenuItem = new JCheckBoxMenuItem("Activer LSP (clangd)", true);
		lspMenuItem.setAccelerator(menuShortcutWithShift(KeyEvent.VK_L));

		lspToggle = new JToggleButton("LSP", true);
		lspToggle.setToolTipText(
				"Activer/désactiver le serveur LSP clangd (" + formatShortcutLabel(KeyEvent.VK_L, true, false) + ")");

		ActionListener toggleLsp = e -> {
			boolean selected = e.getSource() instanceof AbstractButton btn && btn.isSelected();
			setLspEnabledSelected(selected);
			onLspToggled.accept(selected);
		};

		lspMenuItem.addActionListener(toggleLsp);
		lspToggle.addActionListener(toggleLsp);

		expandTabsMenuItem = new JCheckBoxMenuItem("Tabulation = espaces", true);
		expandTabsToggle = new JToggleButton("\\t→␣", true);
		expandTabsToggle.setToolTipText("Alterner entre espaces et tabulations (Tab)");

		ActionListener toggleExpandTabs = e -> {
			boolean expand = e.getSource() instanceof AbstractButton btn && btn.isSelected();
			setExpandTabsSelected(expand);
			onExpandTabsToggled.accept(expand);
		};

		expandTabsMenuItem.addActionListener(toggleExpandTabs);
		expandTabsToggle.addActionListener(toggleExpandTabs);

		JMenuBar menuBar = new JMenuBar();
		JMenu fileMenu = new JMenu("Fichier");
		fileMenu.add(new JMenuItem(newAction));
		fileMenu.add(new JMenuItem(openAction));
		fileMenu.add(new JMenuItem(saveAction));
		fileMenu.addSeparator();
		fileMenu.add(new JMenuItem(closeTabAction));

		JMenu viewMenu = new JMenu("Affichage");
		viewMenu.add(specialCharsMenuItem);
		viewMenu.add(expandTabsMenuItem);
		viewMenu.add(lspMenuItem);

		Action undoAction = new AbstractAction("Annuler") {
			@Override
			public void actionPerformed(ActionEvent e) {
				onUndoRequested.run();
			}
		};
		undoAction.putValue(Action.ACCELERATOR_KEY, menuShortcut(KeyEvent.VK_Z));
		undoAction.putValue(Action.SHORT_DESCRIPTION,
				"Annuler (" + formatShortcutLabel(KeyEvent.VK_Z, false, false) + ")");

		Action redoAction = new AbstractAction("Rétablir") {
			@Override
			public void actionPerformed(ActionEvent e) {
				onRedoRequested.run();
			}
		};
		redoAction.putValue(Action.ACCELERATOR_KEY, menuShortcut(KeyEvent.VK_Y));
		redoAction.putValue(Action.SHORT_DESCRIPTION,
				"Rétablir (" + formatShortcutLabel(KeyEvent.VK_Y, false, false) + ")");

		undoMenuItem = new JMenuItem(undoAction);
		redoMenuItem = new JMenuItem(redoAction);

		JMenu editMenu = new JMenu("Édition");
		editMenu.add(undoMenuItem);
		editMenu.add(redoMenuItem);
		editMenu.addSeparator();
		formatMenuItem = new JMenuItem("Formater le document");
		formatMenuItem.setAccelerator(menuShortcutWithAlt(KeyEvent.VK_L));
		formatMenuItem.setToolTipText("Formater le document (" + formatShortcutLabel(KeyEvent.VK_L, false, true) + ")");
		formatMenuItem.addActionListener(e -> {
			if (onFormatRequested != null) {
				onFormatRequested.run();
			}
		});
		editMenu.add(formatMenuItem);

		menuBar.add(fileMenu);
		menuBar.add(editMenu);
		menuBar.add(viewMenu);

		initPovrayMenu(menuBar);

		setJMenuBar(menuBar);

		JToolBar toolBar = new JToolBar();
		toolBar.setFloatable(false);
		toolBar.add(createToolbarButton(newAction, "FileView.fileIcon"));
		toolBar.add(createToolbarButton(openAction, "FileView.directoryIcon"));
		toolBar.add(createToolbarButton(saveAction, "FileView.floppyDriveIcon"));
		undoButton = createToolbarButton(undoAction, "");
		undoButton.setText("↶");
		undoButton.setToolTipText("Annuler (" + formatShortcutLabel(KeyEvent.VK_Z, false, false) + ")");
		redoButton = createToolbarButton(redoAction, "");
		redoButton.setText("↷");
		redoButton.setToolTipText("Rétablir (" + formatShortcutLabel(KeyEvent.VK_Y, false, false) + ")");

		toolBar.addSeparator();
		toolBar.add(undoButton);
		toolBar.add(redoButton);

		toolBar.addSeparator();
		toolBar.add(specialCharsToggle);
		toolBar.add(expandTabsToggle);
		toolBar.add(lspToggle);

		add(toolBar, BorderLayout.NORTH);
	}

	private void initPovrayMenu(JMenuBar menuBar) {
		povrayMenu.setEnabled(false);

		JMenuItem renderItem = new JMenuItem("Lancer le rendu");
		renderItem.addActionListener(e -> {
			if (onPovrayRenderRequested != null) {
				onPovrayRenderRequested.run();
			}
		});
		povrayMenu.add(renderItem);

		JMenu snippetsMenu = PovrayInsertMenu.buildSnippetsMenu(PovrayCompletionProvider.getDefaultSnippets(), code -> {
			if (onPovraySnippetRequested != null) {
				onPovraySnippetRequested.accept(code);
			}
		});
		povrayMenu.add(snippetsMenu);

		menuBar.add(povrayMenu);
	}

	private void bindGlobalShortcuts() {
		JComponent root = getRootPane();
		root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(menuShortcut(KeyEvent.VK_W), "close-tab");
		root.getActionMap().put("close-tab", new AbstractAction() {
			@Override
			public void actionPerformed(ActionEvent e) {
				int idx = tabbedPane.getSelectedIndex();
				if (idx >= 0) {
					onCloseTabRequested.accept(idx);
				}
			}
		});
	}

	private JButton createToolbarButton(Action action, String iconKey) {
		JButton button = new JButton(action);
		if (iconKey != null && !iconKey.isBlank()) {
			Icon icon = UIManager.getIcon(iconKey);
			if (icon != null) {
				button.setIcon(icon);
			}
		}
		return button;
	}

	public StatusBar getStatusBar() {
		return statusBar;
	}

	public void setOnEncodingSelected(Consumer<Charset> onEncodingSelected) {
		statusBar.setOnEncodingSelected(onEncodingSelected);
	}

	public void setOnLanguageSelected(Consumer<LanguageDefinition> onLanguageSelected) {
		statusBar.setOnLanguageSelected(onLanguageSelected);
	}

	public void setStatusCharset(Charset charset) {
		statusBar.setCharset(charset);
	}

	public void setStatusLanguage(LanguageDefinition language) {
		statusBar.setLanguage(language);
	}

	public void setStatusFileType(String fileType) {
		statusBar.setFileType(fileType);
	}

	public void setStatusDocumentStats(int length, int lines) {
		statusBar.setDocumentStats(length, lines);
	}

	public void setStatusCaretPosition(int line, int col, int pos) {
		statusBar.setCaretPosition(line, col, pos);
	}

	public void setStatusEolStyle(String eol) {
		statusBar.setEolStyle(eol);
	}

	public void setStatusOverwriteMode(boolean overwrite) {
		statusBar.setOverwriteMode(overwrite);
	}

	public int addEditorTab(String title, SpecialCharsTextPane textPane) {
		adjustingTabs = true;
		try {
			JScrollPane scrollPane = new JScrollPane(textPane);
			scrollPane.setRowHeaderView(new DiagnosticMargin(textPane));
			tabbedPane.addTab(title, scrollPane);
			int index = tabbedPane.getTabCount() - 1;
			tabbedPane.setTabComponentAt(index, createTabHeader(title, scrollPane));
			tabbedPane.setSelectedIndex(index);
			return index;
		} finally {
			adjustingTabs = false;
		}
	}

	public void updateTabTitle(int index, String title) {
		if (index < 0 || index >= tabbedPane.getTabCount()) {
			return;
		}
		tabbedPane.setTitleAt(index, title);
		Component header = tabbedPane.getTabComponentAt(index);
		if (header instanceof JPanel panel && panel.getComponentCount() > 0
				&& panel.getComponent(0) instanceof JLabel lbl) {
			lbl.setText(title);
		}
	}

	public void removeEditorTab(int index) {
		if (index >= 0 && index < tabbedPane.getTabCount()) {
			tabbedPane.removeTabAt(index);
		}
	}

	public int getSelectedTabIndex() {
		return tabbedPane.getSelectedIndex();
	}

	public void setSelectedTabIndex(int index) {
		if (index >= 0 && index < tabbedPane.getTabCount()) {
			tabbedPane.setSelectedIndex(index);
		}
	}

	private JPanel createTabHeader(String title, Component tabContent) {
		JPanel header = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
		header.setOpaque(false);

		JLabel titleLabel = new JLabel(title);
		titleLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));

		JButton closeButton = new JButton("×");
		closeButton.setMargin(new Insets(0, 3, 0, 3));
		closeButton.setPreferredSize(new Dimension(18, 18));
		closeButton.setBorderPainted(false);
		closeButton.setContentAreaFilled(false);
		closeButton.setFocusable(false);
		closeButton.setToolTipText("Fermer l'onglet (" + formatShortcutLabel(KeyEvent.VK_W, false, false) + ")");
		closeButton.addActionListener(e -> {
			int idx = tabbedPane.indexOfComponent(tabContent);
			if (idx >= 0) {
				onCloseTabRequested.accept(idx);
			}
		});

		header.add(titleLabel);
		header.add(closeButton);
		return header;
	}

	public void setShowSpecialCharsSelected(boolean selected) {
		if (specialCharsMenuItem != null) {
			specialCharsMenuItem.setSelected(selected);
		}
		if (specialCharsToggle != null) {
			specialCharsToggle.setSelected(selected);
		}
	}

	public boolean isShowSpecialCharsSelected() {
		return specialCharsToggle != null && specialCharsToggle.isSelected();
	}

	public void setLspEnabledSelected(boolean selected) {
		if (lspMenuItem != null) {
			lspMenuItem.setSelected(selected);
		}
		if (lspToggle != null) {
			lspToggle.setSelected(selected);
		}
	}

	public boolean isLspEnabledSelected() {
		return lspToggle != null && lspToggle.isSelected();
	}

	public void setExpandTabsSelected(boolean expand) {
		if (expandTabsMenuItem != null) {
			expandTabsMenuItem.setSelected(expand);
		}
		if (expandTabsToggle != null) {
			expandTabsToggle.setSelected(expand);
		}
	}

	public void setLspToggleEnabled(boolean enabled) {
		if (lspToggle != null) {
			lspToggle.setEnabled(enabled);
		}
		if (lspMenuItem != null) {
			lspMenuItem.setEnabled(enabled);
		}
	}

	public static KeyStroke menuShortcut(int keyCode) {
		int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
		return KeyStroke.getKeyStroke(keyCode, mask);
	}

	public static KeyStroke menuShortcutWithShift(int keyCode) {
		int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK;
		return KeyStroke.getKeyStroke(keyCode, mask);
	}

	public static KeyStroke menuShortcutWithAlt(int keyCode) {
		int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.ALT_DOWN_MASK;
		return KeyStroke.getKeyStroke(keyCode, mask);
	}

	private static String formatShortcutLabel(int keyCode, boolean shift, boolean alt) {
		String keyText = KeyEvent.getKeyText(keyCode);
		if (MAC_OS) {
			StringBuilder sb = new StringBuilder();
			if (shift) {
				sb.append("⇧");
			}
			if (alt) {
				sb.append("⌥");
			}
			sb.append("⌘").append(keyText);
			return sb.toString();
		}
		StringBuilder sb = new StringBuilder("Ctrl+");
		if (shift) {
			sb.append("Shift+");
		}
		if (alt) {
			sb.append("Alt+");
		}
		sb.append(keyText);
		return sb.toString();
	}

	public boolean isExpandTabsSelected() {
		return expandTabsToggle != null && expandTabsToggle.isSelected();
	}

	public void setOnNewTabRequested(Runnable onNewTabRequested) {
		this.onNewTabRequested = onNewTabRequested != null ? onNewTabRequested : () -> {
		};
	}

	public void setOnOpenRequested(Runnable onOpenRequested) {
		this.onOpenRequested = onOpenRequested != null ? onOpenRequested : () -> {
		};
	}

	public void setOnSaveRequested(Runnable onSaveRequested) {
		this.onSaveRequested = onSaveRequested != null ? onSaveRequested : () -> {
		};
	}

	public void setOnCloseTabRequested(IntConsumer onCloseTabRequested) {
		this.onCloseTabRequested = onCloseTabRequested != null ? onCloseTabRequested : idx -> {
		};
	}

	public void setOnTabChanged(IntConsumer onTabChanged) {
		this.onTabChanged = onTabChanged != null ? onTabChanged : idx -> {
		};
	}

	public void setOnSpecialCharsToggled(Consumer<Boolean> onSpecialCharsToggled) {
		this.onSpecialCharsToggled = onSpecialCharsToggled != null ? onSpecialCharsToggled : selected -> {
		};
	}

	public void setOnLspToggled(Consumer<Boolean> onLspToggled) {
		this.onLspToggled = onLspToggled != null ? onLspToggled : enabled -> {
		};
	}

	public void setOnExpandTabsToggled(Consumer<Boolean> onExpandTabsToggled) {
		this.onExpandTabsToggled = onExpandTabsToggled != null ? onExpandTabsToggled : expand -> {
		};
	}

	public void setOnUndoRequested(Runnable onUndoRequested) {
		this.onUndoRequested = onUndoRequested != null ? onUndoRequested : () -> {
		};
	}

	public void setOnRedoRequested(Runnable onRedoRequested) {
		this.onRedoRequested = onRedoRequested != null ? onRedoRequested : () -> {
		};
	}

	public void setUndoRedoEnabled(boolean canUndo, boolean canRedo) {
		if (undoMenuItem != null) {
			undoMenuItem.setEnabled(canUndo);
		}
		if (undoButton != null) {
			undoButton.setEnabled(canUndo);
		}
		if (redoMenuItem != null) {
			redoMenuItem.setEnabled(canRedo);
		}
		if (redoButton != null) {
			redoButton.setEnabled(canRedo);
		}
	}

	public void setOnPovrayRenderRequested(Runnable listener) {
		this.onPovrayRenderRequested = listener;
	}

	public void setOnPovraySnippetRequested(Consumer<String> listener) {
		this.onPovraySnippetRequested = listener;
	}

	public void setPovrayMenuEnabled(boolean enabled) {
		povrayMenu.setEnabled(enabled);
	}

	public void setOnFormatRequested(Runnable listener) {
		this.onFormatRequested = listener;
	}

	public void setFormatEnabled(boolean enabled) {
		if (formatMenuItem != null) {
			formatMenuItem.setEnabled(enabled);
		}
	}

}