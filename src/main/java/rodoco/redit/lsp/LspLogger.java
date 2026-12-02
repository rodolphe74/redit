package rodoco.redit.lsp;

import java.io.Writer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LspLogger extends Writer {

	private static final Logger LOGGER = LoggerFactory.getLogger(LspLogger.class);
	private final StringBuilder buffer = new StringBuilder();

	@Override
	public void write(char[] cbuf, int off, int len) {
		for (int i = off; i < off + len; i++) {
			char c = cbuf[i];

			if (c == '\n') {
				if (!buffer.isEmpty()) {
					LOGGER.debug("[LSP] {}", buffer);
					buffer.setLength(0);
				}
			} else if (c != '\r') {
				buffer.append(c);
			}
		}
	}

	@Override
	public void flush() {
		if (!buffer.isEmpty()) {
			LOGGER.info("[LSP] {}", buffer);
			buffer.setLength(0);
		}
	}

	@Override
	public void close() {
		flush();
	}

}
