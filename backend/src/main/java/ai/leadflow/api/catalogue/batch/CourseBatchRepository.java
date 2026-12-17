package ai.leadflow.api.catalogue.batch;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface CourseBatchRepository
        extends JpaRepository<CourseBatch, String> {

    @Transactional(readOnly = true)
    List<CourseBatch> findByInstitutionIdAndCourseIdOrderByStartDateAscBatchCodeAsc(
            String institutionId,
            String courseId
    );

    @Transactional(readOnly = true)
    Optional<CourseBatch> findByIdAndInstitutionIdAndCourseId(
            String id,
            String institutionId,
            String courseId
    );
}