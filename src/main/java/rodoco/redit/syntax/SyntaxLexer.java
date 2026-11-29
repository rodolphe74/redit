package rodoco.redit.syntax;

import java.io.IOException;
import java.io.Reader;

public interface SyntaxLexer {
	TokenSpan nextToken() throws IOException;

	void yyreset(Reader reader);
}