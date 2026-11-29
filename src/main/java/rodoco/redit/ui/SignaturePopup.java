package rodoco.redit.ui;

import java.awt.Font;
import java.awt.IllegalComponentStateException;
import java.awt.Point;
import java.awt.Window;
import java.awt.geom.Rectangle2D;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JWindow;
import javax.swing.UIManager;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

import org.eclipse.lsp4j.ParameterInformation;
import org.eclipse.lsp4j.SignatureHelp;
import org.eclipse.lsp4j.SignatureInformation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SignaturePopup extends JWindow {

	private static final long serialVersionUID = 1L;
	private static final Logger LOGGER = LoggerFactory.getLogger(SignaturePopup.class);

	private final JLabel signatureLabel;

	public SignaturePopup(Window owner) {
		super(owner);
		setFocusableWindowState(false);

		signatureLabel = new JLabel();
		signatureLabel.setFont(new Font("Monospaced", Font.PLAIN, 13));
		signatureLabel.setOpaque(true);
		signatureLabel.setBackground(UIManager.getColor("ToolTip.background"));
		signatureLabel.setForeground(UIManager.getColor("ToolTip.foreground"));
		signatureLabel.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor")),
				BorderFactory.createEmptyBorder(4, 8, 4, 8)));
		add(signatureLabel);
	}

	public void showSignature(JTextComponent editor, SignatureHelp sigHelp) {
		if (sigHelp == null || sigHelp.getSignatures() == null || sigHelp.getSignatures()
			.isEmpty()) {
			hidePopup();
			return;
		}

		int activeSigIdx = sigHelp.getActiveSignature() != null ? sigHelp.getActiveSignature() : 0;
		if (activeSigIdx < 0 || activeSigIdx >= sigHelp.getSignatures()
			.size()) {
			activeSigIdx = 0;
		}

		SignatureInformation sig = sigHelp.getSignatures()
			.get(activeSigIdx);
		int activeParamIdx = sigHelp.getActiveParameter() != null ? sigHelp.getActiveParameter() : 0;

		signatureLabel.setText(formatSignatureHtml(sig, activeParamIdx));
		pack();

		try {
			if (!editor.isShowing()) {
				return;
			}
			Rectangle2D rect = editor.modelToView2D(editor.getCaretPosition());
			if (rect == null) {
				return;
			}
			Point screenLoc = editor.getLocationOnScreen();
			int x = screenLoc.x + (int) rect.getX();
			int y = screenLoc.y + (int) rect.getY() - getHeight() - 4;
			if (y < 0) {
				y = screenLoc.y + (int) (rect.getY() + rect.getHeight()) + 4;
			}

			setLocation(x, y);
			setVisible(true);
		} catch (BadLocationException | IllegalComponentStateException ex) {
			LOGGER.debug("Impossible de positionner la popup de signature", ex);
		}
	}

	public void hidePopup() {
		if (isVisible()) {
			setVisible(false);
		}
	}

	private String formatSignatureHtml(SignatureInformation sig, int activeParamIdx) {
		String label = sig.getLabel();
		List<ParameterInformation> params = sig.getParameters();

		if (params == null || activeParamIdx < 0 || activeParamIdx >= params.size()) {
			return "<html>" + escapeHtml(label) + "</html>";
		}

		ParameterInformation activeParam = params.get(activeParamIdx);
		int start = -1;
		int end = -1;

		if (activeParam.getLabel()
			.isRight()) {
			start = activeParam.getLabel()
				.getRight()
				.getFirst();
			end = activeParam.getLabel()
				.getRight()
				.getSecond();
		} else if (activeParam.getLabel()
			.isLeft()) {
			String paramText = activeParam.getLabel()
				.getLeft();
			start = label.indexOf(paramText);
			if (start >= 0) {
				end = start + paramText.length();
			}
		}

		if (start >= 0 && end <= label.length() && start < end) {
			String before = escapeHtml(label.substring(0, start));
			String current = escapeHtml(label.substring(start, end));
			String after = escapeHtml(label.substring(end));
			return "<html>" + before + "<b style='color:#FABD2F;'>" + current + "</b>" + after + "</html>";
		}

		return "<html>" + escapeHtml(label) + "</html>";
	}

	private String escapeHtml(String s) {
		return s.replace("&", "&amp;")
			.replace("<", "&lt;")
			.replace(">", "&gt;");
	}
}