package com.erp.modules.sales.service;

import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.products.domain.dto.PosOffersDto;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.products.service.OfferService;
import com.erp.modules.sales.domain.dto.AddInvoiceLineRequest;
import com.erp.modules.sales.domain.dto.PosQuoteDto;
import com.erp.modules.sales.domain.dto.PosQuoteRequest;
import com.erp.modules.sales.domain.dto.PosSaleRequest;
import com.erp.modules.sales.domain.dto.SalePricingDto;
import com.erp.modules.sales.domain.entity.PosSession;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.platform.common.api.NotFoundException;
import com.erp.platform.common.time.CompanyCalendar;
import com.erp.platform.security.RequestContext;
import com.erp.platform.security.ScopeGuard;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PosQuoteServiceImpl implements PosQuoteService {

    private final PosSessionRepository sessions;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final SaleOfferApplier offers;
    private final SalesInvoiceService invoices;
    private final ScopeGuard scopeGuard;
    private final OfferService offerCatalogue;
    private final CompanyRepository companies;
    private final CompanyCalendar calendar;

    public PosQuoteServiceImpl(PosSessionRepository sessions, ProductRepository products,
                               UnitOfMeasureRepository units, SaleOfferApplier offers,
                               SalesInvoiceService invoices, ScopeGuard scopeGuard,
                               OfferService offerCatalogue, CompanyRepository companies,
                               CompanyCalendar calendar) {
        this.offerCatalogue = offerCatalogue;
        this.companies = companies;
        this.calendar = calendar;
        this.sessions = sessions;
        this.products = products;
        this.units = units;
        this.offers = offers;
        this.invoices = invoices;
        this.scopeGuard = scopeGuard;
    }

    @Override
    public PosQuoteDto quote(PosQuoteRequest request) {
        PosSession session = sessions.findByUid(request.sessionUid())
                .orElseThrow(() -> NotFoundException.of("PosSession", request.sessionUid()));
        scopeGuard.assertCanActIn(RequestContext.get(), session.getCompanyId());
        Long companyId = session.getCompanyId();
        boolean on = offers.switchedOn(companyId);
        if (request.billDiscount() != null && !on) {
            throw new IllegalStateException(
                    "Discounts on the whole bill are not turned on for this company.");
        }
        Long branchId = RequestContext.get() != null && RequestContext.get().branchId() != null
                ? RequestContext.get().branchId() : session.getBranchId();
        List<AddInvoiceLineRequest> lines = request.lines().stream()
                .map(line -> lineOf(companyId, line))
                .toList();
        return invoices.quoteTillSale(companyId, branchId, request.customerId(), request.currency(),
                lines, new SalePricingDto(on, Instant.now(), null, request.billDiscount()));
    }

    @Override
    public PosOffersDto offlineOffers(Long companyId) {
        scopeGuard.assertCanActIn(RequestContext.get(), companyId);
        boolean on = offers.switchedOn(companyId);
        Long branchId = RequestContext.get() == null ? null : RequestContext.get().branchId();
        String currency = companies.findScopedById(companyId)
                .orElseThrow(() -> new NotFoundException("Company not found."))
                .getBaseCurrency();
        return new PosOffersDto(on, 1, calendar.zoneOf(companyId).getId(), currency,
                on ? offerCatalogue.offlineOffers(companyId, branchId, calendar.today(companyId))
                        : List.of());
    }

    private AddInvoiceLineRequest lineOf(Long companyId, PosSaleRequest.LineItem line) {
        var product = products.findByCompanyIdAndId(companyId, line.productId())
                .orElseThrow(() -> new NotFoundException("Product not found."));
        var unit = units.findByCompanyIdAndId(companyId, line.unitId())
                .orElseThrow(() -> new NotFoundException("Unit not found."));
        return new AddInvoiceLineRequest(product.getUid(), unit.getUid(), line.quantity(),
                line.lineDiscountAmount(), null, null, null, line.saleAmount(),
                null, null, null);
    }
}
