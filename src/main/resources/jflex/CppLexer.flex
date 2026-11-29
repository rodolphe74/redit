package rodoco.redit.syntax.generated;


import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

%%

%public
%class CppLexer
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

LineTerminator   = \r|\n|\r\n
Whitespace       = [ \t\f]|{LineTerminator}

LineComment      = "//" [^\r\n]*
BlockComment     = "/*" ~"*/"
PreprocessorLine = [ \t]* "#" [^\r\n]*

StringLiteral    = \" ([^\\\"\r\n] | \\.)* \"
CharLiteral      = \' ([^\\\'\r\n] | \\.)* \'

HexNumber        = 0[xX][0-9a-fA-F]+[uUlL]*
BinNumber        = 0[bB][01]+[uUlL]*
FloatNumber      = ([0-9]+\.[0-9]*|\.[0-9]+)([eE][+-]?[0-9]+)?[fFlL]?
IntNumber        = [0-9]+[uUlL]*

Keyword = "alignas" | "alignof" | "auto" | "break" | "case" | "catch" | "class"
        | "const" | "consteval" | "constexpr" | "constinit" | "continue"
        | "default" | "delete" | "do" | "else" | "enum" | "explicit" | "export"
        | "extern" | "false" | "for" | "friend" | "goto" | "if" | "inline"
        | "mutable" | "namespace" | "new" | "noexcept" | "nullptr" | "operator"
        | "override" | "private" | "protected" | "public" | "register"
        | "return" | "sizeof" | "static" | "static_assert" | "struct" | "switch"
        | "template" | "this" | "throw" | "true" | "try" | "typedef" | "typeid"
        | "typename" | "union" | "using" | "virtual" | "volatile" | "while"

PrimitiveType = "bool" | "char" | "char8_t" | "char16_t" | "char32_t" | "double"
              | "float" | "int" | "long" | "short" | "signed" | "unsigned"
              | "void" | "wchar_t" | "size_t" | "uint8_t" | "uint16_t"
              | "uint32_t" | "uint64_t" | "int8_t" | "int16_t" | "int32_t"
              | "int64_t" | "std"

Identifier = [a-zA-Z_][a-zA-Z0-9_]*
Punct      = [\{\}\(\)\[\];,\.]
Operator   = [\+\-\*\/\%\=\!\<\>\&\|\^\~\?\:]

%%

<YYINITIAL> {
	{Whitespace}+         { /* ignoré */ }
	{LineComment}         { return span(TokenType.COMMENT); }
	{BlockComment}        { return span(TokenType.COMMENT); }
	^ {PreprocessorLine}  { return span(TokenType.PREPROCESSOR); }
	{StringLiteral}       { return span(TokenType.STRING); }
	{CharLiteral}         { return span(TokenType.STRING); }
	{HexNumber}           { return span(TokenType.NUMBER); }
	{BinNumber}           { return span(TokenType.NUMBER); }
	{FloatNumber}         { return span(TokenType.NUMBER); }
	{IntNumber}           { return span(TokenType.NUMBER); }
	{Keyword}             { return span(TokenType.KEYWORD); }
	{PrimitiveType}       { return span(TokenType.TYPE); }
	{Identifier}          { return span(TokenType.PLAIN); }
	{Punct}               { return span(TokenType.PUNCTUATION); }
	{Operator}            { return span(TokenType.OPERATOR); }
	[^]                   { return span(TokenType.PLAIN); }
}