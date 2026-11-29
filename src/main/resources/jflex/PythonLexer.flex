package rodoco.redit.syntax.generated;

import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

%%

%public
%class PythonLexer
%implements SyntaxLexer
%unicode
%char
%function nextToken
%type TokenSpan

%{
	private int stringStartOffset;

	private TokenSpan span(TokenType type) {
		return new TokenSpan((int) yychar, yylength(), type);
	}

	private TokenSpan spanFrom(TokenType type, int startOffset) {
		int endOffset = (int) yychar + yylength();
		return new TokenSpan(startOffset, Math.max(0, endOffset - startOffset), type);
	}
%}

%eofval{
	return null;
%eofval}

%state TRIPLE_DOUBLE_STRING
%state TRIPLE_SINGLE_STRING

Whitespace = [ \t\r\n]+
Comment    = "#" [^\r\n]*
Decorator  = "@" [a-zA-Z_][a-zA-Z0-9_.]*

HexDigit   = [0-9a-fA-F]
HexInt     = 0[xX](_?{HexDigit})+
BinInt     = 0[bB](_?[01])+
OctInt     = 0[oO](_?[0-7])+
DecInt     = (0|[1-9](_?[0-9])*)
FloatNum   = (([0-9](_?[0-9])*)?\.([0-9](_?[0-9])*)|([0-9](_?[0-9])*)\.)([eE][+-]?[0-9](_?[0-9])*)?[jJ]?
           | ([0-9](_?[0-9])*)[eE][+-]?[0-9](_?[0-9])*[jJ]?
           | ([0-9](_?[0-9])*)[jJ]
Number     = {FloatNum}|{HexInt}|{BinInt}|{OctInt}|{DecInt}

StrPrefix  = [fFrRuUbB]{0,2}
String     = {StrPrefix} ( \"([^\\\"\r\n]|\\.)*\" | \'([^\\\'\r\n]|\\.)*\' )

Keyword    = "False" | "None" | "True" | "and" | "as" | "assert" | "async" | "await"
           | "break" | "class" | "continue" | "def" | "del" | "elif" | "else"
           | "except" | "finally" | "for" | "from" | "global" | "if" | "import"
           | "in" | "is" | "lambda" | "nonlocal" | "not" | "or" | "pass" | "raise"
           | "return" | "try" | "while" | "with" | "yield" | "match" | "case"

BuiltinType = "int" | "float" | "str" | "bool" | "bytes" | "list" | "dict" | "set"
            | "tuple" | "object" | "type" | "complex" | "frozenset" | "bytearray"
            | "memoryview"

Identifier = [a-zA-Z_][a-zA-Z0-9_]*
Operator   = "==" | "!=" | "<=" | ">=" | "//" | "**" | "+=" | "-=" | "*=" | "/="
           | "//=" | "%=" | "**=" | "&=" | "|=" | "^=" | ">>=" | "<<=" | "<<"
           | ">>" | "->" | ":=" | "+" | "-" | "*" | "/" | "%" | "<" | ">" | "="
           | "&" | "|" | "^" | "~"
Punct      = [\(\)\[\]\{\},:\.;@]

%%

<YYINITIAL> {
	{Whitespace}  { /* ignoré */ }
	{Comment}     { return span(TokenType.COMMENT); }
	{Decorator}   { return span(TokenType.PREPROCESSOR); }

	{StrPrefix} \"\"\" {
		stringStartOffset = (int) yychar;
		yybegin(TRIPLE_DOUBLE_STRING);
	}

	{StrPrefix} \'\'\' {
		stringStartOffset = (int) yychar;
		yybegin(TRIPLE_SINGLE_STRING);
	}

	{String}      { return span(TokenType.STRING); }
	{Number}      { return span(TokenType.NUMBER); }
	{Keyword}     { return span(TokenType.KEYWORD); }
	{BuiltinType} { return span(TokenType.TYPE); }
	{Identifier}  { return span(TokenType.PLAIN); }
	{Operator}    { return span(TokenType.OPERATOR); }
	{Punct}       { return span(TokenType.PUNCTUATION); }
	[^]           { return span(TokenType.PLAIN); }
}

<TRIPLE_DOUBLE_STRING> {
	\"\"\" {
		yybegin(YYINITIAL);
		return spanFrom(TokenType.STRING, stringStartOffset);
	}
	\\. | [^\"\\]+ | [\"\\] { /* ignoré */ }
}

<TRIPLE_SINGLE_STRING> {
	\'\'\' {
		yybegin(YYINITIAL);
		return spanFrom(TokenType.STRING, stringStartOffset);
	}
	\\. | [^\'\\]+ | [\'\\] { /* ignoré */ }
}