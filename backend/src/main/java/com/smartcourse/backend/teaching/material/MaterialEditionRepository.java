package com.smartcourse.backend.teaching.material;

import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaterialEditionRepository extends JpaRepository<MaterialEdition,Long> {
    interface Info {
        Long getId();
        String getAudience();
        int getRevision();
        Long getPreviousId();
        Long getLockVersion();
        Long getCitationVersion();
        Boolean getDeleted();
        Boolean getRetired();
        Boolean getManaged();
        String getFileName();
    }
    @Query("""
            select e.id as id, e.audience as audience, e.revision as revision, e.previousId as previousId,
                   e.lockVersion as lockVersion, e.citationVersion as citationVersion, f.deleted as deleted,
                   e.retired as retired, f.fileName as fileName, (e.originalKey is not null) as managed
              from MaterialEdition e, CourseResource f, TeachingClass c
             where e.courseId = ?1 and e.id = f.id and e.courseId = f.classId
               and c.id = e.courseId and c.teacherId = f.uploaderId
             order by e.id
            """)
    List<Info> findByCourseId(Long courseId);
    @Query("select m.originalKey from MaterialEdition m where m.id = ?1 and m.courseId = ?2")
    String diskKey(Long id, Long courseId);

    interface AttachmentRow {
        Long getId();
        Long getClassId();
        String getTitle();
        String getFileName();
        String getFileType();
        Integer getRevision();
        String getAudience();
        String getPurpose();
        String getConfirmed();
        Long getLockVersion();
    }

    /** A review needs the approved passages only, never unconfirmed hits, change history or storage keys. */
    @Query("""
            select f.id as id, f.classId as classId, f.resourceTitle as title, f.fileName as fileName, f.resourceType as fileType,
                   e.revision as revision, e.audience as audience, e.purpose as purpose,
                   e.confirmed as confirmed, coalesce(e.citationVersion, e.lockVersion) as lockVersion
              from CourseResource f left join MaterialEdition e on e.id = f.id
             where f.id in ?1 and f.uploaderId = ?3 and f.deleted = false
               and ((e.id is null and f.classId in (?2, ?4)) or (f.classId = ?2 and e.courseId = ?2))
            """)
    List<AttachmentRow> currentAttachments(Set<Long> ids, Long courseId, Long teacherId, Long classId);
}
