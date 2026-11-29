package rodoco.redit.syntax.generated;

import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

%%

%public
%class CmakeLexer
%implements SyntaxLexer
%unicode
%caseless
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
Comment    = "#" [^\r\n]*
String     = \"([^\\\"\r\n]|\\.)*\"
Variable   = "${" [^}\r\n]+ "}"
Keyword    = "cmake_minimum_required" | "project" | "add_executable" | "add_library"
           | "target_link_libraries" | "target_include_directories"
           | "target_compile_options" | "target_compile_definitions"
           | "set" | "unset" | "option" | "list" | "string" | "file"
           | "find_package" | "include" | "include_directories"
           | "if" | "elseif" | "else" | "endif"
           | "foreach" | "endforeach" | "while" | "endwhile"
           | "function" | "endfunction" | "macro" | "endmacro"
           | "return" | "message" | "install"

Constant   = "PUBLIC" | "PRIVATE" | "INTERFACE" | "REQUIRED" | "STATIC"
           | "SHARED" | "MODULE" | "ON" | "OFF" | "TRUE" | "FALSE"

Identifier = [a-zA-Z_][a-zA-Z0-9_-]*
Punct      = [\(\)]

%%

<YYINITIAL> {
	{Whitespace} { /* ignoré */ }
	{Comment}    { return span(TokenType.COMMENT); }
	{String}     { return span(TokenType.STRING); }
	{Variable}   { return span(TokenType.PREPROCESSOR); }
	{Keyword}    { return span(TokenType.KEYWORD); }
	{Constant}   { return span(TokenType.TYPE); }
	{Identifier} { return span(TokenType.PLAIN); }
	{Punct}      { return span(TokenType.PUNCTUATION); }
	[^]          { return span(TokenType.PLAIN); }
}