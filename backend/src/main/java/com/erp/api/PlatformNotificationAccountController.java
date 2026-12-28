package com.erp.api;

import com.erp.modules.notifications.domain.dto.ChangeAccountStatusRequest;
import com.erp.modules.notifications.domain.dto.NotificationAccountDto;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto;
import com.erp.modules.notifications.domain.dto.SaveNotificationAccountRequest;
import com.erp.modules.notifications.domain.dto.TestAccountRequest;
import com.erp.modules.notifications.domain.dto.TestAccountResultDto;
import com.erp.modules.notifications.service.NotificationAccountService;
import com.erp.modules.notifications.service.NotificationAccountService.Owner;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The platform operator's sending accounts, used by tenants without their own. Root only. */
@RestController
@RequestMapping("/api/v1/platform/notification-accounts")
@Tag(name = "Notification accounts")
public class PlatformNotificationAccountController {

    private final NotificationAccountService accounts;

    public PlatformNotificationAccountController(NotificationAccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    @Operation(summary = "The accounts, without their passwords")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public NotificationAccountsDto list() {
        return accounts.list(Owner.PLATFORM);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add an account")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public NotificationAccountDto add(@Valid @RequestBody SaveNotificationAccountRequest request) {
        return accounts.add(Owner.PLATFORM, request);
    }

    @PutMapping("/uid/{uid}")
    @Operation(summary = "Change an account; new connection details need a new test")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public NotificationAccountDto change(@PathVariable String uid,
                                         @Valid @RequestBody SaveNotificationAccountRequest request) {
        return accounts.change(Owner.PLATFORM, uid, request);
    }

    @PutMapping("/uid/{uid}/status")
    @Operation(summary = "Turn an account on or off, or archive it")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public NotificationAccountDto changeStatus(@PathVariable String uid,
                                               @Valid @RequestBody ChangeAccountStatusRequest request) {
        return accounts.changeStatus(Owner.PLATFORM, uid, request.status());
    }

    @PostMapping("/uid/{uid}/test")
    @Operation(summary = "Send a test message through the account")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public TestAccountResultDto test(@PathVariable String uid,
                                     @Valid @RequestBody TestAccountRequest request) {
        return accounts.test(Owner.PLATFORM, uid, request.to());
    }
}
