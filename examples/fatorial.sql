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

DELIMITER $$
CREATE PROCEDURE jaca_run()
BEGIN
	DECLARE v0 DOUBLE PRECISION DEFAULT 0;
	DECLARE v1 DOUBLE PRECISION DEFAULT 0;
	DECLARE input_position INTEGER DEFAULT 1;
	DECLARE output_sequence INTEGER DEFAULT 1;
	DELETE FROM jaca_output;
	SET v0 = 5;
	SET v1 = 1;
	WHILE ((v0 > 1)) DO
		SET v1 = (v1 * v0);
		SET v0 = (v0 - 1);
	END WHILE;
	INSERT INTO jaca_output (sequence_number, output_value) VALUES (output_sequence, CAST(v1 AS CHAR));
	SET output_sequence = output_sequence + 1;
END$$
DELIMITER ;

CALL jaca_run();
SELECT output_value FROM jaca_output ORDER BY sequence_number;
