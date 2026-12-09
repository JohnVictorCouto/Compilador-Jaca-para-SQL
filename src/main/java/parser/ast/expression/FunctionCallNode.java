package parser.ast.expression;

import java.util.List;
import java.util.Objects;
import parser.ast.ASTVisitor;

public final class FunctionCallNode extends ExprNode {
    public final String name;
    public final List<ExprNode> arguments;

    public FunctionCallNode(String name, List<ExprNode> arguments) {
        this.name = Objects.requireNonNull(name);
        this.arguments = List.copyOf(arguments);
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
