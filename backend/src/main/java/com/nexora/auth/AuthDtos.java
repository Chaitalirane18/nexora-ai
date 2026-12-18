package com.nexora.auth;

import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record Register(@NotBlank @Size(max = 160) String fullName, @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String password,
            @NotBlank @Size(max = 160) String organizationName) {}
    public record Login(@NotBlank @Email String email, @NotBlank String password) {}
    public record Forgot(@NotBlank @Email String email) {}
    public record Reset(@NotBlank String token, @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String password) {}
    public record AcceptInvitation(@NotBlank String token, @Size(max = 160) String fullName,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String password) {}
    public record SwitchOrg(@NotNull UUID organizationId) {}
    public record NewOrg(@NotBlank @Size(max = 160) String name) {}
    public record ChangePassword(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 72) String newPassword) {}
    public record UpdateProfile(@NotBlank @Size(max = 160) String fullName, @Size(max = 40) String phone) {}

    public record OrgSummary(UUID id, String name, String currency, String role) {}
    public record Me(UUID id, String email, String fullName, String phone, UUID organizationId, String role,
            Set<String> permissions, List<OrgSummary> organizations) {}
    public record TokenResponse(String accessToken) {}
    public record Session(String accessToken, String refreshToken) {}
}
