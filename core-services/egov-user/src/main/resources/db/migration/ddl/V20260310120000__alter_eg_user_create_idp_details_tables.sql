-- =====================================================
-- SSO / IDP schema initialisation
-- =====================================================


-- =====================================================
-- eg_user: identity-linkage columns only
-- (session/MFA state lives in eg_user_idp_details)
-- =====================================================
ALTER TABLE eg_user

ALTER TABLE eg_user
    ADD CONSTRAINT eg_user_idpissuer_idpsubject_tenantid_key
        UNIQUE (idpissuer, idpsubject, tenantid);


-- =====================================================
-- eg_user_audit_table: mirror identity-linkage columns
-- =====================================================
ALTER TABLE eg_user_audit_table


-- =====================================================
-- Table: eg_user_idp_details
-- Stores per-user SSO session state and MFA metadata
-- =====================================================
    id                bigint                    NOT NULL,
    tenantid          character varying(256)    NOT NULL,
    uuid              character varying(300),

    idptokenexp       timestamp,
    lastssologinat    timestamp,
    tokenid           character varying(128),

    mfadevicename     character varying(256),
    mfaphonelast4     character varying(4),
    mfaregisteredon   timestamp,
    mfadetails        character varying(256),

    createddate       timestamp DEFAULT CURRENT_TIMESTAMP,
    lastmodifieddate  timestamp DEFAULT CURRENT_TIMESTAMP,
    createdby         bigint,
    lastmodifiedby    bigint,

    CONSTRAINT eg_user_idp_details_pkey
        PRIMARY KEY (id, tenantid),
    CONSTRAINT fk_eg_user_idp_details_user
        FOREIGN KEY (id, tenantid) REFERENCES eg_user (id, tenantid)
);

    ON eg_user_idp_details (tenantid, uuid, id);


-- =====================================================
-- Table: eg_user_idp_details_audit_table
-- =====================================================
    id                uuid      NOT NULL DEFAULT gen_random_uuid(),
    userid            bigint    NOT NULL,
    tenantid          character varying(256) NOT NULL,
    uuid              character varying(300),

    idptokenexp       timestamp,
    lastssologinat    timestamp,
    tokenid           character varying(128),

    mfadevicename     character varying(256),
    mfaphonelast4     character varying(4),
    mfaregisteredon   timestamp,
    mfadetails        character varying(256),

    createddate       timestamp DEFAULT CURRENT_TIMESTAMP,
    lastmodifieddate  timestamp DEFAULT CURRENT_TIMESTAMP,
    createdby         bigint,
    lastmodifiedby    bigint,

    CONSTRAINT eg_user_idp_details_audit_table_pkey
        PRIMARY KEY (id)
);

    ON eg_user_idp_details_audit_table (tenantid, uuid, userid);
