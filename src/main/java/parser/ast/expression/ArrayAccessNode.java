package parser.ast.expression;

import parser.ast.ASTVisitor;

public final class ArrayAccessNode extends ExprNode {
    public final String arrayName;
    public final ExprNode index;

    public ArrayAccessNode(String arrayName, ExprNode index) {
        this.arrayName = arrayName;
        this.index = index;
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
