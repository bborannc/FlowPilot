package com.enoca.flowpilot.repository;

import com.enoca.flowpilot.core.entities.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findTop30ByRecipientIdAndIdLessThanOrderByIdDesc(Long recipientId, Long before);
    long countByRecipientIdAndReadFalse(Long recipientId);

    @Modifying
    @Query("update Notification n set n.read = true where n.recipientId = :userId and n.id = :id")
    int markRead(Long userId, Long id);

    @Modifying
    @Query("update Notification n set n.read = true where n.recipientId = :userId and n.read = false")
    int markAllRead(Long userId);
}
