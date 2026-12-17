package com.actify.invoice.dto;

import com.actify.invoice.user.Role;

/** Holds the input used by the separate role, display name and account status updates. */
public class UserUpdateRequest {

    private Role role;
    private Boolean enabled;
    private String displayName;

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
}
