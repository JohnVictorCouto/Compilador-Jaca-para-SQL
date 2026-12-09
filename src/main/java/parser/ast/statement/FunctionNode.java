package parser.ast.statement;

import java.util.List;
import java.util.Objects;
import parser.ast.ASTNode;
import parser.ast.ASTVisitor;
import parser.ast.RoutineParameter;
import parser.ast.SemanticAnalyzer;

public final class FunctionNode extends ASTNode {
    public final String name;
    public final List<RoutineParameter> parameters;
    public final SemanticAnalyzer.Type returnType;
    public final BlockNode body;

    public FunctionNode(
            String name,
            List<RoutineParameter> parameters,
            SemanticAnalyzer.Type returnType,
            BlockNode body) {
        this.name = Objects.requireNonNull(name);
        this.parameters = List.copyOf(parameters);
        this.returnType = Objects.requireNonNull(returnType);
        this.body = Objects.requireNonNull(body);
        if (returnType == SemanticAnalyzer.Type.ARRAY_NUMBER) {
            throw new IllegalArgumentException("Funcoes nao podem retornar vetores.");
        }
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
