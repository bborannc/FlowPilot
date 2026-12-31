package com.enoca.flowpilot.repository;

import com.enoca.flowpilot.core.entities.Request;
import com.enoca.flowpilot.core.enums.RequestStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RequestRepository extends JpaRepository<Request, Long> {

    List<Request> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);

    // Durum değişikliklerinde adımları okumadan önce aynı talep satırını kilitle.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Request r where r.id = :id")
    Optional<Request> lockById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Request r where r.id = (select s.request.id from ApprovalStep s where s.id = :stepId)")
    Optional<Request> lockByStepId(@Param("stepId") Long stepId);

    List<Request> findByStatus(RequestStatus status);

    // MultipleBagFetchException'ı önlemek için tek collection (details) ve tekil entity (employee) fetch edilir
    @Query("SELECT DISTINCT r FROM Request r " +
            "JOIN FETCH r.employee " +
            "LEFT JOIN FETCH r.details " +
            "WHERE r.id = :id")
    Optional<Request> findByIdWithDetailsAndSteps(@Param("id") Long id);
}