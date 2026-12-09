package org.egov.user.security.oauth2.custom.authproviders;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

import java.util.LinkedHashMap;
import java.util.Map;

import org.egov.user.security.oauth2.custom.AuthTestSupport;
import org.egov.user.security.oauth2.custom.AuthTestSupport.StubUserService;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.common.exceptions.OAuth2Exception;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The password grant must always validate credentials: a client-supplied "isInternal" parameter
 * (CERT-In: authentication bypass on /user/oauth/token) must not skip the OTP or password check.
 */
public class CustomAuthenticationProviderTest {

    private CustomAuthenticationProvider provider(StubUserService userService, boolean fixedOtpEnabled) {
        CustomAuthenticationProvider provider = new CustomAuthenticationProvider(userService);
        ReflectionTestUtils.setField(provider, "centraInstanceUtil", new AuthTestSupport.NonCentralInstance());
        ReflectionTestUtils.setField(provider, "encryptionDecryptionUtil", new AuthTestSupport.PassThroughDecryption());
        ReflectionTestUtils.setField(provider, "citizenLoginPasswordOtpEnabled", true);
        ReflectionTestUtils.setField(provider, "employeeLoginPasswordOtpEnabled", false);
        ReflectionTestUtils.setField(provider, "fixedOTPPassword", "123456");
        ReflectionTestUtils.setField(provider, "fixedOTPEnabled", fixedOtpEnabled);
        ReflectionTestUtils.setField(provider, "request", new MockHttpServletRequest());
        return provider;
    }

    private Authentication login(String username, String password, String userType, boolean isInternal) {
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(username, password);
        Map<String, String> details = new LinkedHashMap<>();
        details.put("username", username);
        details.put("grant_type", "password");
        details.put("scope", "read");
        details.put("tenantId", AuthTestSupport.TENANT);
        details.put("userType", userType);
        if (isInternal)
            details.put("isInternal", "true");
        token.setDetails(details);
        return token;
    }

    private void assertRejected(CustomAuthenticationProvider provider, Authentication authentication) {
        try {
            provider.authenticate(authentication);
            fail("login should have been rejected");
        } catch (OAuth2Exception e) {
            assertEquals("Invalid login credentials", e.getMessage());
        }
    }

    @Test
    public void employeeWithIsInternalAndWrongPasswordIsRejected() {
        StubUserService users = new StubUserService(AuthTestSupport.employee());
        assertRejected(provider(users, false), login("EMP-001", "wrong-password", "EMPLOYEE", true));
        assertEquals(1, users.failedLogins);
    }

    @Test
    public void citizenWithIsInternalAndWrongOtpIsRejected() {
        StubUserService users = new StubUserService(AuthTestSupport.citizen());
        users.otpValid = false;
        assertRejected(provider(users, false), login("9999999999", "000000", "CITIZEN", true));
        assertEquals("OTP must be validated even when isInternal is sent", 1, users.otpValidations);
        assertEquals(1, users.failedLogins);
    }

    @Test
    public void isInternalWithEmptyPasswordIsRejected() {
        StubUserService users = new StubUserService(AuthTestSupport.employee());
        assertRejected(provider(users, false), login("EMP-001", "", "EMPLOYEE", true));
    }

    @Test
    public void employeeWithCorrectPasswordStillLogsIn() {
        StubUserService users = new StubUserService(AuthTestSupport.employee());
        Authentication result = provider(users, false)
                .authenticate(login("EMP-001", AuthTestSupport.EMPLOYEE_PASSWORD, "EMPLOYEE", false));
        assertNotNull(result);
        assertEquals("ROLE_EMPLOYEE", result.getAuthorities().iterator().next().getAuthority());
        assertEquals(1, users.resets);
    }

    @Test
    public void citizenWithValidOtpStillLogsIn() {
        StubUserService users = new StubUserService(AuthTestSupport.citizen());
        users.otpValid = true;
        Authentication result = provider(users, false).authenticate(login("9999999999", "4321", "CITIZEN", false));
        assertNotNull(result);
        assertEquals(1, users.otpValidations);
    }

    @Test
    public void citizenWithValidOtpAndIsInternalLogsInThroughOtpValidation() {
        StubUserService users = new StubUserService(AuthTestSupport.citizen());
        users.otpValid = true;
        assertNotNull(provider(users, false).authenticate(login("9999999999", "4321", "CITIZEN", true)));
        assertEquals(1, users.otpValidations);
    }

    @Test
    public void fixedOtpBehaviourUnchanged() {
        StubUserService users = new StubUserService(AuthTestSupport.citizen());
        users.otpValid = false;
        assertNotNull(provider(users, true).authenticate(login("9999999999", "123456", "CITIZEN", false)));
        assertEquals("fixed OTP short-circuits only when enabled", 0, users.otpValidations);

        assertRejected(provider(users, false), login("9999999999", "123456", "CITIZEN", false));
        assertEquals(1, users.otpValidations);
    }
}
