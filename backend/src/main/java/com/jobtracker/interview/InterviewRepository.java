package com.jobtracker.interview;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InterviewRepository extends JpaRepository<Interview, Long> {

    Optional<Interview> findByIdAndOwnerId(Long id, Long ownerId);

    List<Interview> findByApplicationIdOrderByStartsAtAsc(Long applicationId);

    List<Interview> findByOwnerIdAndStartsAtBetweenOrderByStartsAtAsc(Long ownerId, Instant from, Instant to);

    List<Interview> findByOwnerIdAndStartsAtAfterOrderByStartsAtAsc(Long ownerId, Instant from);

    List<Interview> findByOwnerIdAndGoogleEventIdIsNotNull(Long ownerId);
}
