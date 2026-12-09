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
DROP FUNCTION IF EXISTS jaca_array_get;

DELIMITER $$
CREATE FUNCTION jaca_array_get(p_array JSON, p_index DOUBLE)
RETURNS DOUBLE
DETERMINISTIC
NO SQL
BEGIN
	IF p_index < 0 OR p_index <> FLOOR(p_index) OR p_index >= JSON_LENGTH(p_array) THEN
		SIGNAL SQLSTATE '22003' SET MESSAGE_TEXT = 'Array index out of bounds or non-integer';
	END IF;
	RETURN CAST(JSON_UNQUOTE(JSON_EXTRACT(p_array, CONCAT('$[', CAST(p_index AS SIGNED), ']'))) AS DOUBLE);
END$$
CREATE PROCEDURE jaca_run()
BEGIN
	DECLARE v0 JSON;
	DECLARE v1 DOUBLE PRECISION DEFAULT 0;
	DECLARE input_position INTEGER DEFAULT 1;
	DECLARE output_sequence INTEGER DEFAULT 1;
	DELETE FROM jaca_output;
	SET v0 = JSON_ARRAY(10, 20, 30);
	SET v1 = 0;
	WHILE ((v1 < 3)) DO
		INSERT INTO jaca_output (sequence_number, output_value) VALUES (output_sequence, CAST(jaca_array_get(v0, v1) AS CHAR));
		SET output_sequence = output_sequence + 1;
		SET v1 = (v1 + 1);
	END WHILE;
END$$
DELIMITER ;

CALL jaca_run();
SELECT output_value FROM jaca_output ORDER BY sequence_number;
