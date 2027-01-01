package com.enoca.flowpilot.service.impl;

import com.enoca.flowpilot.service.NotificationService;

import com.enoca.flowpilot.core.entities.Employee;
import com.enoca.flowpilot.core.entities.Request;
import com.enoca.flowpilot.core.entities.RequestDetail;
import com.enoca.flowpilot.core.enums.ApprovalAction;
import com.enoca.flowpilot.core.enums.ApprovalStepStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.enoca.flowpilot.core.enums.RequestPriority;
import com.enoca.flowpilot.core.enums.RequestStatus;
import com.enoca.flowpilot.core.exceptions.BusinessRuleException;
import com.enoca.flowpilot.core.exceptions.ResourceNotFoundException;
import com.enoca.flowpilot.dto.request.CreateRequestDto;
import com.enoca.flowpilot.dto.response.RequestResponseDto;
import com.enoca.flowpilot.mapper.RequestMapper;
import com.enoca.flowpilot.repository.RequestRepository;
import com.enoca.flowpilot.security.CurrentUserService;
import com.enoca.flowpilot.security.ApprovalAuthorizationService;
import com.enoca.flowpilot.service.ApprovalService;
import com.enoca.flowpilot.service.EmployeeService;
import com.enoca.flowpilot.service.RequestService;
import com.enoca.flowpilot.service.policy.ApprovalPolicy;
import com.enoca.flowpilot.service.policy.ApprovalPolicyRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RequestServiceImpl implements RequestService {

    private final RequestRepository requestRepository;
    private final NotificationService notifications;
    private final EmployeeService employeeService;
    private final ApprovalService approvalService;
    private final ApprovalPolicyRegistry policyRegistry;
    private final CurrentUserService currentUserService;
    private final ApprovalAuthorizationService approvalAuthorizationService;

    @Override
    @Transactional
    public RequestResponseDto createDraft(CreateRequestDto dto) {

        // Giriş yapan kullanıcı JWT üzerinden bulunur.
        Long currentEmployeeId = currentUserService.getCurrentEmployeeId();

        // Talebin sahibi istemciden değil, doğrulanmış kullanıcıdan alınır.
        Employee employee = employeeService.getById(currentEmployeeId);

        Request request = Request.builder()
                .employee(employee)
                .requestType(dto.getRequestType())
                .priority(dto.getPriority() != null
                        ? dto.getPriority()
                        : RequestPriority.MEDIUM)
                .status(RequestStatus.DRAFT)
                .details(new ArrayList<>())
                .build();

        if (dto.getDetails() != null && !dto.getDetails().isEmpty()) {
            dto.getDetails().forEach((key, value) -> {
                RequestDetail detail = RequestDetail.builder()
                        .request(request)
                        .key(key)
                        .value(value)
                        .build();

                request.getDetails().add(detail);
            });
        }

        Request savedRequest = requestRepository.save(request);

        approvalService.recordHistory(
                savedRequest,
                employee.getId(),
                ApprovalAction.CREATED,
                "Talep taslak (DRAFT) olarak oluşturuldu."
        );

        return RequestMapper.toDto(savedRequest);
    }

    @Override
    @Transactional
    public RequestResponseDto submitRequest(Long requestId) {

        // 1. Giriş yapan kullanıcıyı JWT üzerinden belirle.
        Long currentEmployeeId = currentUserService.getCurrentEmployeeId();

        Request request = lockOwnedRequest(requestId, currentEmployeeId);

        // 4. Yalnızca DRAFT talepler onaya sunulabilir.
        if (request.getStatus() != RequestStatus.DRAFT) {
            throw new BusinessRuleException(
                    "Yalnızca taslak (DRAFT) durumundaki talepler onaya sunulabilir."
            );
        }

        // 5. Talep türüne ait onay politikasını bul.
        ApprovalPolicy policy = policyRegistry.getPolicy(request.getRequestType());

        if (policy == null) {
            throw new BusinessRuleException(
                    "Belirtilen talep türü için tanımlı bir onay politikası bulunamadı: "
                            + request.getRequestType()
            );
        }

        // 6. Talep detaylarını doğrula ve onay adımlarını oluştur.
        policy.validateDetails(request);
        policy.applyPolicy(request);

        request.setStatus(RequestStatus.IN_APPROVAL);
        notifications.submitted(request);

        Request savedRequest = requestRepository.save(request);

        return RequestMapper.toDto(savedRequest);
    }

    private Request lockOwnedRequest(Long requestId, Long employeeId) {
        Request request = requestRepository.lockById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Talep bulunamadı: " + requestId));
        if (!request.getEmployee().getId().equals(employeeId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yalnızca talep sahibi bu işlemi yapabilir.");
        }
        return request;
    }

    @Override
    @Transactional
    public RequestResponseDto cancelRequest(Long requestId) {
        Long employeeId = currentUserService.getCurrentEmployeeId();
        Request request = lockOwnedRequest(requestId, employeeId);
        if (request.getStatus() != RequestStatus.DRAFT && request.getStatus() != RequestStatus.IN_APPROVAL) {
            throw new BusinessRuleException("Yalnızca taslak veya onayda olan talepler iptal edilebilir.");
        }

        notifications.cancelling(request);
        request.setStatus(RequestStatus.CANCELLED);
        request.getSteps().stream()
                .filter(step -> step.getStatus() == ApprovalStepStatus.PENDING)
                .forEach(step -> step.setStatus(ApprovalStepStatus.CANCELLED));
        approvalService.recordHistory(request, employeeId, ApprovalAction.CANCELLED,
                "Talep sahibi tarafından iptal edildi.");
        return RequestMapper.toDto(request);
    }

    @Override
    @Transactional(readOnly = true)
    public RequestResponseDto getRequestDetails(Long requestId) {
        Request request = requestRepository.findByIdWithDetailsAndSteps(requestId)
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Talep bulunamadı: " + requestId
                        )
                );

        approvalAuthorizationService.assertCanView(request);
        return RequestMapper.toDto(request);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequestResponseDto> getMyRequests() {

        Long employeeId = currentUserService.getCurrentEmployeeId();

        List<Request> requests =
                requestRepository.findByEmployeeIdOrderByCreatedAtDesc(employeeId);

        return requests.stream()
                .map(RequestMapper::toDto)
                .toList();
    }
}