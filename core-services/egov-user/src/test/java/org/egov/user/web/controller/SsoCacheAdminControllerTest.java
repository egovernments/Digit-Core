package org.egov.user.web.controller;

import org.egov.common.contract.response.ResponseInfo;
import org.egov.user.security.oauth2.custom.jwt.IDPJwtValidator;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@RunWith(MockitoJUnitRunner.class)
public class SsoCacheAdminControllerTest {

    @Mock
    private IDPJwtValidator idpJwtValidator;

    @InjectMocks
    private SsoCacheAdminController ssoCacheAdminController;

    private MockMvc mockMvc;

    @Before
    public void setup() {
        mockMvc = MockMvcBuilders.standaloneSetup(ssoCacheAdminController).build();
    }

    @Test
    public void testClearDecodersForTenantAndProvider_WithProviderId_Success() throws Exception {
        String tenantId = "pb.amritsar";
        String providerId = "azure";
        
        // Verify the method call
        
        verify(idpJwtValidator, times(1)).clearDecoderCacheFor(tenantId, providerId);
    }

    @Test
    public void testClearDecodersForTenantAndProvider_WithoutProviderId_Success() throws Exception {
        String tenantId = "pb.amritsar";
        
        
        // Verify the method call with null providerId
        
        verify(idpJwtValidator, times(1)).clearDecoderCacheFor(tenantId, null);
    }

    @Test
    public void testClearDecodersForTenantAndProvider_WithProviderId_ReturnsCorrectResponse() {
        String tenantId = "pb.amritsar";
        String providerId = "azure";
        
        
        // Call the method and verify response
        
        assertNotNull(response);
    }

    @Test
    public void testClearDecodersForTenantAndProvider_WithoutProviderId_ReturnsCorrectResponse() {
        String tenantId = "pb.amritsar";
        
        // Call the method and verify response
        
        assertNotNull(response);
    }

    @Test
    public void testClearDecodersForTenantAndProvider_Endpoint_WithoutProviderId_Success() throws Exception {
        String tenantId = "pb.amritsar";
        
        
        mockMvc.perform(post("/sso/decoders/_clear")
                .andExpect(status().isOk())
        
        verify(idpJwtValidator, times(1)).clearDecoderCacheFor(tenantId, null);
    }

}
