CREATE TABLE refresh_token_family (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP,
    PRIMARY KEY (id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    INDEX idx_refresh_token_family_user_revoked (user_id, revoked_at),
    INDEX idx_refresh_token_family_expires_at (expires_at),
    INDEX idx_refresh_token_family_revoked_at (revoked_at)
);

CREATE TABLE refresh_token (
    id BIGINT NOT NULL AUTO_INCREMENT,
    token_hash VARCHAR(255) NOT NULL,
    family_id BIGINT NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    issued_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    consumed_at TIMESTAMP,
    PRIMARY KEY (id),
    FOREIGN KEY (family_id) REFERENCES refresh_token_family(id),
    UNIQUE INDEX uk_refresh_token_token_hash (token_hash),
    INDEX idx_refresh_token_family_id (family_id),
    INDEX idx_refresh_token_expires_at (expires_at)
);