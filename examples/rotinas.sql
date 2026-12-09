CREATE TABLE IF NOT EXISTS jaca_input (
	sequence_number INTEGER NOT NULL PRIMARY KEY,
	input_value DOUBLE PRECISION NOT NULL
);

CREATE TABLE IF NOT EXISTS jaca_output (
	sequence_number INTEGER NOT NULL PRIMARY KEY,
	output_value LONGTEXT NOT NULL
);

DELETE FROM jaca_input;
-- Add one input row per read(x), in execution order, before running this script.
-- Example: INSERT INTO jaca_input (sequence_number, input_value) VALUES (1, 42);

DROP PROCEDURE IF EXISTS jaca_run;
DROP PROCEDURE IF EXISTS jaca_user_procedure_0;
DROP FUNCTION IF EXISTS jaca_user_function_0;
DROP FUNCTION IF EXISTS jaca_user_function_1;

DELIMITER $$
CREATE FUNCTION jaca_user_function_0(p0 DOUBLE PRECISION)
RETURNS DOUBLE PRECISION
DETERMINISTIC
NO SQL
BEGIN
	RETURN (p0 * 2);
END$$
CREATE FUNCTION jaca_user_function_1(p0 LONGTEXT)
RETURNS LONGTEXT
DETERMINISTIC
NO SQL
BEGIN
	RETURN CONCAT(CONVERT(X'4F6C612C20' USING utf8mb4), p0);
END$$
CREATE PROCEDURE jaca_user_procedure_0(IN p0 LONGTEXT, IN p1 DOUBLE PRECISION, INOUT __jaca_input_position INTEGER, INOUT __jaca_output_sequence INTEGER)
BEGIN
	INSERT INTO jaca_output (sequence_number, output_value) VALUES (__jaca_output_sequence, p0);
	SET __jaca_output_sequence = __jaca_output_sequence + 1;
	INSERT INTO jaca_output (sequence_number, output_value) VALUES (__jaca_output_sequence, CAST(p1 AS CHAR));
	SET __jaca_output_sequence = __jaca_output_sequence + 1;
END$$
CREATE PROCEDURE jaca_run()
BEGIN
	DECLARE v0 DOUBLE PRECISION DEFAULT 0;
	DECLARE input_position INTEGER DEFAULT 1;
	DECLARE output_sequence INTEGER DEFAULT 1;
	DELETE FROM jaca_output;
	SET v0 = 21;
	CALL jaca_user_procedure_0(jaca_user_function_1(CONVERT(X'4A616361' USING utf8mb4)), jaca_user_function_0(v0), input_position, output_sequence);
END$$
DELIMITER ;

CALL jaca_run();
SELECT output_value FROM jaca_output ORDER BY sequence_number;
