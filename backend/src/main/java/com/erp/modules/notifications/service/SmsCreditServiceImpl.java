package com.erp.modules.notifications.service;

import com.erp.modules.iam.domain.entity.Organisation;
import com.erp.modules.iam.repository.OrganisationRepository;
import com.erp.modules.notifications.domain.dto.AdjustSmsCreditRequest;
import com.erp.modules.notifications.domain.dto.SmsCreditDto;
import com.erp.modules.notifications.domain.enums.NotificationChannel;
import com.erp.modules.notifications.service.channel.SendingCredits;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.RequestContext;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SmsCreditServiceImpl implements SmsCreditService {

    private final SendingCredits credits;
    private final OrganisationRepository organisations;
    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public SmsCreditServiceImpl(SendingCredits credits, OrganisationRepository organisations,
                                JdbcTemplate jdbc, AuditService audit) {
        this.credits = credits;
        this.organisations = organisations;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public SmsCreditDto mine() {
        RequestContext.Principal caller = RequestContext.get();
        if (caller == null || caller.organisationId() == null) {
            throw ForbiddenException.notPermitted();
        }
        return view(caller.organisationId(), List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public SmsCreditDto of(String organisationUid) {
        operatorId();
        Long id = tenant(organisationUid).getId();
        return view(id, moves(id));
    }

    @Override
    @Transactional
    public SmsCreditDto adjust(String organisationUid, AdjustSmsCreditRequest request) {
        Long actor = operatorId();
        Organisation org = tenant(organisationUid);
        if (request.messages() == 0) {
            throw new IllegalArgumentException("Enter a number of messages other than 0.");
        }
        String reason = request.reason().strip();
        if (!credits.adjust(org.getId(), NotificationChannel.SMS, request.messages(), reason, actor)) {
            throw new ConflictException("The balance is too small to take away that many messages.");
        }
        audit.record(AuditEvent.of(AuditActions.NOTIFICATION_CREDIT_ADJUST, "organisations",
                org.getId(), org.getUid()).detail(Map.of("channel", "SMS",
                        "messages", String.valueOf(request.messages()), "reason", reason)));
        return view(org.getId(), moves(org.getId()));
    }

    private SmsCreditDto view(Long organisationId, List<SmsCreditDto.Move> moves) {
        return credits.balance(organisationId, NotificationChannel.SMS)
                .map(b -> new SmsCreditDto(b.messages(), b.low(), moves))
                .orElseGet(() -> new SmsCreditDto(0, false, moves));
    }

    private List<SmsCreditDto.Move> moves(Long organisationId) {
        return jdbc.query("""
                SELECT m.uid, m.kind, m.messages, m.reason, m.created_at, u.username
                  FROM notification_credit_moves m LEFT JOIN app_users u ON u.id = m.created_by
                 WHERE m.organisation_id = ? AND m.channel = 'SMS'
                 ORDER BY m.id DESC LIMIT 50
                """, (rs, i) -> new SmsCreditDto.Move(rs.getString("uid"), rs.getString("kind"),
                rs.getInt("messages"), rs.getString("reason"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("username")),
                organisationId);
    }

    private Organisation tenant(String uid) {
        return organisations.findByUid(uid)
                .orElseThrow(() -> new NotFoundException("The tenant was not found."));
    }

    private static Long operatorId() {
        RequestContext.Principal principal = RequestContext.get();
        if (principal == null || principal.userId() == null || !principal.root()) {
            throw ForbiddenException.notPermitted();
        }
        return principal.userId();
    }
}
