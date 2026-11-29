package rodoco.redit.syntax;

public record TokenSpan(int offset, int length, TokenType type) {
}