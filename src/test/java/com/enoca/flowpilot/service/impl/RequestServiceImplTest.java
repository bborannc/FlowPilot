package com.enoca.flowpilot.service.impl;

import com.enoca.flowpilot.core.entities.ApprovalStep;
import com.enoca.flowpilot.core.enums.ApprovalAction;
import com.enoca.flowpilot.core.enums.ApprovalStepStatus;
import com.enoca.flowpilot.core.enums.RequestStatus;
import com.enoca.flowpilot.core.exceptions.BusinessRuleException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.Mockito.verifyNoInteractions;
import com.enoca.flowpilot.core.entities.Employee;
import com.enoca.flowpilot.core.entities.Request;
import com.enoca.flowpilot.repository.RequestRepository;
import com.enoca.flowpilot.security.CurrentUserService;
import com.enoca.flowpilot.service.ApprovalService;
import com.enoca.flowpilot.service.EmployeeService;
import com.enoca.flowpilot.service.policy.ApprovalPolicyRegistry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.web.server.ResponseStatusException;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RequestServiceImplTest {

    @Mock
    private RequestRepository requestRepository;

    @Mock
    private EmployeeService employeeService;

    @Mock
    private ApprovalService approvalService;

    @Mock
    private ApprovalPolicyRegistry policyRegistry;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private com.enoca.flowpilot.service.NotificationService notifications;

    private RequestServiceImpl requestService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        var authorization = new com.enoca.flowpilot.security.ApprovalAuthorizationService(currentUserService, employeeService);
        requestService = new RequestServiceImpl(requestRepository, notifications, employeeService, approvalService,
                policyRegistry, currentUserService, authorization);
    }

    private Request lockedRequest(RequestStatus status, Long userId) {
        Request request = Request.builder().id(99L).status(status)
                .employee(Employee.builder().id(4L).build()).build();
        when(currentUserService.getCurrentEmployeeId()).thenReturn(userId);
        when(requestRepository.lockById(99L)).thenReturn(Optional.of(request));
        return request;
    }

    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"DRAFT", "IN_APPROVAL"})
    void ownerCanCancelOpenRequest(RequestStatus status) {
        Request request = lockedRequest(status, 4L);
        if (status == RequestStatus.IN_APPROVAL) {
            request.getSteps().add(ApprovalStep.builder().stepOrder(1).status(ApprovalStepStatus.APPROVED).build());
            request.getSteps().add(ApprovalStep.builder().stepOrder(2).status(ApprovalStepStatus.PENDING).build());
        }
        var result = requestService.cancelRequest(99L);
        assertEquals(RequestStatus.CANCELLED, result.getStatus());
        if (status == RequestStatus.IN_APPROVAL) {
            assertEquals(ApprovalStepStatus.APPROVED, result.getSteps().get(0).getStatus());
            assertEquals(ApprovalStepStatus.CANCELLED, result.getSteps().get(1).getStatus());
        }
        verify(approvalService).recordHistory(request, 4L, ApprovalAction.CANCELLED,
                "Talep sahibi tarafından iptal edildi.");
    }

    @ParameterizedTest
    @EnumSource(value = RequestStatus.class, names = {"APPROVED", "REJECTED", "CANCELLED"})
    void cannotCancelClosedRequest(RequestStatus status) {
        Request request = lockedRequest(status, 4L);
        assertThrows(BusinessRuleException.class, () -> requestService.cancelRequest(99L));
        assertEquals(status, request.getStatus());
        verifyNoInteractions(approvalService);
    }

    @Test
    void nonOwnerCannotCancel() {
        Request request = lockedRequest(RequestStatus.IN_APPROVAL, 9L);
        var error = assertThrows(ResponseStatusException.class, () -> requestService.cancelRequest(99L));
        assertEquals(403, error.getStatusCode().value());
        assertEquals(RequestStatus.IN_APPROVAL, request.getStatus());
        verifyNoInteractions(approvalService);
    }

    @Test
    void baskaCalisaninTalebiGoruntulenememeli() {

        // Giriş yapan çalışan: 4
        when(currentUserService.getCurrentEmployeeId())
                .thenReturn(4L);

        // Talep ID: 99
        Request request = org.mockito.Mockito.mock(Request.class);
        Employee owner = org.mockito.Mockito.mock(Employee.class);

        when(requestRepository.findByIdWithDetailsAndSteps(99L))
                .thenReturn(Optional.of(request));

        when(request.getEmployee()).thenReturn(owner);
        when(owner.getId()).thenReturn(9L);

        // 4 numaralı çalışan, 9 numaralı çalışanın
        // talebini görüntülemeye çalışıyor.
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> requestService.getRequestDetails(99L)
        );

        assertEquals(403, exception.getStatusCode().value());
    }

    @Test
    void baskaCalisaninTalebiOnayaSunulamamali() {

        when(currentUserService.getCurrentEmployeeId())
                .thenReturn(4L);

        Request request = org.mockito.Mockito.mock(Request.class);
        Employee owner = org.mockito.Mockito.mock(Employee.class);

        when(requestRepository.lockById(99L))
                .thenReturn(Optional.of(request));

        when(request.getEmployee()).thenReturn(owner);
        when(owner.getId()).thenReturn(9L);

        // Sahiplik kontrolü başarısız olmalı ve işlem
        // onay politikasına ulaşmadan durmalı.
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> requestService.submitRequest(99L)
        );

        assertEquals(403, exception.getStatusCode().value());
    }

    @Test
    void taleplerListelenirkenJwtKimligiKullanilmali() {

        when(currentUserService.getCurrentEmployeeId())
                .thenReturn(4L);

        when(requestRepository.findByEmployeeIdOrderByCreatedAtDesc(4L))
                .thenReturn(List.of());

        List<?> result = requestService.getMyRequests();

        assertEquals(0, result.size());

        verify(requestRepository)
                .findByEmployeeIdOrderByCreatedAtDesc(4L);
    }
}