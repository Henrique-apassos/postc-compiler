package postc;

import postc.grammar.PostCLexer;
import  postc.grammar.PostCParser;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;

import java.nio.file.Path;
import java.io.IOException;

public class Main {
    public static void main(String[] args) throws IOException {
        if (args.length == 0){
            System.err.println("Uso: Main <arquivo.postc>");
            return;
        }

        var input = CharStreams.fromPath(Path.of(args[0]));
        var lexer = new PostCLexer(input);
        var tokens = new CommonTokenStream(lexer);
        var parser = new PostCParser(tokens);

        var tree = parser.prog();

        if(parser.getNumberOfSyntaxErrors() == 0){
            System.out.println("Parsing OK!");
            System.out.println(tree.toStringTree(parser));
        }
    }
    
}
