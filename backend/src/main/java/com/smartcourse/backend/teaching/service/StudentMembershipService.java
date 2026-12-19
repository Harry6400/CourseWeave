package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.common.BusinessException;
import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.StudentProfile;
import com.smartcourse.backend.entity.TeachingClass;
import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.repository.FoundationStudentRepository;
import com.smartcourse.backend.repository.StudentProfileRepository;
import com.smartcourse.backend.repository.UserRepository;
import com.smartcourse.backend.service.FoundationDataService;
import com.smartcourse.backend.teaching.dto.TeachingRequests.CreateTeacherStudentRequest;
import com.smartcourse.backend.teaching.repository.ClassStudentRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Called after the teacher's target class has been locked. Only enrollment is local to the class. */
@Service
public class StudentMembershipService {
    private final ClassStudentRepository memberships;
    private final UserRepository users;
    private final StudentProfileRepository profiles;
    private final FoundationStudentRepository foundation;
    private final FoundationDataService data;
    private final PasswordEncoder encoder;

    public StudentMembershipService(ClassStudentRepository memberships, UserRepository users,
            StudentProfileRepository profiles, FoundationStudentRepository foundation,
            FoundationDataService data, PasswordEncoder encoder) {
        this.memberships = memberships;
        this.users = users;
        this.profiles = profiles;
        this.foundation = foundation;
        this.data = data;
        this.encoder = encoder;
    }

    /** A rejected row must not create a user or change a shared profile. */
    public ClassStudent enroll(TeachingClass target, CreateTeacherStudentRequest request) {
        String number = field(request.studentNo(), 64, "学号");
        String name = field(request.name(), 64, "姓名");
        if (number.isBlank() || name.isBlank()) throw new BusinessException(400, "请填写姓名与学号");
        String email = field(request.email(), 128, "邮箱");
        String school = field(request.school(), 128, "学校");
        String department = field(request.college(), 128, "学院");
        String major = field(request.major(), 128, "专业");

        StudentProfile profile = profiles.findByStudentNoAndDeletedFalse(number).orElse(null);
        User byUsername = users.findByUsernameAndDeletedFalse(number).orElse(null);
        var entry = foundation.findByStudentNoAndDeletedFalse(number).orElse(null);
        if (entry != null && !"ACTIVE".equals(entry.getStatus())) throw new BusinessException(409, "基础学生已停用");
        if (profile != null || byUsername != null) {
            User account = profile == null ? byUsername : users.findByIdAndDeletedFalse(profile.getUserId()).orElse(null);
            if (account == null || !"STUDENT".equals(account.getUserType())
                    || (!"ENABLED".equals(account.getStatus()) && !"INVITED".equals(account.getStatus()))
                    || (byUsername != null && !byUsername.getId().equals(account.getId()))
                    || (entry != null && entry.getBoundUserId() != null && !entry.getBoundUserId().equals(account.getId()))
                    || !name.equals(account.getRealName())) {
                throw new BusinessException(409, "学号与已有账号不符，请核对学号与姓名");
            }
            if (profile == null) {
                throw new BusinessException(409, "已有账号缺少对应学籍，请先核对");
            }
            return join(target, account);
        }
        if (entry != null) {
            if (!name.equals(entry.getRealName()) || entry.getBoundUserId() != null) {
                throw new BusinessException(409, "学号与基础学生库记录不符");
            }
            return join(target, data.resolveOrCreateStudentUser(entry.getId()));
        }

        // Same invite/registration path as the foundation library. Do not issue a shared password.
        boolean invited = request.password() == null || request.password().isBlank();
        User user = new User();
        user.setUsername(number);
        user.setRealName(name);
        user.setUserType("STUDENT");
        user.setEmail(email);
        user.setAvatarUrl("");
        user.setStatus(invited ? "INVITED" : "ENABLED");
        user.setPasswordHash(encoder.encode(invited ? UUID.randomUUID().toString() : request.password()));
        User saved = users.save(user);
        var newProfile = new StudentProfile();
        newProfile.setUserId(saved.getId());
        newProfile.setStudentNo(number);
        newProfile.setSchool(school.isBlank() ? "东北大学" : school);
        newProfile.setDepartment(department);
        newProfile.setMajor(major);
        profiles.save(newProfile);
        return join(target, saved);
    }

    public User existingUser(Long id) {
        return users.findByIdAndDeletedFalse(id)
                .filter(user -> "STUDENT".equals(user.getUserType()))
                .filter(user -> "ENABLED".equals(user.getStatus()) || "INVITED".equals(user.getStatus()))
                .orElseThrow(() -> new BusinessException(404, "学生不存在或账号已停用"));
    }

    public User foundationUser(Long id) {
        var entry = foundation.findById(id)
                .filter(item -> !item.getDeleted() && "ACTIVE".equals(item.getStatus()))
                .orElseThrow(() -> new BusinessException(404, "基础学生不存在或已停用"));
        var profile = profiles.findByStudentNoAndDeletedFalse(entry.getStudentNo()).orElse(null);
        var account = users.findByUsernameAndDeletedFalse(entry.getStudentNo()).orElse(null);
        if (profile == null) {
            if (entry.getBoundUserId() != null || account != null) {
                throw new BusinessException(409, "基础学生与账号的学籍信息不一致，请先核对");
            }
            return data.resolveOrCreateStudentUser(id);
        }
        // 已注册学生只新增教学班关系，不用基础库中的旧专业或院系覆盖个人档案。
        User user = existingUser(profile.getUserId());
        if ((entry.getBoundUserId() != null && !entry.getBoundUserId().equals(user.getId()))
                || (account != null && !account.getId().equals(user.getId()))) {
            throw new BusinessException(409, "学号与已绑定账号不一致");
        }
        return user;
    }

    public ClassStudent join(TeachingClass target, User user) {
        if (memberships.findByClassIdAndStudentIdAndDeletedFalse(target.getId(), user.getId()).isPresent()) {
            throw new BusinessException(409, "学生已在该班");
        }
        var relation = new ClassStudent();
        relation.setClassId(target.getId());
        relation.setStudentId(user.getId());
        relation.setStatus("ACTIVE");
        relation.setJoinedAt(LocalDateTime.now());
        return memberships.save(relation);
    }

    private String field(String value, int maxLength, String name) {
        String text = value == null ? "" : value.strip();
        if (text.length() > maxLength) throw new BusinessException(400, name + "过长");
        return text;
    }
}
