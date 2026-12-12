package postc.ast;

import java.util.List;

public sealed interface Atom {
    record IntLit(int value) implements Atom {}
    record FloatLit(double value) implements Atom {}
    record BoolLit(boolean value) implements Atom {}
    record CharLit(char value) implements Atom {}
    record StringLit(String value) implements Atom {}
    record VarRef(String name) implements Atom {}
    record FuncCall(String name, List<RpnExpr> args) implements Atom {}
    record GroupedExpr(RpnExpr expr) implements Atom {}
    record Operator(String op) implements Atom {}
    record StackOp(String op) implements Atom {}
    record ArrayLit(List<RpnExpr> elements) implements Atom {}
    record ArrayAccess(String name, List<RpnExpr> indices) implements Atom {}
    record IncDec(String name, List<RpnExpr> indices, String op, boolean isPrefix) implements Atom {}

    record RpnExpr(List<Atom> atoms) {}
}