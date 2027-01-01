package com.enoca.flowpilot.service;

import com.enoca.flowpilot.core.entities.ApprovalStep;
import com.enoca.flowpilot.core.entities.Employee;
import com.enoca.flowpilot.core.entities.Notification;
import com.enoca.flowpilot.core.entities.Notification.Kind;
import com.enoca.flowpilot.core.entities.Request;
import com.enoca.flowpilot.core.enums.ApprovalStepStatus;
import com.enoca.flowpilot.core.exceptions.ResourceNotFoundException;
import com.enoca.flowpilot.repository.EmployeeRepository;
import com.enoca.flowpilot.repository.NotificationRepository;
import com.enoca.flowpilot.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional
public class NotificationService {
    private final NotificationRepository notifications;
    private final EmployeeRepository employees;
    private final CurrentUserService currentUser;
    private final ApplicationEventPublisher events;

    public record Changed(Long recipientId, boolean workflow) {}
    public record Item(Long id, Long requestId, Kind kind, String message, Instant createdAt, boolean read) {}
    public record Inbox(List<Item> items, long unread) {}

    @Transactional(readOnly = true)
    public Inbox inbox(long before) {
        Long userId = currentUser.getCurrentEmployeeId();
        var items = notifications.findTop30ByRecipientIdAndIdLessThanOrderByIdDesc(userId, before).stream()
                .map(n -> new Item(n.getId(), n.getRequestId(), n.getKind(), n.getMessage(), n.getCreatedAt(), n.isRead()))
                .toList();
        return new Inbox(items, notifications.countByRecipientIdAndReadFalse(userId));
    }

    public void markRead(Long id) {
        Long userId = currentUser.getCurrentEmployeeId();
        if (notifications.markRead(userId, id) == 0) {
            throw new ResourceNotFoundException("Bildirim bulunamadı.");
        }
        events.publishEvent(new Changed(userId, false));
    }

    public void markAllRead() {
        Long userId = currentUser.getCurrentEmployeeId();
        if (notifications.markAllRead(userId) > 0) events.publishEvent(new Changed(userId, false));
    }

    private void send(Request request, Long recipient, Kind kind, String message) {
        notifications.save(new Notification(recipient, request.getId(), kind, message));
        events.publishEvent(new Changed(recipient, true));
    }

    private String type(Request request) {
        return switch (request.getRequestType()) {
            case LEAVE -> "İzin";
            case SALARY_ADVANCE -> "Maaş avansı";
            case SOFTWARE_LICENSE -> "Yazılım lisansı";
            case TECHNICAL_SUPPORT -> "Teknik destek";
        };
    }

    private String role(ApprovalStep step) {
        return switch (step.getAssignedRole().getName()) {
            case "MANAGER" -> "Yönetici";
            case "HR" -> "İK";
            case "IT_SUPPORT" -> "BT";
            case "FINANCE" -> "Finans";
            default -> step.getAssignedRole().getName();
        };
    }

    private Optional<ApprovalStep> active(List<ApprovalStep> steps) {
        return steps.stream().filter(s -> s.getStatus() == ApprovalStepStatus.PENDING)
                .min(Comparator.comparing(ApprovalStep::getStepOrder));
    }

    private void notifyApprovers(Request request, ApprovalStep step, Kind kind) {
        List<Employee> recipients = step.getAssignedEmployee() != null
                ? List.of(step.getAssignedEmployee())
                : employees.findByRoleName(step.getAssignedRole().getName());
        String message = kind == Kind.CANCELLED
                ? type(request) + " talebi, onayınızı beklerken talep sahibi tarafından iptal edildi."
                : type(request) + " talebi onayınızı bekliyor.";
        for (Employee employee : recipients) {
            if (!employee.getId().equals(request.getEmployee().getId())) {
                send(request, employee.getId(), kind, message);
            }
        }
    }

    public void submitted(Request request) {
        active(request.getSteps()).ifPresent(step -> notifyApprovers(request, step, Kind.PENDING));
    }

    public void cancelling(Request request) {
        active(request.getSteps()).ifPresent(step -> notifyApprovers(request, step, Kind.CANCELLED));
    }

    public void decided(ApprovalStep step, List<ApprovalStep> steps) {
        Request request = step.getRequest();
        Long owner = request.getEmployee().getId();
        String subject = type(request) + " talebiniz " + role(step) + " tarafından ";
        if (step.getStatus() == ApprovalStepStatus.REJECTED) {
            send(request, owner, Kind.REJECTED, subject + "reddedildi.");
            return;
        }
        active(steps).ifPresentOrElse(next -> {
            send(request, owner, Kind.PROGRESS, subject + "onaylandı. " + role(next) + " onayı bekleniyor.");
            notifyApprovers(request, next, Kind.PENDING);
        }, () -> send(request, owner, Kind.APPROVED, subject + "onaylandı. Onay süreci tamamlandı."));
    }
}
