package parser.ast.expression;

import parser.ast.ASTVisitor;

public final class StringNode extends ExprNode {
    public final String value;

    public StringNode(String value) {
        this.value = value;
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
