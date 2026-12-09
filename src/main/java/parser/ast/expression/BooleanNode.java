package parser.ast.expression;

import parser.ast.ASTVisitor;

public final class BooleanNode extends ExprNode {
    public final boolean value;

    public BooleanNode(boolean value) {
        this.value = value;
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
