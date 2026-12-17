package ai.leadflow.api.catalogue.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface CourseRepository extends JpaRepository<Course, String> {

    @Transactional(readOnly = true)
    List<Course> findByInstitutionIdAndStatusAndDeletedAtIsNullOrderBySortOrderAscNameAsc(
            String institutionId,
            String status
    );

    @Transactional(readOnly = true)
    Optional<Course> findByIdAndInstitutionIdAndStatusAndDeletedAtIsNull(
            String id,
            String institutionId,
            String status
    );
}