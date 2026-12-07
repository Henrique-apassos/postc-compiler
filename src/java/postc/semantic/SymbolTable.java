package postc.semantic;

import postc.ast.Type;
import java.util.*;

public class SymbolTable {
    public record FuncSignature(Type returnType, List<Type> paramTypes) {}

    private final Map<String, FuncSignature> functions = new HashMap<>();
    private final Deque<Map<String, Type>> scopes = new ArrayDeque<>();

    public SymbolTable() {
        enterScope(); // escopo global
    }

    public boolean defineFunction(String name, FuncSignature sig) {
        return functions.putIfAbsent(name, sig) == null;
    }

    public FuncSignature lookupFunction(String name) {
        return functions.get(name);
    }

    public void enterScope() {
        scopes.push(new HashMap<>());
    }

    public void exitScope() {
        scopes.pop();
    }

    public boolean defineVar(String name, Type type) {
        Map<String, Type> current = scopes.peek();
        if (current == null) throw new IllegalStateException("Nenhum escopo ativo");
        return current.putIfAbsent(name, type) == null;
    }

    public Type lookupVar(String name) {
        for (Map<String, Type> scope : scopes) {
            Type t = scope.get(name);
            if (t != null) return t;
        }
        return null;
    }
}