package com.buildledger.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Fails if an endpoint is added, removed or renamed without updating the documentation. */
class DocumentationTest {

    // In the file, addresses are indented by two spaces and methods by four.
    private static final Pattern ADDRESS = Pattern.compile("^ {2}(/\\S*):$");
    private static final Pattern METHOD = Pattern.compile("^ {4}(get|post|put|patch|delete):$");

    @Test
    void documentationListsExactlyTheEndpointsInTheCode() throws Exception {
        assertEquals(endpointsInCode(), documentedEndpoints());
    }

    private static TreeSet<String> documentedEndpoints() throws Exception {
        var endpoints = new TreeSet<String>();
        String address = "";
        for (String line : Files.readAllLines(java.nio.file.Path.of("docs/openapi.yaml"))) {
            var addressLine = ADDRESS.matcher(line);
            var methodLine = METHOD.matcher(line);
            if (addressLine.matches()) {
                address = addressLine.group(1);
            } else if (methodLine.matches()) {
                endpoints.add(methodLine.group(1).toUpperCase(Locale.ROOT) + " " + address);
            }
        }
        return endpoints;
    }

    /** Reads the @Path, @GET, @POST and similar labels from the resource classes. */
    private static TreeSet<String> endpointsInCode() {
        var endpoints = new TreeSet<String>();
        for (Class<?> resource : List.of(ProjectResource.class, ChangeOrderResource.class)) {
            String base = "/" + resource.getAnnotation(Path.class).value();
            for (var method : resource.getDeclaredMethods()) {
                var path = method.getAnnotation(Path.class);
                String address = path == null ? base : base + "/" + path.value();
                Arrays.stream(method.getAnnotations())
                        .map(label -> label.annotationType().getAnnotation(HttpMethod.class))
                        .filter(httpMethod -> httpMethod != null)
                        .forEach(httpMethod -> endpoints.add(httpMethod.value() + " " + address));
            }
        }
        return endpoints;
    }
}
