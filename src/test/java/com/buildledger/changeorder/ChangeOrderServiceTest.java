package com.buildledger.changeorder;

import static com.buildledger.TestSupport.assertRefused;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.buildledger.TestSupport;
import com.buildledger.common.Database;
import com.buildledger.common.RequestException.Reason;
import com.buildledger.project.ProjectRepository;
import com.buildledger.project.ProjectService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Checks that the Java code saves, loads and reports errors correctly.
 * ApprovalPackageTest checks the approval rules themselves in detail.
 */
class ChangeOrderServiceTest {

    private final Database database = TestSupport.database();
    private final ProjectService projects = new ProjectService(database, new ProjectRepository());
    private final ChangeOrderService service = new ChangeOrderService(
            database, new ProjectRepository(), new ChangeOrderRepository());

    private long project;

    @BeforeEach
    void createProject() {
        project = projects.create("Change order test", new BigDecimal("100000")).id();
    }

    @Test
    void createdOrderIsADraftAndCanBeLoaded() {
        ChangeOrder order = service.create(project, "maria", " New door ", new BigDecimal("-750.5"));

        assertEquals(project, order.projectId());
        assertEquals("maria", order.requestedBy());
        assertEquals("New door", order.description());
        assertEquals(new BigDecimal("-750.50"), order.amount());
        assertEquals(Status.DRAFT, order.status());
        assertNotNull(order.createdAt());
        assertEquals(order, service.get(order.id()));
        assertEquals(List.of(order), service.listForProject(project));
    }

    @Test
    void approvalIsSavedAndUpdatesTheBudget() {
        long id = draft("5000");

        assertEquals(Status.SUBMITTED, service.submit(id, "maria").status());
        assertEquals(Status.APPROVED, service.approve(id, "sam").status());

        assertEquals(Status.APPROVED, service.get(id).status());
        assertEquals(new BigDecimal("105000.00"), projects.get(project).currentBudget());
        var history = service.history(id);
        assertEquals(2, history.size());
        assertEquals(Status.SUBMITTED, history.get(1).fromStatus());
        assertEquals(Status.APPROVED, history.get(1).toStatus());
        assertEquals("sam", history.get(1).changedBy());
        assertNotNull(history.get(1).changedAt());
    }

    @Test
    void rejectionIsSavedAndLeavesTheBudgetAlone() {
        long id = draft("5000");
        service.submit(id, "maria");

        assertEquals(Status.REJECTED, service.reject(id, "sam").status());

        assertEquals(Status.REJECTED, service.get(id).status());
        assertEquals(new BigDecimal("100000.00"), projects.get(project).currentBudget());
    }

    @Test
    void draftCanBeEditedUntilItIsSubmitted() {
        long id = draft("5000");

        ChangeOrder edited = service.editDraft(id, "maria", "Bigger door", new BigDecimal("6000"));
        assertEquals("Bigger door", edited.description());
        assertEquals(new BigDecimal("6000.00"), edited.amount());

        service.submit(id, "maria");
        assertRefused(Reason.WRONG_STATUS, "The change order's current status doesn't allow this",
                () -> service.editDraft(id, "maria", "Huge door", new BigDecimal("90000")));
        assertEquals(new BigDecimal("6000.00"), service.get(id).amount());
    }

    @Test
    void someoneElsesDraftCannotBeEditedOrSubmitted() {
        long id = draft("5000");
        String message = "Only the person who created this change order can edit or submit it";

        assertRefused(Reason.NOT_ALLOWED, message,
                () -> service.editDraft(id, "sam", "Changed", new BigDecimal("9000")));
        assertRefused(Reason.NOT_ALLOWED, message, () -> service.submit(id, "sam"));
    }

    @Test
    void refusedApprovalsExplainWhy() {
        long id = draft("10000.01");
        assertRefused(Reason.WRONG_STATUS, "The change order's current status doesn't allow this",
                () -> service.approve(id, "dana"));

        service.submit(id, "maria");
        assertRefused(Reason.NOT_ALLOWED, "You can't approve or reject your own change order",
                () -> service.approve(id, "maria"));
        assertRefused(Reason.NOT_ALLOWED, "The amount is above your approval limit",
                () -> service.approve(id, "sam"));
        assertRefused(Reason.NOT_ALLOWED, "We don't recognize that user", () -> service.approve(id, "nobody"));

        assertEquals(Status.SUBMITTED, service.get(id).status());
    }

    @Test
    void badInputIsRefused() {
        assertRefused(Reason.INVALID_INPUT, "description is required",
                () -> service.create(project, "maria", "", BigDecimal.TEN));
        assertRefused(Reason.INVALID_INPUT, "amount can't be zero",
                () -> service.create(project, "maria", "New door", new BigDecimal("0.00")));
        assertRefused(Reason.INVALID_INPUT, "amount can have at most 2 decimal places",
                () -> service.editDraft(1, "maria", "New door", new BigDecimal("0.001")));
        assertRefused(Reason.NOT_ALLOWED, "We don't recognize that user",
                () -> service.create(project, "nobody", "New door", BigDecimal.TEN));
    }

    @Test
    void sqlInTheInputIsStoredAsPlainText() {
        String text = "Door'); delete from change_orders; --";

        ChangeOrder order = service.create(project, "maria", text, BigDecimal.TEN);

        assertEquals(text, service.get(order.id()).description());
        assertRefused(Reason.NOT_ALLOWED, "We don't recognize that user",
                () -> service.create(project, "' or '1'='1", "New door", BigDecimal.TEN));
    }

    @Test
    void missingRecordsAreNotFound() {
        assertRefused(Reason.NOT_FOUND, "Project not found",
                () -> service.create(-1, "maria", "New door", BigDecimal.TEN));
        assertRefused(Reason.NOT_FOUND, "Project not found", () -> service.listForProject(-1));
        assertRefused(Reason.NOT_FOUND, "Change order not found", () -> service.get(-1));
        assertRefused(Reason.NOT_FOUND, "Change order not found", () -> service.history(-1));
        assertRefused(Reason.NOT_FOUND, "Change order not found", () -> service.submit(-1, "maria"));
    }

    private long draft(String amount) {
        return service.create(project, "maria", "New door", new BigDecimal(amount)).id();
    }
}
