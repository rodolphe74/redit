package rodoco.redit.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.SortedMap;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSeparator;
import javax.swing.SwingConstants;

import rodoco.redit.syntax.LanguageDefinition;

public class StatusBar extends JPanel {

	private static final long serialVersionUID = 1L;

	private static final List<Charset> COMMON_CHARSETS = List.of(StandardCharsets.UTF_8,
			Charset.forName("windows-1252"), StandardCharsets.ISO_8859_1, StandardCharsets.UTF_16LE,
			StandardCharsets.UTF_16BE, StandardCharsets.US_ASCII);

	private final JLabel typeLabel = createSegmentLabel(LanguageDefinition.PLAINTEXT.getDisplayName());
	private final JLabel statsLabel = createSegmentLabel("longueur : 0   lignes : 1");
	private final JLabel caretLabel = createSegmentLabel("Ln : 1   Col : 1   Pos : 1");
	private final JLabel eolLabel = createSegmentLabel("LF");
	private final JLabel encodingLabel = createSegmentLabel(StandardCharsets.UTF_8.name());
	private final JLabel modeLabel = createSegmentLabel("INS");

	private Charset currentCharset = StandardCharsets.UTF_8;
	private LanguageDefinition currentLanguage = LanguageDefinition.PLAINTEXT;
	private Consumer<Charset> onEncodingSelected;
	private Consumer<LanguageDefinition> onLanguageSelected;

	public StatusBar() {
		setLayout(new BorderLayout());
		setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0x3C, 0x3F, 0x41)));

		JPanel leftPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		leftPanel.setOpaque(false);
		leftPanel.add(typeLabel);

		JPanel rightPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
		rightPanel.setOpaque(false);
		rightPanel.add(createVerticalSeparator());
		rightPanel.add(statsLabel);
		rightPanel.add(createVerticalSeparator());
		rightPanel.add(caretLabel);
		rightPanel.add(createVerticalSeparator());
		rightPanel.add(eolLabel);
		rightPanel.add(createVerticalSeparator());
		rightPanel.add(encodingLabel);
		rightPanel.add(createVerticalSeparator());
		rightPanel.add(modeLabel);

		add(leftPanel, BorderLayout.WEST);
		add(rightPanel, BorderLayout.EAST);

		configureFileTypePopup();
		configureEncodingPopup();
	}

	public void setOnEncodingSelected(Consumer<Charset> onEncodingSelected) {
		this.onEncodingSelected = onEncodingSelected;
	}

	public void setOnLanguageSelected(Consumer<LanguageDefinition> onLanguageSelected) {
		this.onLanguageSelected = onLanguageSelected;
	}

	public void setCharset(Charset charset) {
		this.currentCharset = (charset != null) ? charset : StandardCharsets.UTF_8;
		encodingLabel.setText(this.currentCharset.name());
	}

	public void setLanguage(LanguageDefinition language) {
		this.currentLanguage = (language != null) ? language : LanguageDefinition.PLAINTEXT;
		typeLabel.setText(this.currentLanguage.getDisplayName());
	}

	public void setFileType(String typeText) {
		if (typeText == null || typeText.isBlank()) {
			setLanguage(LanguageDefinition.PLAINTEXT);
			return;
		}
		LanguageDefinition matched = LanguageDefinition.fromId(typeText);
		if (matched != LanguageDefinition.PLAINTEXT || "plaintext".equalsIgnoreCase(typeText.trim())) {
			setLanguage(matched);
		} else {
			typeLabel.setText(typeText);
		}
	}

	public void setDocumentStats(int length, int lines) {
		statsLabel.setText("longueur : " + length + "   lignes : " + Math.max(1, lines));
	}

	public void setCaretPosition(int line, int col, int pos) {
		caretLabel.setText("Ln : " + line + "   Col : " + col + "   Pos : " + pos);
	}

	public void setEolStyle(String eol) {
		eolLabel.setText(eol != null ? eol : "LF");
	}

	public void setOverwriteMode(boolean overwrite) {
		modeLabel.setText(overwrite ? "OVR" : "INS");
	}

	private void configureFileTypePopup() {
		typeLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		typeLabel.setToolTipText("Cliquer pour changer le type de fichier");

		typeLabel.addMouseListener(new MouseAdapter() {
			@Override
			public void mousePressed(MouseEvent e) {
				if (e.isPopupTrigger() || e.getButton() == MouseEvent.BUTTON1) {
					showFileTypeMenu();
				}
			}

			@Override
			public void mouseReleased(MouseEvent e) {
				if (e.isPopupTrigger()) {
					showFileTypeMenu();
				}
			}
		});
	}

	private void showFileTypeMenu() {
		JPopupMenu popup = new JPopupMenu();

		for (LanguageDefinition lang : LanguageDefinition.all()) {
			popup.add(createFileTypeMenuItem(lang));
		}

		popup.show(typeLabel, 0, -popup.getPreferredSize().height);
	}

	private JMenuItem createFileTypeMenuItem(LanguageDefinition language) {
		boolean selected = language == currentLanguage;
		String label = selected ? "✓ " + language.getDisplayName() : "   " + language.getDisplayName();
		JMenuItem item = new JMenuItem(label);
		item.addActionListener(ev -> {
			setLanguage(language);
			if (onLanguageSelected != null) {
				onLanguageSelected.accept(language);
			}
		});
		return item;
	}

	private void configureEncodingPopup() {
		encodingLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		encodingLabel.setToolTipText("Cliquer pour changer l'encodage");

		encodingLabel.addMouseListener(new MouseAdapter() {
			@Override
			public void mousePressed(MouseEvent e) {
				if (e.isPopupTrigger() || e.getButton() == MouseEvent.BUTTON1) {
					showEncodingMenu();
				}
			}

			@Override
			public void mouseReleased(MouseEvent e) {
				if (e.isPopupTrigger()) {
					showEncodingMenu();
				}
			}
		});
	}

	private void showEncodingMenu() {
		JPopupMenu popup = new JPopupMenu();

		for (Charset cs : COMMON_CHARSETS) {
			popup.add(createEncodingMenuItem(cs));
		}

		popup.addSeparator();

		JMenu allMenu = new JMenu("Tous les encodages Java");
		SortedMap<String, Charset> available = Charset.availableCharsets();
		for (Charset cs : available.values()) {
			allMenu.add(createEncodingMenuItem(cs));
		}
		popup.add(allMenu);

		popup.show(encodingLabel, 0, -popup.getPreferredSize().height);
	}

	private JMenuItem createEncodingMenuItem(Charset charset) {
		boolean selected = charset.equals(currentCharset);
		String label = selected ? "✓ " + charset.name() : "   " + charset.name();
		JMenuItem item = new JMenuItem(label);
		item.addActionListener(ev -> {
			setCharset(charset);
			if (onEncodingSelected != null) {
				onEncodingSelected.accept(charset);
			}
		});
		return item;
	}

	private static JLabel createSegmentLabel(String text) {
		JLabel label = new JLabel(text);
		label.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
		return label;
	}

	private static JSeparator createVerticalSeparator() {
		JSeparator sep = new JSeparator(SwingConstants.VERTICAL);
		sep.setPreferredSize(new Dimension(2, 16));
		return sep;
	}
}