package org.egov.user.security.oauth2.custom;

import java.util.Collections;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.user.domain.model.Role;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.enums.UserType;
import org.egov.user.domain.service.UserService;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Hand-written stubs for egov-user auth tests (Mockito 1.x in this module does not run on Java 17).
 */
public final class AuthTestSupport {

    public static final String TENANT = "pb";
    public static final String EMPLOYEE_PASSWORD = "Correct@123";

    private AuthTestSupport() {
    }

    public static User citizen() {
        return User.builder().id(11L).uuid("citizen-uuid").username("9999999999").name("Test Citizen")
                .mobileNumber("9999999999").tenantId(TENANT).type(UserType.CITIZEN).active(true)
                .accountLocked(false)
                .password(new BCryptPasswordEncoder().encode("not-used-for-otp-login"))
                .roles(Collections.singleton(Role.builder().code("CITIZEN").name("Citizen").build()))
                .build();
    }

    public static User employee() {
        return User.builder().id(22L).uuid("employee-uuid").username("EMP-001").name("Test Employee")
                .mobileNumber("8888888888").tenantId("pb.amritsar").type(UserType.EMPLOYEE).active(true)
                .accountLocked(false)
                .password(new BCryptPasswordEncoder().encode(EMPLOYEE_PASSWORD))
                .roles(Collections.singleton(Role.builder().code("SUPERUSER").name("Super User").build()))
                .build();
    }

    /** UserService stub: returns a fixed user and a configurable OTP result, and counts calls. */
    public static class StubUserService extends UserService {
        public User user;
        public boolean otpValid;
        public int otpValidations;
        public int failedLogins;
        public int resets;

        public StubUserService(User user) {
            super(null, null, null, null, null, null, null, 90, true, false, ".*", 64, 1);
            this.user = user;
        }

        @Override
        public User getUniqueUser(String userName, String tenantId, UserType userType) {
            return user;
        }

        @Override
        public Boolean validateOtp(User user) {
            otpValidations++;
            return otpValid;
        }

        @Override
        public void handleFailedLogin(User user, String ipAddress, RequestInfo requestInfo) {
            failedLogins++;
        }

        @Override
        public void resetFailedLoginAttempts(User user) {
            resets++;
        }
    }

    /** Returns objects unchanged (no egov-enc-service). */
    public static class PassThroughDecryption extends EncryptionDecryptionUtil {
        public PassThroughDecryption() {
            super(null);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <E, P> P decryptObject(Object objectToDecrypt, String key, Class<E> classType, RequestInfo requestInfo) {
            return (P) objectToDecrypt;
        }
    }

    public static class NonCentralInstance extends MultiStateInstanceUtil {
        @Override
        public Boolean getIsEnvironmentCentralInstance() {
            return false;
        }
    }
}
