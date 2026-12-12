package postc.ast;

import postc.ast.Atom.RpnExpr;
import postc.ast.Program.FuncDecl;
import postc.ast.Program.Param;
import postc.grammar.PostCBaseVisitor;
import postc.grammar.PostCParser;

import java.util.List;

public class AstBuilder extends PostCBaseVisitor<Object> {

    @Override
    public Program visitProg(PostCParser.ProgContext ctx) {
        List<FuncDecl> functions = ctx.funcDecl().stream()
                .map(this::visitFuncDecl)
                .toList();
        return new Program(functions);
    }

    @Override
    public FuncDecl visitFuncDecl(PostCParser.FuncDeclContext ctx) {
        String name = ctx.ID().getText();
        Type returnType = visitType(ctx.type());
        List<Param> params = ctx.paramList() == null
                ? List.of()
                : ctx.paramList().param().stream().map(this::visitParam).toList();
        List<Stmt> body = visitBlock(ctx.block());
        return new FuncDecl(name, returnType, params, body);
    }

    @Override
    public Param visitParam(PostCParser.ParamContext ctx) {
        return new Param(ctx.ID().getText(), visitType(ctx.type()));
    }

    @Override
    public Type visitType(PostCParser.TypeContext ctx) {
        var base = Type.BaseType.fromString(ctx.baseType().getText());
        int dims = ctx.LBRACKET().size();
        return new Type(base, dims);
    }

    @Override
    public List<Stmt> visitBlock(PostCParser.BlockContext ctx) {
        return ctx.stmt().stream()
                .map(stmtCtx -> (Stmt) visit(stmtCtx))
                .toList();
    }

    // --- Comandos (Statements) ---

    @Override
    public Stmt visitVarDeclStmt(PostCParser.VarDeclStmtContext ctx) {
        var decl = ctx.varDecl();
        String name = decl.ID().getText();
        Type type = visitType(decl.type());
        RpnExpr init = decl.rpnExpr() == null ? null : visitRpnExpr(decl.rpnExpr());
        return new Stmt.VarDecl(name, type, init);
    }

    @Override
    public Stmt visitAssignStmtRule(PostCParser.AssignStmtRuleContext ctx) {
        var assign = ctx.assignStmt();
        String name = assign.ID().getText();
        List<PostCParser.RpnExprContext> exprs = assign.rpnExpr();

        // O último rpnExpr da regra é sempre o valor após o '='
        RpnExpr value = visitRpnExpr(exprs.getLast());

        if (exprs.size() == 1) {
            return new Stmt.Assign(name, value);
        }

        List<RpnExpr> indices = exprs.subList(0, exprs.size() - 1).stream()
                .map(this::visitRpnExpr)
                .toList();
        return new Stmt.ArrayAssign(name, indices, value);
    }

    @Override
    public Stmt visitIfStmtRule(PostCParser.IfStmtRuleContext ctx) {
        return visitIfStmt(ctx.ifStmt());
    }

    @Override
    public Stmt.If visitIfStmt(PostCParser.IfStmtContext ctx) {
        RpnExpr condition = visitRpnExpr(ctx.rpnExpr());
        List<Stmt> thenBranch = visitBlock(ctx.block(0));
        List<Stmt> elseBranch = List.of();

        if (ctx.ifStmt() != null) {
            // else if (...)
            elseBranch = List.of(visitIfStmt(ctx.ifStmt()));
        } else if (ctx.block().size() > 1) {
            // else { ... }
            elseBranch = visitBlock(ctx.block(1));
        }

        return new Stmt.If(condition, thenBranch, elseBranch);
    }

    @Override
    public Stmt visitWhileStmtRule(PostCParser.WhileStmtRuleContext ctx) {
        var w = ctx.whileStmt();
        return new Stmt.While(visitRpnExpr(w.rpnExpr()), visitBlock(w.block()));
    }

    @Override
    public Stmt visitReturnStmt(PostCParser.ReturnStmtContext ctx) {
        RpnExpr value = ctx.rpnExpr() == null ? null : visitRpnExpr(ctx.rpnExpr());
        return new Stmt.Return(value);
    }

    @Override
    public Stmt visitBreakStmt(PostCParser.BreakStmtContext ctx) {
        return new Stmt.Break();
    }

    @Override
    public Stmt visitContinueStmt(PostCParser.ContinueStmtContext ctx) {
        return new Stmt.Continue();
    }

    @Override
    public Stmt visitExprStmt(PostCParser.ExprStmtContext ctx) {
        return new Stmt.ExprStmt(visitRpnExpr(ctx.rpnExpr()));
    }

    // --- Expressões RPN e Átomos ---

    @Override
    public RpnExpr visitRpnExpr(PostCParser.RpnExprContext ctx) {
        List<Atom> atoms = ctx.atom().stream()
                .map(atomCtx -> (Atom) visit(atomCtx))
                .toList();
        return new RpnExpr(atoms);
    }

    @Override
    public Atom visitFuncCall(PostCParser.FuncCallContext ctx) {
        String name = ctx.ID().getText();
        List<RpnExpr> args = ctx.argList() == null
                ? List.of()
                : ctx.argList().rpnExpr().stream().map(this::visitRpnExpr).toList();
        return new Atom.FuncCall(name, args);
    }

    @Override
    public Atom visitArrayAccess(PostCParser.ArrayAccessContext ctx) {
        String name = ctx.ID().getText();
        List<RpnExpr> indices = ctx.rpnExpr().stream()
                .map(this::visitRpnExpr)
                .toList();
        return new Atom.ArrayAccess(name, indices);
    }

    @Override
    public Atom visitGroupedExpr(PostCParser.GroupedExprContext ctx) {
        return new Atom.GroupedExpr(visitRpnExpr(ctx.rpnExpr()));
    }

    @Override
    public Atom visitArrayLit(PostCParser.ArrayLitContext ctx) {
        List<RpnExpr> elements = ctx.argList() == null
                ? List.of()
                : ctx.argList().rpnExpr().stream().map(this::visitRpnExpr).toList();
        return new Atom.ArrayLit(elements);
    }

    @Override
    public Atom visitIntLit(PostCParser.IntLitContext ctx) {
        return new Atom.IntLit(Integer.parseInt(ctx.INT().getText()));
    }

    @Override
    public Atom visitFloatLit(PostCParser.FloatLitContext ctx) {
        return new Atom.FloatLit(Double.parseDouble(ctx.FLOAT().getText()));
    }

    @Override
    public Atom visitBoolLit(PostCParser.BoolLitContext ctx) {
        return new Atom.BoolLit(Boolean.parseBoolean(ctx.BOOL().getText()));
    }

    @Override
    public Atom visitCharLit(PostCParser.CharLitContext ctx) {
        String raw = ctx.CHAR().getText();
        String inner = raw.substring(1, raw.length() - 1);
        return new Atom.CharLit(unescape(inner).charAt(0));
    }

    @Override
    public Atom visitStringLit(PostCParser.StringLitContext ctx) {
        String raw = ctx.STRING().getText();
        String inner = raw.substring(1, raw.length() - 1);
        return new Atom.StringLit(unescape(inner));
    }

    @Override
    public Atom visitVarRef(PostCParser.VarRefContext ctx) {
        return new Atom.VarRef(ctx.ID().getText());
    }

    @Override
    public Atom visitOperator(PostCParser.OperatorContext ctx) {
        return new Atom.Operator(ctx.op().getText());
    }

    @Override
    public Atom visitStackOperator(PostCParser.StackOperatorContext ctx) {
        return new Atom.StackOp(ctx.getText());
    }

    private String unescape(String s) {
        return s.replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\r", "\r")
                .replace("\\'", "'")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    @Override
    public Atom visitPreIncDec(PostCParser.PreIncDecContext ctx){
        String name = ctx.ID().getText();
        String op = (ctx.INC() != null) ? "+" : "-";
        List<Atom.RpnExpr> indices = ctx.rpnExpr().stream()
            .map(e -> (Atom.RpnExpr) visit(e))
            .toList();
        return new Atom.IncDec(name, indices, op, true);
    }

    @Override
    public Atom visitPostIncDec(PostCParser.PostIncDecContext ctx){
        String name = ctx.ID().getText();
        String op = (ctx.INC() != null) ? "+" : "-";
        List<Atom.RpnExpr> indices = ctx.rpnExpr().stream()
            .map(e -> (Atom.RpnExpr) visit(e))
            .toList();
        return new Atom.IncDec(name, indices, op, false);
    }
}