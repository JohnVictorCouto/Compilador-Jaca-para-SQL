package parser.ast.statement;

import java.util.Objects;
import parser.ast.ASTNode;
import parser.ast.ASTVisitor;
import parser.ast.expression.ExprNode;

public final class ReturnNode extends ASTNode {
    public final ExprNode expression;

    public ReturnNode(ExprNode expression) {
        this.expression = Objects.requireNonNull(expression);
    }

    @Override
    public <T> T accept(ASTVisitor<T> visitor) {
        return visitor.visit(this);
    }
}
