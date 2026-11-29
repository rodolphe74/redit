package rodoco.redit.syntax.generated;

import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

%%

%public
%class JsonLexer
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

Whitespace = [ \t\r\n]+
String     = \"([^\\\"\r\n]|\\[\"\\/bfnrt]|\\u[0-9a-fA-F]{4})*\"
Number     = -?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?
Literal    = "true" | "false" | "null"
Punct      = [\{\}\[\]:,]

%%

<YYINITIAL> {
	{Whitespace} { /* ignoré */ }
	{String}     { return span(TokenType.STRING); }
	{Number}     { return span(TokenType.NUMBER); }
	{Literal}    { return span(TokenType.KEYWORD); }
	{Punct}      { return span(TokenType.PUNCTUATION); }
	[^]          { return span(TokenType.PLAIN); }
}