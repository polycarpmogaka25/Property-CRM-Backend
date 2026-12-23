package com.projectx.projectx1;

import com.projectx.projectx1.dto.CurrentUser;

public final class AuthContext {
    public static final ScopedValue<CurrentUser> CURRENT_USER = ScopedValue.newInstance();

    private AuthContext() {
    }
}
