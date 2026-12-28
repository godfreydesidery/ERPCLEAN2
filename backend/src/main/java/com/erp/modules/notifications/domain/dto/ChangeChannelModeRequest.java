package com.erp.modules.notifications.domain.dto;

import com.erp.modules.notifications.domain.enums.ChannelMode;
import jakarta.validation.constraints.NotNull;

public record ChangeChannelModeRequest(@NotNull ChannelMode mode) {
}
