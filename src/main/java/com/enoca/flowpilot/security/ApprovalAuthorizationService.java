package com.enoca.flowpilot.security;

import com.enoca.flowpilot.core.entities.ApprovalStep;
import com.enoca.flowpilot.core.entities.Employee;
import com.enoca.flowpilot.core.entities.Request;
import com.enoca.flowpilot.service.EmployeeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;


@Service
@RequiredArgsConstructor
public class ApprovalAuthorizationService {

    private final CurrentUserService currentUserService;
    private final EmployeeService employeeService;

    public void assertCanActOnStep(ApprovalStep step) {
        Long id = currentUserService.getCurrentEmployeeId();
        if (isOwner(step.getRequest(), id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Kendi talebinizde karar veremezsiniz.");
        }
        if (!isAssigned(step, id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu adımda işlem yapma yetkiniz yok.");
        }
    }

    public void assertCanView(Request request) {
        Long id = currentUserService.getCurrentEmployeeId();
        if (!isOwner(request, id) && request.getSteps().stream().noneMatch(step -> isAssigned(step, id))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu talebi görüntüleme yetkiniz yok.");
        }
    }

    private boolean isOwner(Request request, Long id) {
        return request.getEmployee() != null && id.equals(request.getEmployee().getId());
    }

    private boolean isAssigned(ApprovalStep step, Long id) {
        if (step.getAssignedEmployee() != null) {
            return id.equals(step.getAssignedEmployee().getId());
        }
        if (step.getAssignedRole() == null || step.getAssignedRole().getId() == null) {
            return false;
        }
        Employee employee = employeeService.getById(id);
        return employee != null && employee.getRole() != null
                && step.getAssignedRole().getId().equals(employee.getRole().getId());
    }
}
