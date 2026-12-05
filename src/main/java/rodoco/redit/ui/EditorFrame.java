package rodoco.redit.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.Taskbar;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.ActionMap;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JToggleButton;
import javax.swing.JToolBar;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.text.JTextComponent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.completion.PovrayCompletionProvider;
import rodoco.redit.completion.PovrayInsertMenu;
import rodoco.redit.syntax.LanguageDefinition;

public class EditorFrame extends JFrame {

	private static final long serialVersionUID = 1L;
	private static final Logger LOGGER = LoggerFactory.getLogger(EditorFrame.class);
	private static final boolean MAC_OS = System.getProperty("os.name", "")
		.toLowerCase()
		.contains("mac");
	private static final String DEFAULT_ICON_RESOURCE = "/typewriter_round.png";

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
	private JMenuItem cutMenuItem;
	private JMenuItem copyMenuItem;
	private JMenuItem pasteMenuItem;
	private JMenuItem selectAllMenuItem;
	private JButton undoButton;
	private JButton redoButton;
	private final JMenu povrayMenu = new JMenu("POV-Ray");
	private Consumer<String> onPovraySnippetRequested;
	private Runnable onPovrayRenderRequested;
	private Runnable onFormatRequested;
	private JMenuItem formatMenuItem;
	private JMenuItem settingsMenuItem;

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
	private Runnable onSettingsRequested = () -> {
	};

	public EditorFrame() {
		this(750, 520, null, null);
	}

	public EditorFrame(int width, int height, Integer x, Integer y) {
		setTitle("Redit — Nouveau document");
		setSize(width, height);
		setMinimumSize(new Dimension(480, 320));
		setDefaultCloseOperation(EXIT_ON_CLOSE);

		if (x != null && y != null) {
			setLocation(x, y);
		} else {
			setLocationRelativeTo(null);
		}

		loadDefaultAppIcon();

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

	private void loadDefaultAppIcon() {
		BufferedImage icon = loadPngFromClasspath(DEFAULT_ICON_RESOURCE);
		if (icon != null) {
			setAppIcon(icon);
		}
	}

	private BufferedImage loadPngFromClasspath(String resourcePath) {
		try (InputStream in = EditorFrame.class.getResourceAsStream(resourcePath)) {
			if (in == null) {
				return null;
			}
			return ImageIO.read(in);
		} catch (Exception ex) {
			LOGGER.debug("Impossible de charger l'icône depuis le classpath ({})", resourcePath, ex);
			return null;
		}
	}

	public void setAppIcon(Path pngPath) {
		if (pngPath == null || !Files.isRegularFile(pngPath)) {
			return;
		}
		try (InputStream in = Files.newInputStream(pngPath)) {
			BufferedImage image = ImageIO.read(in);
			if (image != null) {
				setAppIcon(image);
			}
		} catch (Exception ex) {
			LOGGER.warn("Impossible de charger l'icône PNG depuis {}", pngPath, ex);
		}
	}

	public void setAppIcon(BufferedImage baseImage) {
		if (baseImage == null) {
			return;
		}
		List<Image> variants = List.of(baseImage, baseImage.getScaledInstance(256, 256, Image.SCALE_SMOOTH),
				baseImage.getScaledInstance(128, 128, Image.SCALE_SMOOTH),
				baseImage.getScaledInstance(64, 64, Image.SCALE_SMOOTH),
				baseImage.getScaledInstance(32, 32, Image.SCALE_SMOOTH),
				baseImage.getScaledInstance(16, 16, Image.SCALE_SMOOTH));
		setIconImages(variants);
		setIconImage(baseImage);

		try {
			Taskbar taskbar = Taskbar.getTaskbar();
			if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
				taskbar.setIconImage(baseImage);
			}
		} catch (Exception ex) {
			LOGGER.debug("Mise à jour de l'icône Taskbar non supportée ou ignorée", ex);
		}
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

		cutMenuItem = new JMenuItem("Couper");
		cutMenuItem.setAccelerator(menuShortcut(KeyEvent.VK_X));
		cutMenuItem.setToolTipText("Couper (" + formatShortcutLabel(KeyEvent.VK_X, false, false) + ")");
		cutMenuItem.addActionListener(e -> {
			SpecialCharsTextPane editor = getActiveEditor();
			if (editor != null) {
				editor.cut();
			}
		});

		copyMenuItem = new JMenuItem("Copier");
		copyMenuItem.setAccelerator(menuShortcut(KeyEvent.VK_C));
		copyMenuItem.setToolTipText("Copier (" + formatShortcutLabel(KeyEvent.VK_C, false, false) + ")");
		copyMenuItem.addActionListener(e -> {
			SpecialCharsTextPane editor = getActiveEditor();
			if (editor != null) {
				editor.copy();
			}
		});

		pasteMenuItem = new JMenuItem("Coller");
		pasteMenuItem.setAccelerator(menuShortcut(KeyEvent.VK_V));
		pasteMenuItem.setToolTipText("Coller (" + formatShortcutLabel(KeyEvent.VK_V, false, false) + ")");
		pasteMenuItem.addActionListener(e -> {
			SpecialCharsTextPane editor = getActiveEditor();
			if (editor != null) {
				editor.paste();
			}
		});

		selectAllMenuItem = new JMenuItem("Tout sélectionner");
		selectAllMenuItem.setAccelerator(menuShortcut(KeyEvent.VK_A));
		selectAllMenuItem
			.setToolTipText("Tout sélectionner (" + formatShortcutLabel(KeyEvent.VK_A, false, false) + ")");
		selectAllMenuItem.addActionListener(e -> {
			SpecialCharsTextPane editor = getActiveEditor();
			if (editor != null) {
				editor.requestFocusInWindow();
				editor.selectAll();
			}
		});

		formatMenuItem = new JMenuItem("Formater le document");
		formatMenuItem.setAccelerator(menuShortcutWithAlt(KeyEvent.VK_L));
		formatMenuItem.setToolTipText("Formater le document (" + formatShortcutLabel(KeyEvent.VK_L, false, true) + ")");
		formatMenuItem.addActionListener(e -> {
			if (onFormatRequested != null) {
				onFormatRequested.run();
			}
		});

		JMenu editMenu = new JMenu("Édition");
		editMenu.add(undoMenuItem);
		editMenu.add(redoMenuItem);
		editMenu.addSeparator();
		editMenu.add(cutMenuItem);
		editMenu.add(copyMenuItem);
		editMenu.add(pasteMenuItem);
		editMenu.addSeparator();
		editMenu.add(selectAllMenuItem);
		editMenu.addSeparator();
		editMenu.add(formatMenuItem);
		settingsMenuItem = new JMenuItem("Configuration...");
		settingsMenuItem.addActionListener(e -> onSettingsRequested.run());
		editMenu.addSeparator();
		editMenu.add(settingsMenuItem);

		editMenu.addMenuListener(new MenuListener() {
			@Override
			public void menuSelected(MenuEvent e) {
				updateClipboardMenuState(getActiveEditor(), cutMenuItem, copyMenuItem, pasteMenuItem,
						selectAllMenuItem);
			}

			@Override
			public void menuDeselected(MenuEvent e) {
			}

			@Override
			public void menuCanceled(MenuEvent e) {
			}
		});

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

	private JPopupMenu createEditorContextMenu(SpecialCharsTextPane editor) {
		JPopupMenu popup = new JPopupMenu();

		JMenuItem ctxUndo = new JMenuItem("Annuler");
		ctxUndo.setAccelerator(menuShortcut(KeyEvent.VK_Z));
		ctxUndo.addActionListener(e -> onUndoRequested.run());

		JMenuItem ctxRedo = new JMenuItem("Rétablir");
		ctxRedo.setAccelerator(menuShortcut(KeyEvent.VK_Y));
		ctxRedo.addActionListener(e -> onRedoRequested.run());

		JMenuItem ctxCut = new JMenuItem("Couper");
		ctxCut.setAccelerator(menuShortcut(KeyEvent.VK_X));
		ctxCut.addActionListener(e -> editor.cut());

		JMenuItem ctxCopy = new JMenuItem("Copier");
		ctxCopy.setAccelerator(menuShortcut(KeyEvent.VK_C));
		ctxCopy.addActionListener(e -> editor.copy());

		JMenuItem ctxPaste = new JMenuItem("Coller");
		ctxPaste.setAccelerator(menuShortcut(KeyEvent.VK_V));
		ctxPaste.addActionListener(e -> editor.paste());

		JMenuItem ctxSelectAll = new JMenuItem("Tout sélectionner");
		ctxSelectAll.setAccelerator(menuShortcut(KeyEvent.VK_A));
		ctxSelectAll.addActionListener(e -> {
			editor.requestFocusInWindow();
			editor.selectAll();
		});

		JMenuItem ctxFormat = new JMenuItem("Formater le document");
		ctxFormat.setAccelerator(menuShortcutWithAlt(KeyEvent.VK_L));
		ctxFormat.addActionListener(e -> {
			if (onFormatRequested != null) {
				onFormatRequested.run();
			}
		});

		popup.add(ctxUndo);
		popup.add(ctxRedo);
		popup.addSeparator();
		popup.add(ctxCut);
		popup.add(ctxCopy);
		popup.add(ctxPaste);
		popup.addSeparator();
		popup.add(ctxSelectAll);
		popup.addSeparator();
		popup.add(ctxFormat);

		popup.addPopupMenuListener(new PopupMenuListener() {
			@Override
			public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
				ctxUndo.setEnabled(undoMenuItem != null && undoMenuItem.isEnabled());
				ctxRedo.setEnabled(redoMenuItem != null && redoMenuItem.isEnabled());
				ctxFormat.setEnabled(formatMenuItem != null && formatMenuItem.isEnabled());
				updateClipboardMenuState(editor, ctxCut, ctxCopy, ctxPaste, ctxSelectAll);
			}

			@Override
			public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
			}

			@Override
			public void popupMenuCanceled(PopupMenuEvent e) {
			}
		});

		return popup;
	}

	private void updateClipboardMenuState(JTextComponent editor, JMenuItem cutItem, JMenuItem copyItem,
			JMenuItem pasteItem, JMenuItem selectAllItem) {
		if (editor == null) {
			cutItem.setEnabled(false);
			copyItem.setEnabled(false);
			pasteItem.setEnabled(false);
			selectAllItem.setEnabled(false);
			return;
		}
		boolean editable = editor.isEditable() && editor.isEnabled();
		boolean hasSelection = editor.getSelectionStart() != editor.getSelectionEnd();
		cutItem.setEnabled(editable && hasSelection);
		copyItem.setEnabled(hasSelection);
		pasteItem.setEnabled(editable && hasClipboardText());
		selectAllItem.setEnabled(editor.getDocument()
			.getLength() > 0);
	}

	private boolean hasClipboardText() {
		try {
			return Toolkit.getDefaultToolkit()
				.getSystemClipboard()
				.isDataFlavorAvailable(DataFlavor.stringFlavor);
		} catch (Exception ex) {
			return true;
		}
	}

	public SpecialCharsTextPane getActiveEditor() {
		Component selected = tabbedPane.getSelectedComponent();
		if (selected instanceof JScrollPane scrollPane) {
			JViewport viewport = scrollPane.getViewport();
			if (viewport != null && viewport.getView() instanceof SpecialCharsTextPane textPane) {
				return textPane;
			}
		}
		return null;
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
		root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
			.put(menuShortcut(KeyEvent.VK_W), "close-tab");
		root.getActionMap()
			.put("close-tab", new AbstractAction() {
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
			JPopupMenu contextMenu = createEditorContextMenu(textPane);
			textPane.setComponentPopupMenu(contextMenu);
			textPane.addMouseListener(new java.awt.event.MouseAdapter() {
				@Override
				public void mousePressed(java.awt.event.MouseEvent e) {
					maybeShowPopup(e);
				}

				@Override
				public void mouseReleased(java.awt.event.MouseEvent e) {
					maybeShowPopup(e);
				}

				private void maybeShowPopup(MouseEvent e) {
					boolean isSecondaryButton = e.isPopupTrigger() || SwingUtilities.isRightMouseButton(e)
							|| e.getButton() == MouseEvent.BUTTON3 || e.getButton() == MouseEvent.BUTTON2;
					boolean isCmdOrCtrlClick = (e.getButton() == MouseEvent.BUTTON1)
							&& (e.isMetaDown() || e.isControlDown());

					if (isSecondaryButton || isCmdOrCtrlClick) {
						if (!textPane.hasFocus()) {
							textPane.requestFocusInWindow();
						}
						contextMenu.show(e.getComponent(), e.getX(), e.getY());
					}
				}

			});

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

	public int addImageTab(String title, Path imagePath) {
		adjustingTabs = true;
		try {
			ImagePanel imagePanel = new ImagePanel(imagePath);
			JScrollPane scrollPane = new JScrollPane(imagePanel);
			scrollPane.getVerticalScrollBar()
				.setUnitIncrement(16);
			scrollPane.getHorizontalScrollBar()
				.setUnitIncrement(16);

			imagePanel.addMouseListener(new java.awt.event.MouseAdapter() {
				@Override
				public void mousePressed(MouseEvent e) {
					imagePanel.requestFocusInWindow();
				}
			});

			tabbedPane.addTab(title, scrollPane);
			int index = tabbedPane.getTabCount() - 1;
			tabbedPane.setTabComponentAt(index, createTabHeader(title, scrollPane));
			tabbedPane.setSelectedIndex(index);

			SwingUtilities.invokeLater(imagePanel::requestFocusInWindow);
			return index;
		} finally {
			adjustingTabs = false;
		}
	}

	private static final class ImagePanel extends JPanel {

		private static final long serialVersionUID = 1L;
		private final BufferedImage image;
		private boolean fitToWindow = false;

		private ImagePanel(Path imagePath) {
			BufferedImage loaded = null;
			if (imagePath != null && Files.isRegularFile(imagePath)) {
				try (InputStream in = Files.newInputStream(imagePath)) {
					loaded = ImageIO.read(in);
				} catch (Exception ex) {
					LOGGER.warn("Impossible de charger l'image de rendu : {}", imagePath, ex);
				}
			}
			this.image = loaded;
			setFocusable(true);
			bindSpaceKey();
		}

		private void bindSpaceKey() {
			InputMap im = getInputMap(JComponent.WHEN_FOCUSED);
			ActionMap am = getActionMap();
			im.put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "toggle-fit-to-window");
			am.put("toggle-fit-to-window", new AbstractAction() {
				@Override
				public void actionPerformed(ActionEvent e) {
					if (image != null) {
						fitToWindow = !fitToWindow;
						revalidate();
						repaint();
					}
				}
			});
		}

		private Dimension computeTargetSize() {
			if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
				return new Dimension(400, 300);
			}
			int imgW = image.getWidth();
			int imgH = image.getHeight();

			if (!fitToWindow) {
				return new Dimension(imgW, imgH);
			}

			int availW = getWidth();
			int availH = getHeight();
			Container parent = getParent();
			if (parent instanceof JViewport viewport) {
				Dimension extent = viewport.getExtentSize();
				if (extent.width > 0 && extent.height > 0) {
					availW = extent.width;
					availH = extent.height;
				}
			}

			if (availW <= 0 || availH <= 0) {
				return new Dimension(imgW, imgH);
			}

			double scale = Math.min((double) availW / imgW, (double) availH / imgH);
			int drawW = Math.max(1, (int) Math.round(imgW * scale));
			int drawH = Math.max(1, (int) Math.round(imgH * scale));
			return new Dimension(drawW, drawH);
		}

		@Override
		public Dimension getPreferredSize() {
			return computeTargetSize();
		}

		@Override
		protected void paintComponent(Graphics g) {
			super.paintComponent(g);
			if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
				return;
			}

			Dimension target = computeTargetSize();
			int drawW = target.width;
			int drawH = target.height;
			int x = Math.max(0, (getWidth() - drawW) / 2);
			int y = Math.max(0, (getHeight() - drawH) / 2);

			Graphics2D g2 = (Graphics2D) g.create();
			try {
				g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
						fitToWindow ? RenderingHints.VALUE_INTERPOLATION_BILINEAR
								: RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
				g2.drawImage(image, x, y, drawW, drawH, this);
			} finally {
				g2.dispose();
			}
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
		int mask = Toolkit.getDefaultToolkit()
			.getMenuShortcutKeyMaskEx();
		return KeyStroke.getKeyStroke(keyCode, mask);
	}

	public static KeyStroke menuShortcutWithShift(int keyCode) {
		int mask = Toolkit.getDefaultToolkit()
			.getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK;
		return KeyStroke.getKeyStroke(keyCode, mask);
	}

	public static KeyStroke menuShortcutWithAlt(int keyCode) {
		int mask = Toolkit.getDefaultToolkit()
			.getMenuShortcutKeyMaskEx() | InputEvent.ALT_DOWN_MASK;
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
			sb.append("⌘")
				.append(keyText);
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

	public void setOnSettingsRequested(Runnable onSettingsRequested) {
		this.onSettingsRequested = onSettingsRequested != null ? onSettingsRequested : () -> {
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