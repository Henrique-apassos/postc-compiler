package postc.ir;

import postc.ast.*;
import postc.ast.Atom.RpnExpr;
import postc.ast.Program.FuncDecl;
import postc.ast.Type.BaseType;
import postc.semantic.TypedAst;

import java.util.*;

public class TacGenerator{
    public record TacFunction(String name, List<String> params, List<TacInstr> instructions) {}

    public record LoopLabels(String startLabel, String endLabel) {}

    private final TypedAst typedAst;
    private List<TacInstr> currentCode;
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
        tempCounter = 0;
        loopStack.clear();

        List<String> params = func.params().stream().map(Program.Param::name).toList();
        for (Stmt stmt : func.body()){
            genStmt(stmt);
        }
        return new TacFunction(func.name(), params, currentCode);
    }

    private void genStmt(Stmt stmt){
        switch (stmt){
            case Stmt.VarDecl(var name, _, var init) -> {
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
                // Para arrays multidimensionais (ex: m[i][j] = v), carrega até a penúltima dimensão
                for (int i = 0; i < indices.size() - 1; i++) {
                    String idx = genRpnExpr(indices.get(i));
                    String next = newTemp();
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
                    emit(new TacInstr.IfFalse(condTemp, endLabel));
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
            switch (atom){
                case Atom.IntLit(var v) -> stack.push(String.valueOf(v));
                case Atom.FloatLit(var v) -> stack.push(String.valueOf(v));
                case Atom.BoolLit(var v) -> stack.push(String.valueOf(v));
                case Atom.CharLit(var v) -> stack.push("'" + v + "'");
                case Atom.StringLit(var v) -> stack.push("\"" + v + "\"");

                case Atom.VarRef(var name) -> stack.push(name);

                case Atom.GroupedExpr(var inner) -> stack.push(genRpnExpr(inner));

                case Atom.ArrayLit(var elements) ->{
                    String arrTemp = newTemp();
                    emit(new TacInstr.NewArray(arrTemp, elements.size()));
                    for(int i = 0; i < elements.size(); i++){
                        String elemVal = genRpnExpr(elements.get(i));
                        emit(new TacInstr.ArrayStore(arrTemp, String.valueOf(i), elemVal));
                    }
                    stack.push(arrTemp);
                }

                case Atom.ArrayAccess(var name, var indices) -> {
                    String current = name;
                    for (RpnExpr idxExpr : indices){
                        String idx = genRpnExpr(idxExpr);
                        String dst = newTemp();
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

                    // Avalia todos os argumentos antes de emitir os 'param' (evita conflito em
                    // chamadas aninhadas)
                    List<String> argVals = new ArrayList<>();
                    for(RpnExpr arg : args) {
                        argVals.add(genRpnExpr(arg));
                    }
                    for(String val : argVals) {
                        emit(new TacInstr.Param(val));
                    }

                    Type retType = typedAst.typeOf(atom);
                    boolean isVoid = (retType == null || retType.base() == BaseType.VOID);
                    if(isVoid) {
                        emit(new TacInstr.Call(null, name, argVals.size()));
                    }
                    else {
                        String dst = newTemp();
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
                }

                case Atom.Operator(var op) -> {
                    if(op.equals("!") || op.equals("sqrt")){
                        String arg = stack.pop();
                        String dst = newTemp();
                        emit(new TacInstr.UnaryOp(dst, op, arg));
                        stack.push(dst);
                    }
                    else{
                        String right = stack.pop();
                        String left = stack.pop();
                        String dst = newTemp();
                        emit(new TacInstr.BinaryOp(dst, left, op, right));
                        stack.push(dst);
                    }
                }

                case Atom.IncDec(var name, var indices, var op, var isPrefix) -> {
                    if(indices.isEmpty()){
                        if(isPrefix){
                            String next = newTemp();
                            emit(new TacInstr.BinaryOp(next, name, op, "1"));
                            emit(new TacInstr.Copy(name, next));
                            stack.push(next);
                        }
                        else{
                            String oldVal = newTemp();
                            emit(new TacInstr.Copy(oldVal, name));
                            String next = newTemp();
                            emit(new TacInstr.BinaryOp(next, name, op, "1"));
                            emit(new TacInstr.Copy(name, next));
                            stack.push(oldVal);
                        }
                    }
                    else{
                        // Navega até o array final avaliando cada índice apenas uma vez
                        String targetArr = name;
                        for(int i = 0; i < indices.size(); i++){
                            String idx = genRpnExpr(indices.get(i));
                            String nextArr = newTemp();
                            emit(new TacInstr.ArrayLoad(nextArr, targetArr, idx));
                            targetArr = nextArr;
                        }
                        String lastIdx = genRpnExpr(indices.getLast());

                        String oldVal = newTemp();
                        emit(new TacInstr.ArrayLoad(oldVal, targetArr, lastIdx));

                        String newVal = newTemp();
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

    private String newTemp(){
        return "t" + (tempCounter++);
    }

    private String newLabel(String prefix){
        return prefix + "_" + (labelCounter++);
    }

}