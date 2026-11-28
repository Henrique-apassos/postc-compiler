package postc.ast;

import java.util.List;

public record Program(List<FuncDecl> functions){
    public record Param(String name, Type type) {}
    public record FuncDecl(String name, Type returnType, List<Param> params, List<Stmt> body) {}
}