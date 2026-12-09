package parser.ast.statement;

import parser.ast.ASTNode;
import parser.ast.ASTVisitor;
import parser.ast.expression.ExprNode;

public final class ArrayAssignNode extends ASTNode {
    public final String arrayName;
    public final ExprNode index;
    public final ExprNode value;

    public ArrayAssignNode(String arrayName, ExprNode index, ExprNode value) {
        this.arrayName = arrayName;
        this.index = index;
        this.value = value;
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
