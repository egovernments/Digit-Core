package org.egov.user.security.oauth2.custom.jwt;

import lombok.extern.slf4j.Slf4j;
import org.apache.log4j.MDC;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.user.domain.exception.DuplicateUserNameException;
import org.egov.user.domain.exception.UserNotFoundException;
import org.egov.user.domain.model.Role;
import org.egov.user.domain.model.SecureUser;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.enums.UserType;
import org.egov.user.domain.service.UserService;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.egov.user.web.contract.auth.OidcValidatedJwt;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;

import static java.util.Objects.isNull;
import static org.springframework.util.StringUtils.isEmpty;

@Slf4j
@Component
public class JwtExchangeAuthenticationProvider implements AuthenticationProvider {

    private final JwtValidationService jwtValidationService;
    private final UserService userService;
    private final MultiStateInstanceUtil centraInstanceUtil;
    private final EncryptionDecryptionUtil encryptionDecryptionUtil;

    public JwtExchangeAuthenticationProvider(
            JwtValidationService jwtValidationService,
            UserService userService, MultiStateInstanceUtil centraInstanceUtil,
        this.jwtValidationService = jwtValidationService;
        this.userService = userService;
        this.centraInstanceUtil = centraInstanceUtil;
        this.encryptionDecryptionUtil = encryptionDecryptionUtil;
    }

    /**
     * <ol>
     * </ol>
     *
     */
    @Override
    public Authentication authenticate(Authentication authentication) {

        String token = (String) authentication.getCredentials();
        if (authentication instanceof JwtExchangeAuthenticationToken) {
        }


        if (centraInstanceUtil.getIsEnvironmentCentralInstance()) {
            MDC.put(UserServiceConstants.TENANTID_MDC_STRING, tenantId);
        }

        }
        }


        try {
        }

        if (user.getActive() == null || !user.getActive()) {
        }
        if (user.getAccountLocked() != null && user.getAccountLocked()) {
            if (userService.isAccountUnlockAble(user)) {
                user = unlockAccount(user, requestInfo);
        }

        List<GrantedAuthority> grantedAuths = new ArrayList<>();
        grantedAuths.add(new SimpleGrantedAuthority(provider.getRolePrefix() + user.getType()));
        userService.resetFailedLoginAttempts(user);
        return new UsernamePasswordAuthenticationToken(secureUser, user.getPassword(), grantedAuths);
    }

    /**
     *
     * @return the matching provider configuration
     */
        return oidcProviderSupplier.getProviders().stream()
                .findFirst()
    }

                }
                }
            }
        }


    }

    /**
     * Converts an HRMS user object to a domain User object.
     * Maps roles from HRMS format to domain format.
     *
     * @param user the HRMS user object to convert
     * @return converted domain User object
     */
    private User convertHrmsUserToUser(org.egov.user.domain.model.hrms.@Valid @NotNull User user) {
        Set<Role> domainRoles = new HashSet<>();
        if (user.getRoles() != null) {
            for (org.egov.user.domain.model.hrms.Role role : user.getRoles()) {
                Role domainRole = new Role();
                domainRole.setTenantId(user.getTenantId());
                domainRole.setCode(role.getCode());
                domainRoles.add(domainRole);
            }
        }
        return User.builder()
                .uuid(user.getUserServiceUuid())
                .id(user.getId())
                .name(user.getName())
                .username(user.getUserName())
                .emailId(user.getEmailId())
                .mobileNumber(user.getMobileNumber())
                .mobileValidationMandatory(false)
                .roles(domainRoles)
                .loggedInUserId(user.getId())
                .build();
    }

    /**
     * Checks if this authentication provider supports the given authentication type.
     *
     * @param auth the authentication class to check
     * @return true if the authentication is a JwtExchangeAuthenticationToken, false otherwise
     */
    @Override
    public boolean supports(Class<?> auth) {
        return JwtExchangeAuthenticationToken.class.isAssignableFrom(auth);
    }

    /**
     * Creates a RequestInfo object from a User domain object.
     * Converts domain roles to contract roles.
     *
     * @param user the user domain object
     * @return RequestInfo with user information
     */
    private RequestInfo getRequestInfo(User user) {
        Set<Role> domain_roles = user.getRoles();
        List<org.egov.common.contract.request.Role> contract_roles = new ArrayList<>();
        for (org.egov.user.domain.model.Role role : domain_roles) {
            contract_roles.add(
                    org.egov.common.contract.request.Role.builder().code(role.getCode()).name(role.getName()).build());
        }

        org.egov.common.contract.request.User userInfo = org.egov.common.contract.request.User.builder()
                .uuid(user.getUuid())
                .type(user.getType() != null ? user.getType().name() : null).roles(contract_roles).build();
    }

    /**
     * Creates a RequestInfo object from role codes, user type, and user UUID.
     * Used when creating a new user before the user exists in the system.
     *
     * @param roles set of role codes
     * @param userType the user type string
     * @param userUuid the user UUID
     * @return RequestInfo with user information
     */
    private RequestInfo getRequestInfo(Set<String> roles, String userType, String userUuid) {
        List<org.egov.common.contract.request.Role> contract_roles = new ArrayList<>();
        for (String role : roles) {
            contract_roles.add(org.egov.common.contract.request.Role.builder().code(role).name(role).build());
        }

        org.egov.common.contract.request.User userInfo = org.egov.common.contract.request.User.builder().uuid(userUuid)
    }

    }

    /**
     * Converts a validated JWT to an HRMS User object.
     * Extracts user information from JWT claims and generates username if configured.
     *
     * @param jwt the validated JWT containing user claims
     * @param provider the OIDC provider configuration
     * @return HRMS User object ready for creation
     */
        List<org.egov.user.domain.model.hrms.Role> roles = new ArrayList<>();
        if (!CollectionUtils.isEmpty(jwt.getRoles())) {
            for (String role : jwt.getRoles()) {
                org.egov.user.domain.model.hrms.Role domainRole = new org.egov.user.domain.model.hrms.Role();
                domainRole.setCode(role);
                domainRole.setName(role);
                domainRole.setTenantId(jwt.getTenantId());
                roles.add(domainRole);
            }
        }
        return org.egov.user.domain.model.hrms.User.builder()
                .uuid(jwt.getExternalUserId())
                .active(true)
                .accountLocked(false)
                .tenantId(jwt.getTenantId())
                .type(jwt.getUserType())
                .roles(roles)
                .dob(provider.getDefaultDob())
                .createdBy(jwt.getOid())
                .build();
    }

            return null;
    }


    /**
     * Converts a domain User object to a contract User object for API responses.
     *
     * @param user the domain User object
     * @return contract User object with user information
     */
    private org.egov.user.web.contract.auth.User getUser(User user) {
        org.egov.user.web.contract.auth.User authUser = org.egov.user.web.contract.auth.User.builder().id(user.getId())
                .userName(user.getUsername()).uuid(user.getUuid())
                .name(user.getName()).mobileNumber(user.getMobileNumber()).emailId(user.getEmailId())
                .locale(user.getLocale()).active(user.getActive()).type(user.getType().name())
                .roles(toAuthRole(user.getRoles())).tenantId(user.getTenantId())
                .build();

        if (user.getPermanentAddress() != null)
            authUser.setPermanentCity(user.getPermanentAddress().getCity());

        return authUser;
    }

    /**
     * Converts domain Role objects to contract Role objects.
     *
     * @param domainRoles set of domain Role objects
     * @return set of contract Role objects
     */
    private Set<org.egov.user.web.contract.auth.Role> toAuthRole(Set<org.egov.user.domain.model.Role> domainRoles) {
        if (domainRoles == null)
            return new HashSet<>();
        return domainRoles.stream().map(org.egov.user.web.contract.auth.Role::new).collect(Collectors.toSet());
    }

    /**
     * Unlock account and disable existing failed login attempts for the user
     *
     * @param user to be unlocked
     * @return Updated user
     */
    private User unlockAccount(User user, RequestInfo requestInfo) {
        User userToBeUpdated = user.toBuilder()
                .accountLocked(false)
                .password(null)
                .build();
    }

    /**
     * Creates a User object for SSO update from existing user and JWT claims.
     *
     * @param user the existing user object
     * @param jwt the validated JWT with updated claims
     */
    private User createUserForSsoUpdate(User user, OidcValidatedJwt jwt) {
    }

    }
    }

    /**
     * Converts a set of role code strings to domain Role objects.
     *
     * @param roles set of role code strings
     * @param tenantId the tenant ID for the roles
     * @return set of domain Role objects
     */
    private Set<Role> toDomainRoles(Set<String> roles, String tenantId) {
        if (CollectionUtils.isEmpty(roles)) {
            return new HashSet<>();
        }
        return roles.stream()
                .map(roleCode -> Role.builder()
                        .code(roleCode)
                        .tenantId(tenantId)
                        .build())
                .collect(Collectors.toSet());
    }

    /**
     * Used before the single update so MFA is persisted in one call.
     *
     * @param user the user object to update
     */
        if (user == null || mfa == null)
            return;
        if (mfa.getMfaEnabled() != null)
            user.setMfaEnabled(mfa.getMfaEnabled());
        if (mfa.getMfaPhoneLast4() != null)
            user.setMfaPhoneLast4(mfa.getMfaPhoneLast4());
        if (mfa.getMfaDeviceName() != null)
            user.setMfaDeviceName(mfa.getMfaDeviceName());
        if (mfa.getMfaDetails() != null)
            user.setMfaDetails(mfa.getMfaDetails());
        if (mfa.getMfaRegisteredOn() != null)
            user.setMfaRegisteredOn(mfa.getMfaRegisteredOn());
    }

    }

}
