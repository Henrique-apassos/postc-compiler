package postc.semantic;

import postc.ast.Atom;
import postc.ast.Atom.RpnExpr;
import postc.ast.Program;
import postc.ast.Type;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record TypedAst(
        Program program,
        Map<RpnExpr, Type> exprTypes,
        Map<Atom, Type> atomTypes,
        List<String> errors,
        Set<Atom.FuncCall> varGroupCalls
) {
    public boolean hasErrors() {
        return !errors.isEmpty();
    }

    public boolean isVarGroup(Atom.FuncCall call) {
        return varGroupCalls.contains(call);
    }

    public Type typeOf(RpnExpr expr) {
        return exprTypes.get(expr);
    }

    public Type typeOf(Atom atom) {
        return atomTypes.get(atom);
    }
}