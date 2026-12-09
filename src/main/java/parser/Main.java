package parser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import parser.ast.ASTNode;
import parser.ast.SQLCompiler;

public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        try {
            if (args.length == 0 || (args.length == 1 && isHelp(args[0]))) {
                printUsage();
                return;
            }
            if (!args[0].equals("--compile")) {
                throw new IllegalArgumentException("Use --compile <arquivo.jaca> [-o <arquivo.sql>].");
            }
            compileFile(args);
        } catch (Exception exception) {
            System.err.println("Erro: " + exception.getMessage());
            System.exit(1);
        }
    }

    private static boolean isHelp(String argument) {
        return argument.equals("--help") || argument.equals("-h");
    }

    private static void compileFile(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("Uso: --compile <arquivo.jaca> [-o <arquivo.sql>]");
        }
        Path input = Path.of(args[1]);
        Path output = null;
        for (int index = 2; index < args.length; index++) {
            if (args[index].equals("-o") && index + 1 < args.length && output == null) {
                output = Path.of(args[++index]);
            } else {
                throw new IllegalArgumentException("Opcao invalida de compilacao: " + args[index]);
            }
        }

        ASTNode root = parseFile(input);
        String sql = new SQLCompiler().compile(root);
        if (output == null) {
            System.out.print(sql);
            return;
        }
        Path parent = output.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(output, sql, StandardCharsets.UTF_8);
        System.err.println("SQL MySQL salvo em: " + output);
    }

    private static ASTNode parseFile(Path source) throws Exception {
        if (!Files.isRegularFile(source)) {
            throw new IllegalArgumentException("Arquivo nao encontrado: " + source);
        }
        try (java.io.Reader reader = Files.newBufferedReader(source, StandardCharsets.UTF_8)) {
            Scanner scanner = new Scanner(reader);
            Parser parser = new Parser(scanner);
            parser.parse();
            if (parser.getSyntaxErrorCount() > 0) {
                throw new IllegalArgumentException("A fonte contem erros de sintaxe; consulte a linha e coluna acima.");
            }
            ASTNode root = parser.getAST();
            if (root == null) {
                throw new IllegalStateException("O parser nao gerou uma AST para " + source + ".");
            }
            return root;
        }
    }

    private static void printUsage() {
        System.out.println("Uso:");
        System.out.println("  java -jar target/jacacc-1.0-jar-with-dependencies.jar --compile <arquivo.jaca> [-o <arquivo.sql>]");
        System.out.println("Cole o SQL gerado no editor MySQL do OneCompiler e execute.");
    }
}
