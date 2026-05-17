package com.daff.localrag.web.request;

import jakarta.validation.constraints.NotBlank;

public record IndexRepositoryRequest(
        @NotBlank(message = ValidationMessages.REPOSITORY_PATH_REQUIRED) String repoPath,
        @NotBlank(message = ValidationMessages.PROFILE_REQUIRED) String profile
) {
}
