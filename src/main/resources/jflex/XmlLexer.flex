package rodoco.redit.syntax.generated;

import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

%%

%public
%class XmlLexer
%implements SyntaxLexer
%unicode
%char
%function nextToken
%type TokenSpan

%{
	private TokenSpan span(TokenType type) {
		return new TokenSpan((int) yychar, yylength(), type);
	}
%}

%eofval{
	return null;
%eofval}

%state IN_TAG

Whitespace = [ \t\r\n]+
Comment    = "<!--" ~"-->"
CData      = "<![CDATA[" ~"]]>"
ProcInstr  = "<?" ~"?>"
Name       = [a-zA-Z_:][a-zA-Z0-9._:-]*
String     = \"[^\"]*\" | \'[^\']*\'

%%

<YYINITIAL> {
	{Comment}       { return span(TokenType.COMMENT); }
	{CData}         { return span(TokenType.STRING); }
	{ProcInstr}     { return span(TokenType.PREPROCESSOR); }
	"</" {Name}     { yybegin(IN_TAG); return span(TokenType.TAG); }
	"<"  {Name}     { yybegin(IN_TAG); return span(TokenType.TAG); }
	[^<]+           { return span(TokenType.PLAIN); }
	[^]             { return span(TokenType.PLAIN); }
}

<IN_TAG> {
	{Whitespace}    { /* ignoré */ }
	"/>"            { yybegin(YYINITIAL); return span(TokenType.TAG); }
	">"             { yybegin(YYINITIAL); return span(TokenType.TAG); }
	{Name}          { return span(TokenType.ATTRIBUTE); }
	"="             { return span(TokenType.OPERATOR); }
	{String}        { return span(TokenType.STRING); }
	[^]             { return span(TokenType.PLAIN); }
}