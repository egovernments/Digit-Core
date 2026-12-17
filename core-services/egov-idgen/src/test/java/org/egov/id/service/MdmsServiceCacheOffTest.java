package org.egov.id.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minidev.json.JSONArray;
import org.egov.id.config.CacheConfig;
import org.egov.id.model.IdRequest;
import org.egov.id.model.RequestInfo;
import org.egov.mdms.model.MasterDetail;
import org.egov.mdms.model.MdmsResponse;
import org.egov.mdms.service.MdmsClientService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * With the default settings (idgen.mdms.cache.ttl.minutes not set, so 0) the MDMS
 * cache is off: every ID-format lookup must reach MDMS, as before the cache existed.
 */
@ContextConfiguration(classes = {CacheConfig.class, MdmsService.class, MdmsServiceCacheOffTest.CachingConfig.class})
@ExtendWith(SpringExtension.class)
class MdmsServiceCacheOffTest {

    @EnableCaching
    static class CachingConfig {
        @Bean
        static PropertySourcesPlaceholderConfigurer propertyConfigurer() {
            return new PropertySourcesPlaceholderConfigurer();
        }
    }

    private static final String FORMAT = "PB-[SEQ_TEST]";

    @MockBean
    private MdmsClientService mdmsClientService;

    @Autowired
    private MdmsService mdmsService;

    private MdmsResponse formatResponse() {
        Map<String, Object> formatObj = new HashMap<>();
        formatObj.put("format", FORMAT);
        JSONArray formatArray = new JSONArray();
        formatArray.add(formatObj);
        Map<String, JSONArray> commonMasters = new HashMap<>();
        commonMasters.put("IdFormat", formatArray);
        Map<String, Map<String, JSONArray>> mdmsRes = new HashMap<>();
        mdmsRes.put("common-masters", commonMasters);
        MdmsResponse response = new MdmsResponse();
        response.setMdmsRes(mdmsRes);
        return response;
    }

    @Test
    @SuppressWarnings("unchecked")
    void getIdFormat_cacheOffByDefault_everyLookupHitsMdms() throws Exception {
        when(mdmsClientService.getMaster((org.egov.common.contract.request.RequestInfo) any(), any(String.class),
                (Map<String, List<MasterDetail>>) any())).thenReturn(formatResponse());
        RequestInfo requestInfo = new RequestInfo();
        IdRequest idRequest = new IdRequest("boundary.city", "pb.amritsar", null, null);

        for (int i = 0; i < 10; i++) {
            assertEquals(FORMAT, mdmsService.getIdFormat(requestInfo, idRequest));
        }

        verify(mdmsClientService, times(10)).getMaster((org.egov.common.contract.request.RequestInfo) any(),
                any(String.class), (Map<String, List<MasterDetail>>) any());
    }
}
