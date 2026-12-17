package ai.leadflow.api.catalogue.course;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class CourseServiceMySqlTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    private static final String OTHER_INSTITUTION_ID =
            "22222222-2222-4222-8222-222222222222";

    @Autowired
    private CourseService courseService;

    @Test
    void listsAllFiveActiveCourses() {

        List<CourseService.CourseSummary> courses =
                courseService.listActiveCourses(INSTITUTION_ID);

        assertEquals(5, courses.size());

        List<String> courseCodes = courses.stream()
                .map(CourseService.CourseSummary::code)
                .toList();

        assertTrue(courseCodes.contains("JAVA-FS"));
        assertTrue(courseCodes.contains("PY-DEV"));
        assertTrue(courseCodes.contains("DATA-SCI"));
        assertTrue(courseCodes.contains("AI-ML"));
        assertTrue(courseCodes.contains("WEB-DEV"));
    }

    @Test
    void returnsJavaCourseDetailsAndBatchAvailability() {

        List<CourseService.CourseSummary> courses =
                courseService.listActiveCourses(INSTITUTION_ID);

        CourseService.CourseSummary javaCourse = courses.stream()
                .filter(course -> course.code().equals("JAVA-FS"))
                .findFirst()
                .orElseThrow();

        CourseService.CourseDetails details =
                courseService.getCourseDetails(
                        INSTITUTION_ID,
                        javaCourse.id()
                ).orElseThrow();

        assertEquals("Java Full Stack", details.course().name());

        assertEquals(24, details.course().durationWeeks());

        assertEquals(
                new BigDecimal("48000.00"),
                details.course().feeAmount()
        );

        assertEquals(
                new BigDecimal("5000.00"),
                details.course().maxDiscountAmount()
        );

        assertEquals(1, details.batches().size());

        CourseService.BatchSummary batch = details.batches().get(0);

        assertEquals("JAVA-FS-2027-JAN", batch.batchCode());
        assertEquals(30, batch.seatCapacity());
        assertEquals(8, batch.seatsEnrolled());
        assertEquals(22, batch.availableSeats());
    }

    @Test
    void doesNotExposeCourseDetailsToAnotherInstitution() {

        List<CourseService.CourseSummary> courses =
                courseService.listActiveCourses(INSTITUTION_ID);

        CourseService.CourseSummary javaCourse = courses.stream()
                .filter(course -> course.code().equals("JAVA-FS"))
                .findFirst()
                .orElseThrow();

        assertTrue(
                courseService.getCourseDetails(
                        OTHER_INSTITUTION_ID,
                        javaCourse.id()
                ).isEmpty()
        );

        assertTrue(
                courseService.listActiveCourses(
                        OTHER_INSTITUTION_ID
                ).isEmpty()
        );
    }
}