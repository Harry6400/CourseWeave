package com.smartcourse.backend.teaching.repository;

import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.teaching.roster.RosterRow;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClassStudentRepository extends JpaRepository<ClassStudent, Long> {
    interface Size {
        Long getGroupId();
        long getAmount();
    }

    interface EnrolledClass {
        TeachingClass getClassroom();
        String getTeacherName();
    }

    String MEMBERS = """
            from ClassStudent c join User u on u.id=c.studentId
            where c.deleted=false and u.deleted=false and u.userType='STUDENT'
            """;
    String IN_SCOPE = MEMBERS + " and c.classId in ?1 ";

    @Query("select c.classId as groupId, count(distinct c.studentId) as amount " + IN_SCOPE + "group by c.classId")
    List<Size> studentCounts(List<Long> ids);

    @Query("select count(distinct c.studentId) " + IN_SCOPE)
    long distinctStudents(List<Long> classIds);

    // 先按学生分页，再读取这一页的所有班级归属，避免跨班学生被切分到不同页。
    @Query("select c.studentId " + IN_SCOPE + "group by c.studentId order by min(c.classId), c.studentId")
    List<Long> studentIds(List<Long> classIds, Pageable page);

    String ROSTER = """
            select new com.smartcourse.backend.teaching.roster.RosterRow(
                c, u.username, u.realName, u.email, u.lastLoginAt, p, f)
            from ClassStudent c
            join User u on u.id=c.studentId and u.deleted=false and u.userType='STUDENT'
            left join StudentProfile p on p.userId=u.id and p.deleted=false
            left join FoundationStudent f on f.studentNo=coalesce(nullif(trim(p.studentNo),''),trim(u.username))
                and f.deleted=false and (f.status='ACTIVE' or f.status is null)
            where c.deleted=false and c.classId in ?1
            """;
    String ROSTER_ORDER = " order by c.classId, c.studentId, c.id";

    @Query(ROSTER + " and c.studentId in ?2" + ROSTER_ORDER)
    List<RosterRow> rosterPage(List<Long> classIds, List<Long> studentIds);

    @Query(ROSTER + ROSTER_ORDER)
    List<RosterRow> rosterRows(List<Long> classIds);

    @Query("select r from ClassStudent r where r.id in (select min(c.id) " + MEMBERS
            + " and c.classId=?1 group by c.studentId) order by r.id")
    List<ClassStudent> pageMembers(Long classId, Pageable page);

    @Query("""
            select t as classroom, coalesce(teacher.realName, teacher.username) as teacherName
            from TeachingClass t left join User teacher on teacher.id=t.teacherId and teacher.deleted=false
            where t.deleted=false and t.id in (select c.classId
            """ + MEMBERS + " and c.studentId=?1) order by t.id")
    List<EnrolledClass> enrolledClasses(Long studentId);

    List<ClassStudent> findByClassId(Long classId);

    List<ClassStudent> findByClassIdAndDeletedFalse(Long classId);

    Optional<ClassStudent> findByClassIdAndStudentId(Long classId, Long studentId);

    Optional<ClassStudent> findByClassIdAndStudentIdAndDeletedFalse(Long classId, Long studentId);

    List<ClassStudent> findByStudentId(Long studentId);

    List<ClassStudent> findByStudentIdAndDeletedFalse(Long studentId);
}
