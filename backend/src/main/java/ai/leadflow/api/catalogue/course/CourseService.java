package ai.leadflow.api.catalogue.course;

import ai.leadflow.api.catalogue.batch.CourseBatch;
import ai.leadflow.api.catalogue.batch.CourseBatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class CourseService {

    private static final String ACTIVE = "ACTIVE";

    private final CourseRepository courseRepository;
    private final CourseBatchRepository courseBatchRepository;

    public CourseService(
            CourseRepository courseRepository,
            CourseBatchRepository courseBatchRepository
    ) {
        this.courseRepository = courseRepository;
        this.courseBatchRepository = courseBatchRepository;
    }

    @Transactional(readOnly = true)
    public List<CourseSummary> listActiveCourses(String institutionId) {

        validateInstitutionId(institutionId);

        return courseRepository
                .findByInstitutionIdAndStatusAndDeletedAtIsNullOrderBySortOrderAscNameAsc(
                        institutionId,
                        ACTIVE
                )
                .stream()
                .map(this::toCourseSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<CourseDetails> getCourseDetails(
            String institutionId,
            String courseId
    ) {

        validateInstitutionId(institutionId);

        if (courseId == null || courseId.isBlank()) {
            throw new IllegalArgumentException(
                    "Course ID is required."
            );
        }

        return courseRepository
                .findByIdAndInstitutionIdAndStatusAndDeletedAtIsNull(
                        courseId,
                        institutionId,
                        ACTIVE
                )
                .map(course -> {

                    List<BatchSummary> batches =
                            courseBatchRepository
                                    .findByInstitutionIdAndCourseIdOrderByStartDateAscBatchCodeAsc(
                                            institutionId,
                                            course.getId()
                                    )
                                    .stream()
                                    .map(this::toBatchSummary)
                                    .toList();

                    return new CourseDetails(
                            toCourseSummary(course),
                            batches
                    );
                });
    }

    private CourseSummary toCourseSummary(Course course) {

        return new CourseSummary(
                course.getId(),
                course.getCode(),
                course.getName(),
                course.getDescription(),
                course.getDurationWeeks(),
                course.getFeeAmount(),
                course.getMaxDiscountAmount(),
                course.getCurrencyCode()
        );
    }

    private BatchSummary toBatchSummary(CourseBatch batch) {

        return new BatchSummary(
                batch.getId(),
                batch.getBatchCode(),
                batch.getDeliveryMode(),
                batch.getLocationLabel(),
                batch.getStartDate(),
                batch.getEndDate(),
                batch.getSeatCapacity(),
                batch.getSeatsEnrolled(),
                batch.getAvailableSeats(),
                batch.getStatus()
        );
    }

    private void validateInstitutionId(String institutionId) {

        if (institutionId == null || institutionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Institution ID is required."
            );
        }
    }

    public record CourseSummary(
            String id,
            String code,
            String name,
            String description,
            Integer durationWeeks,
            BigDecimal feeAmount,
            BigDecimal maxDiscountAmount,
            String currencyCode
    ) {
    }

    public record CourseDetails(
            CourseSummary course,
            List<BatchSummary> batches
    ) {
    }

    public record BatchSummary(
            String id,
            String batchCode,
            String deliveryMode,
            String locationLabel,
            LocalDate startDate,
            LocalDate endDate,
            Integer seatCapacity,
            Integer seatsEnrolled,
            Integer availableSeats,
            String status
    ) {
    }
}