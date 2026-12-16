grammar PostC;

// --- PARSER ---
prog: funcDecl+ EOF ; // Temporário

// Formação de expressões
rpnExpr: atom+; // Uma expressão RPN é uma sequência de um ou mais átomos

atom : ID LPAREN argList? RPAREN                  # FuncCall
    | (INC | DEC) ID (LBRACKET rpnExpr RBRACKET)* # PreIncDec
    | ID (LBRACKET rpnExpr RBRACKET)* (INC | DEC) # PostIncDec
    | ID (LBRACKET rpnExpr RBRACKET)+             # ArrayAccess
    | LPAREN rpnExpr RPAREN                       # GroupedExpr
    | LBRACKET argList? RBRACKET                  # ArrayLit
    | INT                                         # IntLit
    | FLOAT                                       # FloatLit
    | BOOL                                        # BoolLit
    | CHAR                                        # CharLit
    | STRING                                      # StringLit
    | ID                                          # VarRef
    | op                                          # Operator
    | stackOpe                                    # StackOperator
    ;

argList : rpnExpr (COMMA rpnExpr)* ;

op : PLUS | MINUS | MUL | DIV | MOD
    | LE | GE | EQ | NEQ | LT | GT
    | AND | OR | NOT
    | SQRT | POW | NEG
    ;

stackOpe : DUP | SWAP | OVER | POP ;

// Declaração de função
funcDecl  : ID type LPAREN paramList? RPAREN block ;
paramList : param (COMMA param)* ;
param     : ID type ;
type      : baseType (LBRACKET RBRACKET)* ;
baseType  : INT_T | FLOAT_T | CHAR_T | STRING_T | BOOL_T | VOID_T ;
block     : LBRACE stmt* RBRACE ;

stmt : varDecl SEMI         # VarDeclStmt
    | assignStmt SEMI       # AssignStmtRule
    | ifStmt                # IfStmtRule
    | whileStmt             # WhileStmtRule
    | RETURN rpnExpr? SEMI   # ReturnStmt
    | BREAK SEMI            # BreakStmt
    | CONTINUE SEMI         # ContinueStmt
    | rpnExpr SEMI          # ExprStmt
    ;

varDecl    : ID type (ASSIGN rpnExpr)? ;
assignStmt : ID (LBRACKET rpnExpr RBRACKET)* ASSIGN rpnExpr ;
ifStmt     : IF LPAREN rpnExpr RPAREN block (ELSE (ifStmt | block))? ;
whileStmt   : WHILE LPAREN rpnExpr RPAREN block ;

// --- LEXER (Tokens) ---

// Palavras-chave
IF       : 'if' ;
ELSE     : 'else' ;
RETURN   : 'return' ;
WHILE    : 'while' ;
BREAK    : 'break' ;
CONTINUE : 'continue' ;

// Tipos
INT_T    : 'int' ;
FLOAT_T  : 'float' ;
BOOL_T   : 'bool' ;
CHAR_T   : 'char' ;
STRING_T : 'string' ;
VOID_T   : 'void' ;

// Operadores aritiméticos/lógicos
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
MOD    : '%' ;
ASSIGN : '=' ;
INC    : '++' ;
DEC    : '--' ;
AND    : '&&' ;
OR     : '||' ;
NOT    : '!'  ;
SQRT   : 'sqrt' ;
POW    : '^' ;
NEG    : 'neg' ;

// Operadores de pilha
DUP    : 'dup' ;
SWAP   : 'swap' ;
OVER   : 'over' ;
POP    : 'pop' ;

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
BOOL   : 'true' | 'false' ;
FLOAT  : '-'?[0-9]* '.' [0-9]+ ;
INT    : '-'?[0-9]+ ;
CHAR   : '\'' ( '\\' . | ~['\\\r\n] ) '\'' ;  // Aceita um caractere entre '' menos \r e \n
STRING : '"'  ( '\\' . | ~["\\\r\n] )* '"' ;
ID     : [a-zA-Z_][a-zA-Z0-9_]* ;

// Ignorados (espaços e comentários)
WS            : [ \t\r\n]+ -> skip ;
LINE_COMMENT  : '//' ~[\r\n]* -> skip ;
BLOCK_COMMENT : '/*' .*? '*/' -> skip ;