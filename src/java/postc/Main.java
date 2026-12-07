package postc;

import postc.grammar.PostCLexer;
import postc.grammar.PostCParser;

import postc.ast.AstBuilder;
import postc.ast.Program;
import postc.semantic.SemanticAnalyzer;
import postc.semantic.TypedAst;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;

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
            } else {
                System.out.println("Análise semântica OK! AST tipada pronta para geração de código.");
                // Próximo passo: passar typedAst para o gerador de código
            }
        }
    }
}
