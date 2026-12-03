package rodoco.redit.lsp;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import org.eclipse.lsp4j.ClientCapabilities;
import org.eclipse.lsp4j.CompletionItem;
import org.eclipse.lsp4j.CompletionParams;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.DidCloseTextDocumentParams;
import org.eclipse.lsp4j.DidOpenTextDocumentParams;
import org.eclipse.lsp4j.InitializeParams;
import org.eclipse.lsp4j.InitializedParams;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.PublishDiagnosticsParams;
import org.eclipse.lsp4j.SignatureHelp;
import org.eclipse.lsp4j.SignatureHelpParams;
import org.eclipse.lsp4j.TextDocumentContentChangeEvent;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.TextDocumentItem;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.eclipse.lsp4j.services.LanguageServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import rodoco.redit.service.EditorStateService.ToolBinaries;
import rodoco.redit.syntax.LanguageDefinition;
import rodoco.redit.syntax.LanguageDefinition.CompletionStrategy;

public class LspController {

	private static final Logger LOGGER = LoggerFactory.getLogger(LspController.class);

	private Process serverProcess;
	private LanguageServer server;
	private String documentUri;
	private int documentVersion = 1;
	private File currentFile;
	private File workDir;
	private LanguageDefinition language;
	private ToolBinaries toolBinaries;
	private ClangdLanguageClient client;
	private Consumer<PublishDiagnosticsParams> diagnosticsListener;

	public LspController(File initialFile) {
		this(initialFile, new File("C:/Users/rodoc/HOME/develop/eclipse-workspace/redit"), null, null);
	}

	public LspController(File initialFile, File workDir) {
		this(initialFile, workDir, null, null);
	}

	public LspController(File initialFile, File workDir, LanguageDefinition language) {
		this(initialFile, workDir, language, null);
	}

	public LspController(File initialFile, File workDir, LanguageDefinition language, ToolBinaries toolBinaries) {
		this.currentFile = initialFile;
		this.workDir = (workDir != null && workDir.isDirectory()) ? workDir
				: new File("C:/Users/rodoc/HOME/develop/eclipse-workspace/redit");
		this.language = language;
		this.toolBinaries = toolBinaries;
	}

	public LanguageDefinition getLanguage() {
		return resolveEffectiveLanguage(currentFile);
	}

	public void start(String initialContent) throws IOException {
		if (this.currentFile != null && this.documentUri == null) {
			this.documentUri = this.currentFile.toURI().toString();
		}

		List<String> command = resolveServerCommand(currentFile);
		String serverTag = resolveServerTag(command);

		ProcessBuilder pb = new ProcessBuilder(command);
		pb.directory(workDir);

		serverProcess = pb.start();
		new Thread(() -> {
			try (BufferedReader br = new BufferedReader(new InputStreamReader(serverProcess.getErrorStream()))) {
				String line;
				while ((line = br.readLine()) != null) {
					LOGGER.debug("[{}] {}", serverTag, line);
				}
			} catch (Exception e) {
				LOGGER.error("Erreur lecture stderr {}", serverTag, e);
			}
		}).start();

		this.client = new ClangdLanguageClient();
		if (this.diagnosticsListener != null) {
			this.client.setOnDiagnostics(this.diagnosticsListener);
		}

		Launcher<LanguageServer> launcher = new Launcher.Builder<LanguageServer>().setLocalService(client)
				.setRemoteInterface(LanguageServer.class).setInput(serverProcess.getInputStream())
				.setOutput(serverProcess.getOutputStream()).traceMessages(new PrintWriter(new LspLogger())).create();

		server = launcher.getRemoteProxy();
		launcher.startListening();

		InitializeParams initParams = new InitializeParams();
		initParams.setProcessId((int) ProcessHandle.current().pid());
		ClientCapabilities capabilities = new ClientCapabilities();
		initParams.setCapabilities(capabilities);

		server.initialize(initParams).thenAccept(res -> {
			server.initialized(new InitializedParams());

			String languageId = detectLanguageId(currentFile);
			TextDocumentItem doc = new TextDocumentItem(documentUri, languageId, documentVersion, initialContent);
			server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(doc));
		});
	}

	public synchronized void switchDocument(File file, String content) {
		if (server == null || file == null) {
			return;
		}

		if (documentUri != null) {
			DidCloseTextDocumentParams closeParams = new DidCloseTextDocumentParams(
					new TextDocumentIdentifier(documentUri));
			server.getTextDocumentService().didClose(closeParams);
		}

		this.currentFile = file;
		this.documentUri = file.toURI().toString();
		this.documentVersion = 1;

		TextDocumentItem doc = new TextDocumentItem(this.documentUri, detectLanguageId(file), this.documentVersion,
				content);
		server.getTextDocumentService().didOpen(new DidOpenTextDocumentParams(doc));
	}

	private LanguageDefinition resolveEffectiveLanguage(File file) {
		if (this.language != null && this.language != LanguageDefinition.PLAINTEXT) {
			return this.language;
		}
		LanguageDefinition fromFile = LanguageDefinition.fromFile(file);
		if (fromFile != LanguageDefinition.PLAINTEXT) {
			return fromFile;
		}
		return this.language != null ? this.language : fromFile;
	}

	private List<String> resolveServerCommand(File file) {
		LanguageDefinition lang = resolveEffectiveLanguage(file);
		CompletionStrategy strategy = lang.resolveCompletionStrategy(toolBinaries);
		if (strategy instanceof CompletionStrategy.LspServer lsp) {
			return List.of(lsp.command());
		}
		String resolved = lang.resolveLspCommand(toolBinaries);
		if (resolved != null && !resolved.isBlank()) {
			return List.of(resolved);
		}
		return List.of("clangd");
	}

	private String resolveServerTag(List<String> command) {
		if (command == null || command.isEmpty()) {
			return "CLANGD";
		}
		String exe = command.get(0).toLowerCase(Locale.ROOT);
		if (exe.contains("pylsp")) {
			return "PYLSP";
		}
		return "CLANGD";
	}

	private String detectLanguageId(File file) {
		LanguageDefinition lang = resolveEffectiveLanguage(file);
		if (lang == LanguageDefinition.PLAINTEXT) {
			return "cpp";
		}
		return lang.getId();
	}

	public synchronized void updateDocument(String fullText) {
		if (server == null)
			return;
		documentVersion++;
		VersionedTextDocumentIdentifier id = new VersionedTextDocumentIdentifier(documentUri, documentVersion);
		TextDocumentContentChangeEvent change = new TextDocumentContentChangeEvent(fullText);
		server.getTextDocumentService()
				.didChange(new DidChangeTextDocumentParams(id, Collections.singletonList(change)));
	}

	public String getDocumentUri() {
		return documentUri;
	}

	public void setDiagnosticsListener(Consumer<PublishDiagnosticsParams> listener) {
		this.diagnosticsListener = listener;
		if (this.client != null) {
			this.client.setOnDiagnostics(listener);
		}
	}

	public CompletableFuture<List<CompletionItem>> requestCompletion(int line, int character) {
		if (server == null)
			return CompletableFuture.completedFuture(Collections.emptyList());

		CompletionParams params = new CompletionParams();
		params.setTextDocument(new TextDocumentIdentifier(documentUri));
		params.setPosition(new Position(line, character));

		return server.getTextDocumentService().completion(params).thenApply(either -> {
			if (either.isLeft()) {
				return either.getLeft();
			} else if (either.isRight()) {
				return either.getRight().getItems();
			}
			return Collections.emptyList();
		});
	}

	public void stop() {
		if (server != null) {
			server.shutdown();
			server.exit();
		}
		if (serverProcess != null) {
			serverProcess.destroy();
		}
	}

	public CompletableFuture<SignatureHelp> requestSignatureHelp(int line, int character) {
		if (server == null) {
			return CompletableFuture.completedFuture(null);
		}

		SignatureHelpParams params = new SignatureHelpParams();
		params.setTextDocument(new TextDocumentIdentifier(documentUri));
		params.setPosition(new Position(line, character));

		return server.getTextDocumentService().signatureHelp(params);
	}
}
