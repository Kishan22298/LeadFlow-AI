package ai.leadflow.api.catalogue.course;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/courses")
public class CourseController {

    private final CourseService courseService;
    private final String institutionId;

    public CourseController(
            CourseService courseService,
            @Value("${leadflow.institution.id}") String institutionId
    ) {
        this.courseService = courseService;
        this.institutionId = institutionId;
    }

    @GetMapping
    public ResponseEntity<List<CourseService.CourseSummary>> listCourses() {

        return ResponseEntity.ok(
                courseService.listActiveCourses(institutionId)
        );
    }

    @GetMapping("/{courseId}")
    public ResponseEntity<CourseService.CourseDetails> getCourse(
            @PathVariable String courseId
    ) {

        return courseService
                .getCourseDetails(institutionId, courseId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}