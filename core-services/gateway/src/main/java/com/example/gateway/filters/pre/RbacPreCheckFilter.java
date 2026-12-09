package com.example.gateway.filters.pre;

import com.example.gateway.config.ApplicationProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.factory.rewrite.ModifyRequestBodyGatewayFilterFactory;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

import static com.example.gateway.constants.GatewayConstants.*;

@Slf4j
@Component
public class RbacPreCheckFilter implements GlobalFilter, Ordered {

    private ModifyRequestBodyGatewayFilterFactory modifyRequestBodyFilter;

    private final List<String> anonymousEndpointsWhitelist;

    private final ApplicationProperties applicationProperties;

    public RbacPreCheckFilter(ModifyRequestBodyGatewayFilterFactory modifyRequestBodyFilter, List<String> anonymousEndpointsWhitelist, ApplicationProperties applicationProperties) {
        this.modifyRequestBodyFilter = modifyRequestBodyFilter;
        this.anonymousEndpointsWhitelist = anonymousEndpointsWhitelist;
        this.applicationProperties = applicationProperties;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {

        String endPointPath = exchange.getRequest().getPath().value();

        // AuthPreCheckFilter sets the auth flag FALSE for a mixed-mode call without a token; with a token it is TRUE and the role check runs
        boolean isMixedModeWithoutToken = applicationProperties.getMixedModeEndpointsWhitelist().contains(endPointPath)
                && Boolean.FALSE.equals(exchange.getAttribute(AUTH_BOOLEAN_FLAG_NAME));

        if (applicationProperties.getOpenEndpointsWhitelist().contains(endPointPath) || isMixedModeWithoutToken) {
            exchange.getAttributes().put(RBAC_BOOLEAN_FLAG_NAME, false);
            log.info(SKIP_RBAC, endPointPath);
        } else {
            exchange.getAttributes().put(RBAC_BOOLEAN_FLAG_NAME, true);
        }
        return chain.filter(exchange);

    }

    @Override
    public int getOrder() {
        return 3;
    }
}
