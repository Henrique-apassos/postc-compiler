package postc.ast;

import postc.ast.Atom.RpnExpr;
import java.util.List;

public sealed interface Stmt{
    record VarDecl(String name, Type type, RpnExpr init) implements Stmt {} // init pode ser null (não atribuir valor)
    record Assign(String name, RpnExpr value) implements Stmt {}
    record ArrayAssign(String name, List<RpnExpr> indices, RpnExpr value) implements Stmt {}
    record If(RpnExpr condition, List<Stmt> thenBranch, List<Stmt> elseBranch) implements Stmt {}
    record While(RpnExpr condition, List<Stmt>body) implements Stmt {}
    record Return(RpnExpr value) implements Stmt {} // value pode ser null (void)
    record Break() implements Stmt {}
    record Continue() implements Stmt {}
    record ExprStmt(RpnExpr expr) implements Stmt {}
}