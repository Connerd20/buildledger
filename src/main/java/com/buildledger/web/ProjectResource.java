package com.buildledger.web;

import com.buildledger.changeorder.ChangeOrder;
import com.buildledger.changeorder.ChangeOrderService;
import com.buildledger.project.Project;
import com.buildledger.project.ProjectService;
import com.buildledger.web.Requests.ChangeOrderDetails;
import com.buildledger.web.Requests.NewProject;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.net.URI;
import java.util.List;

@Path("projects")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ProjectResource {

    private final ProjectService projects;
    private final ChangeOrderService changeOrders;

    @Inject
    public ProjectResource(ProjectService projects, ChangeOrderService changeOrders) {
        this.projects = projects;
        this.changeOrders = changeOrders;
    }

    @GET
    public List<Project> list() {
        return projects.list();
    }

    @GET
    @Path("{id}")
    public Project get(@PathParam("id") long id) {
        return projects.get(id);
    }

    @POST
    public Response create(NewProject body, @Context UriInfo uri) {
        Requests.requireBody(body);
        Project project = projects.create(body.name(), body.originalBudget());
        URI address = uri.getBaseUriBuilder().path("projects/" + project.id()).build();
        return Response.created(address).entity(project).build();
    }

    @GET
    @Path("{id}/change-orders")
    public List<ChangeOrder> listChangeOrders(@PathParam("id") long id) {
        return changeOrders.listForProject(id);
    }

    @POST
    @Path("{id}/change-orders")
    public Response createChangeOrder(@PathParam("id") long id,
            @HeaderParam("X-Demo-User") String user, ChangeOrderDetails body,
            @Context UriInfo uri) {
        Requests.requireUser(user);
        Requests.requireBody(body);
        ChangeOrder order = changeOrders.create(id, user, body.description(), body.amount());
        URI address = uri.getBaseUriBuilder().path("change-orders/" + order.id()).build();
        return Response.created(address).entity(order).build();
    }
}
