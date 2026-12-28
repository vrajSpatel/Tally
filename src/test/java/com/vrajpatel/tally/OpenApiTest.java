package com.vrajpatel.tally;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenApiTest extends IntegrationTest {

    @Test
    void docsListEveryEndpoint() {
        List<String> paths = new ArrayList<>();
        get("/v3/api-docs").getBody().get("paths").fieldNames().forEachRemaining(paths::add);

        assertThat(paths)
                .containsExactlyInAnyOrder(
                        "/accounts",
                        "/accounts/{id}",
                        "/accounts/{id}/balance",
                        "/accounts/{id}/entries",
                        "/transfers",
                        "/transfers/{id}/reverse",
                        "/holds",
                        "/holds/{id}/capture",
                        "/holds/{id}/void",
                        "/reconciliation",
                        "/reconciliation/latest");
    }
}
