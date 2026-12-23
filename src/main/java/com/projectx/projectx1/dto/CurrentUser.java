package com.projectx.projectx1.dto;

import java.util.UUID;

public record CurrentUser(UUID id, String email, UserRole role) {
}
