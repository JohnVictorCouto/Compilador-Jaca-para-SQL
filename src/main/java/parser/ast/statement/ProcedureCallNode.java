package parser.ast.statement;

import java.util.List;
import java.util.Objects;
import parser.ast.ASTNode;
import parser.ast.ASTVisitor;
import parser.ast.expression.ExprNode;

public final class ProcedureCallNode extends ASTNode {
    public final String name;
    public final List<ExprNode> arguments;

    public ProcedureCallNode(String name, List<ExprNode> arguments) {
        this.name = Objects.requireNonNull(name);
        this.arguments = List.copyOf(arguments);
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
