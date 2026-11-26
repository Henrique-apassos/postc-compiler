grammar PostC;

// --- PARSER (temporário, só para o ANTLR compilar nesta etapa) ---
prog: .*? EOF ;

// --- LEXER (Tokens) ---

// Palavras-chave
IF     : 'if' ;
ELSE   : 'else' ;
RETURN : 'return' ;

// Tipos
INT_T    : 'int' ;
FLOAT_T  : 'float' ;
BOOL_T   : 'bool' ;
VOID_T   : 'void' ;

// Operadores
LE     : '<=' ;
GE     : '>=' ;
EQ     : '==' ;
NEQ    : '!=' ;
LT     : '<' ;
GT     : '>' ;
PLUS   : '+' ;
MINUS  : '-' ;
MUL    : '*' ;
DIV    : '/' ;
ASSIGN : '=' ;
AND    : '&&' ;
OR     : '||' ;
NOT    : '!'  ;

// Delimitadores
LPAREN   : '(' ;
RPAREN   : ')' ;
LBRACKET : '[' ;
RBRACKET : ']' ;
LBRACE   : '{' ;
RBRACE   : '}' ;
COMMA    : ',' ;
SEMI     : ';' ;

// Literais e Identificadores
BOOL : 'true' | 'false' ;
FLOAT : '-'?[0-9]* '.' [0-9]+ ;
INT   : '-'?[0-9]+ ;
ID    : [a-zA-Z_][a-zA-Z0-9_]* ;

// Ignorados (espaços e comentários)
WS            : [ \t\r\n]+ -> skip ;
LINE_COMMENT  : '//' ~[\r\n]* -> skip ;
BLOCK_COMMENT : '/*' .*? '*/' -> skip ;