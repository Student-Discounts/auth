package com.vk.studentdiscounts.user;

import com.vk.studentdiscounts.error.ApiException;
import com.vk.studentdiscounts.error.ErrorCode;
import com.vk.studentdiscounts.token.TokenClaims;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Профиль")
public class MeController {

    private final UserRepository users;

    private final StudentStatusAdapter studentStatus;

    public MeController(UserRepository users, StudentStatusAdapter studentStatus) {
        this.users = users;
        this.studentStatus = studentStatus;
    }

    @GetMapping
    @Operation(summary = "Свой профиль и роли")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return users.findById(TokenClaims.userId(jwt))
                .map(UserResponse::from)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
    }

    @GetMapping("/student-status")
    @Operation(summary = "Проверить свой статус студента")
    public StudentStatusAdapter.Result studentStatus(@AuthenticationPrincipal Jwt jwt) {
        return studentStatus.lookup(TokenClaims.userId(jwt));
    }
}
