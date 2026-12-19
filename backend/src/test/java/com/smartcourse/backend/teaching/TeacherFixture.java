package com.smartcourse.backend.teaching;

import com.smartcourse.backend.entity.User;
import com.smartcourse.backend.repository.UserRepository;
import java.util.UUID;

public final class TeacherFixture {
    private TeacherFixture() {}

    public static User registered(UserRepository users) {
        User teacher = new User();
        teacher.setUsername(UUID.randomUUID().toString());
        teacher.setRealName("示例教师");
        teacher.setUserType("TEACHER");
        teacher.setStatus("ENABLED");
        teacher.setPasswordHash("unused");
        return users.saveAndFlush(teacher);
    }
}
