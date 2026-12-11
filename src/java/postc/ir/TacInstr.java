package postc.ir;

public sealed interface TacInstr{

    record Copy(String dst, String src) implements TacInstr{
        @Override public String toString() { return dst + " = " + src; }
    }
    record UnaryOp(String dst, String op, String arg) implements TacInstr{
        @Override public String toString() { return dst + " = " + op + " " + arg; }
    }
    record BinaryOp(String dst, String left, String op, String right) implements TacInstr{
        @Override public String toString() { return dst + " = " + left + " " + op + " " + right; }
    }
    record Label(String name) implements TacInstr{
        @Override public String toString() { return name + ":"; }
    }
    record Goto(String label) implements TacInstr{
        @Override public String toString() { return "goto " + label; }
    }
    record IfFalse(String cond, String label) implements TacInstr{
        @Override public String toString() { return "ifFalse " + cond + " " + " goto " + label; }
    }
    record Param(String arg) implements TacInstr{
        @Override public String toString() { return "param " + arg; }
    }
    record Call(String dst, String funcName, int argCount) implements TacInstr{
        @Override public String toString() {
            String call = "call " + funcName + ", " + argCount;
            return (dst == null) ? call : dst + " = " + call;
        }
    }
    record Rerturn(String value) implements TacInstr{
        @Override public String toString() {
            return (value == null) ? "return" : "return " + value;
        }
    }
    record NewArray(String dst, int size) implements TacInstr{
        @Override public String toString() { return dst + " = new_array " + size; }
    }
    record ArrayLoad(String dst, String array, String index) implements TacInstr{
        @Override public String toString() { return dst + " = " + array + "[" + index + "]"; }
    }
    record ArrayStore(String array, String index, String value) implements TacInstr{
        @Override public String toString() { return array + "[" + index + "] = " + value; }
    }
}
