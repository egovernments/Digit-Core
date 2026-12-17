package com.example.gateway.utils;

import com.example.gateway.config.ApplicationProperties;
import org.egov.common.contract.user.UserDetailResponse;
import org.egov.common.contract.request.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The system user used for calls without login is looked up once per tenant, not on every call. */
class UserUtilsSystemUserCacheTest {

    private RestTemplate restTemplate;
    private UserUtils userUtils;

    @BeforeEach
    void setUp() {
        restTemplate = mock(RestTemplate.class);
        ApplicationProperties props = mock(ApplicationProperties.class);
        when(props.getUserSearchURI()).thenReturn("http://egov-user/user/_search");
        userUtils = new UserUtils(restTemplate, props, null);
    }

    private static UserDetailResponse responseWith(User user) {
        return new UserDetailResponse(null, user == null ? Collections.emptyList() : Collections.singletonList(user));
    }

    @Test
    void sameTenantWithDifferentCorrelationIdsSearchesOnce() {
        User system = User.builder().uuid("sys-1").build();
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class))).thenReturn(responseWith(system));

        assertSame(system, userUtils.fetchSystemUser("pb", "corr-1"));
        assertSame(system, userUtils.fetchSystemUser("pb", "corr-2"));

        verify(restTemplate, times(1)).postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class));
    }

    @Test
    void otherTenantIsSearchedSeparately() {
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class)))
                .thenReturn(responseWith(User.builder().uuid("sys-pb").build()), responseWith(User.builder().uuid("sys-mz").build()));

        userUtils.fetchSystemUser("pb", "corr-1");
        userUtils.fetchSystemUser("mz", "corr-2");
        userUtils.fetchSystemUser("mz", "corr-3");

        verify(restTemplate, times(2)).postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class));
    }

    @Test
    void failedLookupIsNotKept() {
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class))).thenReturn(responseWith(null));

        assertNull(userUtils.fetchSystemUser("pb", "corr-1"));
        assertNull(userUtils.fetchSystemUser("pb", "corr-2"));

        verify(restTemplate, times(2)).postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class));
    }

    @Test
    void userIsFetchedAgainAfterTheCacheTime() {
        ReflectionTestUtils.setField(userUtils, "systemUserCacheTtlSeconds", 0L);
        when(restTemplate.postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class))).thenReturn(responseWith(User.builder().uuid("sys-1").build()));

        userUtils.fetchSystemUser("pb", "corr-1");
        userUtils.fetchSystemUser("pb", "corr-2");

        verify(restTemplate, times(2)).postForObject(anyString(), any(HttpEntity.class), eq(UserDetailResponse.class));
    }
}
