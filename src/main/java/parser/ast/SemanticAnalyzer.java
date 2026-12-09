package parser.ast;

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

public final class SemanticAnalyzer {
    public enum Type {
        NUMBER,
        BOOLEAN,
        STRING,
        ARRAY_NUMBER
    }

    private record RoutineSignature(
            boolean function,
            List<RoutineParameter> parameters,
            Type returnType) {
    }

    private final Map<String, Type> variableTypes = new LinkedHashMap<>();
    private final Map<String, Integer> variableArrayLengths = new LinkedHashMap<>();
    private final Map<ASTNode, Type> expressionTypes = new IdentityHashMap<>();
    private final Map<ASTNode, Integer> expressionArrayLengths = new IdentityHashMap<>();
    private final Map<String, RoutineSignature> routines = new LinkedHashMap<>();
    private Type expectedReturnType;
    private boolean analyzingFunction;

    public void registerRoutines(List<ASTNode> declarations) {
        routines.clear();
        for (ASTNode declaration : declarations) {
            if (declaration instanceof FunctionNode function) {
                registerRoutine(function.name, new RoutineSignature(
                        true, function.parameters, function.returnType));
            } else if (declaration instanceof ProcedureNode procedure) {
                registerRoutine(procedure.name, new RoutineSignature(
                        false, procedure.parameters, null));
            } else {
                throw new IllegalArgumentException("Declaracao de rotina invalida.");
            }
        }
    }

    public List<ASTNode> orderRoutines(List<ASTNode> declarations) {
        Map<String, ASTNode> byName = new LinkedHashMap<>();
        for (ASTNode declaration : declarations) {
            String name = declaration instanceof FunctionNode function
                    ? function.name : ((ProcedureNode) declaration).name;
            byName.put(name, declaration);
        }

        List<ASTNode> ordered = new ArrayList<>();
        Set<String> complete = new LinkedHashSet<>();
        Set<String> active = new LinkedHashSet<>();
        for (ASTNode declaration : declarations) {
            if (declaration instanceof FunctionNode) {
                appendRoutine(declaration, byName, complete, active, ordered);
            }
        }
        for (ASTNode declaration : declarations) {
            if (declaration instanceof ProcedureNode) {
                appendRoutine(declaration, byName, complete, active, ordered);
            }
        }
        return ordered;
    }

    public void analyze(ASTNode root) {
        Objects.requireNonNull(root, "A raiz da AST nao pode ser nula.");
        clearScope();
        Set<String> initialized = new LinkedHashSet<>();
        if (root instanceof BlockNode block) {
            for (ASTNode statement : block.statements) {
                if (statement != null
                        && !(statement instanceof FunctionNode)
                        && !(statement instanceof ProcedureNode)) {
                    analyzeStatement(statement, initialized);
                }
            }
        } else {
            analyzeStatement(root, initialized);
        }
    }

    public void analyzeRoutine(ASTNode declaration) {
        clearScope();
        BlockNode body;
        List<RoutineParameter> parameters;
        if (declaration instanceof FunctionNode function) {
            body = function.body;
            parameters = function.parameters;
            expectedReturnType = function.returnType;
            analyzingFunction = true;
        } else if (declaration instanceof ProcedureNode procedure) {
            body = procedure.body;
            parameters = procedure.parameters;
            analyzingFunction = false;
        } else {
            throw new IllegalArgumentException("Esperada declaracao de funcao ou procedimento.");
        }

        Set<String> initialized = new LinkedHashSet<>();
        for (RoutineParameter parameter : parameters) {
            declareType(parameter.name(), parameter.type(), null);
            initialized.add(parameter.name());
        }
        analyzeStatement(body, initialized);
        if (analyzingFunction && !definitelyReturns(body)) {
            throw new IllegalArgumentException(
                    "A funcao precisa retornar um valor em todos os caminhos.");
        }
    }

    public Type variableType(String name) {
        Type type = variableTypes.get(name);
        if (type == null) {
            throw new IllegalStateException("Tipo da variavel nao encontrado: " + name);
        }
        return type;
    }

    public Type expressionType(ASTNode expression) {
        Type type = expressionTypes.get(expression);
        if (type == null) {
            throw new IllegalStateException("Tipo da expressao nao encontrado.");
        }
        return type;
    }

    private void clearScope() {
        variableTypes.clear();
        variableArrayLengths.clear();
        expressionTypes.clear();
        expressionArrayLengths.clear();
        expectedReturnType = null;
        analyzingFunction = false;
    }

    private void registerRoutine(String name, RoutineSignature signature) {
        Set<String> parameterNames = new LinkedHashSet<>();
        for (RoutineParameter parameter : signature.parameters()) {
            if (!parameterNames.add(parameter.name())) {
                throw new IllegalArgumentException(
                        "Parametro duplicado na rotina '" + name + "': " + parameter.name());
            }
        }
        if (routines.putIfAbsent(name, signature) != null) {
            throw new IllegalArgumentException("Rotina Jaca duplicada: " + name);
        }
    }

    private void appendRoutine(
            ASTNode declaration,
            Map<String, ASTNode> byName,
            Set<String> complete,
            Set<String> active,
            List<ASTNode> ordered) {
        String name = routineName(declaration);
        if (complete.contains(name)) {
            return;
        }
        if (!active.add(name)) {
            throw new IllegalArgumentException("Recursao nao e suportada: " + name);
        }
        Set<String> dependencies = new LinkedHashSet<>();
        collectRoutineCalls(routineBody(declaration), dependencies);
        for (String dependency : dependencies) {
            ASTNode target = byName.get(dependency);
            if (target == null) {
                continue;
            }
            if (declaration instanceof FunctionNode && !(target instanceof FunctionNode)) {
                continue;
            }
            if (declaration instanceof ProcedureNode && target instanceof FunctionNode) {
                continue;
            }
            appendRoutine(target, byName, complete, active, ordered);
        }
        active.remove(name);
        complete.add(name);
        ordered.add(declaration);
    }

    private String routineName(ASTNode declaration) {
        if (declaration instanceof FunctionNode function) {
            return function.name;
        }
        return ((ProcedureNode) declaration).name;
    }

    private BlockNode routineBody(ASTNode declaration) {
        return declaration instanceof FunctionNode function
                ? function.body : ((ProcedureNode) declaration).body;
    }

    private void collectRoutineCalls(ASTNode node, Set<String> calls) {
        if (node instanceof BlockNode block) {
            for (ASTNode statement : block.statements) {
                if (statement != null) {
                    collectRoutineCalls(statement, calls);
                }
            }
        } else if (node instanceof FunctionCallNode call) {
            calls.add(call.name);
            call.arguments.forEach(argument -> collectRoutineCalls(argument, calls));
        } else if (node instanceof ProcedureCallNode call) {
            calls.add(call.name);
            call.arguments.forEach(argument -> collectRoutineCalls(argument, calls));
        } else if (node instanceof AssignNode assignment) {
            collectRoutineCalls(assignment.expression, calls);
        } else if (node instanceof ArrayAssignNode assignment) {
            collectRoutineCalls(assignment.index, calls);
            collectRoutineCalls(assignment.value, calls);
        } else if (node instanceof IfNode conditional) {
            collectRoutineCalls(conditional.condition, calls);
            collectRoutineCalls(conditional.thenBlock, calls);
            if (conditional.elseBlock != null) {
                collectRoutineCalls(conditional.elseBlock, calls);
            }
        } else if (node instanceof WhileNode loop) {
            collectRoutineCalls(loop.condition, calls);
            collectRoutineCalls(loop.block, calls);
        } else if (node instanceof PrintNode print) {
            collectRoutineCalls(print.expr, calls);
        } else if (node instanceof ReturnNode result) {
            collectRoutineCalls(result.expression, calls);
        } else if (node instanceof BinaryOpNode binary) {
            collectRoutineCalls(binary.left, calls);
            collectRoutineCalls(binary.right, calls);
        } else if (node instanceof UnaryMinusNode unary) {
            collectRoutineCalls(unary.expr, calls);
        } else if (node instanceof ArrayLiteralNode array) {
            array.elements.forEach(element -> collectRoutineCalls(element, calls));
        } else if (node instanceof ArrayAccessNode access) {
            collectRoutineCalls(access.index, calls);
        }
    }

    private void analyzeStatement(ASTNode node, Set<String> initialized) {
        if (node instanceof BlockNode block) {
            for (ASTNode statement : block.statements) {
                if (statement != null) {
                    analyzeStatement(statement, initialized);
                }
            }
        } else if (node instanceof AssignNode assignment) {
            Type assignedType = analyzeExpression(assignment.expression, initialized);
            Integer arrayLength = assignedType == Type.ARRAY_NUMBER
                    ? expressionArrayLengths.get(assignment.expression) : null;
            declareType(assignment.id, assignedType, arrayLength);
            initialized.add(assignment.id);
        } else if (node instanceof ArrayAssignNode assignment) {
            requireInitialized(assignment.arrayName, initialized);
            if (variableType(assignment.arrayName) != Type.ARRAY_NUMBER) {
                throw new IllegalArgumentException("A variavel '" + assignment.arrayName + "' nao e um vetor.");
            }
            requireNumber(analyzeExpression(assignment.index, initialized), "indice de vetor");
            validateConstantIndex(assignment.index, variableArrayLengths.get(assignment.arrayName));
            requireNumber(analyzeExpression(assignment.value, initialized), "elemento de vetor");
        } else if (node instanceof ReadNode read) {
            if (analyzingFunction) {
                throw new IllegalArgumentException("Funcoes nao podem ler dados.");
            }
            declareType(read.id, Type.NUMBER, null);
            initialized.add(read.id);
        } else if (node instanceof PrintNode print) {
            if (analyzingFunction) {
                throw new IllegalArgumentException("Funcoes nao podem imprimir dados.");
            }
            analyzeExpression(print.expr, initialized);
        } else if (node instanceof ProcedureCallNode call) {
            if (analyzingFunction) {
                throw new IllegalArgumentException("Funcoes nao podem chamar procedimentos.");
            }
            analyzeCall(call.name, call.arguments, false, initialized);
        } else if (node instanceof ReturnNode result) {
            if (expectedReturnType == null) {
                throw new IllegalArgumentException("return so pode ser usado dentro de uma funcao.");
            }
            Type actualType = analyzeExpression(result.expression, initialized);
            if (actualType != expectedReturnType) {
                throw new IllegalArgumentException("Tipo retornado nao corresponde ao tipo declarado da funcao.");
            }
        } else if (node instanceof IfNode conditional) {
            requireBoolean(analyzeExpression(conditional.condition, initialized), "if");
            Set<String> thenInitialized = new LinkedHashSet<>(initialized);
            analyzeStatement(conditional.thenBlock, thenInitialized);
            Set<String> elseInitialized = new LinkedHashSet<>(initialized);
            if (conditional.elseBlock != null) {
                analyzeStatement(conditional.elseBlock, elseInitialized);
            }
            thenInitialized.retainAll(elseInitialized);
            initialized.clear();
            initialized.addAll(thenInitialized);
        } else if (node instanceof WhileNode loop) {
            requireBoolean(analyzeExpression(loop.condition, initialized), "while");
            analyzeStatement(loop.block, new LinkedHashSet<>(initialized));
        } else if (node instanceof FunctionNode || node instanceof ProcedureNode) {
            throw new IllegalArgumentException("Funcoes e procedimentos so podem ser declarados no nivel principal.");
        } else {
            throw new IllegalArgumentException("Comando Jaca nao suportado: " + node.getClass().getName());
        }
    }

    private Type analyzeExpression(ASTNode expression, Set<String> initialized) {
        Type result;
        if (expression instanceof NumberNode) {
            result = Type.NUMBER;
        } else if (expression instanceof BooleanNode) {
            result = Type.BOOLEAN;
        } else if (expression instanceof StringNode) {
            result = Type.STRING;
        } else if (expression instanceof ArrayLiteralNode array) {
            for (ASTNode element : array.elements) {
                requireNumber(analyzeExpression(element, initialized), "elemento de vetor");
            }
            expressionArrayLengths.put(expression, array.elements.size());
            result = Type.ARRAY_NUMBER;
        } else if (expression instanceof ArrayAccessNode access) {
            requireInitialized(access.arrayName, initialized);
            if (variableType(access.arrayName) != Type.ARRAY_NUMBER) {
                throw new IllegalArgumentException("A variavel '" + access.arrayName + "' nao e um vetor.");
            }
            requireNumber(analyzeExpression(access.index, initialized), "indice de vetor");
            validateConstantIndex(access.index, variableArrayLengths.get(access.arrayName));
            result = Type.NUMBER;
        } else if (expression instanceof VariableNode variable) {
            requireInitialized(variable.name, initialized);
            result = variableType(variable.name);
            if (result == Type.ARRAY_NUMBER) {
                expressionArrayLengths.put(expression, variableArrayLengths.get(variable.name));
            }
        } else if (expression instanceof FunctionCallNode call) {
            RoutineSignature signature = analyzeCall(call.name, call.arguments, true, initialized);
            result = signature.returnType();
        } else if (expression instanceof UnaryMinusNode unary) {
            requireNumber(analyzeExpression(unary.expr, initialized), "menos unario");
            result = Type.NUMBER;
        } else if (expression instanceof BinaryOpNode binary) {
            Type left = analyzeExpression(binary.left, initialized);
            Type right = analyzeExpression(binary.right, initialized);
            if (binary.op == sym.PLUS && left == Type.STRING && right == Type.STRING) {
                result = Type.STRING;
            } else if (isArithmetic(binary.op)) {
                requireNumber(left, "operador aritmetico");
                requireNumber(right, "operador aritmetico");
                result = Type.NUMBER;
            } else if (isRelational(binary.op)) {
                requireNumber(left, "comparacao relacional");
                requireNumber(right, "comparacao relacional");
                result = Type.BOOLEAN;
            } else if (binary.op == sym.EQ || binary.op == sym.NEQ) {
                if (left != right) {
                    throw new IllegalArgumentException("Igualdade exige operandos do mesmo tipo.");
                }
                result = Type.BOOLEAN;
            } else {
                throw new IllegalArgumentException("Operador Jaca desconhecido na AST: " + binary.op);
            }
        } else {
            throw new IllegalArgumentException("Expressao Jaca nao suportada: " + expression.getClass().getName());
        }
        expressionTypes.put(expression, result);
        return result;
    }

    private RoutineSignature analyzeCall(
            String name,
            List<? extends ASTNode> arguments,
            boolean requireFunction,
            Set<String> initialized) {
        RoutineSignature signature = routines.get(name);
        if (signature == null) {
            throw new IllegalArgumentException("Rotina Jaca nao declarada: " + name);
        }
        if (signature.function() != requireFunction) {
            throw new IllegalArgumentException(requireFunction
                    ? "'" + name + "' nao e uma funcao."
                    : "'" + name + "' nao e um procedimento.");
        }
        if (arguments.size() != signature.parameters().size()) {
            throw new IllegalArgumentException("Quantidade incorreta de argumentos para '" + name + "'.");
        }
        for (int index = 0; index < arguments.size(); index++) {
            Type argumentType = analyzeExpression(arguments.get(index), initialized);
            Type parameterType = signature.parameters().get(index).type();
            if (argumentType != parameterType) {
                throw new IllegalArgumentException("Tipo incorreto do argumento " + (index + 1)
                        + " na chamada de '" + name + "'.");
            }
        }
        return signature;
    }

    private boolean definitelyReturns(ASTNode node) {
        if (node instanceof ReturnNode) {
            return true;
        }
        if (node instanceof BlockNode block) {
            for (ASTNode statement : block.statements) {
                if (statement != null && definitelyReturns(statement)) {
                    return true;
                }
            }
        } else if (node instanceof IfNode conditional) {
            return conditional.elseBlock != null
                    && definitelyReturns(conditional.thenBlock)
                    && definitelyReturns(conditional.elseBlock);
        }
        return false;
    }

    private void declareType(String name, Type type, Integer arrayLength) {
        Type previous = variableTypes.putIfAbsent(name, type);
        if (previous != null && previous != type) {
            throw new IllegalArgumentException("Variavel '" + name + "' nao pode misturar os tipos "
                    + previous + " e " + type + ".");
        }
        if (type == Type.ARRAY_NUMBER) {
            if (arrayLength == null) {
                throw new IllegalArgumentException("O tamanho do vetor '" + name + "' nao foi determinado.");
            }
            Integer previousLength = variableArrayLengths.putIfAbsent(name, arrayLength);
            if (previousLength != null && !previousLength.equals(arrayLength)) {
                throw new IllegalArgumentException("O tamanho fixo do vetor '" + name + "' nao pode mudar.");
            }
        }
    }

    private void requireInitialized(String name, Set<String> initialized) {
        if (!initialized.contains(name)) {
            throw new IllegalArgumentException("Variavel '" + name + "' usada antes de receber um valor.");
        }
    }

    private void validateConstantIndex(ASTNode expression, Integer length) {
        Double index = constantNumber(expression);
        if (index != null && (!Double.isFinite(index) || index != Math.rint(index)
                || index < 0 || index >= length)) {
            throw new IllegalArgumentException("Indice de vetor fora dos limites: " + index);
        }
    }

    private Double constantNumber(ASTNode expression) {
        if (expression instanceof NumberNode number) {
            return number.value;
        }
        if (expression instanceof UnaryMinusNode unary) {
            Double value = constantNumber(unary.expr);
            return value == null ? null : -value;
        }
        return null;
    }

    private void requireBoolean(Type type, String construct) {
        if (type != Type.BOOLEAN) {
            throw new IllegalArgumentException("A condicao de " + construct + " precisa ser booleana.");
        }
    }

    private void requireNumber(Type type, String construct) {
        if (type != Type.NUMBER) {
            throw new IllegalArgumentException(construct + " exige operandos numericos.");
        }
    }

    private boolean isArithmetic(int operator) {
        return operator == sym.PLUS || operator == sym.MINUS || operator == sym.TIMES
                || operator == sym.DIV || operator == sym.MOD;
    }

    private boolean isRelational(int operator) {
        return operator == sym.GT || operator == sym.LT || operator == sym.GEQ || operator == sym.LEQ;
    }
}
