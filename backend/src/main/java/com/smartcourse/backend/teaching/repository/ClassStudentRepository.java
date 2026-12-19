package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.FoundationStudent;
import com.smartcourse.backend.entity.StudentProfile;
import com.smartcourse.backend.entity.User;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassStudentRepository extends JpaRepository<ClassStudent, Long> {
    // 班级人数、名册、导出都忽略已删除账户，同一学生在同班仅计一次。
    String ACTIVE_MEMBERS = """
            from ClassStudent r
            join User u on u.id = r.studentId and u.deleted = false and u.userType = 'STUDENT'
            """;

    interface ClassSize {
        Long getClassId();
        Long getStudentCount();
    }

    interface RosterMember {
        User getAccount();
        ClassStudent getMembership();
        StudentProfile getProfile();
        FoundationStudent getFoundation();
    }

    @Query("select r.classId as classId, count(distinct u.id) as studentCount " + ACTIVE_MEMBERS + """
            where r.deleted = false and r.status = 'ACTIVE' and r.classId in ?1 group by r.classId
            """)
    List<ClassSize> classSizes(List<Long> classIds);

    @Query("""
            select u as account, r as membership, p as profile, f as foundation
            """ + ACTIVE_MEMBERS + """
            left join StudentProfile p on p.userId = u.id and p.deleted = false
            left join FoundationStudent f on f.studentNo = coalesce(p.studentNo, u.username)
              and f.deleted = false and f.status = 'ACTIVE'
            where r.deleted = false and r.status = 'ACTIVE' and r.classId in ?1 and (?2 is null or u.id = ?2)
            order by r.classId, r.id
            """)
    List<RosterMember> roster(List<Long> classIds, Long studentId);

    @Query("select r " + ACTIVE_MEMBERS + " where r.deleted = false and r.status = 'ACTIVE' and r.classId = ?1 order by r.id")
    List<ClassStudent> visibleMembers(Long classId);

    List<ClassStudent> findByClassId(Long classId);

    List<ClassStudent> findByClassIdAndDeletedFalse(Long classId);

    Optional<ClassStudent> findByClassIdAndStudentId(Long classId, Long studentId);

    Optional<ClassStudent> findByClassIdAndStudentIdAndDeletedFalse(Long classId, Long studentId);

    List<ClassStudent> findByStudentId(Long studentId);

    List<ClassStudent> findByStudentIdAndDeletedFalse(Long studentId);
}
