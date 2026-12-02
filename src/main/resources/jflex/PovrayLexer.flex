package rodoco.redit.syntax.generated;

import rodoco.redit.syntax.SyntaxLexer;
import rodoco.redit.syntax.TokenSpan;
import rodoco.redit.syntax.TokenType;

%%

%public
%class PovrayLexer
%implements SyntaxLexer
%unicode
%char
%function nextToken
%type TokenSpan

%xstate BLOCK_COMMENT

%{
	private int commentStart;
	private int commentLength;

	private TokenSpan span(TokenType type) {
		return new TokenSpan((int) yychar, yylength(), type);
	}
%}

%eofval{
	if (yystate() == BLOCK_COMMENT) {
		yybegin(YYINITIAL);
		return new TokenSpan(commentStart, commentLength, TokenType.COMMENT);
	}
	return null;
%eofval}

Whitespace     = [ \t\r\n]+
LineComment    = "//" [^\r\n]*
String         = \"([^\\\"\r\n]|\\.)*\"
Number         = [0-9]+(\.[0-9]+)?([eE][+-]?[0-9]+)?|\.[0-9]+([eE][+-]?[0-9]+)?

Directive      = "#declare" | "#local" | "#undef" | "#include"
               | "#ifdef" | "#ifndef" | "#if" | "#else" | "#elseif" | "#end"
               | "#switch" | "#case" | "#range" | "#break"
               | "#while" | "#for" | "#macro" | "#debug" | "#warning" | "#error" | "#version"

Keyword        = "camera" | "light_source" | "object" | "union" | "merge" | "intersection" | "difference"
               | "sphere" | "box" | "cylinder" | "cone" | "torus" | "plane" | "polygon" | "mesh" | "mesh2"
               | "disc" | "lathe" | "prism" | "blob" | "isosurface" | "height_field" | "text" | "julia_fractal"
               | "pigment" | "texture" | "material" | "finish" | "normal" | "interior" | "media"
               | "color" | "colour" | "rgb" | "rgbf" | "rgbt" | "rgbft" | "srgb" | "srgbf" | "srgbt" | "srgbft"
               | "gradient" | "checker" | "hexagon" | "bozo" | "granite" | "marble" | "wood" | "leopard" | "waves" | "ripples"
               | "ambient" | "diffuse" | "brilliance" | "specular" | "roughness" | "metallic" | "reflection" | "ior" | "caustics"
               | "translate" | "rotate" | "scale" | "matrix" | "transform" | "inverse" | "bounded_by" | "clipped_by"
               | "location" | "look_at" | "direction" | "right" | "up" | "angle" | "sky" | "focal_point" | "aperture"
               | "spotlight" | "point_at" | "radius" | "falloff" | "tightness" | "area_light" | "fade_distance" | "fade_power"
               | "background" | "fog" | "sky_sphere" | "global_settings" | "radiosity" | "photons"
               | "true" | "false" | "yes" | "no" | "on" | "off"

BuiltInType    = "vector" | "float" | "function" | "spline" | "array" | "dictionary"
BuiltInFunc    = "sin" | "cos" | "tan" | "asin" | "acos" | "atan" | "atan2"
               | "sinh" | "cosh" | "tanh" | "asinh" | "acosh" | "atanh"
               | "exp" | "ln" | "log" | "pow" | "sqrt" | "abs" | "ceil" | "floor" | "int" | "round"
               | "mod" | "div" | "min" | "max" | "select" | "rand" | "seed"
               | "vdot" | "vcross" | "vlength" | "vnormalize" | "vrotate" | "vangle" | "vstr"
               | "trace" | "min_extent" | "max_extent" | "defined" | "file_exists" | "strlen" | "substr" | "strcmp" | "strlwr" | "strupr" | "concat"

Identifier     = [a-zA-Z_][a-zA-Z0-9_]*
Punctuation    = [\{\}\(\)\[\],;:\+\-\*\/\=\<\>\!\@\&\|\~\?\^]

%%

<YYINITIAL> {
	"/*"           { commentStart = (int) yychar; commentLength = yylength(); yybegin(BLOCK_COMMENT); }
	{Whitespace}   { /* ignoré */ }
	{LineComment}  { return span(TokenType.COMMENT); }
	{String}       { return span(TokenType.STRING); }
	{Directive}    { return span(TokenType.PREPROCESSOR); }
	{Keyword}      { return span(TokenType.KEYWORD); }
	{BuiltInType}  { return span(TokenType.TYPE); }
	{BuiltInFunc}  { return span(TokenType.TYPE); }
	{Number}       { return span(TokenType.NUMBER); }
	{Identifier}   { return span(TokenType.PLAIN); }
	{Punctuation}  { return span(TokenType.PUNCTUATION); }
	[^]            { return span(TokenType.PLAIN); }
}

<BLOCK_COMMENT> {
	"*/"           {
	                 commentLength += yylength();
	                 int start = commentStart;
	                 int len = commentLength;
	                 commentLength = 0;
	                 yybegin(YYINITIAL);
	                 return new TokenSpan(start, len, TokenType.COMMENT);
	               }
	[^*]+          { commentLength += yylength(); }
	"*"+           { commentLength += yylength(); }
}