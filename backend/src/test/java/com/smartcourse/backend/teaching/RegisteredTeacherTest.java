package com.smartcourse.backend.teaching;

import com.smartcourse.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

/** Each scenario exercises the same enabled-account check as a real teacher request. */
public abstract class RegisteredTeacherTest {
    @Autowired private UserRepository accounts;
    protected long teacherId;
    protected String teacherAuth;

    @BeforeEach
    protected void registerTeacher() {
        teacherId = anotherTeacher();
        teacherAuth = "Bearer user-" + teacherId;
    }

    protected long anotherTeacher() {
        return TeacherFixture.registered(accounts).getId();
    }
}
