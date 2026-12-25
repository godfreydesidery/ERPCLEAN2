package com.erp.modules.gl.domain.dto;

import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /gl/periods/uid/{uid}/reopen} (G-32, owner ruling 2026-12-23).
 *
 * <p>Reopening a closed period needs a second person: a colleague who also holds the reopen
 * permission types their own username and password on the requester's screen. They are verified
 * server-side by the manager step-up check; no session or token is issued for them. The second
 * person may be neither the requester nor the user who closed the period. A root user may leave
 * both blank; the reopen is then recorded as a root reopen without a second person.
 */
public record ReopenPeriodRequest(
        @Size(max = 80, message = "The second person's username is too long.")
        String approverUsername,
        @Size(max = 200, message = "The second person's password is too long.")
        String approverPassword
) {
    /** Whether second-person credentials were supplied at all. */
    public boolean hasApprover() {
        return approverUsername != null && !approverUsername.isBlank()
                && approverPassword != null && !approverPassword.isEmpty();
    }
}
