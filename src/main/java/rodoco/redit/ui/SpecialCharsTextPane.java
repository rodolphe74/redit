package rodoco.redit.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.geom.Rectangle2D;

import javax.swing.JTextPane;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import javax.swing.text.TabSet;
import javax.swing.text.TabStop;

public class SpecialCharsTextPane extends JTextPane {

	private static final long serialVersionUID = 6371480687519098749L;
	private static final int TAB_SIZE = 4;

	private int tabSize = TAB_SIZE;
	private boolean showSpecialChars = false;
	private boolean updatingTabSize = false;

	@Override
	public void setFont(Font font) {
		super.setFont(font);
		if (font != null) {
			updateTabSize(tabSize);
		}
	}

	@Override
	public void setDocument(Document doc) {
		super.setDocument(doc);
		if (getFont() != null) {
			updateTabSize(tabSize);
		}
	}

	public boolean isUpdatingTabSize() {
		return updatingTabSize;
	}

	public void updateTabSize(int charactersPerTab) {
		Font font = getFont();
		StyledDocument doc = getStyledDocument();
		if (font == null || doc == null || updatingTabSize) {
			return;
		}

		FontMetrics fm = getFontMetrics(font);
		int charWidth = fm.charWidth(' ');
		int tabWidth = charWidth * charactersPerTab;

		TabStop[] tabs = new TabStop[100];
		for (int i = 0; i < tabs.length; i++) {
			tabs[i] = new TabStop((i + 1) * tabWidth);
		}

		TabSet tabSet = new TabSet(tabs);
		SimpleAttributeSet attributes = new SimpleAttributeSet();
		StyleConstants.setTabSet(attributes, tabSet);

		updatingTabSize = true;
		try {
			doc.setParagraphAttributes(0, doc.getLength(), attributes, false);
		} finally {
			updatingTabSize = false;
		}
	}

	public void setShowSpecialChars(boolean show) {
		this.showSpecialChars = show;
		repaint();
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		if (showSpecialChars) {
			paintSpecialChars(g);
		}
	}

	private void paintSpecialChars(Graphics g) {
		Document doc = getDocument();
		if (doc == null || doc.getLength() <= 0) {
			return;
		}
		try {
			String text = doc.getText(0, doc.getLength());

			for (int i = 0; i < text.length(); i++) {
				char c = text.charAt(i);
				String glyph = switch (c) {
				case ' ' -> "·";
				case '\t' -> "→";
				case '\n' -> "¶";
				default -> null;
				};

				if (glyph == null) {
					continue;
				}

				Rectangle2D r = modelToView2D(i);
				if (r == null) {
					continue;
				}

				Color old = g.getColor();
				g.setColor(Color.ORANGE);
				g.drawString(glyph, (int) r.getX(), (int) (r.getY() + r.getHeight() - 3));
				g.setColor(old);
			}
		} catch (BadLocationException ex) {
			ex.printStackTrace();
		}
	}

	public int getTabSize() {
		return tabSize;
	}

	public void setTabSize(int tabSize) {
		if (tabSize >= 1 && tabSize <= 16) {
			this.tabSize = tabSize;
			updateTabSize(this.tabSize);
		}
	}

	public boolean isShowSpecialChars() {
		return showSpecialChars;
	}

}