package org.egov.user.repository.builder;

/**
 */
public final class UserIdpDetailsQueryBuilder {

    private UserIdpDetailsQueryBuilder() {
    }

    public static final String UPSERT_IDP_DETAILS =
                    + "(id, tenantid, uuid, idptokenexp, lastssologinat, tokenid, "
                    + "mfaenabled, mfadevicename, mfaphonelast4, mfaregisteredon, mfadetails, "
                    + "createddate, lastmodifieddate, createdby, lastmodifiedby) "
                    + "VALUES (:id, :tenantid, :uuid, :idptokenexp, :lastssologinat, :tokenid, "
                    + ":mfaenabled, :mfadevicename, :mfaphonelast4, :mfaregisteredon, :mfadetails, "
                    + ":createddate, :lastmodifieddate, :createdby, :lastmodifiedby) "
                    + "ON CONFLICT (id, tenantid) DO UPDATE SET "
                    + "uuid = COALESCE(EXCLUDED.uuid, eg_user_idp_details.uuid), "
                    + "idptokenexp = EXCLUDED.idptokenexp, "
                    + "lastssologinat = EXCLUDED.lastssologinat, "
                    + "tokenid = EXCLUDED.tokenid, "
                    + "mfaenabled = EXCLUDED.mfaenabled, "
                    + "mfadevicename = EXCLUDED.mfadevicename, "
                    + "mfaphonelast4 = EXCLUDED.mfaphonelast4, "
                    + "mfaregisteredon = EXCLUDED.mfaregisteredon, "
                    + "mfadetails = EXCLUDED.mfadetails, "
                    + "lastmodifieddate = EXCLUDED.lastmodifieddate, "
                    + "lastmodifiedby = EXCLUDED.lastmodifiedby";


    public static final String INSERT_IDP_AUDIT =
                    + "(id, userid, tenantid, uuid, idptokenexp, lastssologinat, tokenid, "
                    + "mfaenabled, mfadevicename, mfaphonelast4, mfaregisteredon, mfadetails, "
                    + "createddate, lastmodifieddate, createdby, lastmodifiedby) "
                    + "VALUES (:id, :userid, :tenantid, :uuid, :idptokenexp, :lastssologinat, :tokenid, "
                    + ":mfaenabled, :mfadevicename, :mfaphonelast4, :mfaregisteredon, :mfadetails, "
                    + ":createddate, :lastmodifieddate, :createdby, :lastmodifiedby)";

    /** Query to check if a tokenId has already been used (token replay protection). */
    public static final String CHECK_TOKEN_REPLAY =
            + "WHERE tokenid = :tokenid AND tenantid = :tenantid";
}
