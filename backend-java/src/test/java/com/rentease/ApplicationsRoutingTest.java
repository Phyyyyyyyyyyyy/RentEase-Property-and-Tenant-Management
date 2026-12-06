package com.rentease;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.rentease.leasing.controller.ApplicationsController;
import com.rentease.support.ApiTest;

class ApplicationsRoutingTest extends ApiTest {
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @Test
    void existingApplicationRoutesBelongToApplicationsController() {
        Set<String> paths = Set.of("/api/browse/{id}/apply/", "/api/applications/", "/api/applications/{id}/",
            "/api/applications/{id}/withdraw/", "/api/owner/applications/", "/api/owner/applications/{id}/{decision}/");
        var routes = mappings.getHandlerMethods().entrySet().stream()
            .filter(route -> route.getKey().getPatternValues().stream().anyMatch(paths::contains))
            .toList();
        assertThat(routes).hasSize(7).allSatisfy(route ->
            assertThat(route.getValue().getBeanType()).isEqualTo(ApplicationsController.class));
        assertThat(routes.stream().flatMap(route -> route.getKey().getPatternValues().stream()).distinct().toList())
            .containsExactlyInAnyOrderElementsOf(paths);
    }
}
