package parser.ast.expression;

import java.util.List;
import parser.ast.ASTVisitor;

public final class ArrayLiteralNode extends ExprNode {
    public final List<ExprNode> elements;

    public ArrayLiteralNode(List<ExprNode> elements) {
        this.elements = List.copyOf(elements);
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
