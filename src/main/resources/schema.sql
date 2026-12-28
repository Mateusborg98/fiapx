CREATE TABLE IF NOT EXISTS accounts (
    username VARCHAR(64) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL
);
CREATE TABLE IF NOT EXISTS videos (
    id VARCHAR(36) PRIMARY KEY,
    owner_name VARCHAR(64) NOT NULL REFERENCES accounts(username),
    original_name VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL,
    status VARCHAR(20) NOT NULL,
    lease_until BIGINT DEFAULT 0 NOT NULL,
    attempt VARCHAR(36),
    frame_count INT DEFAULT 0 NOT NULL,
    zip_size BIGINT DEFAULT 0 NOT NULL
);
CREATE INDEX IF NOT EXISTS by_owner ON videos(owner_name, created_at);
CREATE INDEX IF NOT EXISTS queue_idx ON videos(status, lease_until, created_at);
