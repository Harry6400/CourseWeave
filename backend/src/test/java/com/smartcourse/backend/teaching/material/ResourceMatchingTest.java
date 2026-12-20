package com.smartcourse.backend.teaching.material;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.controller.EditionController;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateKnowledgeNodeRequest;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import com.smartcourse.backend.teaching.repository.TeachingClassRepository;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:graph_foundation;MODE=MySQL;DATABASE_TO_LOWER=TRUE",
        "file.upload-dir=target/teaching-test-uploads",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ResourceMatchingTest {
    @Autowired TeachingClassRepository classes;
    @Autowired GraphCommands graph;
    @Autowired EditionController uploads;
    @Autowired ResourceMatching matching;
    static final String AUTH = "Bearer user-42";

    @Test void reusesResultAndRejectsWrongOwnerAndSupersededEditions() {
        var row = new TeachingClass();
        row.setClassName("教学班");
        row.setCourseInfoJson("{\"courseName\":\"" + UUID.randomUUID() + "\"}");
        row.setTeacherId(42L);
        row.setStatus("OPEN");
        row.setSemester("秋");
        Long course = classes.saveAndFlush(row).getId();
        var file = new MockMultipartFile("file","lesson.txt","text/plain","CANARY groupby".getBytes(StandardCharsets.UTF_8));
        var doc = uploads.upload(AUTH,course,"讲义","DOC",null,null,null,null,null,true,true,false,file,null).getData();
        assertThat(doc.hits()).isEmpty();
        graph.createNode(AUTH,new CreateKnowledgeNodeRequest(course,null,"groupby","A",null,"基础",null,null),0L);
        var result = matching.extract(AUTH,course,doc.id(),doc.version());
        assertThat(result.getResultJson()).contains("nodeId").doesNotContain("CANARY");
        assertThat(matching.extract(AUTH,null,doc.id(),null).getId()).isEqualTo(result.getId());
        var fresh = uploads.get(AUTH,course,doc.id()).getData();
        assertThat(fresh.hits()).hasSize(1);
        assertThat(fresh.confirmed()).isEmpty();
        assertThatThrownBy(()->matching.extract(AUTH,course+1,doc.id(),null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(()->matching.get("Bearer user-9",course,result.getId())).isInstanceOf(BusinessException.class);
        uploads.upload(AUTH,course,"新版","DOC",doc.id(),null,null,null,null,true,true,false,file,null);
        assertThatThrownBy(()->matching.get(AUTH,course,result.getId())).isInstanceOf(BusinessException.class);
    }
}
