package com.erp.api;

import com.erp.modules.notifications.domain.dto.AdjustSmsCreditRequest;
import com.erp.modules.notifications.domain.dto.DailyLimitRequest;
import com.erp.modules.notifications.domain.dto.PlatformSendingDto;
import com.erp.modules.notifications.domain.dto.SmsCreditDto;
import com.erp.modules.notifications.domain.dto.StopSendingRequest;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.service.PlatformSendingService;
import com.erp.modules.notifications.service.SmsCreditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The platform operator's usage view, daily limits and stops for sending. Root only. */
@RestController
@RequestMapping("/api/v1/platform/notification-sending/{channel}")
@Tag(name = "Notification accounts")
public class PlatformSendingController {

    private final PlatformSendingService sending;
    private final SmsCreditService smsCredit;

    public PlatformSendingController(PlatformSendingService sending, SmsCreditService smsCredit) {
        this.sending = sending;
        this.smsCredit = smsCredit;
    }

    @GetMapping("/tenants/uid/{uid}/credit")
    @Operation(summary = "One tenant's prepaid messages and their latest changes; SMS only")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public SmsCreditDto credit(@PathVariable NotificationChannel channel, @PathVariable String uid) {
        requireSms(channel);
        return smsCredit.of(uid);
    }

    @PostMapping("/tenants/uid/{uid}/credit/adjustments")
    @Operation(summary = "Correct a tenant's prepaid messages by hand, with a reason; SMS only")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public SmsCreditDto adjustCredit(@PathVariable NotificationChannel channel,
                                     @PathVariable String uid,
                                     @Valid @RequestBody AdjustSmsCreditRequest request) {
        requireSms(channel);
        return smsCredit.adjust(uid, request);
    }

    private static void requireSms(NotificationChannel channel) {
        if (channel != NotificationChannel.SMS) {
            throw new IllegalArgumentException("Only SMS is prepaid.");
        }
    }

    @GetMapping
    @Operation(summary = "What each tenant sent on a day (today by default), with limits and stops")
    @PreAuthorize("@perm.has('ORG.CREATE')")
    public PlatformSendingDto view(@PathVariable NotificationChannel channel,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return sending.view(channel, day);
    }

    @PutMapping("/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Stop or resume the channel for every tenant, their own accounts included")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void stopAll(@PathVariable NotificationChannel channel,
                        @Valid @RequestBody StopSendingRequest request) {
        sending.stop(channel, null, request.stopped(), request.reason());
    }

    @PutMapping("/limit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Set the daily limit for tenants without their own")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void limitAll(@PathVariable NotificationChannel channel,
                         @Valid @RequestBody DailyLimitRequest request) {
        sending.limit(channel, null, request.dailyLimit());
    }

    @PutMapping("/tenants/uid/{uid}/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Stop or resume one tenant's use of the platform's accounts")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void stopTenant(@PathVariable NotificationChannel channel, @PathVariable String uid,
                           @Valid @RequestBody StopSendingRequest request) {
        sending.stop(channel, uid, request.stopped(), request.reason());
    }

    @PutMapping("/tenants/uid/{uid}/limit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Set one tenant's daily limit; empty goes back to the default")
    @PreAuthorize("@perm.has('ORG.SUSPEND')")
    public void limitTenant(@PathVariable NotificationChannel channel, @PathVariable String uid,
                            @Valid @RequestBody DailyLimitRequest request) {
        sending.limit(channel, uid, request.dailyLimit());
    }
}
