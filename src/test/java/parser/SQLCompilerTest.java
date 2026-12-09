package parser;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import parser.ast.ASTNode;
import parser.ast.SQLCompiler;
import org.junit.jupiter.api.Test;

final class SQLCompilerTest {
    @Test
    void emitsMysqlArithmeticComparisonsAndControlFlow() throws Exception {
        String sql = compile("i = 1; while (i <= 3) { "
                + "if (i % 2 == 0) then { print(i); } else { i = i + 1; } "
                + "i = i + 1; }");

        assertTrue(sql.contains("CREATE PROCEDURE jaca_run()"));
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS jaca_input"));
        assertTrue(sql.contains("DROP PROCEDURE IF EXISTS jaca_run;"));
        assertTrue(sql.contains("DELIMITER $$"));
        assertTrue(sql.contains("BEGIN\n"));
        assertTrue(sql.contains("END$$"));
        assertTrue(sql.contains("DELIMITER ;"));
        assertFalse(sql.contains("BEGIN ATOMIC"));
        assertFalse(sql.contains("LANGUAGE SQL"));
        assertTrue(sql.contains("WHILE ((v0 <= 3)) DO"));
        assertTrue(sql.contains("MOD(v0, 2)"));
        assertTrue(sql.contains("IF ((MOD(v0, 2) = 0)) THEN"));
        assertTrue(sql.contains("END IF;"));
        assertTrue(sql.contains("END WHILE;"));
        assertTrue(sql.contains("INSERT INTO jaca_output"));
        assertTrue(sql.contains("CALL jaca_run();"));
        assertTrue(sql.contains("SELECT output_value FROM jaca_output ORDER BY sequence_number;"));
    }

    @Test
    void infersBooleanVariablesAndPreservesBooleanOutput() throws Exception {
        String sql = compile("ativo = true; if (ativo) then { print(ativo); } else { print(false); }");

        assertTrue(sql.contains("DECLARE v0 BOOLEAN DEFAULT FALSE;"));
        assertTrue(sql.contains("SET v0 = TRUE;"));
        assertTrue(sql.contains("IF (v0) THEN"));
        assertTrue(sql.contains("CASE WHEN (v0) THEN 'true' ELSE 'false' END"));
        assertTrue(sql.contains("CASE WHEN (FALSE) THEN 'true' ELSE 'false' END"));
    }

    @Test
    void rejectsTypeErrorsAndUninitializedVariables() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> compile("x = true; x = 1;"));
        assertThrows(IllegalArgumentException.class, () -> compile("print(true + 1);"));
        assertThrows(IllegalArgumentException.class, () -> compile("print(\"texto\" + 1);"));
        assertThrows(IllegalArgumentException.class, () -> compile("texto = \"valor\"; read(texto);"));
        assertThrows(IllegalArgumentException.class, () -> compile("valores = [1, 2]; print(valores[2]);"));
        assertThrows(IllegalArgumentException.class, () -> compile("valores = [1]; valores[0] = true;"));
        assertThrows(IllegalArgumentException.class, () -> compile("valores = [1]; valores = [1, 2];"));
        assertThrows(IllegalArgumentException.class, () -> compile("valores = [\"texto\"];"));
        assertThrows(IllegalArgumentException.class, () -> compile("if (1) then {}"));
        assertThrows(IllegalArgumentException.class, () -> compile("print(x);"));
        assertThrows(IllegalArgumentException.class, () -> compile("while (false) { x = 1; } print(x);"));
    }

    @Test
    void acceptsVariablesInitializedOnEveryIfBranch() throws Exception {
        String sql = compile("if (true) then { x = 1; } else { x = 2; } print(x);");

        assertTrue(sql.contains("DECLARE v0 DOUBLE PRECISION DEFAULT 0;"));
        assertTrue(sql.contains("CAST(v0 AS CHAR)"));
    }

    @Test
    void supportsStringLiteralsConcatenationAndCaseSensitiveEquality() throws Exception {
        String sql = compile("saudacao = \"Ola, \"; nome = \"D'Avila\"; "
                + "print(saudacao + nome); print(nome == \"D'Avila\");");

        assertTrue(sql.contains("DECLARE v0 LONGTEXT DEFAULT '';"));
        assertTrue(sql.contains("CONVERT(X'4F6C612C20' USING utf8mb4)"));
        assertTrue(sql.contains("CONVERT(X'44274176696C61' USING utf8mb4)"));
        assertTrue(sql.contains("CONCAT(v0, v1)"));
        assertTrue(sql.contains("BINARY (v1) = BINARY "
                + "(CONVERT(X'44274176696C61' USING utf8mb4))"));
        assertTrue(sql.contains("output_value LONGTEXT NOT NULL"));
    }

    @Test
    void compilesFixedNumericArraysWithDynamicReadsAndWrites() throws Exception {
        String sql = compile("valores = [10, 20, 30]; i = 1; "
                + "print(valores[i]); valores[1] = 7; print(valores[1]);");

        assertTrue(sql.contains("CREATE FUNCTION jaca_array_get(p_array JSON, p_index DOUBLE)"));
        assertTrue(sql.contains("DECLARE v0 JSON;"));
        assertTrue(sql.contains("SET v0 = JSON_ARRAY(10, 20, 30);"));
        assertTrue(sql.contains("jaca_array_get(v0, v1)"));
        assertTrue(sql.contains("JSON_SET(v0, CONCAT('$[', CAST(1 AS SIGNED), ']'), 7)"));
        assertTrue(sql.contains("JSON_LENGTH(v0)"));
        assertTrue(sql.contains("Array index out of bounds or non-integer"));
    }

    @Test
    void mapsReadToSequencedInputAndChecksExhaustion() throws Exception {
        String sql = compile("read(numero); print(numero);");

        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS jaca_input"));
        assertTrue(sql.contains("DELETE FROM jaca_input;"));
        assertTrue(sql.contains("SELECT input_value INTO v0 FROM jaca_input WHERE sequence_number = input_position;"));
        assertTrue(sql.contains("SET input_position = input_position + 1;"));
        assertTrue(sql.contains("DECLARE CONTINUE HANDLER FOR NOT FOUND"));
        assertTrue(sql.contains("SIGNAL SQLSTATE '22000'"));
        assertTrue(sql.contains("INSERT INTO jaca_output (sequence_number, output_value) "
                + "VALUES (output_sequence, CAST(v0 AS CHAR));"));
    }

    @Test
    void compilesTypedFunctionsAndProcedures() throws Exception {
        String sql = compile("function soma(a: number, b: number): number { return a + b; } "
                + "procedure mostrar(msg: string) { print(msg); } "
                + "resultado = soma(2, 3); mostrar(\"total\"); print(resultado);");

        assertTrue(sql.contains("CREATE FUNCTION jaca_user_function_0(p0 DOUBLE PRECISION, p1 DOUBLE PRECISION)"));
        assertTrue(sql.contains("RETURNS DOUBLE PRECISION\nDETERMINISTIC\nNO SQL"));
        assertTrue(sql.contains("RETURN (p0 + p1);"));
        assertTrue(sql.contains("CREATE PROCEDURE jaca_user_procedure_0(IN p0 LONGTEXT, "
                + "INOUT __jaca_input_position INTEGER, INOUT __jaca_output_sequence INTEGER)"));
        assertTrue(sql.contains("VALUES (__jaca_output_sequence, p0);"));
        assertTrue(sql.contains("SET __jaca_output_sequence = __jaca_output_sequence + 1;"));
        assertTrue(sql.contains("SET v0 = jaca_user_function_0(2, 3);"));
        assertTrue(sql.contains("CALL jaca_user_procedure_0(CONVERT(X'746F74616C' USING utf8mb4), "
                + "input_position, output_sequence);"));
    }

    @Test
    void supportsForwardFunctionCallsAndChecksRoutineContracts() throws Exception {
        String sql = compile("function externa(x: number): number { return interna(x); } "
                + "function interna(x: number): number { return x + 1; } print(externa(2));");

        assertTrue(sql.indexOf("CREATE FUNCTION jaca_user_function_1")
                < sql.indexOf("CREATE FUNCTION jaca_user_function_0"));
        assertThrows(IllegalArgumentException.class, () -> compile(
                "function escolha(x: number): number { "
                        + "if (x > 0) then { return x; } }"));
        assertThrows(IllegalArgumentException.class,
                () -> compile("function f(x: number): number { return x; } print(f(\"texto\"));"));
        assertThrows(IllegalArgumentException.class,
                () -> compile("function f(): number { print(1); return 1; }"));
        assertThrows(IllegalArgumentException.class,
                () -> compile("procedure p(x: number) { return x; }"));
        assertThrows(IllegalArgumentException.class, () -> compile(
                "function a(x: number): number { return b(x); } "
                        + "function b(x: number): number { return a(x); } print(a(1));"));
        assertThrows(IllegalArgumentException.class, () -> compile(
                "procedure a() { b(); } procedure b() { a(); } a();"));
    }

    @Test
    void supportsBooleanFunctionResults() throws Exception {
        String sql = compile("function par(valor: number): boolean { return valor % 2 == 0; } "
                + "if (par(8)) then { print(true); }");

        assertTrue(sql.contains("RETURNS BOOLEAN"));
        assertTrue(sql.contains("RETURN (MOD(p0, 2) = 0);"));
        assertTrue(sql.contains("IF (jaca_user_function_0(8)) THEN"));
    }

    @Test
    void supportsControlFlowAndLocalVariablesInsideRoutines() throws Exception {
        String sql = compile("function soma_ate(n: number): number { total = 0; "
                + "while (n > 0) { total = total + n; n = n - 1; } return total; } "
                + "procedure mostrar(valor: number) { if (valor > 0) then { print(valor); } "
                + "else { read(outro); print(outro); } } mostrar(soma_ate(3));");

        assertTrue(sql.contains("WHILE ((p0 > 0)) DO"));
        assertTrue(sql.contains("DECLARE v1 DOUBLE PRECISION DEFAULT 0;"));
        assertTrue(sql.contains("IF ((p0 > 0)) THEN"));
        assertTrue(sql.contains("DECLARE CONTINUE HANDLER FOR NOT FOUND"));
        assertTrue(sql.contains("CALL jaca_user_procedure_0(jaca_user_function_0(3), "
                + "input_position, output_sequence);"));
    }

    @Test
    void sharesInputAndOutputPositionsWithProcedures() throws Exception {
        String sql = compile("procedure eco() { read(valor); print(valor); } eco();");

        assertTrue(sql.contains("CREATE PROCEDURE jaca_user_procedure_0(INOUT __jaca_input_position INTEGER, "
                + "INOUT __jaca_output_sequence INTEGER)"));
        assertTrue(sql.contains("SELECT input_value INTO v0 FROM jaca_input "
                + "WHERE sequence_number = __jaca_input_position;"));
        assertTrue(sql.contains("SET __jaca_input_position = __jaca_input_position + 1;"));
        assertTrue(sql.contains("CALL jaca_user_procedure_0(input_position, output_sequence);"));
    }

    @Test
    void compilerCanBeReusedWithoutStaleVariablesOrInputState() throws Exception {
        SQLCompiler compiler = new SQLCompiler();
        String first = compiler.compile(parse("read(x); print(x);"));
        String second = compiler.compile(parse("print(7);"));

        assertTrue(first.contains("DECLARE v0 DOUBLE PRECISION"));
        assertTrue(first.contains("DECLARE input_exhausted BOOLEAN DEFAULT FALSE;"));
        assertFalse(second.contains("DECLARE v0 DOUBLE PRECISION"));
        assertFalse(second.contains("DECLARE input_exhausted BOOLEAN DEFAULT FALSE;"));
        assertFalse(second.contains("SELECT input_value INTO"));
        assertTrue(second.contains("7"));
    }

    @Test
    void keepsFractionalLiteralsAndRejectsNonFiniteValues() throws Exception {
        String sql = compile("print(3.9); print(-3.9);");

        assertTrue(sql.contains("VALUES (output_sequence, CAST(3.9 AS CHAR))"));
        assertTrue(sql.contains("VALUES (output_sequence, CAST((-3.9) AS CHAR))"));
        assertThrows(IllegalArgumentException.class,
                () -> new SQLCompiler().compile(new parser.ast.expression.NumberNode(Double.NaN)));
    }

    @Test
    void syntaxErrorsAreNotAcceptedAsPartialPrograms() {
        assertThrows(Exception.class, () -> parse("x = ;"));
    }

    private static String compile(String source) throws Exception {
        return new SQLCompiler().compile(parse(source));
    }

    private static ASTNode parse(String source) throws Exception {
        Scanner scanner = new Scanner(new StringReader(source));
        Parser parser = new Parser(scanner);
        parser.parse();
        if (parser.getSyntaxErrorCount() > 0) {
            throw new IllegalArgumentException("Erro de sintaxe no programa de teste.");
        }
        ASTNode root = parser.getAST();
        if (root == null) {
            throw new IllegalStateException("Parser nao produziu AST para o teste.");
        }
        return root;
    }
}
