package com.erp.modules.notifications.service;

import com.erp.modules.notifications.domain.dto.NotificationAccountDto;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto;
import com.erp.modules.notifications.domain.dto.SaveNotificationAccountRequest;
import com.erp.modules.notifications.domain.dto.TestAccountResultDto;
import com.erp.modules.notifications.domain.enums.ChannelMode;
import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;

/**
 * Sending accounts and their credentials. {@link Owner#TENANT} always means the caller's own tenant;
 * {@link Owner#PLATFORM} means the platform operator's accounts, for root only.
 */
public interface NotificationAccountService {

    enum Owner {
        TENANT,
        PLATFORM
    }

    NotificationAccountsDto list(Owner owner);

    NotificationAccountDto add(Owner owner, SaveNotificationAccountRequest request);

    NotificationAccountDto change(Owner owner, String uid, SaveNotificationAccountRequest request);

    NotificationAccountDto changeStatus(Owner owner, String uid, NotificationAccountStatus status);

    TestAccountResultDto test(Owner owner, String uid, String to);

    /** The caller's tenant chooses whose account a channel uses. */
    NotificationAccountsDto chooseChannel(NotificationChannel channel, ChannelMode mode);

    /** Messages a day through the tenant's own accounts; null goes back to the default. */
    NotificationAccountsDto limitOwn(NotificationChannel channel, Integer dailyLimit);
}
