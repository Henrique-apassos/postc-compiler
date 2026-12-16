package postc.ir;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import postc.ir.TacGenerator.TacFunction;

public class TacOptimizer {

    private static final int MAX_ITERATIONS = 10; // Impedir Loop infinito de melhoria não muito eficiente

    public List<TacFunction> optimize(List<TacFunction> functions){
        List<TacFunction> optimized = new ArrayList<>();
        for(TacFunction func : functions){
            optimized.add(optimizeFunction(func));
        }
        return optimized;
    }

    private TacFunction optimizeFunction(TacFunction func){
        List<TacInstr> code = new ArrayList<>(func.instructions());

        for(int iter = 0; iter < MAX_ITERATIONS; iter++){
            List<TacInstr> next = code;
            next = constantFoldingAndAlgebra(next);
            next = peepholeFuseTemps(next);
            next = copyAndConstantPropagation(next);
            next = deadCodeElimination(next);

            if(next.equals(code)){
                break;
            }
            code = next;
        }

        return new TacFunction(func.name(), func.returnType(), func.params(), code, func.varTypes());
    }

    // 1 - Constant Folding (simplifica constantes) & Simplificação Algébrica

    private List<TacInstr> constantFoldingAndAlgebra(List<TacInstr> code){
        List<TacInstr> out = new ArrayList<>();

        for(TacInstr instr : code){
            switch(instr){
                case TacInstr.BinaryOp(var dst, var left, var op, var right) -> {
                    String folded = tryFoldBinary(left, op, right);
                    if(folded != null){
                        out.add(new TacInstr.Copy(dst, folded));
                        continue;
                    }
                    TacInstr simplified = trySimplifyAlgebra(dst, left, op, right);
                    out.add(simplified != null ? simplified : instr);
                }

                case TacInstr.UnaryOp(var dst, var op, var arg) -> {
                    String folded = tryFoldUnary(op, arg);
                    out.add(folded != null ? new TacInstr.Copy(dst, folded) : instr);
                }

                case TacInstr.IfFalse(var cond, var label) -> {
                    if(cond.equals("true")){
                        // Nunca salta: remove a instrução
                    }
                    else if(cond.equals("false")){
                        // Sempre salta: vira desvio incondicional
                        out.add(new TacInstr.Goto(label));
                    }
                    else{
                        out.add(instr);
                    }
                }
                default -> out.add(instr);
            }
        }

        return out;
    }

    private String tryFoldBinary(String left, String op, String right){
        // Operações binárias
        if(isBool(left) && isBool(right)){
            boolean a = Boolean.parseBoolean(left);
            boolean b = Boolean.parseBoolean(right);
            return switch(op){
                case "&&" -> String.valueOf(a && b);
                case "||" -> String.valueOf(a || b);
                case "==" -> String.valueOf(a == b);
                case "!=" -> String.valueOf(a != b);
                default -> null;
            };
        }

        // Operações inteiras
        if(isInt(left) && isInt(right)){
            long a = Long.parseLong(left);
            long b = Long.parseLong(right);
            return switch(op){
                case "+" -> String.valueOf(a + b);
                case "-" -> String.valueOf(a - b);
                case "*" -> String.valueOf(a * b);
                case "/" -> (b != 0) ? String.valueOf(a / b) : null;
                case "%" -> (b != 0) ? String.valueOf(a % b) : null;
                case "^" -> String.valueOf(Math.pow(a, b));
                case "<" -> String.valueOf(a < b);
                case "<=" -> String.valueOf(a <= b);
                case ">" -> String.valueOf(a > b);
                case ">=" -> String.valueOf(a >= b);
                case "==" -> String.valueOf(a == b);
                case "!=" -> String.valueOf(a != b);
                default -> null;
            };
        }

        // Operações em ponto flutuante
        if(isNumber(left) && isNumber(right)){
            double a = Double.parseDouble(left);
            double b = Double.parseDouble(right);
            return switch(op){
                case "+" -> String.valueOf(a + b);
                case "-" -> String.valueOf(a - b);
                case "*" -> String.valueOf(a * b);
                case "/" -> (b != 0.0) ? String.valueOf(a / b) : null;
                case "^" -> String.valueOf(Math.pow(a, b));
                case "<" -> String.valueOf(a < b);
                case "<=" -> String.valueOf(a <= b);
                case ">" -> String.valueOf(a > b);
                case ">=" -> String.valueOf(a >= b);
                case "==" -> String.valueOf(a == b);
                case "!=" -> String.valueOf(a != b);
                default -> null;
            };
        }
        return null;
    }

    private String tryFoldUnary(String op, String arg){
        if(op.equals("!") && isBool(arg)){
            return String.valueOf(!Boolean.parseBoolean(arg));
        }
        if(op.equals("sqrt") && isNumber(arg)){
            double val = Double.parseDouble(arg);
            if (val >= 0){
                return String.valueOf(Math.sqrt(val));
            }
        }
        if(op.equals("neg") && isNumber(arg)){
            return arg.startsWith("-") ? arg.substring(1) : "-" + arg;
        }
        return null;
    }

    private TacInstr trySimplifyAlgebra(String dst, String left, String op, String right){
        return switch(op){
            case "+" -> {
                if(isZero(right)) yield new TacInstr.Copy(dst, left);
                if(isZero(left)) yield new TacInstr.Copy(dst, right);
                yield null;
            }
            case "-" -> isZero(right) ? new TacInstr.Copy(dst, left) : null;
            case "*" -> {
                if(isZero(right) || isZero(left)) yield new TacInstr.Copy(dst, "0");
                if(isOne(right)) yield new TacInstr.Copy(dst, left);
                if(isOne(left)) yield new TacInstr.Copy(dst, right);
                yield null;
            }
            case "/" -> isOne(right) ? new TacInstr.Copy(dst, left) : null;
            default -> null;
        };
    }

    // 2 - Peephole: fundir temporários de uso único (t0 = expr; x = t0 -> x = expr)

    private List<TacInstr> peepholeFuseTemps(List<TacInstr> code){
        Map<String, Integer> reads = countReads(code);
        List<TacInstr> out = new ArrayList<>();

        for(int i = 0; i < code.size(); i++){
            TacInstr curr = code.get(i);

            if(i + 1 < code.size() && code.get(i+1) instanceof TacInstr.Copy(var dst, var src)){
                String def = definedVar(curr);
                if(def != null && isTemp(def) && def.equals(src) && reads.getOrDefault(def, 0) == 1){
                    TacInstr fused = replaceDestination(curr, dst);
                    if(fused != null){
                        out.add(fused);
                        i++; // Pula o copy que foi fundido 
                        continue;
                    }
                }
            }

            out.add(curr);
        }

        return out;
    }

    private TacInstr replaceDestination(TacInstr instr, String newDst){
        return switch(instr){
            case TacInstr.BinaryOp(_, var l, var op, var r) -> new TacInstr.BinaryOp(newDst, l, op, r);
            case TacInstr.UnaryOp(_,var op, var arg) -> new TacInstr.UnaryOp( newDst, op, arg);
            case TacInstr.Call(_, var fn, var argc) -> new TacInstr.Call(newDst, fn, argc);
            case TacInstr.ArrayLoad(_, var arr, var idx) -> new TacInstr.ArrayLoad(newDst, arr, idx);
            case TacInstr.NewArray(_, var size) -> new TacInstr.NewArray(newDst, size);
            default -> null;
        };
    }
    
    // 3 - Propagação de cópias e constantes (dentro de cada bloco básico)
    
    private List<TacInstr> copyAndConstantPropagation(List<TacInstr> code){
        List<TacInstr> out = new ArrayList<>();
        Map<String, String> env = new HashMap<>();

        for(TacInstr instr : code){
            if(instr instanceof TacInstr.Label){
                env.clear(); // Limpa o ambiente para não propagar valores de outro caminho
                out.add(instr);
                continue;
            }

            switch(instr){
                case TacInstr.Copy(var dst, var src) -> {
                    String resolvedSrc = env.getOrDefault(src, src);
                    invalidate(env, dst);
                    if(!dst.equals(resolvedSrc)){
                        env.put(dst, resolvedSrc);
                        out.add(new TacInstr.Copy(dst, resolvedSrc));
                    }
                }
                case TacInstr.UnaryOp(var dst, var op, var arg) -> {
                    String rArg = env.getOrDefault(arg, arg);
                    invalidate(env, dst);
                    out.add(new TacInstr.UnaryOp(dst, op, rArg));
                }
                case TacInstr.BinaryOp(var dst, var left, var op, var right) -> {
                    String rLeft = env.getOrDefault(left, left);
                    String rRight = env.getOrDefault(right, right);
                    invalidate(env, dst);
                    out.add(new TacInstr.BinaryOp(dst, rLeft, op, rRight));
                }
                case TacInstr.IfFalse(var cond, var label) ->{
                    String rCond = env.getOrDefault(cond, cond);
                    out.add(new TacInstr.IfFalse(rCond, label));
                    env.clear();
                }
                case TacInstr.Goto g -> {
                    out.add(g);
                    env.clear();
                }
                case TacInstr.Param(var arg) -> {
                    out.add(new TacInstr.Param(env.getOrDefault(arg, arg)));
                }
                case TacInstr.Call(var dst, _, _) -> {
                    if(dst != null) invalidate(env, dst);
                    out.add(instr);
                }
                case TacInstr.Return(var val) -> {
                    String rVal = (val == null) ? null : env.getOrDefault(val, val);
                    out.add(new TacInstr.Return(rVal));
                    env.clear();
                }
                case TacInstr.NewArray(var dst, _) -> {
                    invalidate(env, dst);
                    out.add(instr);
                }
                case TacInstr.ArrayLoad(var dst, var arr, var idx) -> {
                    String rArr = env.getOrDefault(arr, arr);
                    String rIdx = env.getOrDefault(idx, idx);
                    invalidate(env, dst);
                    out.add(new TacInstr.ArrayLoad(dst, rArr, rIdx));
                }
                case TacInstr.ArrayStore(var arr, var idx, var val) -> {
                    String rArr = env.getOrDefault(arr, arr);
                    String rIdx = env.getOrDefault(idx, idx);
                    String rVal = env.getOrDefault(val, val);
                    out.add(new TacInstr.ArrayStore(rArr, rIdx, rVal));
                }
                default -> out.add(instr);
            };
        }
        return out;
    }

    private void invalidate(Map<String, String> env, String varName){
        env.remove(varName);
        env.entrySet().removeIf(e -> e.getValue().equals(varName));
    }

    // 4 - Eliminação de código morto (inalcançável, atribuições não lidas e labels)
    private List<TacInstr> deadCodeElimination(List<TacInstr> code){
        // Remove código inalcançável apos goto/return até o próximo Label
        List<TacInstr> reachable = new ArrayList<>();
        boolean unreachable = false;
        for (TacInstr instr : code){
            if(instr instanceof TacInstr.Label){
                unreachable = false;
                reachable.add(instr);
            }
            else if(!unreachable){
                reachable.add(instr);
                if(instr instanceof TacInstr.Goto || instr instanceof TacInstr.Return){
                    unreachable = true;
                }
            }
        }

        // Remove atribuições puras cujo o destino nunca é lido
        Map<String, Integer> reads = countReads(reachable);
        List<TacInstr> live = new ArrayList<>();
        for (TacInstr instr : reachable){
            if(isPureAssignment(instr)){
                String dst = definedVar(instr);
                if(dst != null && reads.getOrDefault(dst, 0) == 0){
                    continue;
                }
            }
            live.add(instr);
        }

        // Remove labels que não são referenciados por nenhum Goto ou IfFalse
        Set<String> usedLabels = new HashSet<>();
        for(TacInstr instr : live){
            if(instr instanceof TacInstr.Goto(var label)) usedLabels.add(label);
            if(instr instanceof TacInstr.IfFalse(_, var label)) usedLabels.add(label);
        }

        List<TacInstr> cleaned = new ArrayList<>();
        for(TacInstr instr : live){
            if(instr instanceof TacInstr.Label(var name) && !usedLabels.contains(name)){
                continue;
            }
            cleaned.add(instr);
        }
        
        return cleaned;
    }

    // Utilitários
    private boolean isBool(String s){
        return s.equals("true") || s.equals("false");
    }
    private boolean isInt(String s){
        return s.matches("-?\\d+");
    }
    private boolean isNumber(String s) {
        return s.matches("-?\\d+(\\.\\d+)?");
    }
    private boolean isZero(String s){
        return s.equals("0") || s.equals("0.0");
    }
    private boolean isOne(String s){
        return s.equals("1") || s.equals("1.0");
    }
    private boolean isTemp(String s){
        return s.length() >= 2 && s.charAt(0) == 't' && Character.isDigit(s.charAt(1));
    }

    private Map<String, Integer> countReads(List<TacInstr> code){
        Map<String, Integer> counts = new HashMap<>();
        for(TacInstr instr : code){
            switch(instr){
                case TacInstr.Copy(_, var src) -> inc(counts, src);
                case TacInstr.UnaryOp(_, _, var arg) -> inc(counts, arg);
                case TacInstr.BinaryOp(_, var left, _, var right) -> {
                    inc(counts, left);
                    inc(counts, right);
                }
                case TacInstr.IfFalse(var cond,_) -> inc(counts, cond);
                case TacInstr.Param(var arg) -> inc(counts, arg);
                case TacInstr.Return(var val) -> {
                    if(val != null) inc(counts, val);
                }
                case TacInstr.ArrayLoad(_, var arr, var idx) -> {
                    inc(counts, arr);
                    inc(counts, idx);
                }
                case TacInstr.ArrayStore(var arr, var idx, var val) -> {
                    inc(counts, arr);
                    inc(counts, idx);
                    inc(counts, val);
                }
                default -> {}
            };
        }
        return counts;
    }
    private void inc(Map<String, Integer> map, String operand){
        map.merge(operand, 1, Integer::sum);
    }
    private String definedVar(TacInstr instr){
        return switch(instr){
            case TacInstr.Copy(var dst, _) -> dst;
            case TacInstr.UnaryOp(var dst, _, _) -> dst;
            case TacInstr.BinaryOp(var dst, _, _, _) -> dst;
            case TacInstr.Call(var dst, _, _ ) -> dst;
            case TacInstr.NewArray(var dst, _) -> dst;
            case TacInstr.ArrayLoad(var dst, _, _) -> dst;
            default -> null;
        };
    }
    private boolean isPureAssignment(TacInstr instr){
        return instr instanceof TacInstr.Copy
            || instr instanceof TacInstr.UnaryOp
            || instr instanceof TacInstr.BinaryOp
            || instr instanceof TacInstr.ArrayLoad
            || instr instanceof TacInstr.NewArray;
    }
}