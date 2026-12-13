package com.jobtracker.application;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApplicationRepository extends JpaRepository<JobApplication, Long>,
        JpaSpecificationExecutor<JobApplication> {

    Optional<JobApplication> findByIdAndOwnerId(Long id, Long ownerId);

    List<JobApplication> findByOwnerIdAndStatusOrderByBoardPositionAsc(Long ownerId, ApplicationStatus status);

    @Query("SELECT coalesce(max(a.boardPosition), 0) FROM JobApplication a WHERE a.ownerId = :owner AND a.status = :status")
    double maxPosition(@Param("owner") Long ownerId, @Param("status") ApplicationStatus status);

    @Query("SELECT coalesce(min(a.boardPosition), 0) FROM JobApplication a WHERE a.ownerId = :owner AND a.status = :status")
    double minPosition(@Param("owner") Long ownerId, @Param("status") ApplicationStatus status);
}
