package com.example.gateway.filters.pre;

import com.example.gateway.config.ApplicationProperties;
import com.example.gateway.filters.pre.helpers.AuthPreCheckFilterHelper;
import com.example.gateway.utils.CommonUtils;
import com.example.gateway.utils.UserUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.example.gateway.constants.GatewayConstants.AUTH_BOOLEAN_FLAG_NAME;
import static com.example.gateway.constants.GatewayConstants.CORRELATION_ID_KEY;
import static com.example.gateway.constants.GatewayConstants.RBAC_BOOLEAN_FLAG_NAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

/**
 * Mixed-mode URLs: the role check (RBAC flag) is skipped only when the call has no auth token.
 * A call with a token gets the role check, same as master.
 */
class RbacPreCheckFilterMixedModeTest {

    private static final String OPEN_URL = "/open/v1/_search";
    private static final String MIXED_URL = "/mixed/v1/_search";
    private static final String PROTECTED_URL = "/protected/v1/_search";

    private final GatewayFilterChain chain = ex -> Mono.empty();

    private ApplicationProperties props() {
        ApplicationProperties p = new ApplicationProperties();
        p.setOpenEndpointsWhitelistValues(List.of(OPEN_URL));
        p.setMixModeEndpointListValues(List.of(MIXED_URL));
        return p;
    }

    private RbacPreCheckFilter rbacPreCheck() {
        return new RbacPreCheckFilter(null, Collections.emptyList(), props());
    }

    private MockServerWebExchange exchange(String path, Boolean authFlag) {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post(path).build());
        if (authFlag != null) {
            exchange.getAttributes().put(AUTH_BOOLEAN_FLAG_NAME, authFlag);
        }
        return exchange;
    }

    private void run(MockServerWebExchange exchange) {
        rbacPreCheck().filter(exchange, chain).block();
    }

    @Test
    void openUrl_skipsRoleCheck() {
        MockServerWebExchange exchange = exchange(OPEN_URL, Boolean.FALSE);
        run(exchange);
        assertEquals(Boolean.FALSE, exchange.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }

    @Test
    void mixedModeUrl_withoutToken_skipsRoleCheck() {
        MockServerWebExchange exchange = exchange(MIXED_URL, Boolean.FALSE);
        run(exchange);
        assertEquals(Boolean.FALSE, exchange.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }

    @Test
    void mixedModeUrl_withToken_getsRoleCheck() {
        MockServerWebExchange exchange = exchange(MIXED_URL, Boolean.TRUE);
        run(exchange);
        assertEquals(Boolean.TRUE, exchange.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }

    @Test
    void protectedUrl_getsRoleCheck() {
        MockServerWebExchange exchange = exchange(PROTECTED_URL, Boolean.TRUE);
        run(exchange);
        assertEquals(Boolean.TRUE, exchange.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }

    @Test
    void mixedModeUrl_authFlagNotSet_getsRoleCheck() {
        MockServerWebExchange exchange = exchange(MIXED_URL, null);
        run(exchange);
        assertEquals(Boolean.TRUE, exchange.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }

    // The tests below run the real AuthPreCheck code first, so the auth flag is the one it really sets.

    @Test
    void mixedModeGet_authTokenHeaderDecidesRoleCheck() {
        AuthPreCheckFilter authPreCheck = new AuthPreCheckFilter(null, null, props(), mock(UserUtils.class), mock(CommonUtils.class), null);

        MockServerWebExchange withToken = MockServerWebExchange.from(MockServerHttpRequest.get(MIXED_URL).header("auth-token", "tok").build());
        authPreCheck.handleAuthPreCheck(withToken, chain).block();
        run(withToken);
        assertEquals(Boolean.TRUE, withToken.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));

        MockServerWebExchange withoutToken = MockServerWebExchange.from(MockServerHttpRequest.get(MIXED_URL).build());
        withoutToken.getAttributes().put(CORRELATION_ID_KEY, "cid");
        authPreCheck.handleAuthPreCheck(withoutToken, chain).block();
        run(withoutToken);
        assertEquals(Boolean.FALSE, withoutToken.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }

    @Test
    void mixedModeJson_requestInfoTokenDecidesRoleCheck() {
        AuthPreCheckFilterHelper helper = new AuthPreCheckFilterHelper(new ObjectMapper(), null, mock(UserUtils.class), props(), mock(CommonUtils.class));

        MockServerWebExchange withToken = exchange(MIXED_URL, null);
        Map<String, Object> bodyWithToken = new HashMap<>();
        bodyWithToken.put("RequestInfo", new HashMap<>(Map.of("authToken", "tok")));
        Mono.from(helper.apply(withToken, bodyWithToken)).block();
        run(withToken);
        assertEquals(Boolean.TRUE, withToken.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));

        MockServerWebExchange withoutToken = exchange(MIXED_URL, null);
        Mono.from(helper.apply(withoutToken, new HashMap<>())).block();
        run(withoutToken);
        assertEquals(Boolean.FALSE, withoutToken.getAttributes().get(RBAC_BOOLEAN_FLAG_NAME));
    }
}
