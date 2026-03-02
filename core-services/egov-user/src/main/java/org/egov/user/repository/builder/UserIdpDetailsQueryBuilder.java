package org.egov.user.repository.builder;

/**
 */
public final class UserIdpDetailsQueryBuilder {

    private UserIdpDetailsQueryBuilder() {
    }

    public static final String UPSERT_IDP_DETAILS =
                    + "ON CONFLICT (id, tenantid) DO UPDATE SET "
                    + "lastmodifieddate = EXCLUDED.lastmodifieddate, "
                    + "lastmodifiedby = EXCLUDED.lastmodifiedby";


    public static final String INSERT_IDP_AUDIT =
                    + "createddate, lastmodifieddate, createdby, lastmodifiedby) "
                    + ":createddate, :lastmodifieddate, :createdby, :lastmodifiedby)";
}
