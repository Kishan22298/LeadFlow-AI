package ai.leadflow.api.catalogue.batch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "course_batch")
public class CourseBatch {

    @Id
    @Column(
            name = "id",
            nullable = false,
            length = 36,
            columnDefinition = "CHAR(36)"
    )
    private String id;

    @Column(
            name = "institution_id",
            nullable = false,
            length = 36,
            columnDefinition = "CHAR(36)"
    )
    private String institutionId;

    @Column(
            name = "course_id",
            nullable = false,
            length = 36,
            columnDefinition = "CHAR(36)"
    )
    private String courseId;

    @Column(name = "batch_code", nullable = false, length = 50)
    private String batchCode;

    @Column(name = "delivery_mode", nullable = false, length = 20)
    private String deliveryMode;

    @Column(name = "location_label", length = 160)
    private String locationLabel;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "seat_capacity", nullable = false)
    private Integer seatCapacity;

    @Column(name = "seats_enrolled", nullable = false)
    private Integer seatsEnrolled;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(
            name = "created_by_admin_id",
            length = 36,
            columnDefinition = "CHAR(36)"
    )
    private String createdByAdminId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected CourseBatch() {
        // Required by JPA.
    }

    public String getId() {
        return id;
    }

    public String getInstitutionId() {
        return institutionId;
    }

    public String getCourseId() {
        return courseId;
    }

    public String getBatchCode() {
        return batchCode;
    }

    public String getDeliveryMode() {
        return deliveryMode;
    }

    public String getLocationLabel() {
        return locationLabel;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public Integer getSeatCapacity() {
        return seatCapacity;
    }

    public Integer getSeatsEnrolled() {
        return seatsEnrolled;
    }

    public String getStatus() {
        return status;
    }

    public String getCreatedByAdminId() {
        return createdByAdminId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public Integer getAvailableSeats() {
        if (seatCapacity == null || seatsEnrolled == null) {
            return 0;
        }

        return seatCapacity - seatsEnrolled;
    }
}