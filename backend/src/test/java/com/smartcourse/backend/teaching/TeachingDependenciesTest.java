package com.smartcourse.backend.teaching;

import com.smartcourse.backend.teaching.knowledge.GraphRevisions;
import com.smartcourse.backend.teaching.knowledge.NodeUsageQuery;
import com.smartcourse.backend.teaching.service.GraphImportService;
import com.smartcourse.backend.teaching.service.TeacherCourseAccess;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Check actual constructor dependencies, not package names in imports or nested DTOs. */
class TeachingDependenciesTest {
    private static Set<Class<?>> collaborators(Class<?> component) {
        return Arrays.stream(component.getDeclaredConstructors())
                .flatMap(constructor -> Arrays.stream(constructor.getParameterTypes()))
                .filter(type -> type.getPackageName().startsWith("com.smartcourse.backend.teaching."))
                .filter(type -> !type.getPackageName().equals("com.smartcourse.backend.teaching.repository"))
                .collect(Collectors.toSet());
    }

    @Test
    void ownershipAndVersionChecksDoNotCallBackIntoFeatures() {
        assertThat(collaborators(TeacherCourseAccess.class)).isEmpty();
        assertThat(collaborators(GraphRevisions.class)).isSubsetOf(TeacherCourseAccess.class);
    }

    @Test
    void usageProjectionReadsWithoutCallingImportOrAnotherFeatureWriter() {
        assertThat(collaborators(NodeUsageQuery.class)).isSubsetOf(TeacherCourseAccess.class, GraphRevisions.class);
        assertThat(collaborators(GraphImportService.class)).doesNotContain(NodeUsageQuery.class);
    }
}
