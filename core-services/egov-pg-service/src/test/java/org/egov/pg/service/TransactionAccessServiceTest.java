package org.egov.pg.service;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.pg.models.Transaction;
import org.egov.pg.web.models.TransactionCriteria;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionAccessServiceTest {

    private static final String CITIZEN_UUID = "citizen-1";
    private static final String OTHER_UUID = "citizen-2";

    private final TransactionAccessService enforce = new TransactionAccessService("enforce", 2, false);

    private static RequestInfo requestInfo(String uuid, String type, String... roleTenants) {
        List<Role> roles = new ArrayList<>();
        for (String tenant : roleTenants)
            roles.add(Role.builder().code(type).name(type).tenantId(tenant).build());
        User user = User.builder().uuid(uuid).type(type).roles(roles).build();
        return RequestInfo.builder().userInfo(user).build();
    }

    private static RequestInfo citizen() {
        return requestInfo(CITIZEN_UUID, "CITIZEN", "pb");
    }

    private static Transaction txnPaidBy(String uuid) {
        return Transaction.builder()
                .txnId("PB_PG_1")
                .tenantId("pb.amritsar")
                .user(org.egov.pg.web.models.User.builder()
                        .uuid(uuid).name("Payer Name").userName("9111111111")
                        .mobileNumber("9111111111").emailId("payer@example.in").tenantId("pb").build())
                .build();
    }

    private static String errorCodes(CustomException e) {
        return String.valueOf(e.getErrors().keySet());
    }

    @Nested
    class Search {

        // Citizen searches are not restricted by identifier (citizens viewing other citizens' payments is by
        // design; contact details are masked instead). Pending a product decision.
        @Test
        void citizenSearchWithoutIdentifierIsAllowed() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").build();
            assertDoesNotThrow(() -> enforce.validateSearch(citizen(), criteria));
        }

        @Test
        void citizenSearchByStatusOnlyIsAllowed() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar")
                    .txnStatus(Transaction.TxnStatusEnum.SUCCESS).build();
            assertDoesNotThrow(() -> enforce.validateSearch(citizen(), criteria));
        }

        @Test
        void citizenSearchByAnotherPersonsUserUuidIsRejected() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").userUuid(OTHER_UUID).build();
            CustomException e = assertThrows(CustomException.class, () -> enforce.validateSearch(citizen(), criteria));
            assertTrue(errorCodes(e).contains("PG_SEARCH_USERUUID_NOT_ALLOWED"));
        }

        @Test
        void citizenSearchByAnotherPersonsUserUuidWithConsumerCodeIsRejected() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar")
                    .consumerCode("PT-1").userUuid(OTHER_UUID).build();
            assertThrows(CustomException.class, () -> enforce.validateSearch(citizen(), criteria));
        }

        @Test
        void citizenSearchByAnotherPersonsUserUuidIsOnlyLoggedInLogMode() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").userUuid(OTHER_UUID).build();
            assertDoesNotThrow(() -> new TransactionAccessService("log", 2, false).validateSearch(citizen(), criteria));
        }

        @Test
        void employeeSearchByAnyUserUuidIsAllowed() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").userUuid(OTHER_UUID).build();
            assertDoesNotThrow(() -> enforce.validateSearch(requestInfo("emp-1", "EMPLOYEE", "pb.amritsar"), criteria));
        }

        @Test
        void citizenSearchByOwnUserUuidIsAllowed() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").userUuid(CITIZEN_UUID).build();
            assertDoesNotThrow(() -> enforce.validateSearch(citizen(), criteria));
        }

        @Test
        void citizenLookupOfAnotherCitizensBillByConsumerCodeIsAllowed() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").consumerCode("PT-1").build();
            assertDoesNotThrow(() -> enforce.validateSearch(citizen(), criteria));
        }

        @Test
        void citizenStatusCheckByTxnIdIsAllowed() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").txnId("PB_PG_1").build();
            assertDoesNotThrow(() -> enforce.validateSearch(citizen(), criteria));
        }

        @Test
        void stateLevelRoleReadingCityTenantIsAllowed() {
            RequestInfo employee = requestInfo("emp-1", "EMPLOYEE", "pb");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").build();
            assertDoesNotThrow(() -> enforce.validateSearch(employee, criteria));
        }

        @Test
        void cityRoleReadingItsOwnCityIsAllowed() {
            RequestInfo employee = requestInfo("emp-1", "EMPLOYEE", "pb.amritsar");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").build();
            assertDoesNotThrow(() -> enforce.validateSearch(employee, criteria));
        }

        @Test
        void cityRoleReadingAnotherCityIsRejected() {
            RequestInfo employee = requestInfo("emp-1", "EMPLOYEE", "pb.amritsar");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.jalandhar").build();
            CustomException e = assertThrows(CustomException.class, () -> enforce.validateSearch(employee, criteria));
            assertTrue(errorCodes(e).contains("PG_SEARCH_TENANT_NOT_ALLOWED"));
        }

        @Test
        void tenantInAnotherStateIsRejected() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("hp.shimla").consumerCode("PT-1").build();
            CustomException e = assertThrows(CustomException.class, () -> enforce.validateSearch(citizen(), criteria));
            assertTrue(errorCodes(e).contains("PG_SEARCH_TENANT_NOT_ALLOWED"));
        }

        @Test
        void missingTenantIdIsRejected() {
            TransactionCriteria criteria = TransactionCriteria.builder().txnId("PB_PG_1").build();
            CustomException e = assertThrows(CustomException.class, () -> enforce.validateSearch(citizen(), criteria));
            assertTrue(errorCodes(e).contains("PG_SEARCH_TENANT_MANDATORY"));
        }

        @Test
        void missingCallerIsRejected() {
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").txnId("PB_PG_1").build();
            CustomException e = assertThrows(CustomException.class,
                    () -> enforce.validateSearch(RequestInfo.builder().build(), criteria));
            assertTrue(errorCodes(e).contains("PG_SEARCH_UNAUTHORIZED"));
        }

        @Test
        void systemUserIsExemptFromRoleAndIdentifierChecks() {
            RequestInfo system = requestInfo("system-1", "SYSTEM");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("pb.amritsar").build();
            assertDoesNotThrow(() -> enforce.validateSearch(system, criteria));
        }

        @Test
        void logModeDoesNotReject() {
            TransactionAccessService logMode = new TransactionAccessService("log", 2, false);
            TransactionCriteria criteria = TransactionCriteria.builder().build();
            assertDoesNotThrow(() -> logMode.validateSearch(RequestInfo.builder().build(), criteria));
        }

        @Test
        void offModeDoesNotReject() {
            TransactionAccessService off = new TransactionAccessService("off", 2, false);
            TransactionCriteria criteria = TransactionCriteria.builder().build();
            assertDoesNotThrow(() -> off.validateSearch(RequestInfo.builder().build(), criteria));
        }

        @Test
        void unknownModeFallsBackToLog() {
            TransactionAccessService unknown = new TransactionAccessService("strict", 2, false);
            TransactionCriteria criteria = TransactionCriteria.builder().build();
            assertDoesNotThrow(() -> unknown.validateSearch(RequestInfo.builder().build(), criteria));
            Transaction txn = txnPaidBy(OTHER_UUID);
            unknown.maskPayerDetails(citizen(), Arrays.asList(txn));
            assertEquals("******1111", txn.getUser().getMobileNumber());
        }
    }

    @Nested
    class CentralInstance {

        private final TransactionAccessService central = new TransactionAccessService("enforce", 2, true);

        @Test
        void stateLevelTenantUsesConfiguredLength() {
            assertEquals("in.pb", central.getStateLevelTenant("in.pb.amritsar"));
            assertEquals("in.pb", central.getStateLevelTenant("in.pb"));
        }

        @Test
        void stateRoleReadingCityIsAllowed() {
            RequestInfo employee = requestInfo("emp-1", "EMPLOYEE", "in.pb");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("in.pb.amritsar").build();
            assertDoesNotThrow(() -> central.validateSearch(employee, criteria));
        }

        @Test
        void centralInstanceRoleIsAllowed() {
            RequestInfo employee = requestInfo("emp-1", "EMPLOYEE", "in");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("in.pb.amritsar").build();
            assertDoesNotThrow(() -> central.validateSearch(employee, criteria));
        }

        @Test
        void roleInAnotherStateIsRejected() {
            RequestInfo employee = requestInfo("emp-1", "EMPLOYEE", "in.hp");
            TransactionCriteria criteria = TransactionCriteria.builder().tenantId("in.pb.amritsar").build();
            assertThrows(CustomException.class, () -> central.validateSearch(employee, criteria));
        }
    }

    @Nested
    class Masking {

        @Test
        void citizenSeesAnotherPayersContactDetailsMasked() {
            Transaction txn = txnPaidBy(OTHER_UUID);
            enforce.maskPayerDetails(citizen(), Arrays.asList(txn));

            assertEquals("Payer Name", txn.getUser().getName());
            assertEquals(OTHER_UUID, txn.getUser().getUuid());
            assertEquals("******1111", txn.getUser().getMobileNumber());
            assertEquals("******1111", txn.getUser().getUserName());
            assertEquals("p******@example.in", txn.getUser().getEmailId());
        }

        @Test
        void payerSeesOwnDetailsUnmasked() {
            Transaction txn = txnPaidBy(CITIZEN_UUID);
            enforce.maskPayerDetails(citizen(), Arrays.asList(txn));

            assertEquals("9111111111", txn.getUser().getMobileNumber());
            assertEquals("payer@example.in", txn.getUser().getEmailId());
        }

        @Test
        void employeeResponseIsUnchanged() {
            Transaction txn = txnPaidBy(OTHER_UUID);
            org.egov.pg.web.models.User original = txn.getUser();
            enforce.maskPayerDetails(requestInfo("emp-1", "EMPLOYEE", "pb.amritsar"), Arrays.asList(txn));

            assertSame(original, txn.getUser());
            assertEquals("9111111111", txn.getUser().getMobileNumber());
        }

        @Test
        void systemUserIsNeverMasked() {
            Transaction txn = txnPaidBy(OTHER_UUID);
            enforce.maskPayerDetails(requestInfo("sys-1", "SYSTEM"), Arrays.asList(txn));

            assertEquals("9111111111", txn.getUser().getMobileNumber());
        }

        @Test
        void unknownCallerSeesMaskedDetails() {
            Transaction txn = txnPaidBy(OTHER_UUID);
            enforce.maskPayerDetails(RequestInfo.builder().build(), Arrays.asList(txn));

            assertEquals("******1111", txn.getUser().getMobileNumber());
        }

        @Test
        void maskingDoesNotChangeTheOriginalUserObject() {
            Transaction txn = txnPaidBy(OTHER_UUID);
            org.egov.pg.web.models.User original = txn.getUser();
            enforce.maskPayerDetails(citizen(), Arrays.asList(txn));

            assertEquals("9111111111", original.getMobileNumber());
        }

        @Test
        void offModeDoesNotMask() {
            Transaction txn = txnPaidBy(OTHER_UUID);
            new TransactionAccessService("off", 2, false).maskPayerDetails(citizen(), Arrays.asList(txn));

            assertEquals("9111111111", txn.getUser().getMobileNumber());
        }

        @Test
        void maskHelpersHandleEdgeCases() {
            assertEquals(null, TransactionAccessService.maskKeepLastFour(null));
            assertEquals("", TransactionAccessService.maskKeepLastFour(""));
            assertEquals("******", TransactionAccessService.maskKeepLastFour("1234"));
            assertEquals("******", TransactionAccessService.maskEmail("not-an-email"));
            assertEquals("******", TransactionAccessService.maskEmail("@example.in"));
        }
    }
}
