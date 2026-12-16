package postc.ir;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Scanner;

import postc.ir.TacGenerator.TacFunction;

public class TacInterpreter {

    private final Map<String, TacFunction> functions = new HashMap<>();
    private final Scanner scanner = new Scanner(System.in);

    public void run(List<TacFunction> tacFunctions){
        functions.clear();
        for(TacFunction fn : tacFunctions){
            functions.put(fn.name(), fn);
        }

        TacFunction mainFn =functions.get("main");
        if(mainFn == null){
            throw new RuntimeException("Função 'main' não encontrada.");
        }

        executeFunction(mainFn, List.of());
    }

    private Object executeFunction(TacFunction fn, List<Object> args){
        Map<String, Object> frame = new HashMap<>();
        for(int i=0; i < fn.params().size(); i++){
            frame.put(fn.params().get(i), args.get(i));
        }

        List<TacInstr> code = fn.instructions();
        Map<String, Integer> labels = indexLabels(code);
        List<Object> pedingParams = new ArrayList<>();

        int pc = 0;
        while(pc < code.size()){
            TacInstr instr = code.get(pc);

            switch(instr){
                case TacInstr.Label _ -> pc++;

                case TacInstr.Copy(var dst, var src) -> {
                    frame.put(dst, resolve(src, frame));
                    pc++;
                }
                case TacInstr.UnaryOp(var dst, var op, var arg) -> {
                    frame.put(dst, evalUnary(op, resolve(arg, frame)));
                    pc++;
                }
                case TacInstr.BinaryOp(var dst, var left, var op, var right) -> {
                    frame.put(dst, evalBinary(op, resolve(left, frame), resolve(right, frame)));
                    pc++;
                }

                case TacInstr.Goto(var label) -> pc = jumpTo(labels, label);

                case TacInstr.IfFalse(var cond, var label) -> {
                    boolean val = (Boolean) resolve(cond, frame);
                    pc = val ? pc + 1 : jumpTo(labels, label);
                }

                case TacInstr.Param(var arg) -> {
                    pedingParams.add(resolve(arg, frame));
                    pc++;
                }

                case TacInstr.Call(var dst, var name, var argc) -> {
                    int start = pedingParams.size() - argc;
                    List<Object> callArgs = new ArrayList<>(pedingParams.subList(start, pedingParams.size()));
                    pedingParams.subList(start, pedingParams.size()).clear();

                    Object result = invoke(name, callArgs);
                    if(dst != null){
                        frame.put(dst, result);
                    }
                    pc++;
                }

                case TacInstr.Return(var val) -> {
                    return (val == null) ? null : resolve(val, frame);
                }

                case TacInstr.NewArray(var dst, var size) -> {
                    frame.put(dst, new Object[size]);
                    pc++;
                }

                case TacInstr.ArrayLoad(var dst, var arr, var idx) -> {
                    Object[] array = (Object[]) resolve(arr, frame);
                    int index = ((Number) resolve(idx, frame)).intValue();
                    frame.put(dst, array[index]);
                    pc++;
                }

                case TacInstr.ArrayStore(var arr, var idx, var val) -> {
                    Object[] array = (Object[]) resolve(arr, frame);
                    int index = ((Number) resolve(idx, frame)).intValue();
                    array[index] = resolve(val, frame);
                    pc++;
                }
            }
        }

        return null;
    }

    // Chamadas de Função e Builtins
    private Object invoke(String name, List<Object> args){
        return switch(name){
            case "print" -> {
                execPrint(args);
                yield null;
            }
            case "len" -> {
                Object target = args.getFirst();
                if(target instanceof Object[] arr) yield (long) arr.length;
                if(target instanceof String s) yield (long) s.length();
                throw new RuntimeException("len() não suporta: "+ target);
            }
            case "abs" -> {
                Object val = args.getFirst();
                if(val instanceof Long l) yield Math.abs(l);
                if(val instanceof Double d) yield Math.abs(d);
                throw new RuntimeException("abs() não suporta: " + val);
            }
            case "scan" -> scanner.nextLine();
            case "readInt" -> Long.parseLong(scanner.next().trim());
            case "readFloat" -> Double.parseDouble(scanner.next().trim());
            default -> {
                TacFunction fn = functions.get(name);
                if(fn == null){
                    throw new RuntimeException("Função não encontrada em tempo de execução: " + name);
                }
                yield executeFunction(fn, args);
            }
        };
    }

    private void execPrint(List<Object> args){
        if(args.size() == 1){
            System.out.print(formatValue(args.getFirst()));
            return;
        }

        String fmt = String.valueOf(args.getFirst());
        StringBuilder sb = new StringBuilder();
        int argIdx = 1;

        for(int i = 0; i < fmt.length(); i++){
            char c = fmt.charAt(i);
            if(c == '%' && i + 1 < fmt.length()){
                char spec = fmt.charAt(++i);
                if(spec == '%'){
                    sb.append('%');
                }
                else{
                    Object val = args.get(argIdx++);
                    if(spec == 'f' && val instanceof Number n){
                        sb.append(n.doubleValue());
                    }
                    else{
                        sb.append(formatValue(val));
                    }
                }
            }
            else{
                sb.append(c);
            }
        }
        System.out.print(sb);
    }

    private String formatValue(Object val){
        if(val instanceof Object[] arr){
            return Arrays.deepToString(arr);
        }
        return String.valueOf(val);
    }

    // Avaliação de Operadores e Literais
    private Object evalUnary(String op, Object arg){
        return switch(op){
            case "!" -> !(Boolean) arg;
            case "sqrt" -> Math.sqrt(((Number) arg).doubleValue());
            case "neg" -> {
                if (arg instanceof Double || arg instanceof Float){
                    yield -((Number) arg).doubleValue();
                }
                yield -((Number) arg).longValue();
            }
            default -> throw new RuntimeException("Operador unário desconhecido: " + op);
        };
    }

    private Object evalBinary(String op, Object left, Object right){
        if(op.equals("&&")) return (Boolean) left && (Boolean) right;
        if(op.equals("||")) return (Boolean) left || (Boolean) right;
        if(op.equals("==")) return Objects.equals(left, right);
        if(op.equals("!=")) return !Objects.equals(left, right);

        boolean isFloat = (left instanceof Double) || (right instanceof Double);
        if(!isFloat && left instanceof Long a && right instanceof Long b){
            return switch(op){
                case "+" -> a + b;
                case "-" -> a - b;
                case "*" -> a * b;
                case "/" -> a / b;
                case "%" -> a % b;
                case "^" -> Math.pow(a, b);
                case "<" -> a < b;
                case "<=" -> a <= b;
                case ">" -> a > b;
                case ">=" -> a >= b;
                default -> throw new RuntimeException("Operador desconhecido: " + op);
            };
        }

        double a = ((Number) left).doubleValue();
        double b = ((Number) right).doubleValue();
        return switch(op){
                case "+" -> a + b;
                case "-" -> a - b;
                case "*" -> a * b;
                case "/" -> a / b;
                case "^" -> Math.pow(a, b);
                case "<" -> a < b;
                case "<=" -> a <= b;
                case ">" -> a > b;
                case ">=" -> a >= b;
                default -> throw new RuntimeException("Operador desconhecido: " + op);
        };
    }

    private Object resolve(String operand, Map<String, Object> frame){
        if(frame.containsKey(operand)){
            return frame.get(operand);
        }
        if(operand.equals("true")) return Boolean.TRUE;
        if(operand.equals("false")) return Boolean.FALSE;
        if(operand.length() >= 2 && operand.startsWith("\"") && operand.endsWith("\"")){
            return unescape(operand.substring(1, operand.length() - 1));
        }
        if(operand.length() >= 2 && operand.startsWith("'") && operand.endsWith("'")){
            return unescape(operand.substring(1, operand.length() - 1)).charAt(0);
        }
        if(operand.matches("-?\\d+")){
            return Long.parseLong(operand);
        }
        if (operand.matches("-?\\d+\\.\\d+")) {
            return Double.parseDouble(operand);
        }
        throw new RuntimeException("Operando não inicializado ou inválido: " + operand);
    }

    private String unescape(String s){
        return s.replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\");
    }

    private Map<String, Integer> indexLabels(List<TacInstr> code){
        Map<String, Integer> labels = new HashMap<>();
        for(int i = 0; i < code.size(); i++){
            if(code.get(i) instanceof TacInstr.Label(var name)){
                labels.put(name, i);
            }
        }
        return labels;
    }

    private int jumpTo(Map<String, Integer> labels, String label){
        Integer target = labels.get(label);
        if(target == null){
            throw new RuntimeException("Label não encontrado: " + label);
        }
        return target;
    }
}
