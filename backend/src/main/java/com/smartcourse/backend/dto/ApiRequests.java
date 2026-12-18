package com.smartcourse.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class ApiRequests {

    private ApiRequests() {
    }

    public record SendVerificationCodeRequest(
            @Schema(description = "邮箱", example = "student001@example.com") String email,
            @Schema(description = "验证码用途：REGISTER 或 RESET_PASSWORD", example = "REGISTER") String purpose
    ) {
    }

    public record LoginRequest(
            @Schema(description = "账号", example = "teacher001") String username,
            @Schema(description = "密码", example = "123456") String password
    ) {
    }

    public record RegisterRequest(
            @Schema(description = "用户类型：TEACHER 或 STUDENT", example = "STUDENT") String userType,
            @Schema(description = "学校", example = "文栖大学") String school,
            @Schema(description = "学号，学生注册必填", example = "student001") String studentNo,
            @Schema(description = "教师工号，教师注册可填", example = "teacher001") String teacherNo,
            @Schema(description = "邮箱", example = "student001@example.com") String email,
            @Schema(description = "邮箱验证码", example = "123456") String code,
            @Schema(description = "密码", example = "123456") String password,
            @Schema(description = "确认密码", example = "123456") String confirmPassword,
            @Schema(description = "真实姓名，可选；未传时使用学号/工号作为展示名", example = "张三") String realName
    ) {
    }

    public record ChangePasswordRequest(
            @Schema(description = "当前密码", example = "123456") String oldPassword,
            @Schema(description = "新密码", example = "654321") String newPassword,
            @Schema(description = "确认新密码", example = "654321") String confirmPassword
    ) {
    }

    public record ResetPasswordRequest(
            @Schema(description = "邮箱", example = "student001@example.com") String email,
            @Schema(description = "邮箱验证码", example = "123456") String code,
            @Schema(description = "新密码", example = "654321") String password,
            @Schema(description = "确认新密码", example = "654321") String confirmPassword
    ) {
    }

    public record UpdateProfileRequest(
            @Schema(description = "真实姓名") String realName,
            @Schema(description = "邮箱") String email,
            @Schema(description = "邮箱验证码，仅更换邮箱时必填") String emailCode,
            @Schema(description = "头像地址") String avatarUrl,
            @Schema(description = "学校") String school,
            @Schema(description = "院系，教师可填") String department,
            @Schema(description = "职称/年级，教师可填") String title
    ) {
    }
}
