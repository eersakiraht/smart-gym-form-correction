-- =============================================================
--  Smart Gym Form Correction - full database setup (fresh install)
--  Run in MySQL Workbench: paste everything, click the lightning bolt.
--  Already created the database earlier? Run update_existing_database.sql instead.
-- =============================================================
CREATE DATABASE IF NOT EXISTS gymform;
USE gymform;

-- People using the system
CREATE TABLE IF NOT EXISTS users (
    user_id     INT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(50) NOT NULL,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- One workout session (from connect to disconnect)
CREATE TABLE IF NOT EXISTS sessions (
    session_id  INT AUTO_INCREMENT PRIMARY KEY,
    user_id     INT NOT NULL,
    device_id   VARCHAR(20) NOT NULL,      -- e.g. U1
    device_ip   VARCHAR(20),               -- ESP32 IP address
    start_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    end_time    TIMESTAMP NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id)
);

-- Every single squat
CREATE TABLE IF NOT EXISTS reps (
    rep_id       INT AUTO_INCREMENT PRIMARY KEY,
    session_id   INT NOT NULL,
    rep_no       INT NOT NULL,
    result       ENUM('CORRECT','WRONG') NOT NULL,
    depth_angle  FLOAT NOT NULL,           -- deepest thigh angle
    back_angle   FLOAT NULL,               -- biggest back lean (back sensor)
    reason       VARCHAR(10) NULL,         -- OK, DEPTH, LEAN or BOTH
    duration_ms  INT NOT NULL,
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (session_id) REFERENCES sessions(session_id)
);

-- Default user
INSERT INTO users (name) SELECT 'Demo User' WHERE NOT EXISTS (SELECT 1 FROM users);

-- Check
SELECT * FROM users;
