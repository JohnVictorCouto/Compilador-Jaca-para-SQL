package parser.ast.statement;

import java.util.List;
import java.util.Objects;
import parser.ast.ASTNode;
import parser.ast.ASTVisitor;
import parser.ast.RoutineParameter;

public final class ProcedureNode extends ASTNode {
    public final String name;
    public final List<RoutineParameter> parameters;
    public final BlockNode body;

    public ProcedureNode(String name, List<RoutineParameter> parameters, BlockNode body) {
        this.name = Objects.requireNonNull(name);
        this.parameters = List.copyOf(parameters);
        this.body = Objects.requireNonNull(body);
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
