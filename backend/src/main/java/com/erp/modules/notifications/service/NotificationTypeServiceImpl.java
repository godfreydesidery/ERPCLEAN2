package com.erp.modules.notifications.service;

import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Role;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.RoleRepository;
import com.erp.modules.iam.repository.UserRoleRepository;
import com.erp.modules.notifications.domain.dto.AlertRecipientOptionsDto;
import com.erp.modules.notifications.domain.dto.AlertRecipientOptionsDto.RoleOption;
import com.erp.modules.notifications.domain.dto.AlertRecipientOptionsDto.UserOption;
import com.erp.modules.notifications.domain.dto.NotificationTypeDto;
import com.erp.modules.notifications.domain.dto.SaveAlertSettingsRequest;
import com.erp.modules.notifications.domain.dto.SetCompanyTypeStateRequest;
import com.erp.modules.notifications.domain.entity.NotificationType;
import com.erp.modules.notifications.domain.entity.NotificationTypeRecipient;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.repository.NotificationTypeRecipientRepository;
import com.erp.modules.notifications.repository.NotificationTypeRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.NotFoundException;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Type catalogue read, the audited per-company toggle (ADR-0024 D-11, NFR-NOTIF-03), and each
 * alert's email, required flag and recipients.
 */
@Service
@Transactional
public class NotificationTypeServiceImpl implements NotificationTypeService {

    private final NotificationTypeRepository          types;
    private final NotificationTypeRecipientRepository recipients;
    private final RoleRepository                      roles;
    private final AppUserRepository                   users;
    private final UserRoleRepository                  userRoles;
    private final CompanyRepository                   companies;
    private final AuditService                        audit;

    public NotificationTypeServiceImpl(NotificationTypeRepository types,
                                       NotificationTypeRecipientRepository recipients,
                                       RoleRepository roles,
                                       AppUserRepository users,
                                       UserRoleRepository userRoles,
                                       CompanyRepository companies,
                                       AuditService audit) {
        this.types = types;
        this.recipients = recipients;
        this.roles = roles;
        this.users = users;
        this.userRoles = userRoles;
        this.companies = companies;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationTypeDto> listForCompany(Long companyId) {
        return toDtos(types.findByCompanyId(companyId));
    }

    @Override
    public NotificationTypeDto setCompanyTypeState(String typeKey, Long companyId,
                                                    SetCompanyTypeStateRequest req, Long actorId) {
        NotificationType type = type(typeKey, companyId);
        type.setCompanyEnabled(req.enabled());
        type.touch(Instant.now(), actorId);
        types.save(type);

        audit.record(AuditEvent.of(AuditActions.NOTIFICATION_TYPE_TOGGLE,
                                   "notification_types", type.getId(), type.getUid())
                .detail(Map.of("typeKey", typeKey,
                               "companyId", String.valueOf(companyId),
                               "enabled", String.valueOf(req.enabled()))));

        return toDto(type);
    }

    @Override
    public NotificationTypeDto saveSettings(String typeKey, Long companyId,
                                            SaveAlertSettingsRequest req, Long actorId) {
        NotificationType type = type(typeKey, companyId);
        if (req.email() && !EmailAlerts.sentAtOnce(typeKey)) {
            throw new IllegalArgumentException("This alert cannot be sent by email yet.");
        }
        AlertRecipientOptionsDto options = recipientOptions(typeKey, companyId);
        Set<String> roleUids = allowed(req.emailRoleUids(),
                options.roles().stream().map(RoleOption::uid).toList());
        Set<String> userUids = allowed(req.emailUserUids(),
                options.users().stream().map(UserOption::uid).toList());

        type.setRequired(req.required());
        type.setDefaultChannels(req.email()
                ? NotificationChannel.IN_APP.name() + "," + NotificationChannel.EMAIL.name()
                : NotificationChannel.IN_APP.name());
        type.touch(Instant.now(), actorId);
        types.save(type);

        recipients.deleteFor(type.getId(), NotificationChannel.EMAIL);
        if (!roleUids.isEmpty()) {
            possibleRoles(type).stream().filter(r -> roleUids.contains(r.getUid()))
                    .forEach(r -> recipients.save(NotificationTypeRecipient.role(
                            type.getId(), NotificationChannel.EMAIL, r.getId(), actorId)));
        }
        if (!userUids.isEmpty()) {
            possibleUsers(type).stream().filter(u -> userUids.contains(u.getUid()))
                    .forEach(u -> recipients.save(NotificationTypeRecipient.user(
                            type.getId(), NotificationChannel.EMAIL, u.getId(), actorId)));
        }
        recipients.flush();

        audit.record(AuditEvent.of(AuditActions.NOTIFICATION_TYPE_SETTINGS,
                                   "notification_types", type.getId(), type.getUid())
                .detail(Map.of("typeKey", typeKey,
                               "companyId", String.valueOf(companyId),
                               "email", String.valueOf(req.email()),
                               "required", String.valueOf(req.required()),
                               "roles", String.valueOf(roleUids.size()),
                               "users", String.valueOf(userUids.size()))));
        return toDto(type);
    }

    @Override
    @Transactional(readOnly = true)
    public AlertRecipientOptionsDto recipientOptions(String typeKey, Long companyId) {
        NotificationType type = type(typeKey, companyId);
        return new AlertRecipientOptionsDto(
                possibleRoles(type).stream()
                        .map(r -> new RoleOption(r.getUid(), r.getName())).toList(),
                possibleUsers(type).stream()
                        .map(u -> new UserOption(u.getUid(), u.getDisplayName(),
                                u.getEmail() != null && !u.getEmail().isBlank())).toList());
    }

    private NotificationType type(String typeKey, Long companyId) {
        return types.findByCompanyIdAndTypeKey(companyId, typeKey)
                .orElseThrow(() -> new NotFoundException("Notification type not found."));
    }

    /** Only roles and people who already hold the alert's permission can be chosen. */
    private List<Role> possibleRoles(NotificationType type) {
        Long organisationId = companies.findOrganisationIdById(type.getCompanyId()).orElse(null);
        return roles.findVisibleWithPermission(type.getAudiencePermission(), organisationId);
    }

    private List<AppUser> possibleUsers(NotificationType type) {
        return users.findAllById(userRoles.findUserIdsWithPermissionInCompany(
                        type.getCompanyId(), type.getAudiencePermission())).stream()
                .filter(AppUser::isActive)
                .sorted(Comparator.comparing(AppUser::getDisplayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static Set<String> allowed(List<String> wanted, Collection<String> possible) {
        Set<String> result = wanted == null ? Set.of() : Set.copyOf(wanted);
        if (!possible.containsAll(result)) {
            throw new IllegalArgumentException("One of the chosen people or roles cannot receive "
                    + "this alert. Reload the page and choose again.");
        }
        return result;
    }

    private NotificationTypeDto toDto(NotificationType type) {
        return toDtos(List.of(type)).get(0);
    }

    private List<NotificationTypeDto> toDtos(List<NotificationType> rows) {
        List<NotificationTypeRecipient> chosen = rows.isEmpty() ? List.of()
                : recipients.findByNotificationTypeIdIn(
                        rows.stream().map(NotificationType::getId).toList()).stream()
                .filter(r -> r.getChannel() == NotificationChannel.EMAIL).toList();
        Map<Long, String> roleUids = roles.findAllById(ids(chosen, NotificationTypeRecipient::getRoleId))
                .stream().collect(Collectors.toMap(Role::getId, Role::getUid));
        Map<Long, String> userUids = users.findAllById(ids(chosen, NotificationTypeRecipient::getUserId))
                .stream().collect(Collectors.toMap(AppUser::getId, AppUser::getUid));
        return rows.stream().map(t -> new NotificationTypeDto(
                t.getId(), t.getUid(), t.getCompanyId(), t.getTypeKey(),
                t.getDisplayName(), t.getDescription(), t.getAudiencePermission(),
                t.isBranchScoped(), t.getDefaultChannels(), t.getSeverity(),
                t.getTitleTemplate(), t.getBodyTemplate(), t.getLinkRouteTemplate(),
                t.isCompanyEnabled(), t.getStatus().name(), t.isRequired(),
                EmailAlerts.sentAtOnce(t.getTypeKey()),
                uidsOf(t, chosen, NotificationTypeRecipient::getRoleId, roleUids),
                uidsOf(t, chosen, NotificationTypeRecipient::getUserId, userUids))).toList();
    }

    private static List<Long> ids(List<NotificationTypeRecipient> rows,
                                  Function<NotificationTypeRecipient, Long> id) {
        return rows.stream().map(id).filter(Objects::nonNull).distinct().toList();
    }

    private static List<String> uidsOf(NotificationType type, List<NotificationTypeRecipient> rows,
                                       Function<NotificationTypeRecipient, Long> id,
                                       Map<Long, String> uids) {
        return rows.stream().filter(r -> r.getNotificationTypeId().equals(type.getId()))
                .map(id).filter(Objects::nonNull).map(uids::get).filter(Objects::nonNull).toList();
    }
}
