package com.jobtracker.reminder;

import com.jobtracker.application.ApplicationRepository;
import com.jobtracker.application.JobApplication;
import com.jobtracker.common.NotFoundException;
import com.jobtracker.reminder.ReminderDtos.ReminderRequest;
import com.jobtracker.reminder.ReminderDtos.ReminderResponse;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReminderService {

    private final ReminderRepository reminders;
    private final ApplicationRepository applications;

    public ReminderService(ReminderRepository reminders, ApplicationRepository applications) {
        this.reminders = reminders;
        this.applications = applications;
    }

    @Transactional(readOnly = true)
    public List<ReminderResponse> forApplication(Long ownerId, Long applicationId) {
        JobApplication app = application(ownerId, applicationId);
        return reminders.findByApplicationIdOrderByDoneAscDueAtAsc(applicationId).stream()
                .map(r -> map(r, app, Instant.now())).toList();
    }

    /** Open reminders, soonest (and overdue) first. */
    @Transactional(readOnly = true)
    public List<ReminderResponse> open(Long ownerId) {
        List<Reminder> list = reminders.findByOwnerIdAndDoneFalseOrderByDueAtAsc(ownerId);
        Map<Long, JobApplication> apps = new HashMap<>();
        applications.findAllById(list.stream().map(Reminder::getApplicationId).distinct().toList())
                .forEach(a -> apps.put(a.getId(), a));
        Instant now = Instant.now();
        return list.stream().map(r -> map(r, apps.get(r.getApplicationId()), now)).toList();
    }

    @Transactional
    public ReminderResponse create(Long ownerId, Long applicationId, ReminderRequest request) {
        JobApplication app = application(ownerId, applicationId);
        Reminder r = reminders.save(new Reminder(applicationId, ownerId, request.dueAt(), request.message().trim(), false));
        return map(r, app, Instant.now());
    }

    @Transactional
    public ReminderResponse update(Long ownerId, Long id, ReminderRequest request) {
        Reminder r = find(ownerId, id);
        if (!r.getDueAt().equals(request.dueAt())) {
            r.setEmailedAt(null); // moved: email again when the new time comes
        }
        r.setDueAt(request.dueAt());
        r.setMessage(request.message().trim());
        return map(r, application(ownerId, r.getApplicationId()), Instant.now());
    }

    @Transactional
    public ReminderResponse setDone(Long ownerId, Long id, boolean done) {
        Reminder r = find(ownerId, id);
        r.setDone(done);
        return map(r, application(ownerId, r.getApplicationId()), Instant.now());
    }

    @Transactional
    public void delete(Long ownerId, Long id) {
        reminders.delete(find(ownerId, id));
    }

    private Reminder find(Long ownerId, Long id) {
        return reminders.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new NotFoundException("Reminder " + id + " not found"));
    }

    private JobApplication application(Long ownerId, Long applicationId) {
        return applications.findByIdAndOwnerId(applicationId, ownerId)
                .orElseThrow(() -> new NotFoundException("Application " + applicationId + " not found"));
    }

    static ReminderResponse map(Reminder r, JobApplication app, Instant now) {
        return new ReminderResponse(r.getId(), r.getApplicationId(), app.getCompany(), app.getRoleTitle(), r.getDueAt(),
                r.getMessage(), r.isDone(), r.isAutomatic(), !r.isDone() && r.getDueAt().isBefore(now), r.getEmailedAt());
    }
}
