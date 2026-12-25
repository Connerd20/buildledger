package com.buildledger;

import com.buildledger.changeorder.ChangeOrderRepository;
import com.buildledger.changeorder.ChangeOrderService;
import com.buildledger.common.Database;
import com.buildledger.project.ProjectRepository;
import com.buildledger.project.ProjectService;
import com.buildledger.web.ChangeOrderResource;
import com.buildledger.web.ErrorMapper;
import com.buildledger.web.JsonConfig;
import com.buildledger.web.ProjectResource;
import com.sun.net.httpserver.HttpServer;
import java.net.URI;
import org.glassfish.jersey.inject.hk2.AbstractBinder;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.jdkhttp.JdkHttpServerFactory;
import org.glassfish.jersey.server.ResourceConfig;
import org.glassfish.jersey.server.ServerProperties;

/** Starts the API. */
public final class App {

    private App() {
    }

    public static void main(String[] args) {
        var database = new Database(
                requiredSetting("BUILDLEDGER_DB_URL"), requiredSetting("BUILDLEDGER_DB_PASSWORD"));
        // Only this computer can connect, unless told otherwise.
        String host = System.getenv().getOrDefault("BUILDLEDGER_HOST", "localhost");

        HttpServer server = start(database, URI.create("http://" + host + ":8080/"));
        System.out.println("BuildLedger is ready on port " + server.getAddress().getPort());
    }

    /** Connects the pieces: resources call services, which call repositories. */
    public static HttpServer start(Database database, URI address) {
        var projects = new ProjectRepository();
        var projectService = new ProjectService(database, projects);
        var changeOrderService =
                new ChangeOrderService(database, projects, new ChangeOrderRepository());

        var config = new ResourceConfig()
                .register(ProjectResource.class)
                .register(ChangeOrderResource.class)
                // Gives the resources the services their constructors ask for
                .register(new AbstractBinder() {
                    @Override
                    protected void configure() {
                        bind(projectService).to(ProjectService.class);
                        bind(changeOrderService).to(ChangeOrderService.class);
                    }
                })
                .register(new ErrorMapper())
                .register(new JsonConfig())
                // Jackson's own error pages reveal internal class names.
                .register(JacksonFeature.withoutExceptionMappers())
                // An old description format we don't use
                .property(ServerProperties.WADL_FEATURE_DISABLE, true);
        return JdkHttpServerFactory.createHttpServer(address, config);
    }

    private static String requiredSetting(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " is not set");
        }
        return value;
    }
}
