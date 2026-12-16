package postc.codegen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import postc.ast.Type;
import postc.ast.Type.BaseType;
import postc.ir.TacGenerator.TacFunction;
import postc.ir.TacInstr;

public class RiscVCodeGenerator {

    private final Map<String, TacFunction> functionMap = new HashMap<>();
    private final Map<String, String> stringLiterals = new LinkedHashMap<>();
    private final Map<String, String> floatLiterals = new LinkedHashMap<>();
    private final StringBuilder textSection = new StringBuilder();
    private int strCounter = 0;
    private int fltCounter = 0;

    public String generate(List<TacFunction> functions){
        functionMap.clear();
        stringLiterals.clear();
        floatLiterals.clear();
        textSection.setLength(0);
        strCounter = 0;
        fltCounter = 0;

        for(TacFunction fn : functions){
            functionMap.put(fn.name(), fn);
        }

        for(TacFunction fn : functions){
            emitFunction(fn);
        }

        StringBuilder asm = new StringBuilder();

        if(!stringLiterals.isEmpty() || !floatLiterals.isEmpty()){
            asm.append(".section .rodata\n");
            for (var entry : stringLiterals.entrySet()) {
                asm.append(entry.getValue()).append(":\n");
                asm.append("    .asciz \"").append(escapeAsmString(entry.getKey())).append("\"\n");
            }
            if(!floatLiterals.isEmpty()){
                asm.append("    .align 3\n");
                for(var entry : floatLiterals.entrySet()){
                    asm.append(entry.getValue()).append(":\n");
                    asm.append("    .double ").append(entry.getKey()).append("\n");
                }
            }
            asm.append("\n");
        }

        asm.append(".section .text\n");
        asm.append(".globl main\n\n");
        asm.append(textSection);
        return asm.toString();
    }

    private void emitFunction(TacFunction fn){
        Map<String, Type> varTypes = fn.varTypes();
        Map<String, Integer> slots = allocateStackSlots(fn);

        // 16 bytes reservados para ra e s0 + 8 bytes por variável/temporário, alinhado a 16 bytes
        int rawSize = 16 + slots.size() * 8;
        int frameSize = ((rawSize + 15) / 16) * 16;
        String epilogueLabel = ".L_epilogue_" + fn.name();

        textSection.append(fn.name()).append(":\n");
        emit("addi sp, sp, -" + frameSize);
        emit("sd ra, " + (frameSize - 8) + "(sp)");
        emit("sd s0, " + (frameSize - 16) + "(sp)");
        emit("addi s0, sp, " + frameSize);

        // Salva os parâmetros recebidos em a0..a7 (int/ptr) e fa0..fa7 (float) nos slots da pilha
        int intArgIdx = 0;
        int fltArgIdx = 0;
        for(String param : fn.params()){
            if(isFloatVar(param, varTypes)){
                storeFloat(param, "fa" + (fltArgIdx++), slots);
            }
            else{
                storeInt(param, "a" + (intArgIdx++), slots);
            }
        }

        List<String> pendingParams = new ArrayList<>();

        for(TacInstr instr : fn.instructions()){
            switch(instr){
                case TacInstr.Label(var name) -> textSection.append(name).append(":\n");
                case TacInstr.Copy(var dst, var src) -> {
                    if(isFloatVar(dst, varTypes)){
                        loadAsFloat(src, "ft0", slots, varTypes);
                        storeFloat(dst, "ft0", slots);
                    }
                    else{
                        loadInt(src, "t0", slots);
                        storeInt(dst, "t0", slots);
                    }
                }
                case TacInstr.UnaryOp(var dst, var op, var arg) -> {
                    if(op.equals("!")){
                        loadInt(arg, "t0", slots);
                        emit("seqz t0, t0");
                        storeInt(dst, "t0", slots);
                    }
                    else if(op.equals("sqrt")){
                        loadAsFloat(arg, "ft0", slots, varTypes);
                        emit("fsqrt.d ft0, ft0");
                        storeFloat(dst, "ft0", slots);
                    }
                    else if(op.equals("neg")){
                        if(isFloatVar(dst, varTypes)){
                            loadAsFloat(arg, "ft0", slots, varTypes);
                            emit("fneg.d ft0, ft0");
                            storeFloat(dst, "ft0", slots);
                        }
                        else{
                            loadInt(op, "t0", slots);
                            emit("neg t0, t0");
                            storeInt(dst, "t0", slots);
                        }
                    }
                    else{
                        throw new UnsupportedOperationException("Operador unitário não suportado: " + op);
                    }
                }
                case TacInstr.BinaryOp(var dst, var left, var op, var right) -> emitBinaryOp(dst, left, op, right, slots, varTypes);
                case TacInstr.Goto(var label) -> emit("j " + label);
                case TacInstr.IfFalse(var cond, var label) -> {
                    loadInt(cond, "t0", slots);
                    emit("beqz t0, " + label);
                }
                case TacInstr.Param(var arg) -> pendingParams.add(arg);
                case TacInstr.Call(var dst, var name, var argc) -> {
                    int start = pendingParams.size() - argc;
                    List<String> callArgs = new ArrayList<>(pendingParams.subList(start, pendingParams.size()));
                    pendingParams.subList(start, pendingParams.size()).clear();
                    emitCall(dst, name, callArgs, slots, varTypes);
                }
                case TacInstr.Return(var val) -> {
                    if(val != null){
                        if(isScalarFloat(fn.returnType())){
                            loadAsFloat(val, "fa0", slots, varTypes);
                        }
                        else{
                            loadInt(val, "a0", slots);
                        }
                    }
                    emit("j " + epilogueLabel);
                }
                case TacInstr.NewArray(var dst, var size) -> {
                    emit("li a0, " + size);
                    emit("call postc_new_array");
                    storeInt(dst, "a0", slots);
                }
                case TacInstr.ArrayLoad(var dst, var arr, var idx) -> {
                    loadInt(arr, "t0", slots);
                    loadInt(idx, "t1", slots);
                    emit("slli t1, t1, 3");
                    emit("add t0, t0, t1");
                    if(isFloatVar(dst, varTypes)){
                        emit("fld ft0, 0(t0)");
                        storeFloat(dst, "ft0", slots);
                    }
                    else{
                        emit("ld t2, 0(t0)");
                        storeInt(dst, "t2", slots);
                    }
                }
                case TacInstr.ArrayStore(var arr, var idx, var val) -> {
                    loadInt(arr, "t0", slots);
                    loadInt(idx, "t1", slots);
                    emit("slli t1, t1, 3");
                    emit("add t0, t0, t1");
                    Type arrType = varTypes.get(arr);
                    boolean elemIsFloat = (arrType != null && arrType.dimensions() == 1 && arrType.base() == BaseType.FLOAT);
                    if(elemIsFloat){
                        loadAsFloat(val, "ft0", slots, varTypes);
                        emit("fsd ft0, 0(t0)");
                    }
                    else{
                        loadInt(val, "t2", slots);
                        emit("sd t2, 0(t0)");
                    }
                }
            };
        }

        textSection.append(epilogueLabel).append(":\n");
        emit("ld ra, " + (frameSize - 8) + "(sp)");
        emit("ld s0, " + (frameSize - 16) + "(sp)");
        emit("addi sp, sp, " + frameSize);
        emit("ret\n");
    }

    // Operações Binárias (Int e Float)
    private void emitBinaryOp(String dst, String left, String op, String right, Map<String, Integer> slots, Map<String, Type> varTypes){
        if(op.equals("^")){
            loadAsFloat(left, "fa0", slots, varTypes);
            loadAsFloat(right, "fa1", slots, varTypes);
            emit("call pow");
            if(isFloatVar(dst, varTypes)){
                storeFloat(dst, "fa0", slots);
            }
            else{
                emit("fcvt.l.d t0, fa0");
                storeInt(dst, "t0", slots);
            }
            return;
        }
        
        boolean useFloat = isFloatVar(left, varTypes) || isFloatVar(right, varTypes);
        if(useFloat){
            loadAsFloat(left, "ft0", slots, varTypes);
            loadAsFloat(right, "ft1", slots, varTypes);
            switch(op){
                case "+" -> {emit("fadd.d ft2, ft0, ft1"); storeFloat(dst, "ft2", slots);}
                case "-" -> {emit("fsub.d ft2, ft0, ft1"); storeFloat(dst, "ft2", slots);}
                case "*" -> {emit("fmul.d ft2, ft0, ft1"); storeFloat(dst, "ft2", slots);}
                case "/" -> {emit("fdiv.d ft2, ft0, ft1"); storeFloat(dst, "ft2", slots);}
                case "<" -> {emit("flt.d t2, ft0, ft1"); storeInt(dst, "t2", slots);}
                case "<=" -> {emit("fle.d t2, ft0, ft1"); storeInt(dst, "t2", slots);}
                case ">" -> {emit("flt.d t2, ft1, ft0"); storeInt(dst, "t2", slots);}
                case ">=" -> {emit("fle.d t2, ft1, ft0"); storeInt(dst, "t2", slots);}
                case "==" -> {emit("feq.d t2, ft0, ft1"); storeInt(dst, "t2", slots);}
                case "!=" -> {emit("feq.d t2, ft0, ft1"); emit("xori t2, t2, 1"); storeInt(dst, "t2", slots);}
                default -> throw new UnsupportedOperationException("Operador float não suportado: " + op);
            };
            return;
        }

        loadInt(left, "t0", slots);
        loadInt(right, "t1", slots);
        switch(op){
            case "+" -> emit("add t2, t0, t1"); 
            case "-" -> emit("sub t2, t0, t1");
            case "*" -> emit("mul t2, t0, t1");
            case "/" -> emit("div t2, t0, t1");
            case "%" -> emit("rem t2, t0, t1");
            case "<" -> emit("slt t2, t0, t1");
            case ">" -> emit("slt t2, t1, t0");
            case "<=" -> {emit("slt t2, t1, t0"); emit("xori t2, t2, 1"); }
            case ">=" -> {emit("slt t2, t0, t1"); emit("xori t2, t2, 1");}
            case "==" -> {emit("sub t2, t0, t1"); emit("seqz t2, t2");}
            case "!=" -> {emit("sub t2, t0, t1"); emit("snez t2, t2");}
            case "&&" -> {emit("snez t0, t0"); emit("snez t1, t1"); emit("and t2, t0, t1");}
            case "||" -> {emit("or t2, t0, t1"); emit("snez t2, t2");}
            default -> throw new UnsupportedOperationException("Operador int não suportado: " + op);
        };
        storeInt(dst, "t2", slots);
    }

    // Chamadas de Função e Builtins

    private void emitCall(String dst, String name, List<String> args, Map<String, Integer> slots, Map<String, Type> varTypes){
        switch(name){
            case "print" -> emitPrint(args, slots, varTypes);
            case "len" -> {
                String arg = args.getFirst();
                Type t = inferType(arg, varTypes);
                loadInt(arg, "a0", slots);
                if(t != null && t.base() == BaseType.STRING && t.dimensions() == 0){
                    emit("call postc_len_string");
                }
                else{
                    emit("call postc_len_array");
                }
                if(dst != null) storeInt(dst, "a0", slots);
            }
            case "abs" -> {
                String arg = args.getFirst();
                if(isFloatOperand(arg, varTypes)){
                    loadAsFloat(arg, "ft0", slots, varTypes);
                    emit("fabs.d ft0, ft0");
                    if(dst != null) storeFloat(dst, "ft0", slots);
                }
                else{
                loadInt(arg, "t0", slots);
                emit("srai t1, t0, 63");
                emit("xor t0, t0, t1");
                emit("sub t0, t0, t1");
                if(dst != null) storeInt(dst, "t0", slots);
                }
            }
            case "readInt" -> {
                emit("call postc_read_int");
                if(dst != null) storeInt(dst, "a0", slots);
            }
            case "readFloat" -> {
                emit("call postc_read_float");
                if(dst != null) storeFloat(dst, "fa0", slots);
            }
            case "scan" -> {
                emit("call postc_scan");
                if(dst != null) storeInt(dst, "a0", slots);
            }

            default -> {
                TacFunction target = functionMap.get(name);
                int intArgIdx = 0;
                int fltArgIdx = 0;

                for(int i=0; i< args.size(); i++){
                    String arg = args.get(i);
                    boolean expectFloat = target != null && i < target.params().size() && isScalarFloat(target.varTypes().get(target.params().get(i)));
                    if(expectFloat){
                        loadAsFloat(arg, "fa" + (fltArgIdx++), slots, varTypes);
                    }
                    else{
                        loadInt(arg, "a" + (intArgIdx++), slots);
                    }
                }

                emit("call " + name);
                
                if(dst != null){
                    if(target != null && isScalarFloat(target.returnType())){
                        storeFloat(dst, "fa0", slots);
                    }
                    else{
                        storeInt(dst, "a0", slots);
                    }
                }
            }
        }
    }

    private void emitPrint(List<String> args, Map<String, Integer> slots, Map<String, Type> varTypes){
        if(args.size() == 1){
            emitPrintValue(args.getFirst(), slots, varTypes);
            return;
        }

        // Modo formatado: print("texto %d ...", arg1, arg2, ...)
        String fmtLit = args.getFirst();
        String fmt = fmtLit.substring(1, fmtLit.length() - 1);
        StringBuilder literalBuf = new StringBuilder();
        int argIdx = 1;

        for(int i = 0; i < fmt.length(); i++){
            char c = fmt.charAt(i);
            if(c == '%' && i + 1 < fmt.length()){
                char spec = fmt.charAt(++i);
                if(spec == '%'){
                    literalBuf.append("%%");
                    continue;
                }
                if(!literalBuf.isEmpty()){
                    emitPrintLiteral(literalBuf.toString());
                    literalBuf.setLength(0);
                }
                String arg = args.get(argIdx++);
                switch(spec){
                    case 'd' -> {
                        loadStringAddr("%ld", "a0");
                        loadInt(arg, "a1", slots);
                        emit("call printf");
                    }
                    case 'f' -> {
                        // Na ABI RISC-V LP64D, floats em funções variádicas (printf) vão em
                        // registradores inteiros (a1)
                        loadStringAddr("%f", "a0");
                        loadAsFloat(arg, "ft0", slots, varTypes);
                        emit("fmv.x.d a1, ft0");
                        emit("call printf");
                    }
                    case 's' -> {
                        loadStringAddr("%s", "a0");
                        loadInt(arg, "a1", slots);
                        emit("call printf");
                    }
                    case 'c' -> {
                        loadStringAddr("%c", "a0");
                        loadInt( arg, "a1", slots);
                        emit("call printf");
                    }
                    case 'b' -> {
                        loadInt(arg, "a0", slots);
                        emit("call postc_print_bool");
                    }
                    case 'v' -> emitPrintValue(arg, slots, varTypes);

                };
            }
            else{
                literalBuf.append(c);
            }
        }
        if(!literalBuf.isEmpty()){
            emitPrintLiteral(literalBuf.toString());
        }
    }

    private void emitPrintLiteral(String text){
        loadStringAddr("%s", "a0");
        loadStringAddr(text, "a1");
        emit("call printf");
    }

    private void emitPrintValue(String arg, Map<String, Integer> slots, Map<String, Type> varTypes){
        Type t = inferType(arg, varTypes);
        if(t != null && t.isArray()){
            loadInt(arg, "a0", slots);
            if(t.base() == BaseType.FLOAT && t.dimensions() == 1){
                emit("call postc_print_float_array");
            }
            else{
                emit("call postc_print_int_array");
            }
        }
        else if(isScalarFloat(t)){
            loadStringAddr("%g", "a0");
            loadAsFloat(arg, "ft0", slots, varTypes);
            emit("fmv.x.d a1, ft0");
            emit("call printf");
        }
        else if(t != null && t.base() == BaseType.BOOL){
            loadInt(arg, "a0", slots);
            emit("call postc_print_bool");
        }
        else if(t != null && t.base() == BaseType.STRING){
            loadStringAddr("%s", "a0");
            loadInt(arg, "a1", slots);
            emit("call printf");
        }
        else if(t != null && t.base() == BaseType.CHAR){
            loadStringAddr("%c", "a0");
            loadInt(arg, "a1", slots);
            emit("call printf");
        }
        else{
            loadStringAddr("%ld", "a0");
            loadInt(arg, "a1", slots);
            emit("call printf");
        }
    }

    // Slots de Pilha, Load/Store e Tipos

    private Map<String, Integer> allocateStackSlots(TacFunction fn){
        Map<String, Integer> slots = new LinkedHashMap<>();
        int nextOffset = 24; // -8(s0) = ra, -16(s0) = s0 antigo

        for(String param : fn.params()){
            slots.put(param, nextOffset);
            nextOffset += 8;
        }

        for(String varName : fn.varTypes().keySet()){
            if(!slots.containsKey(varName)){
                slots.put(varName, nextOffset);
                nextOffset += 8;
            }
        }
        
        for(TacInstr instr : fn.instructions()){
            String dst = switch(instr){
                case TacInstr.Copy(var d, _) -> d;
                case TacInstr.UnaryOp(var d, _, _) -> d;
                case TacInstr.BinaryOp(var d, _, _, _) -> d;
                case TacInstr.Call(var d, _, _) -> d;
                case TacInstr.NewArray(var d, _) -> d;
                case TacInstr.ArrayLoad(var d, _, _) -> d;
                default -> null;
            };
            if(dst != null && !slots.containsKey(dst)){
                slots.put(dst, nextOffset);
                nextOffset += 8;
            }
        }
        return slots;
    }

    private void loadInt(String operand, String reg, Map<String, Integer> slots){
        if(slots.containsKey(operand)){
            emit("ld " + reg + ", -" + slots.get(operand) + "(s0)");
        }
        else if(operand.equals("true")){
            emit("li " + reg + ", 1");
        }
        else if(operand.equals("false")){
            emit("li " + reg + ", 0");
        }
        else if(operand.matches("-?\\d+")){
            emit("li " + reg + ", " + operand);
        }
        else if(operand.length() >= 2 && operand.startsWith("\"") && operand.endsWith("\"")){
            loadStringAddr(operand.substring(1, operand.length() -1), reg);
        }
        else if(operand.length() >= 2 && operand.startsWith("'") && operand.endsWith("'")){
            emit("li " + reg + ", " + (int) operand.charAt(1));
        }
        else{
            throw new RuntimeException("Operando inteiro não suportado: " + operand);
        }
    }

    private void loadAsFloat(String operand, String freg, Map<String, Integer> slots, Map<String, Type> varTypes){
        if(slots.containsKey(operand)){
            if(isFloatVar(operand, varTypes)){
                emit("fld " + freg + ", -" + slots.get(operand) + "(s0)");
            }
            else{
                emit("ld t3, -" + slots.get(operand) + "(s0)");
                emit("fcvt.d.l " + freg + ", t3");
            }
        }
        else if(operand.matches("-?\\d+\\.\\d+")){
            String label = floatLiterals.computeIfAbsent(operand, _ -> ".L_flt_" + (fltCounter++));
            emit("la t3, " + label);
            emit("fld " + freg + ", 0(t3)");
        }
        else if(operand.matches("-?\\d+")){
            emit("li t3, " + operand);
            emit("fcvt.d.l " + freg + ", t3");
        }
        else{
            throw new RuntimeException("Operando float não suportado: " + operand);
        }
    }

    private void storeInt(String dst, String reg, Map<String, Integer> slots){
        emit("sd " + reg + ", -" + slots.get(dst) + "(s0)");
    }
    private void storeFloat(String dst, String freg, Map<String, Integer> slots){
        emit("fsd " + freg + ", -" + slots.get(dst) + "(s0)");
    }

    private void loadStringAddr(String content, String reg){
        String label = stringLiterals.computeIfAbsent(content, _ -> ".L_str_" + (strCounter++));
        emit("la " + reg + ", " + label);
    }

    private boolean isScalarFloat(Type t){
        return t != null && t.base() == BaseType.FLOAT && t.dimensions() == 0;
    }

    private boolean isFloatVar(String name, Map<String, Type> varTypes){
        return isScalarFloat(varTypes.get(name));
    }

    private boolean isFloatOperand(String operand, Map<String, Type> varTypes){
        return isFloatVar(operand, varTypes) || operand.matches("-?\\d+\\.\\d+");
    }

    private Type inferType(String operand, Map<String, Type> varTypes){
        if(varTypes.containsKey(operand)) return varTypes.get(operand);
        if(operand.equals("true") || operand.equals("false")) return new Type(BaseType.BOOL, 0);
        if(operand.matches("-?\\d+\\.\\d+")) return new Type(BaseType.FLOAT, 0);
        if(operand.matches("-?\\d+")) return new Type(BaseType.INT, 0);
        if(operand.startsWith("\"")) return new Type(BaseType.STRING, 0);
        if(operand.startsWith("'")) return new Type(BaseType.CHAR, 0);
        return null;
    }

    private String escapeAsmString(String s){
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\t", "\\t")
                .replace("\r", "\\r");
    }

    private void emit(String line) {
    textSection.append("    ").append(line).append("\n");
}

}
