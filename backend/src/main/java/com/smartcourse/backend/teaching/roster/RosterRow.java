package com.smartcourse.backend.teaching.roster;

import com.smartcourse.backend.entity.ClassStudent;
import com.smartcourse.backend.entity.FoundationStudent;
import com.smartcourse.backend.entity.StudentProfile;
import java.time.LocalDateTime;

/** 名单只读取账号的展示字段，避免批量加载口令、头像等无关字段。 */
public record RosterRow(ClassStudent relation, String username, String realName, String email,
                        String accountStatus, LocalDateTime lastLoginAt, StudentProfile profile, FoundationStudent foundation) {
}
