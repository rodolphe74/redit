package rodoco.redit.main; // (ou rodoco.redit selon ton pom.xml)

import java.util.List;
import java.util.Locale;

import javax.swing.SwingUtilities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.formdev.flatlaf.FlatDarkLaf;

import rodoco.redit.controller.EditorController;
import rodoco.redit.service.CodeLexerIndentationService;
import rodoco.redit.service.DocumentFileService;
import rodoco.redit.service.EditorStateService;
import rodoco.redit.ui.EditorFrame;

public class Redit {

	private static final Logger LOGGER = LoggerFactory.getLogger(Redit.class);

	public static void main(String[] args) {
		LOGGER.debug("Application started");
		
//		if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
//			System.setProperty("apple.laf.useScreenMenuBar", "true");
//			System.setProperty("apple.awt.application.name", "Redit");
//			System.setProperty("apple.eawt.quitStrategy", "CLOSE_ALL_WINDOWS");
//		}
		
		FlatDarkLaf.setup();

		SwingUtilities.invokeLater(() -> {
			try {
				EditorStateService stateService = new EditorStateService();
				EditorStateService.EditorState state = stateService.getState();

				DocumentFileService fileService = new DocumentFileService();
				List<DocumentFileService.InitialDocument> initialDocs = fileService.parseArgs(args);

				EditorFrame frame = new EditorFrame();
				frame.setSize(state.width(), state.height());
				if (state.x() != null && state.y() != null) {
					frame.setLocation(state.x(), state.y());
				} else {
					frame.setLocationRelativeTo(null);
				}
				frame.setShowSpecialCharsSelected(state.showSpecialChars());
				frame.setLspEnabledSelected(state.lspEnabled());
				frame.setExpandTabsSelected(state.expandTabs());

				CodeLexerIndentationService indentationService = new CodeLexerIndentationService();
				EditorController controller = new EditorController(frame, fileService, indentationService, stateService,
						state);

				for (DocumentFileService.InitialDocument doc : initialDocs) {
					controller.openNewTab(doc.file(), doc.content());
				}

				frame.setVisible(true);
			} catch (Exception e) {
				LOGGER.error("Erreur au démarrage de Redit", e);
				e.printStackTrace();
			}
		});
	}
}