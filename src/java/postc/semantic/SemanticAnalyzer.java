package postc.semantic;

import postc.ast.*;
import postc.ast.Atom.RpnExpr;
import postc.ast.Program.FuncDecl;
import postc.ast.Program.Param;
import postc.ast.Type.BaseType;
import postc.semantic.SymbolTable.FuncSignature;

import java.util.*;

public class SemanticAnalyzer {
    private static final Type T_INT = new Type(BaseType.INT, 0);
    private static final Type T_FLOAT = new Type(BaseType.FLOAT, 0);
    private static final Type T_BOOL = new Type(BaseType.BOOL, 0);
    private static final Type T_CHAR = new Type(BaseType.CHAR, 0);
    private static final Type T_STRING = new Type(BaseType.STRING, 0);
    private static final Type T_VOID = new Type(BaseType.VOID, 0);

    private final SymbolTable symbols = new SymbolTable();
    private final List<String> errors = new ArrayList<>();
    private static final Set<String> POLYMORPHIC_BUILTINS = Set.of("print", "len", "abs");

    private void registerBuiltins() {
        symbols.defineFunction("scan", new FuncSignature(T_STRING, List.of()));
        symbols.defineFunction("readInt", new FuncSignature(T_INT, List.of()));
        symbols.defineFunction("readFloat", new FuncSignature(T_FLOAT, List.of()));
    }

    private Type currentReturnType;
    private int loopDepth = 0;

    private final Map<RpnExpr, Type> exprTypes = new IdentityHashMap<>();
    private final Map<Atom, Type> atomTypes = new IdentityHashMap<>();
    private final Set<Atom.FuncCall> varGroupCalls = Collections.newSetFromMap(new IdentityHashMap<>());

    public TypedAst analyze(Program program) {
        errors.clear();
        exprTypes.clear();
        atomTypes.clear();
        varGroupCalls.clear();
        registerBuiltins();

        // 1ª passada: registra todas as funções (permite recursão e chamadas fora de ordem)
        for (FuncDecl func : program.functions()) {
            if (POLYMORPHIC_BUILTINS.contains(func.name())) {
                error("Não é possível redefinir a função nativa '" + func.name() + "'.");
                continue;
            }
            List<Type> paramTypes = func.params().stream().map(Param::type).toList();
            if (!symbols.defineFunction(func.name(), new FuncSignature(func.returnType(), paramTypes))) {
                error("Função duplicada: '" + func.name() + "'.");
            }
        }

        // 2ª passada: analisa o corpo de cada função
        for (FuncDecl func : program.functions()) {
            analyzeFunction(func);
        }

        return new TypedAst(
                program,
                Collections.unmodifiableMap(exprTypes),
                Collections.unmodifiableMap(atomTypes),
                Collections.unmodifiableList(errors),
                Collections.unmodifiableSet(varGroupCalls)      
        );

    }

    private void analyzeFunction(FuncDecl func) {
        currentReturnType = func.returnType();
        symbols.enterScope();

        for (Param param : func.params()) {
            if (param.type().base() == BaseType.VOID) {
                error("Parâmetro '" + param.name() + "' na função '" + func.name() + "' não pode ser void.");
            }
            if (!symbols.defineVar(param.name(), param.type())) {
                error("Parâmetro duplicado '" + param.name() + "' na função '" + func.name() + "'.");
            }
        }

        analyzeBlock(func.body(), false);
        symbols.exitScope();
    }

    private void analyzeBlock(List<Stmt> stmts, boolean createScope) {
        if (createScope) symbols.enterScope();
        for (Stmt stmt : stmts) {
            analyzeStmt(stmt);
        }
        if (createScope) symbols.exitScope();
    }

    private void analyzeStmt(Stmt stmt) {
        switch (stmt) {
            case Stmt.VarDecl(var name, var type, var init) -> {
                if (type.base() == BaseType.VOID) {
                    error("Variável '" + name + "' não pode ter tipo void.");
                }
                if (!symbols.defineVar(name, type)) {
                    error("Variável já declarada neste escopo: '" + name + "'.");
                }
                if (init != null) {
                    Type initType = evalRpnExpr(init, true);
                    if (initType != null && !isAssignable(type, initType)) {
                        error("Tipo incompatível na inicialização de '" + name + "': esperado " + formatType(type) + ", obtido " + formatType(initType) + ".");
                    }
                }
            }

            case Stmt.Assign(var name, var value) -> {
                Type varType = symbols.lookupVar(name);
                if (varType == null) {
                    error("Variável não declarada: '" + name + "'.");
                    evalRpnExpr(value, true);
                    return;
                }
                Type valType = evalRpnExpr(value, true);
                if (valType != null && !isAssignable(varType, valType)) {
                    error("Atribuição incompatível para '" + name + "': esperado " + formatType(varType) + ", obtido " + formatType(valType) + ".");
                }
            }

            case Stmt.ArrayAssign(var name, var indices, var value) -> {
                Type elemType = resolveArrayAccess(name, indices);
                Type valType = evalRpnExpr(value, true);
                if (elemType != null && valType != null && !isAssignable(elemType, valType)) {
                    error("Atribuição incompatível no array '" + name + "': esperado " + formatType(elemType) + ", obtido " + formatType(valType) + ".");
                }
            }

            case Stmt.If(var cond, var thenBranch, var elseBranch) -> {
                Type condType = evalRpnExpr(cond, true);
                if (condType != null && !condType.equals(T_BOOL)) {
                    error("Condição do 'if' deve ser bool, obtido " + formatType(condType) + ".");
                }
                analyzeBlock(thenBranch, true);
                if (!elseBranch.isEmpty()) {
                    analyzeBlock(elseBranch, true);
                }
            }

            case Stmt.While(var cond, var body) -> {
                Type condType = evalRpnExpr(cond, true);
                if (condType != null && !condType.equals(T_BOOL)) {
                    error("Condição do 'while' deve ser bool, obtido " + formatType(condType) + ".");
                }
                loopDepth++;
                analyzeBlock(body, true);
                loopDepth--;
            }

            case Stmt.Return(var value) -> {
                if (currentReturnType.equals(T_VOID)) {
                    if (value != null) {
                        error("Função void não pode retornar um valor.");
                    }
                } else {
                    if (value == null) {
                        error("Função deve retornar um valor do tipo " + formatType(currentReturnType) + ".");
                    } else {
                        Type retType = evalRpnExpr(value, true);
                        if (retType != null && !isAssignable(currentReturnType, retType)) {
                            error("Tipo de retorno incompatível: esperado " + formatType(currentReturnType) + ", obtido " + formatType(retType) + ".");
                        }
                    }
                }
            }

            case Stmt.Break() -> {
                if (loopDepth == 0) error("'break' só pode ser usado dentro de um loop.");
            }

            case Stmt.Continue() -> {
                if (loopDepth == 0) error("'continue' só pode ser usado dentro de um loop.");
            }

            case Stmt.ExprStmt(var expr) -> evalRpnExpr(expr, false);
        }
    }

    // --- Simulação da Pilha RPN ---

    private Type evalRpnExpr(RpnExpr expr, boolean requireValue) {
        Deque<Type> stack = new ArrayDeque<>();

        for (Atom atom : expr.atoms()) {
            switch (atom) {
                case Atom.IntLit _ -> stack.push(T_INT);
                case Atom.FloatLit _ -> stack.push(T_FLOAT);
                case Atom.BoolLit _ -> stack.push(T_BOOL);
                case Atom.CharLit _ -> stack.push(T_CHAR);
                case Atom.StringLit _ -> stack.push(T_STRING);

                case Atom.VarRef(var name) -> {
                    Type t = symbols.lookupVar(name);
                    if (t == null) {
                        error("Variável não declarada: '" + name + "'.");
                        return null;
                    }
                    stack.push(t);
                }

                case Atom.GroupedExpr(var inner) -> {
                    Type innerType = evalRpnExpr(inner, true);
                    if (innerType == null) return null;
                    stack.push(innerType);
                }

                case Atom.ArrayLit(var elements) -> {
                    if (elements.isEmpty()) {
                        error("Literal de array vazio '[]' não tem tipo inferível.");
                        return null;
                    }
                    Type commonType = evalRpnExpr(elements.getFirst(), true);
                    if (commonType == null) return null;

                    for (int i = 1; i < elements.size(); i++) {
                        Type elemType = evalRpnExpr(elements.get(i), true);
                        if (elemType == null) return null;

                        if (isAssignable(commonType, elemType)) {
                            continue;
                        } else if (isAssignable(elemType, commonType)) {
                            commonType = elemType; // promove int -> float no array
                        } else {
                            error("Elementos de tipos incompatíveis no literal de array: " + formatType(commonType) + " e " + formatType(elemType) + ".");
                            return null;
                        }
                    }
                    stack.push(new Type(commonType.base(), commonType.dimensions() + 1));
                }

                case Atom.ArrayAccess(var name, var indices) -> {
                    Type elemType = resolveArrayAccess(name, indices);
                    if (elemType == null) return null;
                    stack.push(elemType);
                }
                case Atom.FuncCall call -> {
                    String name = call.name();
                    List<RpnExpr> args = call.args();

                    // Se não é função nativa nem declarada, tem 1 argumento e existe como variável:
                    // trata como VarRef(name) seguido de GroupedExpr(args[0])
                    if (!POLYMORPHIC_BUILTINS.contains(name)
                            && symbols.lookupFunction(name) == null
                            && args.size() == 1) {
                        Type varType = symbols.lookupVar(name);
                        if (varType != null) {
                            varGroupCalls.add(call);
                            stack.push(varType);
                            Type innerType = evalRpnExpr(args.getFirst(), true);
                            if (innerType == null)
                                return null;
                            stack.push(innerType);
                            break;
                        }
                    }

                    Type retType = evalFuncCall(name, args);
                    if(retType == null) return  null;
                    if(!retType.equals(T_VOID)){
                        stack.push(retType);
                    }
                }

                case Atom.StackOp(var op) -> {
                    if (op.equals("dup")) {
                        if (stack.isEmpty()) {
                            error("Stack underflow em 'dup': pilha vazia.");
                            return null;
                        }
                        stack.push(stack.peek());
                    }
                    else if (op.equals("swap")) {
                        if (stack.size() < 2) {
                            error("Stack underflow em 'swap': necessários pelo menos 2 elementos na pilha.");
                            return null;
                        }
                        Type top = stack.pop();
                        Type second = stack.pop();
                        stack.push(top);
                        stack.push(second);
                    }
                    else if (op.equals("over")) {
                        if (stack.size() < 2) {
                            error("Stack underflow em 'over': necessários pelo menos 2 elementos na pilha.");
                            return null;
                        }
                        Type b = stack.pop();
                        Type a = stack.peek();
                        stack.push(b);
                        stack.push(a);
                    }
                    else if (op.equals("pop")){
                        if (stack.isEmpty()) {
                            error("Stack underflow em 'pop': pilha vazia.");
                            return null;
                        }
                        stack.pop();
                    }
                }

                case Atom.Operator(var op) -> {
                    if (!applyOperator(op, stack)) return null;
                }

                case Atom.IncDec(var name, var indices, var op, _) ->{
                    Type targetType;
                    if(indices.isEmpty()){
                        targetType = symbols.lookupVar(name);
                        if(targetType == null){
                            error("Variável não declarada: '" + name + "'.");
                            return null;
                        }
                    }
                    else{
                        targetType = resolveArrayAccess(name, indices);
                        if(targetType == null) return null;
                    }

                    if(!isNumeric(targetType)){
                        String sym = op.equals("+") ? "++" : "--";
                        error("Operador '" + sym + "' requer tipo numérico, obitido " + formatType(targetType) + ".");
                        return null;
                    }
                    stack.push(targetType);
                }
            }
            // Registra o tipo produzido por este átomo (ou void, no caso de FuncCall void)
            if (atom instanceof Atom.FuncCall && stack.isEmpty()) {
                atomTypes.put(atom, T_VOID);
            } else if (!stack.isEmpty()) {
                atomTypes.put(atom, stack.peek());
            }
        }

        Type result;
        if (requireValue) {
            if (stack.size() != 1) {
                error("Expressão RPN inválida: esperado 1 valor na pilha ao final, mas restaram " + stack.size() + ".");
                return null;
            }
            result = stack.pop();
        } else {
            if (stack.size() > 1) {
                error("Expressão solta deixou " + stack.size() + " valores sobrando na pilha.");
                return null;
            }
            result = stack.isEmpty() ? T_VOID : stack.pop();
        }

        exprTypes.put(expr, result);
        return result;
    }

    private Type evalFuncCall(String name, List<RpnExpr> args) {
        /// Função nativa: print(x) ou print(formato, args...)
        if (name.equals("print")) {
            if (args.isEmpty()) {
                error("Função nativa 'print' espera pelo menos 1 argumento.");
                return null;
            }

            if (args.size() == 1) {
                Type argType = evalRpnExpr(args.getFirst(), true);
                if (argType == null) return null;
                if (argType.equals(T_VOID)) {
                    error("Função nativa 'print' não aceita argumento do tipo void.");
                    return null;
                }
                return T_VOID;
            }

            // Modo formatado: print("texto %d ...", arg1, arg2, ...)
            Type fmtType = evalRpnExpr(args.getFirst(), true);
            if (fmtType != null && !fmtType.equals(T_STRING)) {
                error("Quando 'print' recebe múltiplos argumentos, o primeiro deve ser string, obtido " + formatType(fmtType) + ".");
            }

            List<Type> valueTypes = new ArrayList<>();
            for (int i = 1; i < args.size(); i++) {
                Type t = evalRpnExpr(args.get(i), true);
                if (t != null && t.equals(T_VOID)) {
                    error("Argumento " + (i + 1) + " de 'print' não pode ser void.");
                }
                valueTypes.add(t);
            }

            // Se o 1º argumento for uma string literal, valida os especificadores (%d, %f, %s, %c, %b)
            var firstAtoms = args.getFirst().atoms();
            if (firstAtoms.size() == 1 && firstAtoms.getFirst() instanceof Atom.StringLit(var fmt)) {
                validatePrintFormat(fmt, valueTypes);
            }

            return T_VOID;
        }

        // Função nativa: len(x) -> aceita array ou string, retorna int
        if (name.equals("len")) {
            if (args.size() != 1) {
                error("Função nativa 'len' espera 1 argumento, mas recebeu " + args.size() + ".");
                return null;
            }
            Type argType = evalRpnExpr(args.getFirst(), true);
            if (argType == null) return null;
            if (!argType.isArray() && !argType.equals(T_STRING)) {
                error("Função nativa 'len' espera um array ou string, obtido " + formatType(argType) + ".");
                return null;
            }
            return T_INT;
        }

        // Função nativa: abs(x) -> aceita int ou float, retorna o mesmo tipo
        if (name.equals("abs")) {
            if (args.size() != 1) {
                error("Função nativa 'abs' espera 1 argumento, mas recebeu " + args.size() + ".");
                return null;
            }
            Type argType = evalRpnExpr(args.getFirst(), true);
            if (argType == null) return null;
            if (!isNumeric(argType)) {
                error("Função nativa 'abs' espera int ou float, obtido " + formatType(argType) + ".");
                return null;
            }
            return argType;
        }

        FuncSignature sig = symbols.lookupFunction(name);
        if (sig == null) {
            error("Função não declarada: '" + name + "'.");
            return null;
        }

        if (args.size() != sig.paramTypes().size()) {
            error("Função '" + name + "' espera " + sig.paramTypes().size() + " argumento(s), mas recebeu " + args.size() + ".");
            return null;
        }

        for (int i = 0; i < args.size(); i++) {
            Type expected = sig.paramTypes().get(i);
            Type actual = evalRpnExpr(args.get(i), true);
            if (actual != null && !isAssignable(expected, actual)) {
                error("Argumento " + (i + 1) + " de '" + name + "' incompatível: esperado " + formatType(expected) + ", obtido " + formatType(actual) + ".");
            }
        }
        return sig.returnType();
    }

    private Type resolveArrayAccess(String name, List<RpnExpr> indices) {
        Type varType = symbols.lookupVar(name);
        if (varType == null) {
            error("Variável não declarada: '" + name + "'.");
            return null;
        }
        if (varType.dimensions() < indices.size()) {
            error("Acesso por índice inválido em '" + name + "': tipo " + formatType(varType) + " não suporta " + indices.size() + " índice(s).");
            return null;
        }
        for (RpnExpr idxExpr : indices) {
            Type idxType = evalRpnExpr(idxExpr, true);
            if (idxType != null && !idxType.equals(T_INT)) {
                error("Índice de array deve ser int, obtido " + formatType(idxType) + ".");
            }
        }
        return new Type(varType.base(), varType.dimensions() - indices.size());
    }

    private boolean applyOperator(String op, Deque<Type> stack) {
        if (op.equals("!")) {
            if (stack.isEmpty()) {
                error("Stack underflow no operador '!'.");
                return false;
            }
            Type a = stack.pop();
            if (!a.equals(T_BOOL)) {
                error("Operador '!' espera bool, obtido " + formatType(a) + ".");
                return false;
            }
            stack.push(T_BOOL);
            return true;
        }

        if (op.equals("sqrt")) {
            if (stack.isEmpty()) {
                error("Stack underflow no operador 'sqrt'.");
                return false;
            }
            Type a = stack.pop();
            if (!isNumeric(a)) {
                error("Operador 'sqrt' requer tipo numérico, obtido " + formatType(a) + ".");
                return false;
            }
            stack.push(T_FLOAT);
            return true;
        }

        if (op.equals("neg")) {
            if (stack.isEmpty()){
                error("Stack underflow no operador 'neg'.");
                return false;
            }
            else{
                Type t = stack.pop();
                if(!isNumeric(t)) {
                    error("Operador 'sqrt' requer tipo numérico, obtido " + formatType(t) + ".");
                    return false;
                }
                stack.push(t);
                return true;
            }
        }

        if (stack.size() < 2) {
            error("Stack underflow no operador '" + op + "': necessários 2 operandos.");
            return false;
        }

        Type right = stack.pop();
        Type left = stack.pop();

        switch (op) {
            case "+", "-", "*", "/", "^" -> {
                if (!isNumeric(left) || !isNumeric(right)) {
                    error("Operador '" + op + "' requer tipos numéricos, obtido " + formatType(left) + " e " + formatType(right) + ".");
                    return false;
                }
                stack.push((left.equals(T_FLOAT) || right.equals(T_FLOAT)) ? T_FLOAT : T_INT);
                return true;
            }
            case "<", "<=", ">", ">=" -> {
                if (!isNumeric(left) || !isNumeric(right)) {
                    error("Operador '" + op + "' requer tipos numéricos, obtido " + formatType(left) + " e " + formatType(right) + ".");
                    return false;
                }
                stack.push(T_BOOL);
                return true;
            }
            case "&&", "||" -> {
                if (!left.equals(T_BOOL) || !right.equals(T_BOOL)) {
                    error("Operador '" + op + "' requer bool, obtido " + formatType(left) + " e " + formatType(right) + ".");
                    return false;
                }
                stack.push(T_BOOL);
                return true;
            }
            case "==", "!=" -> {
                if (!isAssignable(left, right) && !isAssignable(right, left)) {
                    error("Operador '" + op + "' não pode comparar " + formatType(left) + " com " + formatType(right) + ".");
                    return false;
                }
                stack.push(T_BOOL);
                return true;
            }
            case "%" -> {
                if(!left.equals(T_INT) || !right.equals(T_INT)){
                    error("Operador '" + op + "' exige operandos do tipo int");
                    return false;
                }
                stack.push(T_INT);
                return true;
            }
            default -> {
                error("Operador desconhecido: '" + op + "'.");
                return false;
            }
        }
    }

    // --- Regras de Tipo e Promoção (int -> float apenas) ---

    private boolean isAssignable(Type target, Type source) {
        if (target.equals(source)) return true;
        return target.equals(T_FLOAT) && source.equals(T_INT);
    }

    private boolean isNumeric(Type t) {
        return t.equals(T_INT) || t.equals(T_FLOAT);
    }

    private String formatType(Type t) {
        return t.base().name().toLowerCase() + "[]".repeat(t.dimensions());
    }

    private void error(String message) {
        errors.add(message);
    }

    // Método auxiliar para variáveis nos argumentos de print
    private void validatePrintFormat(String fmt, List<Type> argTypes) {
        List<Character> specifiers = new ArrayList<>();

        for (int i = 0; i < fmt.length(); i++) {
            if (fmt.charAt(i) == '%') {
                if (i + 1 >= fmt.length()) {
                    error("Especificador de formato incompleto no final da string em 'print'.");
                    return;
                }
                char spec = fmt.charAt(++i);
                if (spec == '%') continue; // '%%' imprime um '%' literal
                specifiers.add(spec);
            }
        }

        if (specifiers.size() != argTypes.size()) {
            error("Formato de 'print' espera " + specifiers.size() + " argumento(s), mas recebeu " + argTypes.size() + ".");
            return;
        }

        for (int i = 0; i < specifiers.size(); i++) {
            char spec = specifiers.get(i);
            Type actual = argTypes.get(i);
            if (actual == null) continue;

            boolean valid = switch (spec) {
                case 'd' -> actual.equals(T_INT);
                case 'f' -> isNumeric(actual); // aceita float e promove int -> float
                case 's' -> actual.equals(T_STRING);
                case 'c' -> actual.equals(T_CHAR);
                case 'b' -> actual.equals(T_BOOL);
                case 'v' -> true;
                default -> {
                    error("Especificador desconhecido '%" + spec + "' em 'print'. Use %d, %f, %s, %c, %b ou %%.");
                    yield true; // evita erro duplicado abaixo
                }
            };

            if (!valid) {
                error("Especificador '%" + spec + "' em 'print' incompatível com tipo " + formatType(actual) + " (argumento " + (i + 2) + ").");
            }
        }
    }
}