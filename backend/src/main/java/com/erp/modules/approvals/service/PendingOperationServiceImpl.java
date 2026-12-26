package com.erp.modules.approvals.service;

import com.erp.modules.approvals.domain.dto.ApprovalRequestDto;
import com.erp.modules.approvals.domain.dto.PendingOperationDraft;
import com.erp.modules.approvals.domain.dto.PendingOperationDto;
import com.erp.modules.approvals.domain.dto.SubmitForApprovalRequest;
import com.erp.modules.approvals.domain.dto.SubmitPendingOperationRequest;
import com.erp.modules.approvals.domain.entity.ApprovalRequest;
import com.erp.modules.approvals.domain.entity.PendingOperation;
import com.erp.modules.approvals.domain.enums.ApprovalRequestStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationStatus;
import com.erp.modules.approvals.domain.enums.PendingOperationType;
import com.erp.modules.approvals.repository.ApprovalRequestRepository;
import com.erp.modules.approvals.repository.PendingOperationRepository;
import com.erp.modules.iam.domain.entity.AppUser;
import com.erp.modules.iam.domain.entity.Branch;
import com.erp.modules.iam.repository.AppUserRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ConflictException;
import com.erp.platform.common.api.ForbiddenException;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.security.BranchReadGuard;
import com.erp.platform.security.PermissionChecks;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class PendingOperationServiceImpl implements PendingOperationService {

    private static final int MAX_SUMMARY = 500;
    private static final String APPROVER = "APPROVALS.DECIDE";

    private final Map<PendingOperationType, PendingOperationHandler<?>> handlers =
            new EnumMap<>(PendingOperationType.class);
    private final PendingOperationRepository operations;
    private final ApprovalRequestRepository  requests;
    private final ApprovalEngine             engine;
    private final ApprovalDecisionService    decisions;
    private final ApprovalRequirement        requirement;
    private final BranchRepository           branches;
    private final AppUserRepository          users;
    private final PermissionChecks           perm;
    private final ScopeGuard                 scopeGuard;
    private final BranchReadGuard            branchGuard;
    private final AuditService               audit;
    private final ObjectMapper               json;
    private final Validator                  validator;

    public PendingOperationServiceImpl(List<PendingOperationHandler<?>> handlers,
                                       PendingOperationRepository operations,
                                       ApprovalRequestRepository requests,
                                       ApprovalEngine engine,
                                       ApprovalDecisionService decisions,
                                       ApprovalRequirement requirement,
                                       BranchRepository branches,
                                       AppUserRepository users,
                                       PermissionChecks perm,
                                       ScopeGuard scopeGuard,
                                       BranchReadGuard branchGuard,
                                       AuditService audit,
                                       ObjectMapper json,
                                       Validator validator) {
        handlers.forEach(h -> this.handlers.put(h.type(), h));
        this.operations  = operations;
        this.requests    = requests;
        this.engine      = engine;
        this.decisions   = decisions;
        this.requirement = requirement;
        this.branches    = branches;
        this.users       = users;
        this.perm        = perm;
        this.scopeGuard  = scopeGuard;
        this.branchGuard = branchGuard;
        this.audit       = audit;
        this.json        = json;
        this.validator   = validator;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isRequired(PendingOperationType type, BigDecimal amount, String branchUid) {
        permittedHandler(type);
        RequestContext.Principal p = RequestContext.get();
        List<Long> branchIds = new ArrayList<>();
        branchIds.add(p.branchId());
        if (branchUid != null && !branchUid.isBlank()) {
            branchIds.add(branches.findByUidAndCompanyId(branchUid, p.companyId())
                    .orElseThrow(() -> new NotFoundException("Branch not found.")).getId());
        }
        return requirement.isRequired(type, p.companyId(), amount, branchIds);
    }

    @Override
    public PendingOperationDto submit(SubmitPendingOperationRequest request) {
        return submit(permittedHandler(request.documentType()), request.payload());
    }

    private <T> PendingOperationDto submit(PendingOperationHandler<T> handler, JsonNode payload) {
        RequestContext.Principal p = RequestContext.get();
        PendingOperationDraft<T> draft = handler.validate(read(handler, payload));
        scopeGuard.assertCanActIn(p, draft.companyId());

        Long branchId = draft.branchId() != null ? draft.branchId() : p.branchId();
        if (branchId == null) {
            throw new ConflictException("Choose the branch you are working in first.");
        }
        List<Long> policyBranches = Stream.concat(Stream.of(branchId), draft.policyBranchIds().stream())
                .toList();
        Long policyBranch = requirement
                .policyBranch(handler.type(), draft.companyId(), draft.amount(), policyBranches)
                .orElseThrow(() -> new ConflictException(
                        "This does not need approval. Post it directly."));

        String summary = draft.summary().length() > MAX_SUMMARY
                ? draft.summary().substring(0, MAX_SUMMARY) : draft.summary();
        PendingOperation op = operations.save(new PendingOperation(draft.companyId(), branchId,
                handler.type(), write(draft.request()), summary, draft.amount(), draft.currency(),
                p.userId()));

        ApprovalRequestDto approval = engine.submitForApproval(new SubmitForApprovalRequest(
                handler.type().policyType(), op.getUid(), draft.amount(), draft.currency(),
                draft.companyId(), branchUid(policyBranch, draft.companyId()), p.userId(), summary));
        if (approval.autoApproved()) {
            // The policy was switched off in between: nobody has to look at it, so nothing may wait.
            throw new ConflictException("This does not need approval. Post it directly.");
        }
        record(AuditActions.PENDING_OPERATION_SUBMIT, op);
        return toDtos(List.of(op)).get(0);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PendingOperationDto> list(Long companyId, PendingOperationStatus status,
                                          PendingOperationType type, Pageable pageable) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        List<PendingOperationType> types = type != null
                ? List.of(permittedHandler(type).type())
                : handlers.values().stream().filter(h -> perm.has(h.permission()))
                        .<PendingOperationType>map(PendingOperationHandler::type).toList();
        Page<PendingOperation> page = status != null
                ? operations.findByCompanyIdAndDocumentTypeInAndStatus(companyId, types, status, pageable)
                : operations.findByCompanyIdAndDocumentTypeIn(companyId, types, pageable);
        Map<String, PendingOperationDto> byUid = toDtos(page.getContent()).stream()
                .collect(Collectors.toMap(PendingOperationDto::uid, Function.identity()));
        return page.map(op -> byUid.get(op.getUid()));
    }

    @Override
    @Transactional(readOnly = true)
    public PendingOperationDto getByUid(String uid) {
        PendingOperation op = find(uid);
        if (!perm.has(APPROVER)) {
            permittedHandler(op.getDocumentType());
        } else if (!holdsPermissionOf(op.getDocumentType())) {
            // An approver reads what waits in their own branches, like the decision itself.
            branchGuard.readScope(RequestContext.get(), op.getCompanyId(), approvalOf(op).branchId());
        }
        return toDtos(List.of(op)).get(0);
    }

    @Override
    public PendingOperationDto post(String uid) {
        RequestContext.Principal p = RequestContext.get();
        PendingOperation op = operations.lockByCompanyIdAndUid(companyOf(uid), uid)
                .orElseThrow(() -> NotFoundException.of("PendingOperation", uid));
        PendingOperationHandler<?> handler = permittedHandler(op.getDocumentType());
        if (op.getStatus() == PendingOperationStatus.POSTED) {
            return toDtos(List.of(op)).get(0);
        }
        assertOpen(op);
        ApprovalRequestDto approval = approvalOf(op);
        if (approval.status() != ApprovalRequestStatus.APPROVED || approval.autoApproved()) {
            throw new ConflictException("This has not been approved yet, so it cannot be posted.");
        }
        branchGuard.assertMayPostTo(p, op.getBranchId());

        op.markPosted(post(handler, op), p.userId());
        // Posting may have cleared the persistence context, which would lose the change silently.
        op = operations.save(op);
        record(AuditActions.PENDING_OPERATION_POST, op);
        return toDtos(List.of(op)).get(0);
    }

    private <T> String post(PendingOperationHandler<T> handler, PendingOperation op) {
        return handler.post(read(handler, parse(op.getPayload())), op.getBranchId());
    }

    @Override
    public PendingOperationDto cancel(String uid) {
        RequestContext.Principal p = RequestContext.get();
        PendingOperation op = load(uid);
        if (!Objects.equals(op.getCreatedBy(), p.userId())) {
            throw new ConflictException("Only the person who entered this can cancel it.");
        }
        assertOpen(op);
        ApprovalRequestDto approval = approvalOf(op);
        if (approval.status() == ApprovalRequestStatus.PENDING) {
            decisions.recall(approval.uid());   // closes this row with it
            op = load(uid);
        } else {
            op.close(PendingOperationStatus.CANCELLED, p.userId());
        }
        record(AuditActions.PENDING_OPERATION_CANCEL, op);
        return toDtos(List.of(op)).get(0);
    }

    // ------------------------------------------------------------------

    private Long companyOf(String uid) {
        Long companyId = operations.findCompanyIdByUid(uid)
                .orElseThrow(() -> NotFoundException.of("PendingOperation", uid));
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        return companyId;
    }

    private PendingOperation find(String uid) {
        return operations.findByCompanyIdAndUid(companyOf(uid), uid)
                .orElseThrow(() -> NotFoundException.of("PendingOperation", uid));
    }

    private PendingOperation load(String uid) {
        PendingOperation op = find(uid);
        permittedHandler(op.getDocumentType());
        return op;
    }

    private boolean holdsPermissionOf(PendingOperationType type) {
        PendingOperationHandler<?> handler = handlers.get(type);
        return handler != null && perm.has(handler.permission());
    }

    private PendingOperationHandler<?> permittedHandler(PendingOperationType type) {
        if (!holdsPermissionOf(type)) {
            throw ForbiddenException.notPermitted();
        }
        return handlers.get(type);
    }

    private ApprovalRequestDto approvalOf(PendingOperation op) {
        return engine.getApprovalState(op.getDocumentType().policyType(), op.getUid(), op.getCompanyId())
                .orElseThrow(() -> new ConflictException("This was never sent for approval."));
    }

    private static void assertOpen(PendingOperation op) {
        switch (op.getStatus()) {
            case PENDING -> { }
            case POSTED -> throw new ConflictException("This has already been posted.");
            case REJECTED -> throw new ConflictException("This was rejected. Enter it again if it is still needed.");
            case CANCELLED -> throw new ConflictException("This was cancelled. Enter it again if it is still needed.");
        }
    }

    private String branchUid(Long branchId, Long companyId) {
        return branches.findByIdAndCompany_Id(branchId, companyId).map(Branch::getUid)
                .orElseThrow(() -> new NotFoundException("Branch not found."));
    }

    /** The same field checks {@code @Valid} makes on the normal endpoint. */
    private <T> T read(PendingOperationHandler<T> handler, JsonNode payload) {
        T request;
        try {
            request = json.treeToValue(payload, handler.requestType());
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            request = null;
        }
        if (request == null) {
            throw new IllegalArgumentException("Some details could not be read. Check them and try again.");
        }
        String problems = validator.validate(request).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .sorted().collect(Collectors.joining("; "));
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(problems);
        }
        return request;
    }

    private String write(Object request) {
        try {
            return json.writeValueAsString(request);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("This could not be saved. Try again.", ex);
        }
    }

    private JsonNode parse(String payload) {
        try {
            return json.readTree(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("The saved details could not be read.", ex);
        }
    }

    private void record(String action, PendingOperation op) {
        audit.record(AuditEvent.of(action, "pending_operations", op.getId(), op.getUid())
                .detail(Map.of("documentType", op.getDocumentType().name(),
                        "amount", op.getAmount().toPlainString(),
                        "postedUid", Objects.requireNonNullElse(op.getPostedUid(), ""))));
    }

    private List<PendingOperationDto> toDtos(Collection<PendingOperation> ops) {
        if (ops.isEmpty()) {
            return List.of();
        }
        Long companyId = ops.iterator().next().getCompanyId();
        Map<String, ApprovalRequest> approvals = requests
                .findByCompanyIdAndDocumentUidIn(companyId, ops.stream().map(PendingOperation::getUid).toList())
                .stream().collect(Collectors.toMap(ApprovalRequest::getDocumentUid, Function.identity()));
        Map<Long, String> names = users.findAllById(ops.stream()
                        .flatMap(o -> Stream.of(o.getCreatedBy(), o.getPostedBy()))
                        .filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(AppUser::getId, PendingOperationServiceImpl::nameOf));
        return ops.stream().map(o -> {
            ApprovalRequest a = approvals.get(o.getUid());
            return new PendingOperationDto(o.getUid(), o.getDocumentType(), o.getSummary(),
                    o.getAmount(), o.getCurrency(), o.getStatus(),
                    a != null ? a.getStatus() : null, a != null ? a.getUid() : null,
                    names.get(o.getCreatedBy()), o.getCreatedAt(), o.getPostedUid(),
                    o.getPostedBy() != null ? names.get(o.getPostedBy()) : null, o.getPostedAt(),
                    parse(o.getPayload()));
        }).toList();
    }

    private static String nameOf(AppUser u) {
        return u.getDisplayName() != null && !u.getDisplayName().isBlank()
                ? u.getDisplayName() : u.getUsername();
    }
}
