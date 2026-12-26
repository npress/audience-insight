-- video-feedback-loop schema (MySQL 9.7+)
--
-- MySQL is the application database. In development Hibernate creates and updates this schema
-- (`DB_DDL_AUTO=update`, the default). For production create the database once and apply this file,
-- then run with `DB_DDL_AUTO=validate`.
--
-- To move to another database:
--   1. translate the DDL below (the entity mapping is ordinary JPA and mostly portable),
--   2. add that database's JDBC driver,
--   3. set DB_URL / DB_USERNAME / DB_PASSWORD.
-- The `mediumtext` columns are needed because a narration may be long; on PostgreSQL use `text`,
-- on H2 use `clob`.
--
-- `channel.publish_interval_seconds` is NULL when the channel follows the global publish cadence
-- (`app_setting` key `publish.interval`, default PT4H). A non-NULL value is the channel override.
--
-- `channel_oauth_connection` holds one grant per channel and provider. It stores only the
-- AES-GCM-encrypted refresh token; access tokens and user passwords are never persisted.

CREATE TABLE channel (
    id                       VARCHAR(36)  NOT NULL,
    website                  VARCHAR(60)  NOT NULL,
    channel_name             VARCHAR(200) NOT NULL,
    active                   BIT(1)       NOT NULL,
    publish_interval_seconds BIGINT       NULL,
    queue_mode               VARCHAR(20)  NOT NULL DEFAULT 'SHARED',
    queue_decided_at         DATETIME(6)  NULL,
    queue_decision_reason    VARCHAR(1000) NULL,
    created_at               DATETIME(6)  NOT NULL,
    updated_at               DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_channel_website_name UNIQUE (website, channel_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE channel_oauth_connection (
    id                      BIGINT        NOT NULL AUTO_INCREMENT,
    channel_id              VARCHAR(36)   NOT NULL,
    provider                VARCHAR(40)   NOT NULL,
    encrypted_refresh_token VARCHAR(4096) NOT NULL,
    connected_at            DATETIME(6)   NOT NULL,
    updated_at              DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_channel_oauth_provider UNIQUE (channel_id, provider),
    CONSTRAINT fk_channel_oauth_channel FOREIGN KEY (channel_id) REFERENCES channel (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE video (
    id               VARCHAR(36)  NOT NULL,
    title            VARCHAR(300) NOT NULL,
    platform         VARCHAR(60)  NOT NULL,
    external_id      VARCHAR(200) NULL,
    channel_id       VARCHAR(36)  NULL,
    current_version  INT          NOT NULL,
    last_published_at DATETIME(6) NULL,
    created_at       DATETIME(6)  NOT NULL,
    updated_at       DATETIME(6)  NOT NULL,
    row_version      BIGINT       NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_video_channel FOREIGN KEY (channel_id) REFERENCES channel (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE video_segment (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    video_id         VARCHAR(36)  NOT NULL,
    segment_key      VARCHAR(120) NOT NULL,
    segment_position INT          NOT NULL,
    heading          VARCHAR(200) NULL,
    narration        MEDIUMTEXT   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_video_segment_key UNIQUE (video_id, segment_key),
    CONSTRAINT fk_video_segment_video FOREIGN KEY (video_id) REFERENCES video (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE social_comment (
    id                   BIGINT      NOT NULL AUTO_INCREMENT,
    comment_id           VARCHAR(200) NOT NULL,
    platform             VARCHAR(60)  NOT NULL,
    video_id             VARCHAR(36)  NOT NULL,
    channel_id           VARCHAR(36)  NULL,
    author               VARCHAR(200) NULL,
    body                 VARCHAR(8000) NOT NULL,
    posted_at            DATETIME(6)  NULL,
    ingested_at          DATETIME(6)  NOT NULL,
    analysis_status      VARCHAR(20)  NOT NULL,
    outcome              VARCHAR(40)  NULL,
    analyzed_at          DATETIME(6)  NULL,
    analyzed_at_version  INT          NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_platform_comment_id UNIQUE (platform, comment_id),
    CONSTRAINT fk_social_comment_video FOREIGN KEY (video_id) REFERENCES video (id),
    CONSTRAINT fk_social_comment_channel FOREIGN KEY (channel_id) REFERENCES channel (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE change_log (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    video_id             VARCHAR(36)  NOT NULL,
    comment_pk           BIGINT       NULL,
    comment_external_id  VARCHAR(200) NULL,
    change_hash          VARCHAR(64)  NULL,
    segment_key          VARCHAR(120) NULL,
    previous_narration   MEDIUMTEXT   NULL,
    proposed_narration   MEDIUMTEXT   NULL,
    issue_summary        VARCHAR(1000) NULL,
    rationale            VARCHAR(2000) NULL,
    status               ENUM('APPLIED','FAILED','REJECTED_DUPLICATE','REJECTED_INACCURATE',
                              'REJECTED_NOT_ACTIONABLE','REJECTED_STALE','REJECTED_SUBJECTIVE',
                              'REJECTED_UNCERTAIN','STAGED') NOT NULL,
    triage_confidence    DOUBLE       NOT NULL,
    accuracy_confidence  DOUBLE       NOT NULL,
    from_version         INT          NULL,
    to_version           INT          NULL,
    run_id               VARCHAR(36)  NULL,
    duplicate_of_id      BIGINT       NULL,
    created_at           DATETIME(6)  NOT NULL,
    applied_at           DATETIME(6)  NULL,
    PRIMARY KEY (id),
    KEY idx_change_hash (change_hash),
    KEY idx_change_video_status (video_id, status),
    CONSTRAINT fk_change_log_video FOREIGN KEY (video_id) REFERENCES video (id),
    CONSTRAINT fk_change_log_comment FOREIGN KEY (comment_pk) REFERENCES social_comment (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE video_version (
    id                   BIGINT       NOT NULL AUTO_INCREMENT,
    video_id             VARCHAR(36)  NOT NULL,
    version_number       INT          NOT NULL,
    published_at         DATETIME(6)  NOT NULL,
    summary              VARCHAR(1000) NULL,
    publisher_receipt    VARCHAR(300) NULL,
    applied_change_count INT          NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_video_version_number UNIQUE (video_id, version_number),
    CONSTRAINT fk_video_version_video FOREIGN KEY (video_id) REFERENCES video (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE app_setting (
    setting_key   VARCHAR(120) NOT NULL,
    setting_value VARCHAR(500) NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (setting_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
