package postc.ir;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import postc.ast.Atom;
import postc.ast.Atom.RpnExpr;
import postc.ast.Program;
import postc.ast.Program.FuncDecl;
import postc.ast.Stmt;
import postc.ast.Type;
import postc.ast.Type.BaseType;
import postc.semantic.TypedAst;

public class TacGenerator{
    public record TacFunction(
        String name,
        Type returnType,
        List<String> params,
        List<TacInstr> instructions,
        Map<String, Type> varTypes
    ) {}

    public record LoopLabels(String startLabel, String endLabel) {}

    private final TypedAst typedAst;
    private List<TacInstr> currentCode;
    private Map<String, Type> currentVarTypes;
    private final Deque<LoopLabels> loopStack = new ArrayDeque<>();
    private int tempCounter = 0;
    private int labelCounter = 0;

    public TacGenerator(TypedAst typedAst){
        this.typedAst = typedAst;
    }

    public List<TacFunction> generate(){
        List<TacFunction> functions = new ArrayList<>();
        for (FuncDecl func : typedAst.program().functions()){
            functions.add(genFunction(func));
        }
        return functions;
    }

    private TacFunction genFunction(FuncDecl func){
        currentCode = new ArrayList<>();
        currentVarTypes = new HashMap<>();
        tempCounter = 0;
        loopStack.clear();

        List<String> params = new ArrayList<>();
        for(Program.Param param : func.params()){
            params.add(param.name());
            currentVarTypes.put(param.name(), param.type());
        }
        for(Stmt stmt : func.body()){
            genStmt(stmt);
        }

        return new TacFunction(
            func.name(),
            func.returnType(),
            params,
            currentCode,
            Collections.unmodifiableMap(currentVarTypes)
        );
    }

    private void genStmt(Stmt stmt){
        switch (stmt){
            case Stmt.VarDecl(var name, var type, var init) -> {
                currentVarTypes.put(name, type);
                if (init != null) {
                    String val = genRpnExpr(init);
                    emit(new TacInstr.Copy(name, val));
                }
            }

            case Stmt.Assign(var name, var value) -> {
                String val = genRpnExpr(value);
                emit(new TacInstr.Copy(name, val));
            }

            case Stmt.ArrayAssign(var name, var indices, var value) -> {
                String target = name;
                Type targetType = currentVarTypes.get(name);
                // Para arrays multidimensionais (ex: m[i][j] = v), carrega até a penúltima dimensão
                for (int i = 0; i < indices.size() - 1; i++) {
                    String idx = genRpnExpr(indices.get(i));
                    targetType = peelDimension(targetType);
                    String next = newTemp(targetType);
                    emit(new TacInstr.ArrayLoad(next, target, idx));
                    target = next;
                }
                String lastIdx = genRpnExpr(indices.getLast());
                String val = genRpnExpr(value);
                emit(new TacInstr.ArrayStore(target, lastIdx, val));
            }

            case Stmt.If(var cond, var thenBranch, var elseBranch) -> {
                String condTemp = genRpnExpr(cond);
                String elseLabel = newLabel("L_else");
                String endLabel = newLabel("L_end");

                if(elseBranch.isEmpty()){
                    emit(new TacInstr.IfFalse(condTemp, endLabel));
                    for (Stmt s : thenBranch) genStmt(s);
                    emit(new TacInstr.Label(endLabel));
                }
                else{
                    emit(new TacInstr.IfFalse(condTemp, elseLabel));
                    for (Stmt s : thenBranch) genStmt(s);
                    emit(new TacInstr.Goto(endLabel));
                    emit(new TacInstr.Label(elseLabel));
                    for (Stmt s : elseBranch) genStmt(s);
                    emit(new TacInstr.Label(endLabel));
                }
            }

            case Stmt.While(var cond, var body) -> {
                String startLabel = newLabel("L_while");
                String endLabel = newLabel("L_endwhile");

                emit(new TacInstr.Label(startLabel));
                String condTemp = genRpnExpr(cond);
                emit(new TacInstr.IfFalse(condTemp, endLabel));

                loopStack.push(new LoopLabels(startLabel, endLabel));
                for (Stmt s : body) genStmt(s);
                loopStack.pop();

                emit(new TacInstr.Goto(startLabel));
                emit(new TacInstr.Label(endLabel));
            }

            case Stmt.Return(var value) -> {
                if (value == null){
                    emit(new TacInstr.Return(null));
                }
                else{
                    String val = genRpnExpr(value);
                    emit(new TacInstr.Return(val));
                }
            }

            case Stmt.Break() -> emit(new TacInstr.Goto(loopStack.peek().endLabel()));

            case Stmt.Continue() -> emit(new TacInstr.Goto(loopStack.peek().startLabel()));

            case Stmt.ExprStmt(var expr) -> genRpnExpr(expr);

        }
    }

    private String genRpnExpr(RpnExpr expr){
        Deque<String> stack = new ArrayDeque<>();

        for (Atom atom : expr.atoms()){
            Type atomType = typedAst.typeOf(atom);

            switch (atom){
                case Atom.IntLit(var v) -> stack.push(String.valueOf(v));
                case Atom.FloatLit(var v) -> stack.push(String.valueOf(v));
                case Atom.BoolLit(var v) -> stack.push(String.valueOf(v));
                case Atom.CharLit(var v) -> stack.push("'" + v + "'");
                case Atom.StringLit(var v) -> stack.push("\"" + v + "\"");

                case Atom.VarRef(var name) -> stack.push(name);

                case Atom.GroupedExpr(var inner) -> stack.push(genRpnExpr(inner));

                case Atom.ArrayLit(var elements) ->{
                    String arrTemp = newTemp(atomType);
                    emit(new TacInstr.NewArray(arrTemp, elements.size()));
                    for(int i = 0; i < elements.size(); i++){
                        String elemVal = genRpnExpr(elements.get(i));
                        emit(new TacInstr.ArrayStore(arrTemp, String.valueOf(i), elemVal));
                    }
                    stack.push(arrTemp);
                }

                case Atom.ArrayAccess(var name, var indices) -> {
                    String current = name;
                    Type currentType = currentVarTypes.get(name);
                    for (RpnExpr idxExpr : indices){
                        String idx = genRpnExpr(idxExpr);
                        currentType = peelDimension(currentType);
                        String dst = newTemp(currentType);
                        emit(new TacInstr.ArrayLoad(dst, current, idx));
                        current = dst;
                    }
                    stack.push(current);
                }

                case Atom.FuncCall call -> {
                    if (typedAst.isVarGroup(call)) {
                        stack.push(call.name());
                        stack.push(genRpnExpr(call.args().getFirst()));
                        break;
                    }

                    String name = call.name();
                    List<RpnExpr> args = call.args();

                    // Avalia todos os argumentos antes de emitir os 'param' (evita conflito em chamadas aninhadas)
                    List<String> argVals = new ArrayList<>();
                    for(RpnExpr arg : args) {
                        argVals.add(genRpnExpr(arg));
                    }
                    for(String val : argVals) {
                        emit(new TacInstr.Param(val));
                    }

                    boolean isVoid = (atomType == null || atomType.base() == BaseType.VOID);
                    if(isVoid) {
                        emit(new TacInstr.Call(null, name, argVals.size()));
                    }
                    else {
                        String dst = newTemp(atomType);
                        emit(new TacInstr.Call(dst, name, argVals.size()));
                        stack.push(dst);
                    }
                }

                case Atom.StackOp(var op) -> {
                    if (op.equals("dup")) {
                        stack.push(stack.peek());
                    }
                    else if(op.equals("swap")){
                        String top = stack.pop();
                        String second = stack.pop();
                        stack.push(top);
                        stack.push(second);
                    }
                    else if (op.equals("over")) {
                        String b = stack.pop();
                        String a = stack.peek();
                        stack.push(b);
                        stack.push(a);
                    }
                    else if (op.equals("pop")){
                        stack.pop();
                    }
                }

                case Atom.Operator(var op) -> {
                    if(op.equals("!") || op.equals("sqrt") || op.equals("neg")){
                        String arg = stack.pop();
                        String dst = newTemp(atomType);
                        emit(new TacInstr.UnaryOp(dst, op, arg));
                        stack.push(dst);
                    }
                    else{
                        String right = stack.pop();
                        String left = stack.pop();
                        String dst = newTemp(atomType);
                        emit(new TacInstr.BinaryOp(dst, left, op, right));
                        stack.push(dst);
                    }
                }

                case Atom.IncDec(var name, var indices, var op, var isPrefix) -> {
                    if(indices.isEmpty()){
                        if(isPrefix){
                            String next = newTemp(atomType);
                            emit(new TacInstr.BinaryOp(next, name, op, "1"));
                            emit(new TacInstr.Copy(name, next));
                            stack.push(next);
                        }
                        else{
                            String oldVal = newTemp(atomType);
                            emit(new TacInstr.Copy(oldVal, name));
                            String next = newTemp(atomType);
                            emit(new TacInstr.BinaryOp(next, name, op, "1"));
                            emit(new TacInstr.Copy(name, next));
                            stack.push(oldVal);
                        }
                    }
                    else{
                        // Navega até o array final avaliando cada índice apenas uma vez
                        String targetArr = name;
                        Type targetType = currentVarTypes.get(name);
                        for(int i = 0; i < indices.size() - 1; i++){
                            String idx = genRpnExpr(indices.get(i));
                            targetType = peelDimension(targetType);
                            String nextArr = newTemp(targetType);
                            emit(new TacInstr.ArrayLoad(nextArr, targetArr, idx));
                            targetArr = nextArr;
                        }
                        String lastIdx = genRpnExpr(indices.getLast());

                        String oldVal = newTemp(atomType);
                        emit(new TacInstr.ArrayLoad(oldVal, targetArr, lastIdx));

                        String newVal = newTemp(atomType);
                        emit(new TacInstr.BinaryOp(newVal, oldVal, op, "1"));
                        emit(new TacInstr.ArrayStore(targetArr, lastIdx, newVal));

                        stack.push(isPrefix ? newVal : oldVal);
                    }
                }

            }
        }
        return stack.isEmpty() ? null : stack.pop();
    }

    private void emit(TacInstr instr){
        currentCode.add(instr);
    }

    private Type peelDimension(Type t){
        if(t == null || t.dimensions() <= 0) return t;
        return new Type(t.base(), t.dimensions() - 1);
    }

    private String newTemp(Type type){
        String name = "t" + (tempCounter++);
        if (type != null){
            currentVarTypes.put(name, type);
        }
        return name;
    }

    private String newLabel(String prefix){
        return prefix + "_" + (labelCounter++);
    }

}