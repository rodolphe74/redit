package rodoco.redit.service;

import java.util.EnumMap;
import java.util.Map;

import rodoco.redit.service.CodeLexerIndentationService.IndentationPolicy;
import rodoco.redit.service.formatter.AbstractCodeFormatter;
import rodoco.redit.service.formatter.BraceCodeFormatter;
import rodoco.redit.service.formatter.CmakeCodeFormatter;
import rodoco.redit.service.formatter.FormattingOptions;
import rodoco.redit.service.formatter.PythonCodeFormatter;
import rodoco.redit.service.formatter.XmlCodeFormatter;
import rodoco.redit.syntax.LanguageDefinition;

public class CodeFormattingService {

	private final CodeLexerIndentationService indentationService;
	private final Map<LanguageDefinition, AbstractCodeFormatter> formatters = new EnumMap<>(LanguageDefinition.class);
	private final AbstractCodeFormatter defaultFormatter = new BraceCodeFormatter();

	private boolean expandTabs = true;
	private boolean breakAfterBlockOpener = true;
	private int maxLineLength = 0;

	public CodeFormattingService(CodeLexerIndentationService indentationService) {
		this.indentationService = indentationService;
		if (indentationService != null) {
			this.expandTabs = indentationService.isExpandTabs();
		}
		registerDefaultFormatters();
	}

	private void registerDefaultFormatters() {
		formatters.put(LanguageDefinition.XML, new XmlCodeFormatter());
		formatters.put(LanguageDefinition.PYTHON, new PythonCodeFormatter());
		formatters.put(LanguageDefinition.CMAKE, new CmakeCodeFormatter());
	}

	public void registerFormatter(LanguageDefinition language, AbstractCodeFormatter formatter) {
		if (language != null && formatter != null) {
			formatters.put(language, formatter);
		}
	}

	public void setExpandTabs(boolean expandTabs) {
		this.expandTabs = expandTabs;
		if (indentationService != null) {
			indentationService.setExpandTabs(expandTabs);
		}
	}

	public boolean isExpandTabs() {
		return expandTabs;
	}

	public void setBreakAfterBlockOpener(boolean breakAfterBlockOpener) {
		this.breakAfterBlockOpener = breakAfterBlockOpener;
	}

	public boolean isBreakAfterBlockOpener() {
		return breakAfterBlockOpener;
	}

	public void setMaxLineLength(int maxLineLength) {
		this.maxLineLength = Math.max(0, maxLineLength);
	}

	public int getMaxLineLength() {
		return maxLineLength;
	}

	public String getIndentUnit() {
		return AbstractCodeFormatter.indentString(1, expandTabs);
	}

	public String indentString(int level) {
		return AbstractCodeFormatter.indentString(level, expandTabs);
	}

	public String format(String source, LanguageDefinition language) {
		if (source == null || source.isEmpty()) {
			return source;
		}
		IndentationPolicy policy = (indentationService != null) ? indentationService.policyFor(language)
				: IndentationPolicy.NONE;
		AbstractCodeFormatter formatter = formatters.getOrDefault(language, defaultFormatter);
		FormattingOptions options = new FormattingOptions(expandTabs, breakAfterBlockOpener, maxLineLength);
		return formatter.format(source, policy, options);
	}
}