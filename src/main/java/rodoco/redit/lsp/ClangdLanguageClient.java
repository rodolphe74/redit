package rodoco.redit.lsp;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.eclipse.lsp4j.MessageActionItem;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.eclipse.lsp4j.ShowMessageRequestParams;
import org.eclipse.lsp4j.services.LanguageClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClangdLanguageClient implements LanguageClient {

	private static final Logger LOGGER = LoggerFactory.getLogger(ClangdLanguageClient.class);
	private Consumer<PublishDiagnosticsParams> onDiagnostics;

	@Override
	public void telemetryEvent(Object object) {
	}

	@Override
	public void showMessage(MessageParams messageParams) {
		LOGGER.debug("[LSP Message] {}", messageParams.getMessage());
	}

	@Override
	public CompletableFuture<MessageActionItem> showMessageRequest(ShowMessageRequestParams requestParams) {
		return CompletableFuture.completedFuture(null);
	}

	@Override
	public void logMessage(MessageParams message) {
		LOGGER.debug("[LSP Message] {}", message.getMessage());
	}

	public void setOnDiagnostics(Consumer<PublishDiagnosticsParams> onDiagnostics) {
		this.onDiagnostics = onDiagnostics;
	}

	@Override
	public void publishDiagnostics(PublishDiagnosticsParams params) {
		if (params != null && onDiagnostics != null) {
			onDiagnostics.accept(params);
		}
	}
}
