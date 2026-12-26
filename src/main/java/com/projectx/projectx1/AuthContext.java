package com.projectx.projectx1;

import com.projectx.projectx1.dto.CurrentUser;

/**
 * Provides a static scope for the currently authenticated user.
 */
public final class AuthContext {
    public static final ScopedValue<CurrentUser> CURRENT_USER = ScopedValue.newInstance();

    private AuthContext() {
    }
}
