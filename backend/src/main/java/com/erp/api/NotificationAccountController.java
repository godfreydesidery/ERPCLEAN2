package com.erp.api;

import com.erp.modules.notifications.domain.dto.ChangeChannelModeRequest;
import com.erp.modules.notifications.domain.dto.ChangeAccountStatusRequest;
import com.erp.modules.notifications.domain.dto.DailyLimitRequest;
import com.erp.modules.notifications.domain.dto.NotificationAccountDto;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto;
import com.erp.modules.notifications.domain.dto.SaveNotificationAccountRequest;
import com.erp.modules.notifications.domain.dto.TestAccountRequest;
import com.erp.modules.notifications.domain.dto.TestAccountResultDto;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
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

/** A tenant's own sending accounts and its choice per channel. Always the caller's own tenant. */
@RestController
@RequestMapping("/api/v1/notification-accounts")
@Tag(name = "Notification accounts")
public class NotificationAccountController {

    private final NotificationAccountService accounts;

    public NotificationAccountController(NotificationAccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    @Operation(summary = "The accounts, without their passwords")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public NotificationAccountsDto list() {
        return accounts.list(Owner.TENANT);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add an account")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public NotificationAccountDto add(@Valid @RequestBody SaveNotificationAccountRequest request) {
        return accounts.add(Owner.TENANT, request);
    }

    @PutMapping("/uid/{uid}")
    @Operation(summary = "Change an account; new connection details need a new test")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public NotificationAccountDto change(@PathVariable String uid,
                                         @Valid @RequestBody SaveNotificationAccountRequest request) {
        return accounts.change(Owner.TENANT, uid, request);
    }

    @PutMapping("/uid/{uid}/status")
    @Operation(summary = "Turn an account on or off, or archive it")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public NotificationAccountDto changeStatus(@PathVariable String uid,
                                               @Valid @RequestBody ChangeAccountStatusRequest request) {
        return accounts.changeStatus(Owner.TENANT, uid, request.status());
    }

    @PostMapping("/uid/{uid}/test")
    @Operation(summary = "Send a test message through the account")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public TestAccountResultDto test(@PathVariable String uid,
                                     @Valid @RequestBody TestAccountRequest request) {
        return accounts.test(Owner.TENANT, uid, request.to());
    }

    @PutMapping("/channels/{channel}")
    @Operation(summary = "Choose whose account a channel uses: off, the platform's or your own")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public NotificationAccountsDto chooseChannel(@PathVariable NotificationChannel channel,
                                                 @Valid @RequestBody ChangeChannelModeRequest request) {
        return accounts.chooseChannel(channel, request.mode());
    }

    @PutMapping("/channels/{channel}/limit")
    @Operation(summary = "Set the daily limit of your own accounts; empty goes back to the default")
    @PreAuthorize("@perm.has('NOTIFICATION.PROVIDER.MANAGE')")
    public NotificationAccountsDto limitOwn(@PathVariable NotificationChannel channel,
                                            @Valid @RequestBody DailyLimitRequest request) {
        return accounts.limitOwn(channel, request.dailyLimit());
    }
}
