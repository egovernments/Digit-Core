package org.egov.user.domain.service;

import static java.util.Objects.isNull;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.egov.user.config.UserServiceConstants.USER_CLIENT_ID;
import static org.springframework.util.CollectionUtils.isEmpty;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.egov.common.contract.request.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.egov.user.domain.exception.AtleastOneRoleCodeException;
import org.egov.user.domain.exception.DuplicateUserNameException;
import org.egov.user.domain.exception.InvalidUpdatePasswordRequestException;
import org.egov.user.domain.exception.OtpValidationPendingException;
import org.egov.user.domain.exception.PasswordMismatchException;
import org.egov.user.domain.exception.UserNameNotValidException;
import org.egov.user.domain.exception.UserNotFoundException;
import org.egov.user.domain.exception.UserProfileUpdateDeniedException;
import org.egov.user.domain.model.LoggedInUserUpdatePasswordRequest;
import org.egov.user.domain.model.NonLoggedInUserUpdatePasswordRequest;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.UserSearchCriteria;
import org.egov.user.domain.model.enums.UserType;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.egov.user.domain.service.utils.NotificationUtil;
import org.egov.user.domain.service.utils.UserUtils;
import org.egov.user.domain.service.MobileNumberValidator;
import org.egov.user.persistence.dto.FailedLoginAttempt;
import org.egov.user.persistence.repository.FileStoreRepository;
import org.egov.user.persistence.repository.OtpRepository;
import org.egov.user.persistence.repository.UserRepository;
import org.egov.user.security.oauth2.custom.RegistrationTokenIssuer;
import org.egov.user.web.contract.Otp;
import org.egov.user.web.contract.OtpValidateRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.common.OAuth2AccessToken;
import org.springframework.security.oauth2.common.exceptions.OAuth2Exception;
import org.springframework.security.oauth2.provider.token.TokenStore;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
public class UserService {
	
	private UserUtils userUtils;
    private UserRepository userRepository;
    private OtpRepository otpRepository;
    private PasswordEncoder passwordEncoder;
    private int defaultPasswordExpiryInDays;
    private boolean isCitizenLoginOtpBased;
    private boolean isEmployeeLoginOtpBased;
    private FileStoreRepository fileRepository;
    private EncryptionDecryptionUtil encryptionDecryptionUtil;
    private TokenStore tokenStore;

    @Value("${account.unlock.cool.down.period.minutes}")
    private Long accountUnlockCoolDownPeriod;

    @Value("${max.invalid.login.attempts.period.minutes}")
    private Long maxInvalidLoginAttemptsPeriod;

    @Value("${create.user.validate.name}")
    private boolean createUserValidateName;

    @Value("${max.invalid.login.attempts}")
    private Long maxInvalidLoginAttempts;


    @Value("${egov.user.pwd.pattern}")
    private String pwdRegex;


    @Value("${egov.user.pwd.pattern.min.length}")
    private Integer pwdMinLength;

    @Value("${egov.user.pwd.pattern.max.length}")
    private Integer pwdMaxLength;

    @Value("${egov.mobile.validation.default.country.code:+91}")
    private String defaultCountryCode;

    @Autowired
    private RegistrationTokenIssuer registrationTokenIssuer;

    @Autowired
    private NotificationUtil notificationUtil;

    @Autowired
    private MobileNumberValidator mobileNumberValidator;

    @Value("${egov.user.search.default.size:50}")
    private Integer defaultSearchSize;

    public UserService(UserRepository userRepository, OtpRepository otpRepository, FileStoreRepository fileRepository, UserUtils userUtils,
                       PasswordEncoder passwordEncoder, EncryptionDecryptionUtil encryptionDecryptionUtil, TokenStore tokenStore,
                       @Value("${default.password.expiry.in.days}") int defaultPasswordExpiryInDays,
                       @Value("${citizen.login.password.otp.enabled}") boolean isCitizenLoginOtpBased,
                       @Value("${employee.login.password.otp.enabled}") boolean isEmployeeLoginOtpBased,
                       @Value("${egov.user.pwd.pattern}") String pwdRegex,
                       @Value("${egov.user.pwd.pattern.max.length}") Integer pwdMaxLength,
                       @Value("${egov.user.pwd.pattern.min.length}") Integer pwdMinLength) {
        this.userRepository = userRepository;
        this.otpRepository = otpRepository;
        this.passwordEncoder = passwordEncoder;
        this.defaultPasswordExpiryInDays = defaultPasswordExpiryInDays;
        this.isCitizenLoginOtpBased = isCitizenLoginOtpBased;
        this.isEmployeeLoginOtpBased = isEmployeeLoginOtpBased;
        this.fileRepository = fileRepository;
        this.encryptionDecryptionUtil = encryptionDecryptionUtil;
        this.tokenStore = tokenStore;
        this.pwdRegex = pwdRegex;
        this.pwdMaxLength = pwdMaxLength;
        this.pwdMinLength = pwdMinLength;
        this.userUtils = userUtils;

    }

    /**
     * get user By UserName And TenantId
     *
     * @param userName
     * @param tenantId
     * @return
     */
    public User getUniqueUser(String userName, String tenantId, UserType userType) {

        UserSearchCriteria userSearchCriteria = UserSearchCriteria.builder()
                .userName(userName)
                .tenantId(userUtils.getStateLevelTenantForCitizen(tenantId, userType))
                .type(userType)
                .build();

        if (isEmpty(userName) || isEmpty(tenantId) || isNull(userType)) {
            log.error("Invalid lookup, mandatory fields are absent");
            throw new UserNotFoundException(userSearchCriteria);
        }

        /* encrypt here */

        userSearchCriteria = encryptionDecryptionUtil.encryptObject(userSearchCriteria, "User", UserSearchCriteria.class);
        List<User> users = userRepository.findAll(userSearchCriteria);

        if (users.isEmpty())
            throw new UserNotFoundException(userSearchCriteria);
        if (users.size() > 1)
            throw new DuplicateUserNameException(userSearchCriteria);

        return users.get(0);
    }

    public User getUserByUuid(String uuid) {

        UserSearchCriteria userSearchCriteria = UserSearchCriteria.builder()
                .uuid(Collections.singletonList(uuid))
                .build();

        if (isEmpty(uuid)) {
            log.error("UUID is mandatory");
            throw new UserNotFoundException(userSearchCriteria);
        }

        List<User> users = userRepository.findAll(userSearchCriteria);

        if (users.isEmpty())
            throw new UserNotFoundException(userSearchCriteria);
        return users.get(0);
    }


    /**
     * get the users based on on userSearch criteria
     *
     * @param searchCriteria
     * @return
     */

    public List<org.egov.user.domain.model.User> searchUsers(UserSearchCriteria searchCriteria,
                                                             boolean isInterServiceCall, RequestInfo requestInfo) {

        if (!isInterServiceCall && isEmpty(searchCriteria.getId()) && isEmpty(searchCriteria.getUuid())) {
            if (searchCriteria.getLimit() <= 0 || searchCriteria.getLimit() > defaultSearchSize) {
                searchCriteria.setLimit(defaultSearchSize);
            }
        }

        searchCriteria.validate(isInterServiceCall);

        searchCriteria.setTenantId(userUtils.getStateLevelTenantForCitizen(searchCriteria.getTenantId(), searchCriteria.getType()));

        // List precedence: if a bulk list is set alongside its scalar counterpart,
        // the list wins and the scalar is cleared (with a warning). Prevents
        // ambiguous "AND-them-together" behaviour when a caller sets both.
        if (!isEmpty(searchCriteria.getUserNames()) && searchCriteria.getUserName() != null) {
            log.warn("Both userName and userNames set on search — using userNames, dropping scalar userName");
            searchCriteria.setUserName(null);
        }
        if (!isEmpty(searchCriteria.getMobileNumbers()) && searchCriteria.getMobileNumber() != null) {
            log.warn("Both mobileNumber and mobileNumbers set on search — using mobileNumbers, dropping scalar mobileNumber");
            searchCriteria.setMobileNumber(null);
        }

        /* encrypt here / encrypted searchcriteria will be used for search*/

        String altmobnumber=null;

        if(searchCriteria.getMobileNumber()!=null) {
        	altmobnumber = searchCriteria.getMobileNumber();
        }

        // Bulk-encrypt the list fields first (one HTTP call per non-empty list).
        // The wrapped User objects go through the same SecurityPolicy
        // ("User" → deterministic on username/mobileNumber), so ciphertext matches
        // what the DB column already stores.
        List<String> encryptedUserNames = encryptStringListAsUserField(
                searchCriteria.getUserNames(), UserField.USERNAME);
        List<String> encryptedMobileNumbers = encryptStringListAsUserField(
                searchCriteria.getMobileNumbers(), UserField.MOBILE_NUMBER);

        searchCriteria = encryptionDecryptionUtil.encryptObject(searchCriteria, "User", UserSearchCriteria.class);

        // Put the bulk-encrypted lists back on the criteria after the object-level
        // encryption call (that call ignores our two new list fields since they're
        // not part of the "User" security policy).
        searchCriteria.setUserNames(encryptedUserNames);
        searchCriteria.setMobileNumbers(encryptedMobileNumbers);

        if(altmobnumber!=null) {
        	searchCriteria.setAlternatemobilenumber(altmobnumber);
        }

        List<org.egov.user.domain.model.User> list = userRepository.findAll(searchCriteria);

        /* decrypt here / final reponse decrypted*/

        list = encryptionDecryptionUtil.decryptObject(list, null, User.class, requestInfo);

        setFileStoreUrlsByFileStoreIds(list);
        return list;
    }

    /**
     * api will create the user based on some validations
     *
     * @param user
     * @return
     */
    public User createUser(User user, RequestInfo requestInfo) {
        mobileNumberValidator.validateAndSetMobileNumbers(user, requestInfo);
        user.setUuid(UUID.randomUUID().toString());
        user.validateNewUser(createUserValidateName);
        conditionallyValidateOtp(user);
        /* encrypt here */
        user = encryptionDecryptionUtil.encryptObject(user, "User", User.class);
        validateUserUniqueness(user);
        if (isEmpty(user.getPassword())) {
            user.setPassword(UUID.randomUUID().toString());
        } else {
            validatePassword(user.getPassword());
        }
        user.setPassword(encryptPwd(user.getPassword()));
        user.setDefaultPasswordExpiry(defaultPasswordExpiryInDays);
        User persistedNewUser = persistNewUser(user);
        return encryptionDecryptionUtil.decryptObject(persistedNewUser, "UserSelf", User.class, requestInfo);

        /* decrypt here  because encrypted data coming from DB*/

    }

    private void validateUserUniqueness(User user) {
    	
		String tenantId = userUtils.getStateLevelTenantForCitizen(user.getTenantId(), user.getType());
		Boolean isUserPresent = userRepository.isUserPresent(user.getUsername(), tenantId, user.getType());
		if (isUserPresent)
			throw new DuplicateUserNameException(UserSearchCriteria.builder().userName(user.getUsername())
					.type(user.getType()).tenantId(user.getTenantId()).build());
	}

    /**
     * api will create the citizen with otp
     *
     * @param user
     * @return
     */
    public User createCitizen(User user, RequestInfo requestInfo) {
        validateAndEnrichCitizen(user);
        return createUser(user, requestInfo);
    }


    private void validateAndEnrichCitizen(User user) {
    	
        log.info("Validating User........");
        if (isCitizenLoginOtpBased && !StringUtils.isNumeric(user.getUsername()))
            throw new UserNameNotValidException();
        else if (isCitizenLoginOtpBased)
            user.setMobileNumber(user.getUsername());
        if (!isCitizenLoginOtpBased)
            validatePassword(user.getPassword());
        user.setRoleToCitizen();
        String tenantId = userUtils.getStateLevelTenantForCitizen(user.getTenantId(),  user.getType());
        user.setTenantId(tenantId);
    }

    /**
     * api will create the citizen with otp
     *
     * @param user
     * @return
     */
    public Object registerWithLogin(User user, RequestInfo requestInfo) {
        user.setActive(true);
        createCitizen(user, requestInfo);
        return getAccess(user);
    }

    /**
     * Issues the access token for a citizen just created by registerWithLogin. The OTP was already
     * validated (and consumed) while creating the user, so the token is created in-process rather than
     * by calling /user/oauth/token, which always validates credentials.
     */
    private Object getAccess(User user) {
        log.info("Fetch access token for register with login flow");
        try {
            User registeredUser = getUniqueUser(user.getUsername(), user.getTenantId(), UserType.CITIZEN);

            List<org.egov.common.contract.request.Role> contractRoles = new ArrayList<>();
            if (registeredUser.getRoles() != null) {
                for (org.egov.user.domain.model.Role role : registeredUser.getRoles())
                    contractRoles.add(org.egov.common.contract.request.Role.builder()
                            .code(role.getCode()).name(role.getName()).build());
            }
            org.egov.common.contract.request.User userInfo = org.egov.common.contract.request.User.builder()
                    .uuid(registeredUser.getUuid())
                    .type(registeredUser.getType() != null ? registeredUser.getType().name() : null)
                    .roles(contractRoles).build();
            RequestInfo selfRequestInfo = RequestInfo.builder().userInfo(userInfo).build();
            registeredUser = encryptionDecryptionUtil.decryptObject(registeredUser, "UserSelf", User.class, selfRequestInfo);

            return registrationTokenIssuer.issueToken(registeredUser, user.getTenantId());

        } catch (Exception e) {
            log.error("Error occurred while logging-in via register flow", e);
            throw new CustomException("LOGIN_ERROR", "Error occurred while logging in via register flow: " + e.getMessage());
        }
    }

    /**
     * dependent on otpValidationMandatory filed,it will validate the otp.
     *
     * @param user
     */
    private void conditionallyValidateOtp(User user) {
        if (user.isOtpValidationMandatory()) {
            if (!validateOtp(user))
                throw new OtpValidationPendingException();
        }
    }

    /**
     * This api will validate the otp
     *
     * @param user
     * @return
     */
    public Boolean validateOtp(User user) {
        Otp otp = Otp.builder().otp(user.getOtpReference()).identity(user.getMobileNumber()).tenantId(user.getTenantId())
                .userType(user.getType()).build();
        RequestInfo requestInfo = RequestInfo.builder().action("validate").ts(System.currentTimeMillis()).build();
        OtpValidateRequest otpValidationRequest = OtpValidateRequest.builder().requestInfo(requestInfo).otp(otp)
                .build();
        return otpRepository.validateOtp(otpValidationRequest);

    }


    /**
     * api will update user details without otp
     *
     * @param user
     * @return
     */
    // TODO Fix date formats
    public User updateWithoutOtpValidation(User user, RequestInfo requestInfo) {
        // Deployed contract preserved exactly: a password is mandatory on this path, so the public
        // /_updatenovalidate API keeps rejecting a null password. Only the SSO callers, which build
        // the User from JWT claims and carry no password, opt into the relaxation below.
        return updateWithoutOtpValidation(user, requestInfo, false);
    }

    /**
     * @param preserveExistingPasswordIfAbsent when true, a null password keeps the stored hash rather
     *        than being rejected by {@link #validatePassword(String)}. Intended ONLY for the SSO
     *        paths; every other caller must use the two-argument overload so the deployed,
     *        QA-signed-off behaviour of this shared method is unchanged.
     */
    public User updateWithoutOtpValidation(User user, RequestInfo requestInfo,
                                           boolean preserveExistingPasswordIfAbsent) {
        mobileNumberValidator.validateAndSetMobileNumbers(user, requestInfo);
        final User existingUser = getUserByUuid(user.getUuid());
        user.setTenantId(userUtils.getStateLevelTenantForCitizen(user.getTenantId(), user.getType()));
        validateUserRoles(user);
        user.validateUserModification();
        if (preserveExistingPasswordIfAbsent && user.getPassword() == null) {
            user.setPassword(existingUser.getPassword());
        } else {
            validatePassword(user.getPassword());
            user.setPassword(encryptPwd(user.getPassword()));
        }
        /* encrypt */
        user = encryptionDecryptionUtil.encryptObject(user, "User", User.class);
        userRepository.update(user, existingUser,requestInfo.getUserInfo().getId(), requestInfo.getUserInfo().getUuid() );

        // If user is being unlocked via update, reset failed login attempts
        if (user.getAccountLocked() != null && !user.getAccountLocked() && existingUser.getAccountLocked())
            resetFailedLoginAttempts(user);

        User encryptedUpdatedUserfromDB = getUserByUuid(user.getUuid());
        User decryptedupdatedUserfromDB = encryptionDecryptionUtil.decryptObject(encryptedUpdatedUserfromDB, "UserSelf", User.class, requestInfo);
        return decryptedupdatedUserfromDB;
    }

    public void removeTokensByUser(User user) {
        Collection<OAuth2AccessToken> tokens = tokenStore.findTokensByClientIdAndUserName(USER_CLIENT_ID,
                user.getUsername());

        for (OAuth2AccessToken token : tokens) {
            if (token.getAdditionalInformation() != null && token.getAdditionalInformation().containsKey("UserRequest")) {
                if (token.getAdditionalInformation().get("UserRequest") instanceof org.egov.user.web.contract.auth.User) {
                    org.egov.user.web.contract.auth.User userInfo =
                            (org.egov.user.web.contract.auth.User) token.getAdditionalInformation().get(
                                    "UserRequest");
                    if (user.getUsername().equalsIgnoreCase(userInfo.getUserName()) && user.getTenantId().equalsIgnoreCase(userInfo.getTenantId())
                            && user.getType().equals(UserType.fromValue(userInfo.getType())))
                        tokenStore.removeAccessToken(token);
                }
            }
        }

    }

    /**
     * this api will validate whether user roles exist in Database or not
     *
     * @param user
     */
    private void validateUserRoles(User user) {
        if (user.getRoles() == null || user.getRoles() != null && user.getRoles().isEmpty()) {
            throw new AtleastOneRoleCodeException();
        }
    }

    /**
     * this api will update user profile data except these fields userName ,
     * mobileNumber type , password ,pwsExpiryData, roles
     *
     * @param user
     * @return
     */
    public User partialUpdate(User user, RequestInfo requestInfo) {
        mobileNumberValidator.validateAndSetMobileNumbers(user, requestInfo);
        /* encrypt here */
        user = encryptionDecryptionUtil.encryptObject(user, "User", User.class);

        User existingUser = getUserByUuid(user.getUuid());
        validateProfileUpdateIsDoneByTheSameLoggedInUser(user);
        user.nullifySensitiveFields();
        validatePassword(user.getPassword());
        userRepository.update(user, existingUser,requestInfo.getUserInfo().getId(), requestInfo.getUserInfo().getUuid() );
        User updatedUser = getUserByUuid(user.getUuid());
        
        /* decrypt here */
        existingUser = encryptionDecryptionUtil.decryptObject(existingUser, "UserSelf", User.class, requestInfo);
        updatedUser = encryptionDecryptionUtil.decryptObject(updatedUser, "UserSelf", User.class, requestInfo);

        setFileStoreUrlsByFileStoreIds(Collections.singletonList(updatedUser));
        String oldEmail = existingUser.getEmailId();
        String newEmail = updatedUser.getEmailId();
        if((oldEmail != null && !oldEmail.isEmpty()) && newEmail != null && !(newEmail.equalsIgnoreCase(oldEmail))) {
            // Sending sms and email to old email to notify that email has been changed
            try {
                notificationUtil.sendEmail(requestInfo, existingUser, updatedUser);
            } catch (Exception ignore){
                log.error("Not able to send email");
            }
        }
        return updatedUser;
    }

    /**
     * This api will update the password for logged-in user
     *
     * @param updatePasswordRequest
     */
    public void updatePasswordForLoggedInUser(LoggedInUserUpdatePasswordRequest updatePasswordRequest) {
        updatePasswordRequest.validate();
        final User user = getUniqueUser(updatePasswordRequest.getUserName(), updatePasswordRequest.getTenantId(),
                updatePasswordRequest.getType());

        if (user.getType().toString().equals(UserType.CITIZEN.toString()) && isCitizenLoginOtpBased)
            throw new InvalidUpdatePasswordRequestException();
        if (user.getType().toString().equals(UserType.EMPLOYEE.toString()) && isEmployeeLoginOtpBased)
            throw new InvalidUpdatePasswordRequestException();

        validateExistingPassword(user, updatePasswordRequest.getExistingPassword());
        validatePassword(updatePasswordRequest.getNewPassword());
        user.updatePassword(encryptPwd(updatePasswordRequest.getNewPassword()));
        userRepository.update(user, user, user.getId() , user.getUuid());
    }

    /**
     * This Api will update the password for non logged-in user
     *
     * @param request
     */
    public void updatePasswordForNonLoggedInUser(NonLoggedInUserUpdatePasswordRequest request, RequestInfo requestInfo) {
        request.validate();
        // validateOtp(request.getOtpValidationRequest());
        User user = getUniqueUser(request.getUserName(), request.getTenantId(), request.getType());
        if (user.getType().toString().equals(UserType.CITIZEN.toString()) && isCitizenLoginOtpBased) {
            log.info("CITIZEN forgot password flow is disabled");
            throw new InvalidUpdatePasswordRequestException();
        }
        if (user.getType().toString().equals(UserType.EMPLOYEE.toString()) && isEmployeeLoginOtpBased) {
            log.info("EMPLOYEE forgot password flow is disabled");
            throw new InvalidUpdatePasswordRequestException();
        }
        /* decrypt here */
        /* the reason for decryption here is the otp service requires decrypted username */
        user = encryptionDecryptionUtil.decryptObject(user, "User", User.class, requestInfo);
        user.setOtpReference(request.getOtpReference());
        validateOtp(user);
        validatePassword(request.getNewPassword());
        user.updatePassword(encryptPwd(request.getNewPassword()));
        /* encrypt here */
        /* encrypted value is stored in DB*/
        user = encryptionDecryptionUtil.encryptObject(user, "User", User.class);
        userRepository.update(user, user,user.getId() , user.getUuid());
    }


    /**
     * Deactivate failed login attempts for provided user
     *
     * @param user whose failed login attempts are to be reset
     */
    public void resetFailedLoginAttempts(User user) {
        if (user.getUuid() != null)
            userRepository.resetFailedLoginAttemptsForUser(user.getUuid());
    }

    /**
     * Checks if user is eligible for unlock
     * returns true,
     * - If configured cool down period has passed since last lock
     * else false
     *
     * @param user to be checked for eligibility for unlock
     * @return if unlock able
     */
    public boolean isAccountUnlockAble(User user) {
        if (user.getAccountLocked()) {
            boolean unlockAble =
                    System.currentTimeMillis() - user.getAccountLockedDate() > TimeUnit.MINUTES.toMillis(accountUnlockCoolDownPeriod);

            log.info("Account eligible for unlock - " + unlockAble);
            log.info("Current time {}, last lock time {} , cool down period {} ", System.currentTimeMillis(),
                    user.getAccountLockedDate(), TimeUnit.MINUTES.toMillis(accountUnlockCoolDownPeriod));
            return unlockAble;
        } else
            return true;
    }

    /**
     * Perform actions where a user login fails
     * - Fetch existing failed login attempts within configured time
     * period{@link UserService#maxInvalidLoginAttemptsPeriod}
     * - If failed login attempts exceeds configured {@link UserService#maxInvalidLoginAttempts}
     * - then lock account
     * - Add failed login attempt entry to repository
     *
     * @param user      user whose failed login attempt to be handled
     * @param ipAddress IP address of remote
     */
    public void handleFailedLogin(User user, String ipAddress, RequestInfo requestInfo) {
        if (!Objects.isNull(user.getUuid())) {
            List<FailedLoginAttempt> failedLoginAttempts =
                    userRepository.fetchFailedAttemptsByUserAndTime(user.getUuid(),
                            System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(maxInvalidLoginAttemptsPeriod));

            if (failedLoginAttempts.size() + 1 >= maxInvalidLoginAttempts) {
                User userToBeUpdated = user.toBuilder()
                        .accountLocked(true)
                        .password(null)
                        .accountLockedDate(System.currentTimeMillis())
                        .build();

                user = updateWithoutOtpValidation(userToBeUpdated, requestInfo);
                removeTokensByUser(user);
                log.info("Locked account with uuid {} for {} minutes as exceeded max allowed attempts of {} within {} " +
                                "minutes",
                        user.getUuid(), accountUnlockCoolDownPeriod, maxInvalidLoginAttempts, maxInvalidLoginAttemptsPeriod);
                throw new OAuth2Exception("Account locked");
            }

            userRepository.insertFailedLoginAttempt(new FailedLoginAttempt(user.getUuid(), ipAddress,
                    System.currentTimeMillis(), true));
        }
    }


    /**
     * This api will validate existing password and current password matching or
     * not
     *
     * @param user
     * @param existingRawPassword
     */
    private void validateExistingPassword(User user, String existingRawPassword) {
        if (!passwordEncoder.matches(existingRawPassword, user.getPassword())) {
            throw new PasswordMismatchException("Invalid username or password");
        }
    }

//    /**
//     * this api will check user is exist or not, If not exist it will throw
//     * exception.
//     *
//     * @param user
//     */
//    private void validateUserPresent(User user) {
//        if (user == null) {
//            throw new UserNotFoundException(null);
//        }
//    }

    /**
     * this api will validate, updating the profile for same logged-in user or
     * not
     *
     * @param user
     */
    private void validateProfileUpdateIsDoneByTheSameLoggedInUser(User user) {
        if (user.isLoggedInUserDifferentFromUpdatedUser()) {
            throw new UserProfileUpdateDeniedException();
        }
    }


    String encryptPwd(String pwd) {
        if (!isNull(pwd))
            return passwordEncoder.encode(pwd);
        else
            return null;
    }

    /**
     * This api will persist the user
     *
     * @param user
     * @return
     */
    private User persistNewUser(User user) {

        return userRepository.create(user);
    }

    /**
     * This api will fetch the fileStoreUrl By fileStoreId
     *
     * @param userList
     * @throws Exception
     */
    private void setFileStoreUrlsByFileStoreIds(List<User> userList) {
        List<String> fileStoreIds = userList.parallelStream().filter(p -> p.getPhoto() != null).map(User::getPhoto)
                .collect(Collectors.toList());
        if (!isEmpty(fileStoreIds)) {
            Map<String, String> fileStoreUrlList = null;
            try {
                fileStoreUrlList = fileRepository.getUrlByFileStoreId(userList.get(0).getTenantId(), fileStoreIds);
            } catch (Exception e) {
                // TODO Auto-generated catch block

                log.error("Error while fetching fileStore url list: " + e.getMessage());
            }

            if (fileStoreUrlList != null && !fileStoreUrlList.isEmpty()) {
                for (User user : userList) {
                    user.setPhoto(fileStoreUrlList.get(user.getPhoto()));
                }
            }
        }
    }


    public void validatePassword(String password) {
        Map<String, String> errorMap = new HashMap<>();
        if (!StringUtils.isEmpty(password)) {
            if (password.length() < pwdMinLength || password.length() > pwdMaxLength)
                errorMap.put("INVALID_PWD_LENGTH", "Password must be of minimum: " + pwdMinLength + " and maximum: " + pwdMaxLength + " characters.");
            Pattern p = Pattern.compile(pwdRegex);
            Matcher m = p.matcher(password);
            if (!m.find()) {
                errorMap.put("INVALID_PWD_PATTERN", "Password MUST HAVE: Atleast one digit, one upper case, one lower case, one special character (@#$%) and MUST NOT contain any spaces");
            }
        }
        if (!CollectionUtils.isEmpty(errorMap.keySet())) {
            throw new CustomException(errorMap);
        }
    }

    /**
     * Get default country code
     *
     * @return default country code
     */
    public String getDefaultCountryCode() {
        return defaultCountryCode;
    }

    private enum UserField { USERNAME, MOBILE_NUMBER }

    /**
     * Bulk-encrypt a list of plaintext values (usernames or mobile numbers)
     * by wrapping them into transient User objects and passing the list
     * through {@link EncryptionDecryptionUtil#encryptObject} — which detects
     * the Collection and issues ONE HTTP call to enc-service for the whole
     * list. Since the "User" SecurityPolicy uses deterministic encryption
     * for both fields, the resulting ciphertexts match what's stored in
     * eg_user and can be used directly in a WHERE ... IN (...) clause.
     */
    @SuppressWarnings("unchecked")
    private List<String> encryptStringListAsUserField(List<String> values, UserField field) {
        if (values == null || values.isEmpty()) return values;

        List<User> wrappers = values.stream()
                .map(v -> {
                    User u = User.builder().build();
                    if (field == UserField.USERNAME) u.setUsername(v);
                    else u.setMobileNumber(v);
                    return u;
                })
                .collect(Collectors.toList());

        List<User> encrypted = (List<User>) encryptionDecryptionUtil
                .encryptObject(wrappers, "User", User.class);

        return encrypted.stream()
                .map(u -> field == UserField.USERNAME ? u.getUsername() : u.getMobileNumber())
                .collect(Collectors.toList());
    }

    public User getUniqueUser(String issuer, String subject, String tenantId, UserType userType) {
        UserSearchCriteria criteria = UserSearchCriteria.builder()
                .idpIssuer(issuer)
                .idpSubject(subject)
                .tenantId(userUtils.getStateLevelTenantForCitizen(tenantId, userType))
                .type(userType)
                .build();

        if (isEmpty(subject) || isEmpty(tenantId) || isNull(userType)) {
            log.error("Invalid lookup, mandatory fields are absent");
            throw new UserNotFoundException(criteria);
        }

        criteria = encryptionDecryptionUtil.encryptObject(criteria, "User", UserSearchCriteria.class);
        List<User> users = userRepository.findAll(criteria);
        if (users.isEmpty())
            throw new UserNotFoundException(criteria);
        if (users.size() > 1)
            throw new DuplicateUserNameException(criteria);
        return users.get(0);
    }

}
