package com.buildledger.web;

import com.buildledger.changeorder.ChangeOrder;
import com.buildledger.changeorder.ChangeOrderService;
import com.buildledger.changeorder.HistoryEntry;
import com.buildledger.web.Requests.ChangeOrderDetails;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

@Path("change-orders/{id}")
@Produces(MediaType.APPLICATION_JSON)
public class ChangeOrderResource {

    private final ChangeOrderService changeOrders;

    @Inject
    public ChangeOrderResource(ChangeOrderService changeOrders) {
        this.changeOrders = changeOrders;
    }

    @GET
    public ChangeOrder get(@PathParam("id") long id) {
        return changeOrders.get(id);
    }

    @GET
    @Path("history")
    public List<HistoryEntry> history(@PathParam("id") long id) {
        return changeOrders.history(id);
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public ChangeOrder edit(@PathParam("id") long id, @HeaderParam("X-Demo-User") String user,
            ChangeOrderDetails body) {
        Requests.requireUser(user);
        Requests.requireBody(body);
        return changeOrders.editDraft(id, user, body.description(), body.amount());
    }

    @POST
    @Path("submit")
    public ChangeOrder submit(@PathParam("id") long id, @HeaderParam("X-Demo-User") String user) {
        return changeOrders.submit(id, Requests.requireUser(user));
    }

    @POST
    @Path("approve")
    public ChangeOrder approve(@PathParam("id") long id, @HeaderParam("X-Demo-User") String user) {
        return changeOrders.approve(id, Requests.requireUser(user));
    }

    @POST
    @Path("reject")
    public ChangeOrder reject(@PathParam("id") long id, @HeaderParam("X-Demo-User") String user) {
        return changeOrders.reject(id, Requests.requireUser(user));
    }
}
