package com.enoca.flowpilot.core.entities;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {
    public enum Kind { PENDING, PROGRESS, APPROVED, REJECTED, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long recipientId;
    private Long requestId;
    @Enumerated(EnumType.STRING)
    private Kind kind;
    private String message;
    private Instant createdAt;
    @Column(name = "is_read")
    private boolean read;

    public Notification(Long recipientId, Long requestId, Kind kind, String message) {
        this.recipientId = recipientId;
        this.requestId = requestId;
        this.kind = kind;
        this.message = message;
        this.createdAt = Instant.now();
    }
}
