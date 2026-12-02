package rodoco.redit.service;

import java.awt.Color;
import java.io.IOException;
import java.io.StringReader;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

public class JFlexSyntaxHighlightingService {

	private static final Logger LOGGER = LoggerFactory.getLogger(JFlexSyntaxHighlightingService.class);

	private final Map<TokenType, SimpleAttributeSet> styles = new EnumMap<>(TokenType.class);
	private boolean darkTheme = true;
	private int styleApplyDepth = 0;

	public JFlexSyntaxHighlightingService() {
		configurePalette(true);
	}

	public void setDarkTheme(boolean darkTheme) {
		if (this.darkTheme != darkTheme) {
			this.darkTheme = darkTheme;
			configurePalette(darkTheme);
		}
	}

	public boolean isSupportedLanguage(String languageId) {
		if (languageId == null) {
			return false;
		}
		return switch (languageId.toLowerCase(Locale.ROOT)) {
		case "c", "cpp", "xml", "json", "cmake", "povray" -> true;
		default -> false;
		};
	}

	public void highlight(StyledDocument doc, LanguageDefinition language) {
		if (doc == null) {
			return;
		}
		int length = doc.getLength();
		if (length == 0) {
			return;
		}

		SyntaxLexer lexer = (language != null) ? language.createLexer() : null;
		styleApplyDepth++;
		try {
			if (lexer == null) {
				doc.setCharacterAttributes(0, length, styles.get(TokenType.PLAIN), true);
				return;
			}

			String text = doc.getText(0, length);
			doc.setCharacterAttributes(0, length, styles.get(TokenType.PLAIN), true);

			lexer.yyreset(new StringReader(text));
			TokenSpan token;
			while ((token = lexer.nextToken()) != null) {
				if (token.type() == TokenType.PLAIN || token.length() <= 0) {
					continue;
				}
				int offset = Math.max(0, Math.min(token.offset(), length));
				int spanLen = Math.min(token.length(), length - offset);
				if (spanLen > 0) {
					AttributeSet attrs = styles.get(token.type());
					if (attrs != null) {
						doc.setCharacterAttributes(offset, spanLen, attrs, true);
					}
				}
			}
		} catch (BadLocationException | IOException ex) {
			LOGGER.error("Erreur lors de la coloration syntaxique JFlex ({})",
					language != null ? language.getId() : "null", ex);
		} finally {
			styleApplyDepth = Math.max(0, styleApplyDepth - 1);
		}
	}

	public void highlight(StyledDocument doc, String languageId) {
		highlight(doc, LanguageDefinition.fromId(languageId));
	}

	private void configurePalette(boolean dark) {
		styles.clear();
		if (dark) {
			putStyle(TokenType.PLAIN, new Color(212, 212, 212), false, false);
			putStyle(TokenType.KEYWORD, new Color(86, 156, 214), true, false);
			putStyle(TokenType.TYPE, new Color(78, 201, 176), false, false);
			putStyle(TokenType.STRING, new Color(206, 145, 120), false, false);
			putStyle(TokenType.NUMBER, new Color(181, 206, 168), false, false);
			putStyle(TokenType.COMMENT, new Color(106, 153, 85), false, true);
			putStyle(TokenType.PREPROCESSOR, new Color(197, 134, 192), false, false);
			putStyle(TokenType.TAG, new Color(86, 156, 214), false, false);
			putStyle(TokenType.ATTRIBUTE, new Color(156, 220, 254), false, false);
			putStyle(TokenType.PUNCTUATION, new Color(212, 212, 212), false, false);
			putStyle(TokenType.OPERATOR, new Color(212, 212, 212), false, false);
		} else {
			putStyle(TokenType.PLAIN, new Color(30, 30, 30), false, false);
			putStyle(TokenType.KEYWORD, new Color(0, 0, 255), true, false);
			putStyle(TokenType.TYPE, new Color(38, 127, 153), false, false);
			putStyle(TokenType.STRING, new Color(163, 21, 21), false, false);
			putStyle(TokenType.NUMBER, new Color(9, 134, 88), false, false);
			putStyle(TokenType.COMMENT, new Color(0, 128, 0), false, true);
			putStyle(TokenType.PREPROCESSOR, new Color(175, 0, 219), false, false);
			putStyle(TokenType.TAG, new Color(128, 0, 0), false, false);
			putStyle(TokenType.ATTRIBUTE, new Color(255, 0, 0), false, false);
			putStyle(TokenType.PUNCTUATION, new Color(30, 30, 30), false, false);
			putStyle(TokenType.OPERATOR, new Color(30, 30, 30), false, false);
		}
	}

	private void putStyle(TokenType type, Color color, boolean bold, boolean italic) {
		SimpleAttributeSet set = new SimpleAttributeSet();
		StyleConstants.setForeground(set, color);
		StyleConstants.setBold(set, bold);
		StyleConstants.setItalic(set, italic);
		styles.put(type, set);
	}

	public boolean isApplyingStyles() {
		return styleApplyDepth > 0;
	}
}