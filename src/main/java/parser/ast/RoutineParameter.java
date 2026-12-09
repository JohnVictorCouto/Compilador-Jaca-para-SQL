package parser.ast;

import java.util.Objects;

public record RoutineParameter(String name, SemanticAnalyzer.Type type) {
    public RoutineParameter {
        Objects.requireNonNull(name, "O parametro precisa de um nome.");
        Objects.requireNonNull(type, "O parametro precisa de um tipo.");
        if (type == SemanticAnalyzer.Type.ARRAY_NUMBER) {
            throw new IllegalArgumentException("Parametros de rotinas nao aceitam vetores.");
        }
    }
}
