package rodoco.redit.service;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DocumentFileService {

	private static final Logger LOGGER = LoggerFactory.getLogger(DocumentFileService.class);

	public record InitialDocument(File file, String content) {
	}

	public List<InitialDocument> parseArgs(String[] args) throws IOException {
		List<InitialDocument> docs = new ArrayList<>();
		if (args != null) {
			for (String arg : args) {
				if (arg == null || arg.isBlank()) {
					continue;
				}
				File candidate = new File(arg);
				if (candidate.exists() && candidate.isFile()) {
					docs.add(new InitialDocument(candidate, Files.readString(candidate.toPath())));
				} else if (!candidate.exists()) {
					docs.add(new InitialDocument(candidate, ""));
				} else {
					LOGGER.warn("L'argument '{}' n'est pas un fichier régulier, ignoré.", arg);
				}
			}
		}
		if (docs.isEmpty()) {
			docs.add(new InitialDocument(null, ""));
		}
		return docs;
	}

	public File createVirtualFile() {
		return new File(System.getProperty("java.io.tmpdir"), "scratch-" + UUID.randomUUID() + ".cpp");
	}

	public String readContent(File file) throws IOException {
		return Files.readString(file.toPath());
	}

	public void writeContent(File target, String content) throws IOException {
		Files.writeString(target.toPath(), content);
	}

	public File resolveActiveLspFile(File file, File virtualFile) {
		return (file != null && file.exists()) ? file : virtualFile;
	}

	public File resolveWorkDir(File file) {
		if (file != null) {
			File abs = file.getAbsoluteFile();
			File parent = abs.getParentFile();
			if (parent != null && parent.isDirectory()) {
				return parent;
			}
		}
		return new File(System.getProperty("user.dir"));
	}

	public record LoadedContent(String content, Charset charset) {
	}

	public LoadedContent readContentWithCharset(File file) throws IOException {
		byte[] bytes = Files.readAllBytes(file.toPath());

		if (bytes.length >= 2) {
			int b0 = bytes[0] & 0xFF;
			int b1 = bytes[1] & 0xFF;
			if (b0 == 0xFE && b1 == 0xFF) {
				String text = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
				return new LoadedContent(text, StandardCharsets.UTF_16BE);
			}
			if (b0 == 0xFF && b1 == 0xFE) {
				String text = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
				return new LoadedContent(text, StandardCharsets.UTF_16LE);
			}
		}
		if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
			String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
			return new LoadedContent(text, StandardCharsets.UTF_8);
		}

		CharsetDecoder utf8Decoder = StandardCharsets.UTF_8.newDecoder()
			.onMalformedInput(CodingErrorAction.REPORT)
			.onUnmappableCharacter(CodingErrorAction.REPORT);
		try {
			String text = utf8Decoder.decode(ByteBuffer.wrap(bytes))
				.toString();
			return new LoadedContent(text, StandardCharsets.UTF_8);
		} catch (CharacterCodingException ex) {
			Charset utf16Guess = guessUtf16Endianness(bytes);
			return new LoadedContent(new String(bytes, utf16Guess), utf16Guess);
		}
	}

	private Charset guessUtf16Endianness(byte[] bytes) {
		if (bytes.length < 2 || (bytes.length % 2) != 0) {
			return StandardCharsets.UTF_16LE;
		}
		int evenZeros = 0;
		int oddZeros = 0;
		for (int i = 0; i < bytes.length - 1; i += 2) {
			if (bytes[i] == 0) {
				evenZeros++;
			}
			if (bytes[i + 1] == 0) {
				oddZeros++;
			}
		}
		if (evenZeros > oddZeros) {
			return StandardCharsets.UTF_16BE;
		}
		if (oddZeros > evenZeros) {
			return StandardCharsets.UTF_16LE;
		}
		return StandardCharsets.UTF_16BE;
	}
}