package postc;

import postc.grammar.PostCLexer;
import postc.grammar.PostCParser;
import postc.ir.TacGenerator;
import postc.ir.TacInstr;
import postc.ir.TacInterpreter;
import postc.ir.TacOptimizer;
import postc.ast.AstBuilder;
import postc.ast.Program;
import postc.codegen.RiscVCodeGenerator;
import postc.semantic.SemanticAnalyzer;
import postc.semantic.TypedAst;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;

public class Main {
    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Uso: Main <arquivo.postc>");
            return;
        }

        var input = CharStreams.fromPath(Path.of(args[0]));
        var lexer = new PostCLexer(input);
        var tokens = new CommonTokenStream(lexer);
        var parser = new PostCParser(tokens);

        var tree = parser.prog();

        if (parser.getNumberOfSyntaxErrors() == 0) {
            Program program = new AstBuilder().visitProg(tree);
            TypedAst typedAst = new SemanticAnalyzer().analyze(program);

            if (typedAst.hasErrors()) {
                System.err.println("Erros semânticos encontrados:");
                typedAst.errors().forEach(e -> System.err.println(" - " + e));
            }
            else {
                System.out.println("Análise semântica OK! Gerando TAC...\n");
                var tacFunctions = new TacGenerator(typedAst).generate();
                var optimizedTac = new TacOptimizer().optimize(tacFunctions);

                System.out.println("=== Tac Otimizado ===");
                for (var func : optimizedTac) {
                    System.out.println("func " + func.name() + "(" + String.join(", ", func.params()) + "):");
                    for (TacInstr instr : func.instructions()) {
                        String indent = (instr instanceof TacInstr.Label) ? "" : "    ";
                        System.out.println(indent + instr);
                    }
                    System.out.println();
                }

                System.out.println("=== Executando Programa ===");
                new TacInterpreter().run(optimizedTac);

                System.out.println("\n=== Gerando Assembly RISC-V ===");
                String asm = new RiscVCodeGenerator().generate(optimizedTac);
                Path outPath = Path.of("output.s");
                Files.writeString(outPath, asm);
                System.out.println("Assembly salvo em: " + outPath.toAbsolutePath());
            }
        }
    }
}
