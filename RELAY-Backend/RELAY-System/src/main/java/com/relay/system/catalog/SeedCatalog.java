package com.relay.system.catalog;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.List;

@Component
public class SeedCatalog {
    public record SeedResource(String key, String parentKey, String realm, String type, String title,
                               String routeKey, String permissionCode, String icon, int sortOrder) {}
    public record RouteOption(String key, String title, String realm) {}
    private final List<SeedResource> resources;
    public SeedCatalog(ObjectMapper mapper) throws IOException {
        try (var stream = new ClassPathResource("resources.json").getInputStream()) {
            resources = mapper.readValue(stream, new TypeReference<List<SeedResource>>() {});
        }
    }
    public List<SeedResource> resources() { return resources; }
    public List<RouteOption> routes() {
        return resources.stream().filter(r -> "PAGE".equals(r.type())).map(r -> new RouteOption(r.routeKey(),r.title(),r.realm())).toList();
    }
}
