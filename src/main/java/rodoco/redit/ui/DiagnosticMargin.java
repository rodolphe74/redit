package rodoco.redit.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.ToolTipManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;

import org.eclipse.lsp4j.Diagnostic;
import org.eclipse.lsp4j.DiagnosticSeverity;

public class DiagnosticMargin extends JComponent {

	private static final long serialVersionUID = 1L;

	private static final int BADGE_COL_WIDTH = 16;
	private static final int LEFT_PADDING = 4;
	private static final int RIGHT_PADDING = 8;
	private static final int MIN_DIGITS = 3;

	private static final Color BG_COLOR = new Color(0x25272B);
	private static final Color BORDER_COLOR = new Color(0x36393F);
	private static final Color LINE_NUM_COLOR = new Color(0x7A828E);
	private static final Color ACTIVE_LINE_NUM_COLOR = new Color(0xD0D7DE);
	private static final Color ERROR_COLOR = new Color(0xF14C4C);
	private static final Color WARNING_COLOR = new Color(0xCCA700);

	private final SpecialCharsTextPane textPane;
	private final Font badgeFont = new Font("Monospaced", Font.BOLD, 12);
	private final Font lineNumberFont = new Font("Monospaced", Font.PLAIN, 12);

	private List<Diagnostic> diagnostics = List.of();
	private final Map<Integer, List<Diagnostic>> diagnosticsByLine = new HashMap<>();
	private final Map<Integer, Rectangle2D> markerBoundsByLine = new HashMap<>();
	private int lastDigitCount = MIN_DIGITS;

	public DiagnosticMargin(SpecialCharsTextPane textPane) {
		this.textPane = textPane;
		setFont(lineNumberFont);
		updatePreferredWidth();
		ToolTipManager.sharedInstance()
			.registerComponent(this);

		textPane.getDocument()
			.addDocumentListener(new DocumentListener() {
				@Override
				public void insertUpdate(DocumentEvent e) {
					onDocumentChanged();
				}

				@Override
				public void removeUpdate(DocumentEvent e) {
					onDocumentChanged();
				}

				@Override
				public void changedUpdate(DocumentEvent e) {
					repaint();
				}
			});

		textPane.addCaretListener(e -> repaint());
	}

	private void onDocumentChanged() {
		updatePreferredWidth();
		revalidate();
		repaint();
	}

	private void updatePreferredWidth() {
		int lineCount = Math.max(1, textPane.getDocument()
			.getDefaultRootElement()
			.getElementCount());
		int digits = Math.max(MIN_DIGITS, String.valueOf(lineCount)
			.length());
		if (digits != lastDigitCount || getPreferredSize().width <= 0) {
			lastDigitCount = digits;
			int width = computeMarginWidth(digits);
			setPreferredSize(new Dimension(width, Math.max(textPane.getHeight(), 100)));
		}
	}

	private int computeMarginWidth(int digits) {
		FontMetrics fm = getFontMetrics(lineNumberFont);
		int digitsWidth = fm.stringWidth("0".repeat(digits));
		return LEFT_PADDING + BADGE_COL_WIDTH + digitsWidth + RIGHT_PADDING;
	}

	public void setDiagnostics(List<Diagnostic> diagnostics) {
		this.diagnostics = diagnostics != null ? diagnostics : List.of();
		rebuildIndex();
		revalidate();
		repaint();
		SwingUtilities.invokeLater(() -> {
			revalidate();
			repaint();
		});
	}

	private void rebuildIndex() {
		diagnosticsByLine.clear();
		for (Diagnostic diag : this.diagnostics) {
			if (diag == null || diag.getRange() == null || diag.getRange()
				.getStart() == null) {
				continue;
			}
			DiagnosticSeverity sev = diag.getSeverity();
			if (sev != DiagnosticSeverity.Error && sev != DiagnosticSeverity.Warning) {
				continue;
			}
			int line = Math.max(0, diag.getRange()
				.getStart()
				.getLine());
			diagnosticsByLine.computeIfAbsent(line, k -> new ArrayList<>())
				.add(diag);
		}
	}

	@Override
	public Dimension getPreferredSize() {
		int lineCount = Math.max(1, textPane.getDocument()
			.getDefaultRootElement()
			.getElementCount());
		int digits = Math.max(MIN_DIGITS, String.valueOf(lineCount)
			.length());
		int w = computeMarginWidth(digits);
		int h = Math.max(textPane.getHeight(), 100);
		return new Dimension(w, h);
	}

	@Override
	protected void paintComponent(Graphics g) {
		super.paintComponent(g);
		Graphics2D g2 = (Graphics2D) g.create();
		try {
			g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

			int width = getWidth();
			int height = getHeight();

			g2.setColor(BG_COLOR);
			g2.fillRect(0, 0, width, height);

			g2.setColor(BORDER_COLOR);
			g2.drawLine(width - 1, 0, width - 1, height);

			markerBoundsByLine.clear();

			Element root = textPane.getDocument()
				.getDefaultRootElement();
			int lineCount = root.getElementCount();
			int caretLine = root.getElementIndex(textPane.getCaretPosition());

			FontMetrics numFm = g2.getFontMetrics(lineNumberFont);
			FontMetrics badgeFm = g2.getFontMetrics(badgeFont);

			Rectangle clip = g2.getClipBounds();
			int startLine = 0;
			int endLine = lineCount - 1;
			if (clip != null) {
				int startOffset = textPane.viewToModel2D(new java.awt.Point(0, clip.y));
				int endOffset = textPane.viewToModel2D(new java.awt.Point(0, clip.y + clip.height));
				if (startOffset >= 0) {
					startLine = Math.max(0, root.getElementIndex(startOffset) - 1);
				}
				if (endOffset >= 0) {
					endLine = Math.min(lineCount - 1, root.getElementIndex(endOffset) + 1);
				}
			}

			for (int line = startLine; line <= endLine; line++) {
				int lineStartOffset = root.getElement(line)
					.getStartOffset();
				Rectangle2D viewRect = textPane.modelToView2D(lineStartOffset);
				if (viewRect == null) {
					continue;
				}

				int yTop = (int) viewRect.getY();
				int lineHeight = Math.max((int) viewRect.getHeight(), numFm.getHeight());

				// 1. Numéro de ligne (aligné à droite)
				String lineText = String.valueOf(line + 1);
				int numWidth = numFm.stringWidth(lineText);
				int numX = width - RIGHT_PADDING - numWidth;
				int numBaselineY = yTop + ((lineHeight - numFm.getHeight()) / 2) + numFm.getAscent();

				g2.setFont(lineNumberFont);
				g2.setColor(line == caretLine ? ACTIVE_LINE_NUM_COLOR : LINE_NUM_COLOR);
				g2.drawString(lineText, numX, numBaselineY);

				// 2. Badge E / W éventuel (à gauche)
				List<Diagnostic> lineDiags = diagnosticsByLine.get(line);
				if (lineDiags != null && !lineDiags.isEmpty()) {
					boolean hasError = lineDiags.stream()
						.anyMatch(d -> d.getSeverity() == DiagnosticSeverity.Error);
					String badge = hasError ? "E" : "W";
					Color color = hasError ? ERROR_COLOR : WARNING_COLOR;

					int badgeWidth = badgeFm.stringWidth(badge);
					int badgeX = LEFT_PADDING + Math.max(0, (BADGE_COL_WIDTH - badgeWidth) / 2);
					int badgeBaselineY = yTop + ((lineHeight - badgeFm.getHeight()) / 2) + badgeFm.getAscent();

					g2.setFont(badgeFont);
					g2.setColor(color);
					g2.drawString(badge, badgeX, badgeBaselineY);

					markerBoundsByLine.put(line, new Rectangle2D.Double(0, yTop, width, lineHeight));
				}
			}
		} catch (BadLocationException ignored) {
		} finally {
			g2.dispose();
		}
	}

	@Override
	public String getToolTipText(MouseEvent event) {
		int y = event.getY();
		for (Map.Entry<Integer, Rectangle2D> entry : markerBoundsByLine.entrySet()) {
			if (entry.getValue()
				.contains(event.getX(), y)) {
				List<Diagnostic> diags = diagnosticsByLine.get(entry.getKey());
				if (diags != null && !diags.isEmpty()) {
					return formatTooltip(diags);
				}
			}
		}
		return null;
	}

	private String formatTooltip(List<Diagnostic> diags) {
		StringBuilder sb = new StringBuilder("<html>");
		for (int i = 0; i < diags.size(); i++) {
			Diagnostic d = diags.get(i);
			String tag = d.getSeverity() == DiagnosticSeverity.Error ? "[Error]" : "[Warning]";
			if (i > 0) {
				sb.append("<br>");
			}
			sb.append("<b>")
				.append(tag)
				.append("</b> ")
				.append(escapeHtml(d.getMessage()));
		}
		sb.append("</html>");
		return sb.toString();
	}

	private String escapeHtml(String text) {
		if (text == null) {
			return "";
		}
		return text.replace("&", "&amp;")
			.replace("<", "&lt;")
			.replace(">", "&gt;");
	}

	public static DiagnosticMargin findInScrollPane(Component comp) {
		if (comp instanceof javax.swing.JScrollPane sp && sp.getRowHeader() != null) {
			Component view = sp.getRowHeader()
				.getView();
			if (view instanceof DiagnosticMargin margin) {
				return margin;
			}
		}
		return null;
	}
}