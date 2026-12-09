package com.example.gateway.utils;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Only real form uploads may take the header path (where the body's RequestInfo.userInfo is not replaced).
 * A JSON body whose content type merely contains a form type must take the JSON path.
 */
class CommonUtilsFormContentTypeTest {

    private final CommonUtils commonUtils = new CommonUtils(new ObjectMapper(), null, null);

    @Test
    void realFormContentTypesTakeTheHeaderPath() {
        assertTrue(commonUtils.isFormContentType(null));
        assertTrue(commonUtils.isFormContentType("multipart/form-data"));
        assertTrue(commonUtils.isFormContentType("multipart/form-data; boundary=----abc123"));
        assertTrue(commonUtils.isFormContentType("application/x-www-form-urlencoded"));
        assertTrue(commonUtils.isFormContentType("application/x-www-form-urlencoded; charset=UTF-8"));
        assertTrue(commonUtils.isFormContentType("Application/X-WWW-Form-URLEncoded"));
    }

    @Test
    void jsonDisguisedAsFormTakesTheJsonPath() {
        assertFalse(commonUtils.isFormContentType("application/x-www-form-urlencoded+json"));
        assertFalse(commonUtils.isFormContentType("application/json; x=\"multipart/form-data\""));
        assertFalse(commonUtils.isFormContentType("application/json;multipart/form-data"));
        assertFalse(commonUtils.isFormContentType("application/json"));
    }

    @Test
    void malformedContentTypeTakesTheJsonPath() {
        assertFalse(commonUtils.isFormContentType("not a media type"));
    }
}
