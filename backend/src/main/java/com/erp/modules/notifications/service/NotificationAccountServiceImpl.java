package com.erp.modules.notifications.service;

import com.erp.modules.iam.domain.entity.Company;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.iam.repository.UserRoleRepository;
import com.erp.modules.notifications.domain.dto.NotificationAccountDto;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto.ChannelChoice;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto.Provider;
import com.erp.modules.notifications.domain.dto.NotificationAccountsDto.ProviderField;
import com.erp.modules.notifications.domain.dto.SaveNotificationAccountRequest;
import com.erp.modules.notifications.domain.dto.TestAccountResultDto;
import com.erp.modules.notifications.domain.entity.NotificationAccount;
import com.erp.modules.notifications.domain.entity.NotificationChannelSetting;
import com.erp.modules.notifications.domain.enums.ChannelMode;
import com.erp.modules.notifications.domain.enums.NotificationAccountStatus;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.repository.NotificationAccountRepository;
import com.erp.modules.notifications.repository.NotificationChannelSettingRepository;
import com.erp.modules.notifications.service.channel.AccountSecrets;
import com.erp.modules.notifications.service.channel.ChannelAdapter;
import com.erp.modules.notifications.service.channel.ChannelAdapter.Field;
import com.erp.modules.notifications.service.channel.ChannelAdapter.OutboundMessage;
import com.erp.modules.notifications.service.channel.SendingRoutes;
import com.erp.modules.notifications.service.channel.Mailer;
import com.erp.modules.notifications.service.channel.SendFailure;
import com.erp.modules.notifications.service.channel.SendingCredits;
import com.erp.modules.notifications.service.channel.SendingLimits;
import com.erp.modules.notifications.service.channel.SmtpAdapter;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.domain.MasterStatus;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Scope rules: the tenant comes from the caller, never from the request. The tenant's shared
 * accounts and its choice per channel change every company of the tenant, so changing them takes
 * the permission in every active company. A company's own account takes it in that company only.
 */
@Service
public class NotificationAccountServiceImpl implements NotificationAccountService {

    static final String PERMISSION = "NOTIFICATION.PROVIDER.MANAGE";
    private static final int MAX_ACCOUNTS = 20;

    private final NotificationAccountRepository accounts;
    private final NotificationChannelSettingRepository channels;
    private final CompanyRepository companies;
    private final UserRoleRepository userRoles;
    private final List<ChannelAdapter> adapters;
    private final AccountSecrets secrets;
    private final SendingRoutes routes;
    private final SendingLimits limits;
    private final SendingCredits credits;
    private final Mailer mailer;
    private final ScopeGuard scopeGuard;
    private final AuditService audit;
    private final TransactionTemplate transaction;

    @SuppressWarnings("java:S107")
    public NotificationAccountServiceImpl(NotificationAccountRepository accounts,
                                          NotificationChannelSettingRepository channels,
                                          CompanyRepository companies,
                                          UserRoleRepository userRoles,
                                          List<ChannelAdapter> adapters,
                                          AccountSecrets secrets,
                                          SendingRoutes routes,
                                          SendingLimits limits,
                                          SendingCredits credits,
                                          Mailer mailer,
                                          ScopeGuard scopeGuard,
                                          AuditService audit,
                                          PlatformTransactionManager transactionManager) {
        this.accounts = accounts;
        this.channels = channels;
        this.companies = companies;
        this.userRoles = userRoles;
        this.adapters = adapters.stream()
                .sorted(Comparator.comparing(ChannelAdapter::channel)).toList();
        this.secrets = secrets;
        this.routes = routes;
        this.limits = limits;
        this.credits = credits;
        this.mailer = mailer;
        this.scopeGuard = scopeGuard;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationAccountsDto list(Owner owner) {
        Caller caller = caller(owner);
        List<NotificationAccountDto> rows =
                accounts.findCurrentByOrganisationId(caller.organisationId()).stream()
                        .filter(caller::sees).map(a -> toDto(a, caller)).toList();
        List<ChannelChoice> choices = owner == Owner.PLATFORM ? List.of()
                : adapters.stream().map(ChannelAdapter::channel).distinct()
                        .map(channel -> new ChannelChoice(channel, mode(caller, channel),
                                routes.platformReady(caller.organisationId(), channel),
                                routes.offeredToTenants(channel),
                                limits.ownDailyLimit(caller.organisationId(), channel).orElse(null),
                                limits.ownSentToday(caller.organisationId(), channel),
                                SendingCredits.prepaid(channel) ? credits
                                        .balance(caller.organisationId(), channel)
                                        .map(SendingCredits.Balance::messages).orElse(0) : null))
                        .toList();
        List<Provider> providers = adapters.stream().map(a -> new Provider(a.channel(), a.code(),
                a.displayName(), a.fields().stream().map(f -> new ProviderField(f.key(), f.label(),
                        f.secret(), f.required())).toList())).toList();
        return new NotificationAccountsDto(caller.wholeTenant(), secrets.ready(), choices,
                providers, rows);
    }

    @Override
    @Transactional
    public NotificationAccountDto add(Owner owner, SaveNotificationAccountRequest request) {
        Caller caller = caller(owner);
        boolean companyOnly = owner == Owner.TENANT && request.companyOnly();
        if (!companyOnly) {
            caller.requireWholeTenant();
        }
        if (accounts.findCurrentByOrganisationId(caller.organisationId()).size() >= MAX_ACCOUNTS) {
            throw new ConflictException("You already have " + MAX_ACCOUNTS
                    + " accounts. Archive one you no longer use.");
        }
        ChannelAdapter adapter = adapters.stream()
                .filter(a -> a.channel() == request.channel() && a.code().equals(request.provider()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Choose one of the listed providers."));
        NotificationAccount account = new NotificationAccount(caller.organisationId(),
                companyOnly ? caller.companyId() : null, request.channel(), adapter.code(),
                caller.userId());
        apply(account, adapter, request, caller);
        accounts.saveAndFlush(account);
        record(AuditActions.NOTIFICATION_ACCOUNT_CREATE, account, Map.of());
        return toDto(account, caller);
    }

    @Override
    @Transactional
    public NotificationAccountDto change(Owner owner, String uid,
                                         SaveNotificationAccountRequest request) {
        Caller caller = caller(owner);
        NotificationAccount account = editable(uid, caller);
        boolean reconnected = apply(account, adapterOf(account), request, caller);
        accounts.saveAndFlush(account);
        record(AuditActions.NOTIFICATION_ACCOUNT_CHANGE, account,
                Map.of("connectionChanged", String.valueOf(reconnected)));
        return toDto(account, caller);
    }

    @Override
    @Transactional
    public NotificationAccountDto changeStatus(Owner owner, String uid,
                                               NotificationAccountStatus status) {
        Caller caller = caller(owner);
        NotificationAccount account = editable(uid, caller);
        if (status == NotificationAccountStatus.DRAFT) {
            throw new IllegalArgumentException("An account can be turned on, turned off or archived.");
        }
        if (status == NotificationAccountStatus.ACTIVE && account.getLastTestedAt() == null) {
            throw new ConflictException("Send a test message first. The account can be turned on "
                    + "once a test succeeds.");
        }
        account.changeStatus(status, caller.userId());
        accounts.saveAndFlush(account);
        record(AuditActions.NOTIFICATION_ACCOUNT_STATUS, account, Map.of("status", status.name()));
        return toDto(account, caller);
    }

    /** No transaction is open while the mail server is contacted; the outcome is saved after. */
    @Override
    public TestAccountResultDto test(Owner owner, String uid, String to) {
        Caller caller = caller(owner);
        NotificationAccount account = transaction.execute(status -> editable(uid, caller));
        // The operator may still test its own accounts, to find out what is wrong.
        if (owner == Owner.TENANT && limits.stoppedForAll(account.getChannel())) {
            throw new ConflictException("Your system provider has paused sending for now. "
                    + "Please try again later.");
        }
        String address = adapterOf(account).recipient(to);
        String error = null;
        try {
            mailer.sendThrough(account, new OutboundMessage(address, "Test message",
                    "The account \"" + account.getName() + "\" works.", null, null));
        } catch (SendFailure failure) {
            error = failure.getMessage();
        }
        String outcome = error;
        return transaction.execute(status -> {
            NotificationAccount current = editable(uid, caller);
            if (!Objects.equals(current.getVersion(), account.getVersion())) {
                throw new ConflictException(
                        "The account was changed while it was being tested. Test it again.");
            }
            if (outcome == null) {
                current.tested(Instant.now());
                accounts.saveAndFlush(current);
            } else {
                accounts.noteFailed(current.getId(), Instant.now(), outcome);
            }
            record(AuditActions.NOTIFICATION_ACCOUNT_TEST, current,
                    Map.of("accepted", String.valueOf(outcome == null)));
            return new TestAccountResultDto(outcome == null, outcome, toDto(current, caller));
        });
    }

    @Override
    @Transactional
    public NotificationAccountsDto chooseChannel(NotificationChannel channel, ChannelMode mode) {
        Caller caller = caller(Owner.TENANT);
        caller.requireWholeTenant();
        if (adapters.stream().noneMatch(a -> a.channel() == channel)) {
            throw new IllegalArgumentException("This channel is not available yet.");
        }
        if (mode == ChannelMode.PLATFORM && !routes.offeredToTenants(channel)) {
            throw new ConflictException("This cannot be sent through the OrbixERP account yet. "
                    + "Use your own account.");
        }
        if (mode == ChannelMode.OWN && accounts
                .findByOrganisationIdAndChannelAndStatusOrderByPriorityAscIdAsc(
                        caller.organisationId(), channel, NotificationAccountStatus.ACTIVE).isEmpty()) {
            throw new ConflictException("Add your own account, test it and turn it on first.");
        }
        NotificationChannelSetting setting = channels
                .findByOrganisationIdAndChannel(caller.organisationId(), channel)
                .orElseGet(() -> new NotificationChannelSetting(caller.organisationId(), channel,
                        mode, caller.userId()));
        setting.change(mode, caller.userId());
        channels.saveAndFlush(setting);
        audit.record(AuditEvent.of(AuditActions.NOTIFICATION_CHANNEL_CHANGE,
                        "notification_channel_settings", setting.getId(), setting.getUid())
                .detail(Map.of("channel", channel.name(), "mode", mode.name())));
        return list(Owner.TENANT);
    }

    @Override
    @Transactional
    public NotificationAccountsDto limitOwn(NotificationChannel channel, Integer dailyLimit) {
        Caller caller = caller(Owner.TENANT);
        caller.requireWholeTenant();
        if (!SendingLimits.hasOwnLimit(channel)
                || adapters.stream().noneMatch(a -> a.channel() == channel)) {
            throw new IllegalArgumentException("This channel has no daily limit to set.");
        }
        NotificationChannelSetting setting = channels
                .findByOrganisationIdAndChannel(caller.organisationId(), channel)
                .orElseGet(() -> new NotificationChannelSetting(caller.organisationId(), channel,
                        NotificationChannelSetting.defaultMode(channel), caller.userId()));
        setting.limitTo(dailyLimit, caller.userId());
        channels.saveAndFlush(setting);
        audit.record(AuditEvent.of(AuditActions.NOTIFICATION_CHANNEL_CHANGE,
                        "notification_channel_settings", setting.getId(), setting.getUid())
                .detail(Map.of("channel", channel.name(),
                        "dailyLimit", dailyLimit == null ? "default" : dailyLimit.toString())));
        return list(Owner.TENANT);
    }

    // ---- details ----------------------------------------------------------------------------

    /** Applies the request; true when the connection details changed, so a new test is needed. */
    private boolean apply(NotificationAccount account, ChannelAdapter adapter,
                          SaveNotificationAccountRequest request, Caller caller) {
        Map<String, String> settings = new HashMap<>();
        Map<String, String> typed = new HashMap<>();
        for (Field field : adapter.fields()) {
            Map<String, String> source = field.secret() ? request.secrets() : request.settings();
            String value = source == null ? null : source.get(field.key());
            if (value != null && !value.isBlank()) {
                (field.secret() ? typed : settings).put(field.key(), value.strip());
            }
        }
        for (Field field : adapter.fields()) {
            if (field.required() && !field.secret() && !settings.containsKey(field.key())) {
                throw new IllegalArgumentException("Enter this detail: " + field.label() + ".");
            }
        }
        adapter.check(settings, account.getOrganisationId() == null);

        Optional<Map<String, String>> saved = secrets.open(account);
        Map<String, String> kept = new HashMap<>();
        if (adapter.keepsSecrets(account.getSettings(), settings)) {
            saved.ifPresent(kept::putAll);
        }
        Map<String, String> all = new HashMap<>(kept);
        all.putAll(typed);
        for (Field field : adapter.fields()) {
            boolean needed = field.required()
                    || (SmtpAdapter.CODE.equals(adapter.code()) && settings.containsKey("username"));
            if (field.secret() && needed && !all.containsKey(field.key())) {
                throw new IllegalArgumentException("Type this again: " + field.label() + ".");
            }
        }
        if (SmtpAdapter.CODE.equals(adapter.code()) && !settings.containsKey("username")) {
            all.clear(); // no login, so no password to keep
        }
        account.rename(request.name().strip(), request.priority(), caller.userId());
        boolean unchanged = settings.equals(account.getSettings())
                && saved.isPresent() && all.equals(saved.get());
        if (unchanged) {
            return false;
        }
        if (!all.isEmpty() && !secrets.ready()) {
            throw new ConflictException("Passwords cannot be saved on this server yet. "
                    + "Ask your system provider to set the server's secret key.");
        }
        account.connectWith(settings, secrets.seal(account, all), caller.userId());
        return true;
    }

    private ChannelMode mode(Caller caller, NotificationChannel channel) {
        return channels.findByOrganisationIdAndChannel(caller.organisationId(), channel)
                .map(NotificationChannelSetting::getMode)
                .orElse(NotificationChannelSetting.defaultMode(channel));
    }

    private ChannelAdapter adapterOf(NotificationAccount account) {
        return adapters.stream()
                .filter(a -> a.channel() == account.getChannel()
                        && a.code().equals(account.getProvider()))
                .findFirst()
                .orElseThrow(() -> new ConflictException("This provider is no longer available."));
    }

    /** Scope comes from the loaded row. Another tenant's account looks the same as a missing one. */
    private NotificationAccount editable(String uid, Caller caller) {
        NotificationAccount account = accounts.findByUid(uid)
                .filter(a -> Objects.equals(a.getOrganisationId(), caller.organisationId()))
                .filter(a -> !a.isArchived())
                .filter(caller::sees)
                .orElseThrow(() -> new NotFoundException("The account was not found."));
        if (!caller.mayChange(account)) {
            throw ForbiddenException.notPermitted();
        }
        return account;
    }

    private void record(String action, NotificationAccount account, Map<String, String> more) {
        Map<String, Object> detail = new HashMap<>(more);
        detail.put("channel", account.getChannel().name());
        detail.put("provider", account.getProvider());
        detail.put("name", account.getName());
        detail.put("owner", account.getOrganisationId() == null ? "platform"
                : account.getCompanyId() == null ? "tenant" : "company");
        audit.record(AuditEvent.of(action, "notification_accounts", account.getId(),
                account.getUid()).detail(detail));
    }

    private NotificationAccountDto toDto(NotificationAccount a, Caller caller) {
        Optional<Map<String, String>> opened = secrets.open(a);
        Map<String, String> masked = new HashMap<>();
        opened.orElse(Map.of()).forEach((key, value) -> masked.put(key, mask(value)));
        return new NotificationAccountDto(a.getUid(), a.getChannel(), a.getProvider(), a.getName(),
                a.getPriority(), a.getStatus(), a.getCompanyId() != null, caller.mayChange(a),
                a.getSettings(), masked, opened.isEmpty(), a.getLastTestedAt(), a.getLastSentAt(),
                a.getLastFailedAt(), a.getLastError());
    }

    /** The last 4 characters, but nothing of a short secret. */
    static String mask(String secret) {
        return secret.length() < 12 ? "••••" : "••••" + secret.substring(secret.length() - 4);
    }

    // ---- caller -----------------------------------------------------------------------------

    private record Caller(Long userId, Long organisationId, Long companyId, boolean wholeTenant) {

        boolean sees(NotificationAccount account) {
            return account.getCompanyId() == null || account.getCompanyId().equals(companyId);
        }

        boolean mayChange(NotificationAccount account) {
            return wholeTenant || account.getCompanyId() != null;
        }

        void requireWholeTenant() {
            if (!wholeTenant) {
                throw new ForbiddenException("Only someone who manages every company of your "
                        + "business can change this.");
            }
        }
    }

    private Caller caller(Owner owner) {
        RequestContext.Principal principal = RequestContext.get();
        if (principal == null || principal.userId() == null) {
            throw ForbiddenException.notPermitted();
        }
        if (owner == Owner.PLATFORM) {
            if (!principal.root()) {
                throw ForbiddenException.notPermitted();
            }
            return new Caller(principal.userId(), null, null, true);
        }
        scopeGuard.assertCanActIn(principal, principal.companyId());
        Long organisationId = companies.findOrganisationIdById(principal.companyId())
                .orElseThrow(ForbiddenException::notPermitted);
        boolean wholeTenant = principal.root()
                || companies.findByOrganisationIdOrderByName(organisationId).stream()
                        .filter(c -> c.getStatus() == MasterStatus.ACTIVE)
                        .map(Company::getId)
                        .allMatch(id -> userRoles
                                .resolvePermissionCodesAnyBranch(principal.userId(), id)
                                .contains(PERMISSION));
        return new Caller(principal.userId(), organisationId, principal.companyId(), wholeTenant);
    }
}
