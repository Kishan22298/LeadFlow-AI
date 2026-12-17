package ai.leadflow.api.catalogue.course;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CourseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void listsAllFiveCourses() throws Exception {

        MvcResult result = mockMvc.perform(
                get("/api/v1/courses")
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();

        JsonNode courses =jsonMapper.readTree(
                result.getResponse().getContentAsString()
        );

        assertTrue(courses.isArray());
        assertEquals(5, courses.size());

        assertEquals("JAVA-FS", courses.get(0).get("code").asText());

        assertFalse(
                courses.get(0).has("createdByAdminId"),
                "Internal creator information must not be exposed."
        );
    }

    @Test
    void returnsCourseDetailsAndBatchAvailability() throws Exception {

        String courseId = findCourseId("JAVA-FS");

        MvcResult result = mockMvc.perform(
                get("/api/v1/courses/{courseId}", courseId)
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();

        JsonNode response =jsonMapper.readTree(
                result.getResponse().getContentAsString()
        );

        JsonNode course = response.get("course");
        JsonNode batch = response.get("batches").get(0);

        assertEquals("JAVA-FS", course.get("code").asText());
        assertEquals("Java Full Stack", course.get("name").asText());

        assertEquals(
                48000.00,
                course.get("feeAmount").asDouble()
        );

        assertEquals(
                "JAVA-FS-2027-JAN",
                batch.get("batchCode").asText()
        );

        assertEquals(30, batch.get("seatCapacity").asInt());
        assertEquals(8, batch.get("seatsEnrolled").asInt());
        assertEquals(22, batch.get("availableSeats").asInt());
    }

    @Test
    void returns404ForUnknownCourse() throws Exception {

        mockMvc.perform(
                get("/api/v1/courses/{courseId}",
                        "00000000-0000-4000-8000-000000000001")
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isNotFound());
    }

    private String findCourseId(String courseCode) throws Exception {

        MvcResult result = mockMvc.perform(
                get("/api/v1/courses")
                        .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk()).andReturn();

        JsonNode courses =jsonMapper.readTree(
                result.getResponse().getContentAsString()
        );

        for (JsonNode course : courses) {
            if (courseCode.equals(course.get("code").asText())) {
                return course.get("id").asText();
            }
        }

        throw new AssertionError(
                "Course not found in catalogue: " + courseCode
        );
    }
}