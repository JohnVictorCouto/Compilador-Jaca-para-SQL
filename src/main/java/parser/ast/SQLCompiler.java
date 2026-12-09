package parser.ast;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import parser.ast.expression.ArrayAccessNode;
import parser.ast.expression.ArrayLiteralNode;
import parser.ast.expression.BinaryOpNode;
import parser.ast.expression.BooleanNode;
import parser.ast.expression.ExprNode;
import parser.ast.expression.FunctionCallNode;
import parser.ast.expression.NumberNode;
import parser.ast.expression.StringNode;
import parser.ast.expression.UnaryMinusNode;
import parser.ast.expression.VariableNode;
import parser.ast.statement.ArrayAssignNode;
import parser.ast.statement.AssignNode;
import parser.ast.statement.BlockNode;
import parser.ast.statement.FunctionNode;
import parser.ast.statement.IfNode;
import parser.ast.statement.PrintNode;
import parser.ast.statement.ProcedureCallNode;
import parser.ast.statement.ProcedureNode;
import parser.ast.statement.ReadNode;
import parser.ast.statement.ReturnNode;
import parser.ast.statement.WhileNode;
import parser.sym;

public final class SQLCompiler implements ASTVisitor<String> {
    private final Map<String, String> variables = new LinkedHashMap<>();
    private final Map<String, String> routineSqlNames = new LinkedHashMap<>();
    private final Set<String> parameterNames = new LinkedHashSet<>();
    private int indentation;
    private boolean needsInput;
    private boolean needsArrayHelper;
    private String inputPositionVariable;
    private String outputSequenceVariable;
    private SemanticAnalyzer semanticAnalyzer;

    public String compile(ASTNode root) {
        Objects.requireNonNull(root, "A raiz da AST nao pode ser nula.");
        variables.clear();
        routineSqlNames.clear();
        parameterNames.clear();
        needsInput = false;
        needsArrayHelper = false;

        List<ASTNode> declarations = routineDeclarations(root);
        assignRoutineNames(declarations);
        SemanticAnalyzer mainAnalyzer = new SemanticAnalyzer();
        mainAnalyzer.registerRoutines(declarations);
        List<ASTNode> orderedRoutines = mainAnalyzer.orderRoutines(declarations);

        BlockNode mainBlock = executableStatements(root);
        mainAnalyzer.analyze(mainBlock);
        Map<ASTNode, SemanticAnalyzer> routineAnalyzers = new IdentityHashMap<>();
        for (ASTNode declaration : orderedRoutines) {
            SemanticAnalyzer analyzer = new SemanticAnalyzer();
            analyzer.registerRoutines(declarations);
            analyzer.analyzeRoutine(declaration);
            routineAnalyzers.put(declaration, analyzer);
        }

        StringBuilder sql = new StringBuilder();
        sql.append("CREATE TABLE IF NOT EXISTS jaca_input (\n")
                .append("\tsequence_number INTEGER NOT NULL PRIMARY KEY,\n")
                .append("\tinput_value DOUBLE PRECISION NOT NULL\n")
                .append(");\n\n")
                .append("CREATE TABLE IF NOT EXISTS jaca_output (\n")
                .append("\tsequence_number INTEGER NOT NULL PRIMARY KEY,\n")
                .append("\toutput_value LONGTEXT NOT NULL\n")
                .append(");\n\n")
                .append("DELETE FROM jaca_input;\n")
                .append("-- Add one input row per read(x), in execution order, before running this script.\n")
                .append("-- Example: INSERT INTO jaca_input (sequence_number, input_value) VALUES (1, 42);\n\n")
                .append("DROP PROCEDURE IF EXISTS jaca_run;\n");
        appendRoutineDrops(sql, declarations);
        if (needsArrayHelper(declarations, mainBlock)) {
            sql.append("DROP FUNCTION IF EXISTS jaca_array_get;\n");
        }
        sql.append("\nDELIMITER $$\n");

        if (needsArrayHelper) {
            appendArrayHelper(sql);
        }
        for (ASTNode declaration : orderedRoutines) {
            SemanticAnalyzer analyzer = routineAnalyzers.get(declaration);
            if (declaration instanceof FunctionNode function) {
                sql.append(compileFunction(function, analyzer));
            } else {
                sql.append(compileProcedure((ProcedureNode) declaration, analyzer));
            }
        }

        ScopeOutput main = compileScope(mainBlock, mainAnalyzer, List.of(),
                "input_position", "output_sequence");
        sql.append("CREATE PROCEDURE jaca_run()\n")
                .append("BEGIN\n")
                .append(main.declarations())
                .append("\tDECLARE input_position INTEGER DEFAULT 1;\n")
                .append("\tDECLARE output_sequence INTEGER DEFAULT 1;\n");
        if (main.needsInput()) {
            appendInputHandler(sql);
        }
        sql.append("\tDELETE FROM jaca_output;\n")
                .append(main.body())
                .append("END$$\n")
                .append("DELIMITER ;\n\n")
                .append("CALL jaca_run();\n")
                .append("SELECT output_value FROM jaca_output ORDER BY sequence_number;\n");
        return sql.toString();
    }

    @Override
    public String visit(BlockNode node) {
        StringBuilder sql = new StringBuilder();
        for (ASTNode statement : node.statements) {
            if (statement != null) {
                sql.append(statement.accept(this));
            }
        }
        return sql.toString();
    }

    @Override
    public String visit(AssignNode node) {
        return indent() + "SET " + variable(node.id) + " = " + node.expression.accept(this) + ";\n";
    }

    @Override
    public String visit(ArrayAssignNode node) {
        String array = variable(node.arrayName);
        String index = node.index.accept(this);
        String value = node.value.accept(this);
        return indent() + "IF (" + index + " < 0 OR " + index + " <> FLOOR(" + index + ") OR "
                + index + " >= JSON_LENGTH(" + array + ")) THEN\n"
                + indent() + "\tSIGNAL SQLSTATE '22003' SET MESSAGE_TEXT = "
                + "'Array index out of bounds or non-integer';\n"
                + indent() + "END IF;\n"
                + indent() + "SET " + array + " = JSON_SET(" + array + ", CONCAT('$[', CAST("
                + index + " AS SIGNED), ']'), " + value + ");\n";
    }

    @Override
    public String visit(FunctionNode node) {
        throw new IllegalStateException("Uma funcao nao pode ser gerada como comando.");
    }

    @Override
    public String visit(ProcedureNode node) {
        throw new IllegalStateException("Um procedimento nao pode ser gerado como comando.");
    }

    @Override
    public String visit(ReturnNode node) {
        return indent() + "RETURN " + node.expression.accept(this) + ";\n";
    }

    @Override
    public String visit(ProcedureCallNode node) {
        List<String> arguments = new ArrayList<>();
        node.arguments.forEach(argument -> arguments.add(argument.accept(this)));
        arguments.add(inputPositionVariable);
        arguments.add(outputSequenceVariable);
        return indent() + "CALL " + routineSqlNames.get(node.name)
                + "(" + String.join(", ", arguments) + ");\n";
    }

    @Override
    public String visit(IfNode node) {
        StringBuilder sql = new StringBuilder(indent())
                .append("IF ").append(condition(node.condition)).append(" THEN\n");
        sql.append(nested(node.thenBlock));
        if (node.elseBlock != null) {
            sql.append(indent()).append("ELSE\n");
            sql.append(nested(node.elseBlock));
        }
        return sql.append(indent()).append("END IF;\n").toString();
    }

    @Override
    public String visit(WhileNode node) {
        StringBuilder sql = new StringBuilder(indent())
                .append("WHILE ").append(condition(node.condition)).append(" DO\n");
        sql.append(nested(node.block));
        return sql.append(indent()).append("END WHILE;\n").toString();
    }

    @Override
    public String visit(PrintNode node) {
        String expression = node.expr.accept(this);
        SemanticAnalyzer.Type type = semanticAnalyzer.expressionType(node.expr);
        String outputValue = switch (type) {
            case BOOLEAN -> "CASE WHEN (" + expression + ") THEN 'true' ELSE 'false' END";
            case STRING -> expression;
            case NUMBER -> "CAST(" + expression + " AS CHAR)";
            case ARRAY_NUMBER -> "CAST(" + expression + " AS CHAR)";
        };
        return indent() + "INSERT INTO jaca_output (sequence_number, output_value) VALUES ("
                + outputSequenceVariable + ", " + outputValue + ");\n"
                + indent() + "SET " + outputSequenceVariable + " = "
                + outputSequenceVariable + " + 1;\n";
    }

    @Override
    public String visit(ReadNode node) {
        needsInput = true;
        String variable = variable(node.id);
        return indent() + "SET input_exhausted = FALSE;\n"
                + indent() + "SELECT input_value INTO " + variable + " FROM jaca_input WHERE sequence_number = "
                + inputPositionVariable + ";\n"
                + indent() + "IF input_exhausted THEN\n"
                + indent() + "\tSIGNAL SQLSTATE '22000' SET MESSAGE_TEXT = "
                + "'Insufficient rows in jaca_input';\n"
                + indent() + "END IF;\n"
                + indent() + "SET " + inputPositionVariable + " = "
                + inputPositionVariable + " + 1;\n";
    }

    @Override
    public String visit(NumberNode node) {
        if (node.value == null || !Double.isFinite(node.value)) {
            throw new IllegalArgumentException("Literal numerico precisa ser finito.");
        }
        return BigDecimal.valueOf(node.value).stripTrailingZeros().toPlainString();
    }

    @Override
    public String visit(BooleanNode node) {
        return node.value ? "TRUE" : "FALSE";
    }

    @Override
    public String visit(StringNode node) {
        byte[] bytes = node.value.getBytes(StandardCharsets.UTF_8);
        StringBuilder hexadecimal = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            hexadecimal.append(String.format("%02X", value & 0xFF));
        }
        return "CONVERT(X'" + hexadecimal + "' USING utf8mb4)";
    }

    @Override
    public String visit(ArrayLiteralNode node) {
        return "JSON_ARRAY(" + String.join(", ",
                node.elements.stream().map(element -> element.accept(this)).toList()) + ")";
    }

    @Override
    public String visit(ArrayAccessNode node) {
        return "jaca_array_get(" + variable(node.arrayName) + ", " + node.index.accept(this) + ")";
    }

    @Override
    public String visit(VariableNode node) {
        return variable(node.name);
    }

    @Override
    public String visit(FunctionCallNode node) {
        List<String> arguments = new ArrayList<>();
        node.arguments.forEach(argument -> arguments.add(argument.accept(this)));
        return routineSqlNames.get(node.name) + "(" + String.join(", ", arguments) + ")";
    }

    @Override
    public String visit(BinaryOpNode node) {
        String left = node.left.accept(this);
        String right = node.right.accept(this);
        String operator = switch (node.op) {
            case sym.PLUS -> "+";
            case sym.MINUS -> "-";
            case sym.TIMES -> "*";
            case sym.DIV -> "/";
            case sym.EQ -> "=";
            case sym.NEQ -> "<>";
            case sym.GT -> ">";
            case sym.LT -> "<";
            case sym.GEQ -> ">=";
            case sym.LEQ -> "<=";
            case sym.MOD -> null;
            default -> throw new IllegalArgumentException("Operador Jaca desconhecido na AST: " + node.op);
        };
        if (node.op == sym.MOD) {
            return "MOD(" + left + ", " + right + ")";
        }
        if (node.op == sym.PLUS
                && semanticAnalyzer.expressionType(node.left) == SemanticAnalyzer.Type.STRING) {
            return "CONCAT(" + left + ", " + right + ")";
        }
        if ((node.op == sym.EQ || node.op == sym.NEQ)
                && semanticAnalyzer.expressionType(node.left) == SemanticAnalyzer.Type.STRING) {
            return "(BINARY (" + left + ") " + operator + " BINARY (" + right + "))";
        }
        return "(" + left + " " + operator + " " + right + ")";
    }

    @Override
    public String visit(UnaryMinusNode node) {
        return "(-" + node.expr.accept(this) + ")";
    }

    private String compileFunction(FunctionNode function, SemanticAnalyzer analyzer) {
        List<RoutineParameter> parameters = function.parameters;
        ScopeOutput scope = compileScope(function.body, analyzer, parameters,
                "__jaca_input_position", "__jaca_output_sequence");
        String signature = parametersSql(parameters, false);
        return "CREATE FUNCTION " + routineSqlNames.get(function.name) + "(" + signature + ")\n"
                + "RETURNS " + sqlType(function.returnType) + "\n"
                + "DETERMINISTIC\n"
                + "NO SQL\n"
                + "BEGIN\n"
                + scope.declarations()
                + scope.body()
                + "END$$\n";
    }

    private String compileProcedure(ProcedureNode procedure, SemanticAnalyzer analyzer) {
        ScopeOutput scope = compileScope(procedure.body, analyzer, procedure.parameters,
                "__jaca_input_position", "__jaca_output_sequence");
        List<String> parameters = new ArrayList<>();
        if (!procedure.parameters.isEmpty()) {
            parameters.add(parametersSql(procedure.parameters, true));
        }
        parameters.add("INOUT __jaca_input_position INTEGER");
        parameters.add("INOUT __jaca_output_sequence INTEGER");
        String signature = String.join(", ", parameters);
        return "CREATE PROCEDURE " + routineSqlNames.get(procedure.name) + "(" + signature + ")\n"
                + "BEGIN\n"
                + scope.declarations()
                + (scope.needsInput() ? inputHandlerDeclarations() : "")
                + scope.body()
                + "END$$\n";
    }

    private ScopeOutput compileScope(
            ASTNode body,
            SemanticAnalyzer analyzer,
            List<RoutineParameter> parameters,
            String inputPosition,
            String outputSequence) {
        variables.clear();
        parameterNames.clear();
        for (int index = 0; index < parameters.size(); index++) {
            String name = parameters.get(index).name();
            parameterNames.add(name);
            variables.put(name, "p" + index);
        }
        semanticAnalyzer = analyzer;
        inputPositionVariable = inputPosition;
        outputSequenceVariable = outputSequence;
        needsInput = false;
        indentation = 1;
        collectVariables(body);

        StringBuilder declarations = new StringBuilder();
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            if (parameterNames.contains(variable.getKey())) {
                continue;
            }
            SemanticAnalyzer.Type type = semanticAnalyzer.variableType(variable.getKey());
            String declaration = switch (type) {
                case BOOLEAN -> " BOOLEAN DEFAULT FALSE;\n";
                case STRING -> " LONGTEXT DEFAULT '';\n";
                case ARRAY_NUMBER -> " JSON;\n";
                case NUMBER -> " DOUBLE PRECISION DEFAULT 0;\n";
            };
            declarations.append("\tDECLARE ").append(variable.getValue()).append(declaration);
        }

        return new ScopeOutput(declarations.toString(), body.accept(this), needsInput);
    }

    private String parametersSql(List<RoutineParameter> parameters, boolean procedure) {
        List<String> sqlParameters = new ArrayList<>();
        for (int index = 0; index < parameters.size(); index++) {
            RoutineParameter parameter = parameters.get(index);
            String prefix = procedure ? "IN " : "";
            sqlParameters.add(prefix + "p" + index + " " + sqlType(parameter.type()));
        }
        return String.join(", ", sqlParameters);
    }

    private String sqlType(SemanticAnalyzer.Type type) {
        return switch (type) {
            case NUMBER -> "DOUBLE PRECISION";
            case BOOLEAN -> "BOOLEAN";
            case STRING -> "LONGTEXT";
            case ARRAY_NUMBER -> throw new IllegalArgumentException(
                    "Vetores nao sao aceitos nas assinaturas de rotinas.");
        };
    }

    private void appendRoutineDrops(StringBuilder sql, List<ASTNode> declarations) {
        for (ASTNode declaration : declarations) {
            if (declaration instanceof ProcedureNode procedure) {
                sql.append("DROP PROCEDURE IF EXISTS ")
                        .append(routineSqlNames.get(procedure.name)).append(";\n");
            }
        }
        for (ASTNode declaration : declarations) {
            if (declaration instanceof FunctionNode function) {
                sql.append("DROP FUNCTION IF EXISTS ")
                        .append(routineSqlNames.get(function.name)).append(";\n");
            }
        }
    }

    private boolean needsArrayHelper(List<ASTNode> declarations, BlockNode mainBlock) {
        for (ASTNode declaration : declarations) {
            BlockNode body = declaration instanceof FunctionNode function
                    ? function.body : ((ProcedureNode) declaration).body;
            collectVariables(body);
        }
        collectVariables(mainBlock);
        return needsArrayHelper;
    }

    private void appendArrayHelper(StringBuilder sql) {
        sql.append("CREATE FUNCTION jaca_array_get(p_array JSON, p_index DOUBLE)\n")
                .append("RETURNS DOUBLE\n")
                .append("DETERMINISTIC\n")
                .append("NO SQL\n")
                .append("BEGIN\n")
                .append("\tIF p_index < 0 OR p_index <> FLOOR(p_index) "
                        + "OR p_index >= JSON_LENGTH(p_array) THEN\n")
                .append("\t\tSIGNAL SQLSTATE '22003' SET MESSAGE_TEXT = "
                        + "'Array index out of bounds or non-integer';\n")
                .append("\tEND IF;\n")
                .append("\tRETURN CAST(JSON_UNQUOTE(JSON_EXTRACT(p_array, CONCAT('$[', "
                        + "CAST(p_index AS SIGNED), ']'))) AS DOUBLE);\n")
                .append("END$$\n");
    }

    private void appendInputHandler(StringBuilder sql) {
        sql.append(inputHandlerDeclarations());
    }

    private String inputHandlerDeclarations() {
        return "\tDECLARE input_exhausted BOOLEAN DEFAULT FALSE;\n"
                + "\tDECLARE CONTINUE HANDLER FOR NOT FOUND\n"
                + "\t\tSET input_exhausted = TRUE;\n";
    }

    private String condition(ASTNode expression) {
        return "(" + expression.accept(this) + ")";
    }

    private String nested(ASTNode node) {
        indentation++;
        try {
            return node.accept(this);
        } finally {
            indentation--;
        }
    }

    private String indent() {
        return "\t".repeat(indentation);
    }

    private String variable(String sourceName) {
        return variables.computeIfAbsent(sourceName, ignored -> "v" + variables.size());
    }

    private List<ASTNode> routineDeclarations(ASTNode root) {
        if (!(root instanceof BlockNode block)) {
            return List.of();
        }
        List<ASTNode> declarations = new ArrayList<>();
        for (ASTNode statement : block.statements) {
            if (statement instanceof FunctionNode || statement instanceof ProcedureNode) {
                declarations.add(statement);
            }
        }
        return declarations;
    }

    private void assignRoutineNames(List<ASTNode> declarations) {
        int functionIndex = 0;
        int procedureIndex = 0;
        for (ASTNode declaration : declarations) {
            if (declaration instanceof FunctionNode function) {
                routineSqlNames.put(function.name, "jaca_user_function_" + functionIndex++);
            } else if (declaration instanceof ProcedureNode procedure) {
                routineSqlNames.put(procedure.name, "jaca_user_procedure_" + procedureIndex++);
            }
        }
    }

    private BlockNode executableStatements(ASTNode root) {
        if (!(root instanceof BlockNode block)) {
            return new BlockNode(List.of(root));
        }
        List<ASTNode> executable = new ArrayList<>();
        for (ASTNode statement : block.statements) {
            if (!(statement instanceof FunctionNode) && !(statement instanceof ProcedureNode)) {
                executable.add(statement);
            }
        }
        return new BlockNode(executable);
    }

    private void collectVariables(ASTNode node) {
        if (node instanceof BlockNode block) {
            for (ASTNode statement : block.statements) {
                if (statement != null) {
                    collectVariables(statement);
                }
            }
        } else if (node instanceof AssignNode assignment) {
            variable(assignment.id);
            collectVariables(assignment.expression);
        } else if (node instanceof ArrayAssignNode assignment) {
            needsArrayHelper = true;
            variable(assignment.arrayName);
            collectVariables(assignment.index);
            collectVariables(assignment.value);
        } else if (node instanceof IfNode conditional) {
            collectVariables(conditional.condition);
            collectVariables(conditional.thenBlock);
            if (conditional.elseBlock != null) {
                collectVariables(conditional.elseBlock);
            }
        } else if (node instanceof WhileNode loop) {
            collectVariables(loop.condition);
            collectVariables(loop.block);
        } else if (node instanceof PrintNode print) {
            collectVariables(print.expr);
        } else if (node instanceof ReadNode read) {
            needsInput = true;
            variable(read.id);
        } else if (node instanceof ReturnNode result) {
            collectVariables(result.expression);
        } else if (node instanceof ProcedureCallNode call) {
            call.arguments.forEach(this::collectVariables);
        } else if (node instanceof FunctionCallNode call) {
            call.arguments.forEach(this::collectVariables);
        } else if (node instanceof VariableNode reference) {
            variable(reference.name);
        } else if (node instanceof BooleanNode || node instanceof StringNode) {
            return;
        } else if (node instanceof ArrayLiteralNode array) {
            needsArrayHelper = true;
            array.elements.forEach(this::collectVariables);
        } else if (node instanceof ArrayAccessNode access) {
            needsArrayHelper = true;
            variable(access.arrayName);
            collectVariables(access.index);
        } else if (node instanceof BinaryOpNode binary) {
            collectVariables(binary.left);
            collectVariables(binary.right);
        } else if (node instanceof UnaryMinusNode unary) {
            collectVariables(unary.expr);
        } else if (!(node instanceof NumberNode)) {
            throw new IllegalArgumentException("No da AST nao suportado pelo compilador SQL: "
                    + node.getClass().getName());
        }
    }

    private record ScopeOutput(String declarations, String body, boolean needsInput) {
    }
}
