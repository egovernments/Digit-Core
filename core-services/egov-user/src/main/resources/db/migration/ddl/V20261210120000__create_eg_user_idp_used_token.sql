-- =====================================================
-- Table: eg_user_idp_used_token
-- Every IdP token id used for SSO login, kept until the token expires
-- (eg_user_idp_details keeps only the latest one per user)
-- =====================================================
CREATE TABLE IF NOT EXISTS eg_user_idp_used_token (
    tokenid       character varying(128)    NOT NULL,
    tenantid      character varying(256)    NOT NULL,
    expiresat     timestamp                 NOT NULL,
    createddate   timestamp DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT eg_user_idp_used_token_pkey
        PRIMARY KEY (tokenid, tenantid)
);

CREATE INDEX IF NOT EXISTS idx_eg_user_idp_used_token_expiresat
    ON eg_user_idp_used_token (expiresat);
