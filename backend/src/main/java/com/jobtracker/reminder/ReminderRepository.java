package com.jobtracker.reminder;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {

    Optional<Reminder> findByIdAndOwnerId(Long id, Long ownerId);

    List<Reminder> findByApplicationIdOrderByDoneAscDueAtAsc(Long applicationId);

    List<Reminder> findByOwnerIdAndDoneFalseOrderByDueAtAsc(Long ownerId);

    List<Reminder> findByApplicationIdAndDoneFalseAndAutomaticTrue(Long applicationId);
}
