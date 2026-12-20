package com.smartcourse.backend.teaching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.teaching.dto.AiKnowledgeGraphDraft;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import org.springframework.mock.web.MockMultipartFile;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AiKnowledgeGraphServiceTest {

    @Test
    void generateDraftBuildsContextFromCourseMaterials() {
        Fixture fixture = fixture(9L, "{\"courseName\":\"Python Basics\"}", "Python Spring Class");
        when(fixture.aiChatService.generateKnowledgeGraphDraft(contains("Variables")))
                .thenReturn("""
                        {
                          "nodes": [
                            {
                              "name": "Variable",
                              "code": "KN-01",
                              "description": "Understand variables.",
                              "difficulty": "基础",
                              "sourceIndex":1,"quote":"Variables","level":0,
                              "parentCode": null
                            }
                          ],
                          "edges": []
                        }
                        """);

        AiKnowledgeGraphDraft draft = fixture.service.generateDraft(9L, material());

        assertThat(draft.nodes()).hasSize(1);
        assertThat(draft.nodes().get(0).name()).isEqualTo("Variable");
    }

    @Test
    void generateDraftAcceptsValidEnumsAndPlainJsonWhenCourseInfoIsBlank() {
        Fixture fixture = fixture(1L, " ", "Class A");
        when(fixture.aiChatService.generateKnowledgeGraphDraft(contains("未命名课程"))).thenReturn("""
                {
                  "nodes": [
                    {"name": "Root", "code": "N1", "description": "root", "difficulty": "入门", "sourceIndex":1,"quote":"Variables","level":0, "parentCode": null},
                    {"name": "Child", "code": "N2", "description": "child", "difficulty": "基础", "sourceIndex":1,"quote":"Variables","level":1, "parentCode": "N1"}
                  ],
                  "edges": [
                    {"sourceCode": "N1", "targetCode": "N2", "relationType": "CONTAINS", "weight": 2}
                  ]
                }
                """);

        AiKnowledgeGraphDraft draft = fixture.service.generateDraft(1L, material());

        assertThat(draft.nodes()).hasSize(2);
        assertThat(draft.nodes().get(0).difficulty()).isEqualTo("入门");
        assertThat(draft.edges()).hasSize(1);
        assertThat(draft.edges().get(0).relationType()).isEqualTo("CONTAINS");
    }

    @Test
    void generateDraftOmitsClassNameWhenCourseInfoJsonIsInvalid() {
        Fixture fixture = fixture(1L, "{bad-json", "Class A");
        when(fixture.aiChatService.generateKnowledgeGraphDraft(contains("未命名课程"))).thenReturn(validDraftJson());

        assertThat(fixture.service.generateDraft(1L, material()).nodes()).hasSize(1);
    }

    @Test
    void generateDraftRejectsInvalidAiPayloads() {
        Fixture emptyNodes = fixture(1L, "{}", "Class A");
        when(emptyNodes.aiChatService.generateKnowledgeGraphDraft(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("{\"nodes\":[],\"edges\":[]}");
        assertThatThrownBy(() -> emptyNodes.service.generateDraft(1L, material())).isInstanceOf(BusinessException.class);

        Fixture blankCode = fixture(1L, "{}", "Class A");
        when(blankCode.aiChatService.generateKnowledgeGraphDraft(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("""
                        {"nodes":[{"name":"No code","code":" ","description":"","difficulty":"BAD","sourceIndex":1,"quote":"Variables","level":0}],"edges":[]}
                        """);
        assertThatThrownBy(() -> blankCode.service.generateDraft(1L, material())).isInstanceOf(BusinessException.class);

        Fixture malformed = fixture(1L, "{}", "Class A");
        when(malformed.aiChatService.generateKnowledgeGraphDraft(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn("not-json");
        assertThatThrownBy(() -> malformed.service.generateDraft(1L, material())).isInstanceOf(BusinessException.class);
    }

    private Fixture fixture(Long classId, String courseInfoJson, String className) {
        AiChatService aiChatService = mock(AiChatService.class);
        TeachingClassRepository classRepository = mock(TeachingClassRepository.class);
        var service = new AiKnowledgeGraphService(aiChatService, classRepository);
        TeachingClass teachingClass = new TeachingClass();
        teachingClass.setId(classId);
        teachingClass.setClassName(className);
        teachingClass.setSemester("2026 Spring");
        teachingClass.setCourseInfoJson(courseInfoJson);
        when(classRepository.findById(classId)).thenReturn(Optional.of(teachingClass));

        return new Fixture(service, aiChatService);
    }

    private MockMultipartFile material() {
        return new MockMultipartFile("file", "notes.txt", "text/plain",
                "Variables and basics".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void rejectsInventedQuotesDuplicateCodesAndPrerequisiteCycles() {
        var f = fixture(1L, "{}", "Class A");
        String cycle = """
            {"nodes":[{"name":"A","code":"A","sourceIndex":1,"quote":"Variables"},
                      {"name":"B","code":"B","sourceIndex":1,"quote":"basics"}],
             "edges":[{"sourceCode":"A","targetCode":"B","relationType":"PREREQUISITE"},
                      {"sourceCode":"B","targetCode":"A","relationType":"PREREQUISITE"}]}
            """;
        when(f.aiChatService.generateKnowledgeGraphDraft(contains("Variables")))
                .thenReturn(validDraftJson().replace("Variables", "Invented"), cycle.replace("\"B\"", "\"A\""), cycle);
        assertThatThrownBy(() -> f.service.generateDraft(1L, material())).hasMessageContaining("原文");
        assertThatThrownBy(() -> f.service.generateDraft(1L, material())).hasMessageContaining("结构");
        assertThatThrownBy(() -> f.service.generateDraft(1L, material())).hasMessageContaining("循环");
    }

    @Test
    void parentLinksArePreviewedAndCannotHideAContainmentCycle() {
        var f = fixture(1L, "{}", "Class A");
        String draft = """
                {"nodes":[{"name":"A","code":"A","sourceIndex":1,"quote":"Variables","level":0},
                          {"name":"B","code":"B","sourceIndex":1,"quote":"basics","level":1,"parentCode":"A"}],
                 "edges":[]}
                """;
        String reverse = """
                [{"sourceCode":"B","targetCode":"A","relationType":"CONTAINS"}]
                """;
        when(f.aiChatService.generateKnowledgeGraphDraft(contains("Variables")))
                .thenReturn(draft, draft.replace("[]", reverse));
        assertThat(f.service.generateDraft(1L, material()).edges()).singleElement()
                .satisfies(edge -> assertThat(edge.relationType()).isEqualTo("CONTAINS"));
        assertThatThrownBy(() -> f.service.generateDraft(1L, material())).hasMessageContaining("循环");
    }

    private String validDraftJson() {
        return """
                {"nodes":[{"name":"Root","code":"N1","description":"","difficulty":"BAD","sourceIndex":1,"quote":"Variables","level":0}],"edges":[]}
                """;
    }

    private record Fixture(AiKnowledgeGraphService service, AiChatService aiChatService) {
    }
}
