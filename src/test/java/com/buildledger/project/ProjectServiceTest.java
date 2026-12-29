package com.buildledger.project;

import static com.buildledger.TestSupport.assertRefused;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.buildledger.TestSupport;
import com.buildledger.common.RequestException.Reason;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProjectServiceTest {

    private final ProjectService service =
            new ProjectService(TestSupport.database(), new ProjectRepository());

    @Test
    void createdProjectCanBeLoadedAndListed() {
        Project created = service.create(" Service test ", new BigDecimal("1000.5"));

        assertEquals("Service test", created.name());
        assertEquals(new BigDecimal("1000.50"), created.originalBudget());
        assertEquals(new BigDecimal("0.00"), created.approvedChanges());
        assertEquals(new BigDecimal("1000.50"), created.currentBudget());
        assertEquals(created, service.get(created.id()));
        assertTrue(service.list().contains(created));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void budgetMustBePositive(BigDecimal budget) {
        assertRefused(Reason.INVALID_INPUT, "originalBudget must be more than zero",
                () -> service.create("Service test", budget));
    }

    @Test
    void nameIsRequired() {
        assertRefused(Reason.INVALID_INPUT, "name is required",
                () -> service.create(" ", BigDecimal.TEN));
    }

    @Test
    void unknownProjectIsNotFound() {
        assertRefused(Reason.NOT_FOUND, "Project not found", () -> service.get(-1));
    }
}
