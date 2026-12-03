-- Run once in MySQL Workbench before starting the updated ServerMain.
-- Adds a column that stores WHY a rep was wrong: OK, DEPTH, LEAN or BOTH.
USE gymform;

ALTER TABLE reps
    ADD COLUMN reason VARCHAR(10) NULL AFTER back_angle;

-- Old reps (saved before this update) get a reason from their result
UPDATE reps SET reason = IF(result = 'CORRECT', 'OK', 'DEPTH') WHERE reason IS NULL;

-- Check
SELECT rep_id, rep_no, result, depth_angle, back_angle, reason FROM reps ORDER BY rep_id DESC LIMIT 10;
