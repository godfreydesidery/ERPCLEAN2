package com.erp.platform.security;

import com.erp.modules.costing.repository.DimensionRepository;
import com.erp.modules.costing.repository.DimensionValueRepository;
// HR & Payroll (ADR-0032)
import com.erp.modules.hr.repository.DepartmentRepository;
import com.erp.modules.hr.repository.EmployeeRepository;
import com.erp.modules.hr.repository.EmploymentContractRepository;
import com.erp.modules.hr.repository.PayComponentRepository;
import com.erp.modules.hr.repository.LeaveTypeRepository;
import com.erp.modules.hr.repository.LeaveRequestRepository;
import com.erp.modules.hr.repository.EmployeeLoanRepository;
import com.erp.modules.hr.repository.PayeBandSetRepository;
import com.erp.modules.hr.repository.StatutoryRateSetRepository;
import com.erp.modules.hr.repository.PayrollRunRepository;
import com.erp.modules.hr.repository.PayslipRepository;
// CRM (ADR-0031)
import com.erp.modules.crm.repository.ActivityRepository;
import com.erp.modules.crm.repository.LeadRepository;
import com.erp.modules.crm.repository.OpportunityRepository;
import com.erp.modules.crm.repository.PipelineStageRepository;
// procurement-depth (ADR-0027)
import com.erp.modules.purchases.repository.PurchaseRequisitionRepository;
import com.erp.modules.purchases.repository.RfqRepository;
import com.erp.modules.purchases.repository.SupplierQuoteRepository;
import com.erp.modules.purchases.repository.LandedCostRepository;
import com.erp.modules.purchases.repository.PurchaseReturnRepository;
// sales-depth (ADR-0029)
import com.erp.modules.sales.repository.PosTillRepository;
import com.erp.modules.sales.repository.PosSessionRepository;
import com.erp.modules.sales.repository.BlanketOrderRepository;
import com.erp.modules.sales.repository.StandingOrderRepository;
import com.erp.modules.products.repository.PriceTierRepository;
import com.erp.modules.products.repository.CustomerPriceRepository;
import com.erp.modules.products.repository.PromotionRepository;
import com.erp.modules.ap.repository.ApDebitNoteRepository;
import com.erp.modules.ap.repository.ApPaymentRepository;
import com.erp.modules.ap.repository.SupplierBillRepository;
import com.erp.modules.ar.repository.ArInvoiceRepository;
import com.erp.modules.ar.repository.ArReceiptRepository;
import com.erp.modules.cashbank.repository.BankReconciliationRepository;
import com.erp.modules.cashbank.repository.CashBankAccountRepository;
import com.erp.modules.cashbank.repository.BankDepositRepository;
import com.erp.modules.cashbank.repository.CashCountRepository;
import com.erp.modules.cashbank.repository.CashTransactionRepository;
import com.erp.modules.cashbank.repository.CashTransferRepository;
import com.erp.modules.cashbank.repository.ChequeRepository;
import com.erp.modules.cashbank.repository.PettyCashFundRepository;
import com.erp.modules.cashbank.repository.PettyCashTransactionRepository;
import com.erp.modules.tax.repository.VatAdjustmentRepository;
import com.erp.modules.tax.repository.VatReturnRepository;
import com.erp.modules.tax.repository.WhtTransactionRepository;
import com.erp.modules.tax.repository.WhtTypeRepository;
import com.erp.modules.gl.repository.ChartOfAccountRepository;
import com.erp.modules.gl.repository.FiscalPeriodRepository;
import com.erp.modules.gl.repository.FiscalYearRepository;
import com.erp.modules.gl.repository.GlConfigRepository;
import com.erp.modules.gl.repository.JournalEntryRepository;
import com.erp.modules.iam.repository.BranchRepository;
import com.erp.modules.iam.repository.CompanyRepository;
import com.erp.modules.parties.repository.AgentRepository;
import com.erp.modules.parties.repository.CustomerRepository;
import com.erp.modules.parties.repository.OtherPartyRepository;
import com.erp.modules.parties.repository.SupplierRepository;
import com.erp.modules.products.repository.BarcodeSymbologyRuleRepository;
import com.erp.modules.products.repository.BomRepository;
import com.erp.modules.products.repository.PriceListRepository;
import com.erp.modules.products.repository.ProductRepository;
import com.erp.modules.products.repository.UnitOfMeasureRepository;
import com.erp.modules.purchases.repository.GoodsReceiptRepository;
import com.erp.modules.purchases.repository.PurchaseOrderRepository;
import com.erp.modules.routes.repository.RouteRepository;
import com.erp.modules.sales.repository.DeliveryRepository;
import com.erp.modules.sales.repository.QuotationRepository;
import com.erp.modules.sales.repository.SalesInvoiceRepository;
import com.erp.modules.sales.repository.SalesOrderRepository;
import com.erp.modules.sales.repository.SalesReturnRepository;
import com.erp.modules.sales.repository.TaxRateRepository;
import com.erp.modules.stock.repository.StockMovementRepository;
import com.erp.modules.stock.repository.StockOnHandRepository;
// inventory-depth (ADR-0028 D-10)
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockTransferRepository;
import com.erp.modules.stock.repository.StockCountRepository;
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockSerialRepository;
import com.erp.modules.stock.repository.VanReconciliationRepository;
// approvals (ADR-0022)
import com.erp.modules.approvals.repository.ApprovalPolicyRepository;
import com.erp.modules.approvals.repository.ApprovalRequestRepository;
import com.erp.modules.approvals.repository.PendingOperationRepository;
// documents (ADR-0023)
import com.erp.modules.documents.repository.DocumentBrandingRepository;
import com.erp.modules.documents.repository.DocumentTemplateRepository;
import com.erp.modules.documents.repository.GeneratedDocumentRepository;
// inventory-depth (ADR-0028)
import com.erp.modules.stock.repository.StockBatchRepository;
import com.erp.modules.stock.repository.StockCountRepository;
import com.erp.modules.stock.repository.StockLocationRepository;
import com.erp.modules.stock.repository.StockSerialRepository;
import com.erp.modules.stock.repository.StockTransferRepository;
// fixed-assets (ADR-0030 D-14)
import com.erp.modules.fixedassets.repository.AssetCategoryRepository;
import com.erp.modules.fixedassets.repository.DepreciationRunRepository;
import com.erp.modules.fixedassets.repository.FixedAssetRepository;
// notifications (ADR-0024)
import com.erp.modules.notifications.repository.NotificationRepository;
import com.erp.modules.notifications.repository.NotificationTypeRepository;
import com.erp.modules.notifications.repository.NotificationPreferenceRepository;
// projects (ADR-0033)
import com.erp.modules.projects.repository.ProjectRepository;
import com.erp.modules.projects.repository.ProjectTaskRepository;
// budgeting (ADR-0034)
import com.erp.modules.budgeting.repository.BudgetRepository;
import com.erp.modules.budgeting.repository.BudgetVersionRepository;
// manufacturing (ADR-0035)
import com.erp.modules.manufacturing.repository.WorkOrderRepository;
import com.erp.modules.manufacturing.repository.WorkOrderComponentRepository;
import com.erp.modules.manufacturing.repository.WorkOrderOperationRepository;
import com.erp.platform.audit.AuditActions;
import com.erp.platform.audit.AuditEvent;
import com.erp.platform.audit.AuditService;
import com.erp.platform.common.api.ForbiddenException;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The single home for tenant-scope enforcement (ADR-0002, building on ADR-0001 D-A). Answers one
 * question: may the caller act on a target that lives in company X? Yes iff the caller is root, or
 * the caller's active company equals X. Used by {@link PermissionChecks} for path-uid ops and
 * directly by services for body-scoped ops (grant/revoke, branch create), so the rule lives exactly
 * once and a forgotten call fails closed (returns/throws "not permitted").
 *
 * <p>Reading the Company/Branch/Party repositories from the security layer mirrors the established
 * {@link PermissionResolver} pattern (which reads {@code UserRoleRepository}); this is the
 * cross-cutting spine, not a peer module (ArchUnit note in ADR-0002 and ADR-0006 D-10).
 * Sales repositories are added here following the same pattern (ADR-0008 D-10).
 * Purchases repositories added per ADR-0011 D-10 ({@code purchaseorder}/{@code goodsreceipt}).
 * GL repositories added per ADR-0013 D-10 ({@code account}/{@code fiscalperiod}/{@code journalentry}/{@code glconfig}).
 * AR repositories added per ADR-0014 D-12 ({@code arinvoice}/{@code arreceipt}).
 */
@Component
public class ScopeGuard {

    private final TenancyScopeEnforcer     tenancy;
    private final CompanyTenantIndex       companyTenants;
    private final CompanyRepository        companies;
    private final BranchRepository         branches;
    private final CustomerRepository       customers;
    private final SupplierRepository       suppliers;
    private final AgentRepository          agents;
    private final OtherPartyRepository     otherParties;
    private final ProductRepository        products;
    private final PriceListRepository      priceLists;
    private final UnitOfMeasureRepository  units;
    private final SalesInvoiceRepository   salesInvoices;
    private final TaxRateRepository        taxRates;
    private final StockOnHandRepository    stockOnHands;
    private final StockMovementRepository  stockMovements;
    private final PurchaseOrderRepository  purchaseOrders;
    private final GoodsReceiptRepository   goodsReceipts;
    private final RouteRepository          routes;
    // GL repositories (ADR-0013 D-10)
    private final ChartOfAccountRepository glAccounts;
    private final FiscalPeriodRepository   fiscalPeriods;
    private final FiscalYearRepository     fiscalYears;
    private final JournalEntryRepository   journalEntries;
    private final GlConfigRepository       glConfigs;
    // AR repositories (ADR-0014 D-12)
    private final ArInvoiceRepository      arInvoices;
    private final ArReceiptRepository      arReceipts;
    // AP repositories (ADR-0015 D-12)
    private final SupplierBillRepository   supplierBills;
    private final ApPaymentRepository      apPayments;
    private final ApDebitNoteRepository    apDebitNotes;
    // Cash & Bank repositories (ADR-0016 D-12)
    private final CashBankAccountRepository  cashBankAccounts;
    private final CashTransactionRepository  cashTransactions;
    private final CashTransferRepository     cashTransfers;
    private final ChequeRepository           cheques;
    private final BankReconciliationRepository bankReconciliations;
    // ADR-0050 D-7 PR-A: cash count
    private final CashCountRepository        cashCounts;
    private final BankDepositRepository      bankDeposits;
    // ADR-0050 D-7 PR-B: petty cash
    private final PettyCashFundRepository        pettyCashFunds;
    private final PettyCashTransactionRepository pettyCashTransactions;
    // VAT / WHT repositories (ADR-0017 D-11)
    private final VatReturnRepository        vatReturns;
    private final VatAdjustmentRepository    vatAdjustments;
    private final WhtTypeRepository          whtTypes;
    private final WhtTransactionRepository   whtTransactions;
    // Sales Orders repositories (ADR-0021 D-10)
    private final QuotationRepository        quotations;
    // Note: cost-centre repos added below under "cost-centre" comment (ADR-0025 D-5)
    private final SalesOrderRepository       salesOrders;
    private final DeliveryRepository         deliveryRepo;
    // Sales Returns repositories (ADR-0021 D-11, Stage 2)
    private final SalesReturnRepository      salesReturns;
    // Approvals repositories (ADR-0022 D-11)
    private final ApprovalPolicyRepository   approvalPolicies;
    private final ApprovalRequestRepository  approvalRequests;
    private final PendingOperationRepository pendingOperations;
    // documents (ADR-0023)
    private final GeneratedDocumentRepository generatedDocuments;
    private final DocumentTemplateRepository  documentTemplates;
    private final DocumentBrandingRepository  documentBrandings;
    // products-bom (ADR-0026 D-11)
    private final BomRepository              bomsRepo;
    // barcode symbology (ADR-0044 D-1a)
    private final BarcodeSymbologyRuleRepository symbologyRules;
    // cost-centre (ADR-0025 D-5)
    private final DimensionRepository        dimensions;
    private final DimensionValueRepository   dimensionValues;
    // inventory-depth (ADR-0028 D-10)
    private final StockLocationRepository    stockLocations;
    private final StockTransferRepository    stockTransfers;
    private final StockCountRepository       stockCounts;
    private final StockBatchRepository       stockBatches;
    private final StockSerialRepository      stockSerials;
    // van-stock reconciliation (D-8, ADR-0051)
    private final VanReconciliationRepository vanReconciliations;
    // fixed-assets (ADR-0030 D-14)
    private final AssetCategoryRepository    assetCategories;
    private final FixedAssetRepository       fixedAssets;
    private final DepreciationRunRepository  depreciationRuns;
    // HR & Payroll repositories (ADR-0032 D-10)
    private final DepartmentRepository       hrDepartments;
    private final EmployeeRepository         hrEmployees;
    private final EmploymentContractRepository hrContracts;
    private final PayComponentRepository     hrPayComponents;
    private final LeaveTypeRepository        hrLeaveTypes;
    private final LeaveRequestRepository     hrLeaveRequests;
    private final EmployeeLoanRepository     hrLoans;
    private final PayeBandSetRepository      hrPayeBandSets;
    private final StatutoryRateSetRepository hrStatutoryRateSets;
    private final PayrollRunRepository       hrPayrollRuns;
    private final PayslipRepository          hrPayslips;
    // CRM repositories (ADR-0031 D-11)
    private final LeadRepository             crmLeads;
    private final OpportunityRepository      crmOpportunities;
    private final ActivityRepository         crmActivities;
    private final PipelineStageRepository    crmPipelineStages;
    // procurement-depth (ADR-0027 D-10)
    private final PurchaseRequisitionRepository purchaseRequisitions;
    private final RfqRepository                 rfqs;
    private final SupplierQuoteRepository       supplierQuotes;
    private final LandedCostRepository          landedCosts;
    private final PurchaseReturnRepository      purchaseReturns;
    // sales-depth (ADR-0029)
    private final PosTillRepository          posTills;
    private final PosSessionRepository       posSessions;
    private final BlanketOrderRepository     blanketOrders;
    private final StandingOrderRepository    standingOrders;
    private final PriceTierRepository        priceTiers;
    private final CustomerPriceRepository    customerPrices;
    private final PromotionRepository        promotions;
    // notifications (ADR-0024)
    private final NotificationRepository          notificationsRepo;
    private final NotificationTypeRepository      notificationTypesRepo;
    private final NotificationPreferenceRepository notificationPrefsRepo;
    // projects (ADR-0033 D-4)
    private final ProjectRepository          projectsRepo;
    private final ProjectTaskRepository      projectTasksRepo;
    // budgeting (ADR-0034 D-13)
    private final BudgetRepository           budgetsRepo;
    private final BudgetVersionRepository    budgetVersionsRepo;
    // manufacturing (ADR-0035 D-13)
    private final WorkOrderRepository           workOrdersRepo;
    private final WorkOrderComponentRepository  workOrderComponentsRepo;
    private final WorkOrderOperationRepository  workOrderOperationsRepo;
    private final AuditService             audit;

    public ScopeGuard(TenancyScopeEnforcer tenancy,
                      CompanyTenantIndex companyTenants,
                      CompanyRepository companies,
                      BranchRepository branches,
                      CustomerRepository customers,
                      SupplierRepository suppliers,
                      AgentRepository agents,
                      OtherPartyRepository otherParties,
                      ProductRepository products,
                      PriceListRepository priceLists,
                      UnitOfMeasureRepository units,
                      SalesInvoiceRepository salesInvoices,
                      TaxRateRepository taxRates,
                      StockOnHandRepository stockOnHands,
                      StockMovementRepository stockMovements,
                      PurchaseOrderRepository purchaseOrders,
                      GoodsReceiptRepository goodsReceipts,
                      RouteRepository routes,
                      ChartOfAccountRepository glAccounts,
                      FiscalPeriodRepository fiscalPeriods,
                      FiscalYearRepository fiscalYears,
                      JournalEntryRepository journalEntries,
                      GlConfigRepository glConfigs,
                      ArInvoiceRepository arInvoices,
                      ArReceiptRepository arReceipts,
                      SupplierBillRepository supplierBills,
                      ApPaymentRepository apPayments,
                      ApDebitNoteRepository apDebitNotes,
                      CashBankAccountRepository cashBankAccounts,
                      CashTransactionRepository cashTransactions,
                      CashTransferRepository cashTransfers,
                      ChequeRepository cheques,
                      BankReconciliationRepository bankReconciliations,
                      VatReturnRepository vatReturns,
                      VatAdjustmentRepository vatAdjustments,
                      WhtTypeRepository whtTypes,
                      WhtTransactionRepository whtTransactions,
                      QuotationRepository quotations,
                      SalesOrderRepository salesOrders,
                      DeliveryRepository deliveryRepo,
                      SalesReturnRepository salesReturns,
                      // approvals (ADR-0022)
                      ApprovalPolicyRepository approvalPolicies,
                      ApprovalRequestRepository approvalRequests,
                      PendingOperationRepository pendingOperations,
                      // documents (ADR-0023)
                      GeneratedDocumentRepository generatedDocuments,
                      DocumentTemplateRepository documentTemplates,
                      DocumentBrandingRepository documentBrandings,
                      BomRepository bomsRepo,
                      // barcode symbology (ADR-0044 D-1a)
                      BarcodeSymbologyRuleRepository symbologyRules,
                      // cost-centre (ADR-0025 D-5)
                      DimensionRepository dimensions,
                      DimensionValueRepository dimensionValues,
                      // inventory-depth (ADR-0028 D-10)
                      StockLocationRepository stockLocations,
                      StockTransferRepository stockTransfers,
                      StockCountRepository stockCounts,
                      StockBatchRepository stockBatches,
                      StockSerialRepository stockSerials,
                      // van-stock reconciliation (D-8, ADR-0051)
                      VanReconciliationRepository vanReconciliations,
                      // fixed-assets (ADR-0030 D-14)
                      AssetCategoryRepository assetCategories,
                      FixedAssetRepository fixedAssets,
                      DepreciationRunRepository depreciationRuns,
                      // HR & Payroll (ADR-0032 D-10)
                      DepartmentRepository hrDepartments,
                      EmployeeRepository hrEmployees,
                      EmploymentContractRepository hrContracts,
                      PayComponentRepository hrPayComponents,
                      LeaveTypeRepository hrLeaveTypes,
                      LeaveRequestRepository hrLeaveRequests,
                      EmployeeLoanRepository hrLoans,
                      PayeBandSetRepository hrPayeBandSets,
                      StatutoryRateSetRepository hrStatutoryRateSets,
                      PayrollRunRepository hrPayrollRuns,
                      PayslipRepository hrPayslips,
                      // CRM (ADR-0031 D-11)
                      LeadRepository crmLeads,
                      OpportunityRepository crmOpportunities,
                      ActivityRepository crmActivities,
                      PipelineStageRepository crmPipelineStages,
                      // procurement-depth (ADR-0027 D-10)
                      PurchaseRequisitionRepository purchaseRequisitions,
                      RfqRepository rfqs,
                      SupplierQuoteRepository supplierQuotes,
                      LandedCostRepository landedCosts,
                      PurchaseReturnRepository purchaseReturns,
                      // sales-depth (ADR-0029)
                      PosTillRepository posTills,
                      PosSessionRepository posSessions,
                      BlanketOrderRepository blanketOrders,
                      StandingOrderRepository standingOrders,
                      PriceTierRepository priceTiers,
                      CustomerPriceRepository customerPrices,
                      PromotionRepository promotions,
                      // notifications (ADR-0024)
                      NotificationRepository notificationsRepo,
                      NotificationTypeRepository notificationTypesRepo,
                      NotificationPreferenceRepository notificationPrefsRepo,
                      // projects (ADR-0033 D-4)
                      ProjectRepository projectsRepo,
                      ProjectTaskRepository projectTasksRepo,
                      // budgeting (ADR-0034 D-13)
                      BudgetRepository budgetsRepo,
                      BudgetVersionRepository budgetVersionsRepo,
                      // manufacturing (ADR-0035 D-13)
                      WorkOrderRepository workOrdersRepo,
                      WorkOrderComponentRepository workOrderComponentsRepo,
                      WorkOrderOperationRepository workOrderOperationsRepo,
                      // cash count (ADR-0050 D-7 PR-A)
                      CashCountRepository cashCounts,
                      BankDepositRepository bankDeposits,
                      // petty cash (ADR-0050 D-7 PR-B)
                      PettyCashFundRepository pettyCashFunds,
                      PettyCashTransactionRepository pettyCashTransactions,
                      AuditService audit) {
        this.tenancy        = tenancy;
        this.companyTenants = companyTenants;
        this.companies      = companies;
        this.branches       = branches;
        this.customers      = customers;
        this.suppliers      = suppliers;
        this.agents         = agents;
        this.otherParties   = otherParties;
        this.products       = products;
        this.priceLists     = priceLists;
        this.units          = units;
        this.salesInvoices  = salesInvoices;
        this.taxRates       = taxRates;
        this.stockOnHands   = stockOnHands;
        this.stockMovements = stockMovements;
        this.purchaseOrders = purchaseOrders;
        this.goodsReceipts  = goodsReceipts;
        this.routes         = routes;
        this.glAccounts     = glAccounts;
        this.fiscalPeriods  = fiscalPeriods;
        this.fiscalYears    = fiscalYears;
        this.journalEntries = journalEntries;
        this.glConfigs      = glConfigs;
        this.arInvoices     = arInvoices;
        this.arReceipts     = arReceipts;
        this.supplierBills       = supplierBills;
        this.apPayments          = apPayments;
        this.apDebitNotes        = apDebitNotes;
        this.cashBankAccounts    = cashBankAccounts;
        this.cashTransactions    = cashTransactions;
        this.cashTransfers       = cashTransfers;
        this.cheques             = cheques;
        this.bankReconciliations = bankReconciliations;
        this.vatReturns          = vatReturns;
        this.vatAdjustments      = vatAdjustments;
        this.whtTypes            = whtTypes;
        this.whtTransactions     = whtTransactions;
        this.quotations          = quotations;
        this.salesOrders         = salesOrders;
        this.deliveryRepo        = deliveryRepo;
        this.salesReturns        = salesReturns;
        this.approvalPolicies    = approvalPolicies;
        this.approvalRequests    = approvalRequests;
        this.pendingOperations   = pendingOperations;
        // documents (ADR-0023)
        this.generatedDocuments  = generatedDocuments;
        this.documentTemplates   = documentTemplates;
        this.documentBrandings   = documentBrandings;
        // products-bom (ADR-0026 D-11)
        this.bomsRepo            = bomsRepo;
        // barcode symbology (ADR-0044 D-1a)
        this.symbologyRules      = symbologyRules;
        // cost-centre (ADR-0025 D-5)
        this.dimensions          = dimensions;
        this.dimensionValues     = dimensionValues;
        // inventory-depth (ADR-0028 D-10)
        this.stockLocations      = stockLocations;
        this.stockTransfers      = stockTransfers;
        this.stockCounts         = stockCounts;
        this.stockBatches        = stockBatches;
        this.stockSerials        = stockSerials;
        // van-stock reconciliation (D-8, ADR-0051)
        this.vanReconciliations  = vanReconciliations;
        // fixed-assets (ADR-0030 D-14)
        this.assetCategories     = assetCategories;
        this.fixedAssets         = fixedAssets;
        this.depreciationRuns    = depreciationRuns;
        // HR & Payroll (ADR-0032 D-10)
        this.hrDepartments       = hrDepartments;
        this.hrEmployees         = hrEmployees;
        this.hrContracts         = hrContracts;
        this.hrPayComponents     = hrPayComponents;
        this.hrLeaveTypes        = hrLeaveTypes;
        this.hrLeaveRequests     = hrLeaveRequests;
        this.hrLoans             = hrLoans;
        this.hrPayeBandSets      = hrPayeBandSets;
        this.hrStatutoryRateSets = hrStatutoryRateSets;
        this.hrPayrollRuns       = hrPayrollRuns;
        this.hrPayslips          = hrPayslips;
        // CRM (ADR-0031 D-11)
        this.crmLeads            = crmLeads;
        this.crmOpportunities    = crmOpportunities;
        this.crmActivities       = crmActivities;
        this.crmPipelineStages   = crmPipelineStages;
        // procurement-depth (ADR-0027 D-10)
        this.purchaseRequisitions = purchaseRequisitions;
        this.rfqs                 = rfqs;
        this.supplierQuotes       = supplierQuotes;
        this.landedCosts          = landedCosts;
        this.purchaseReturns      = purchaseReturns;
        // sales-depth (ADR-0029)
        this.posTills            = posTills;
        this.posSessions         = posSessions;
        this.blanketOrders       = blanketOrders;
        this.standingOrders      = standingOrders;
        this.priceTiers          = priceTiers;
        this.customerPrices      = customerPrices;
        this.promotions          = promotions;
        // notifications (ADR-0024)
        this.notificationsRepo      = notificationsRepo;
        this.notificationTypesRepo  = notificationTypesRepo;
        this.notificationPrefsRepo  = notificationPrefsRepo;
        // projects (ADR-0033 D-4)
        this.projectsRepo        = projectsRepo;
        this.projectTasksRepo    = projectTasksRepo;
        // budgeting (ADR-0034 D-13)
        this.budgetsRepo         = budgetsRepo;
        this.budgetVersionsRepo  = budgetVersionsRepo;
        // manufacturing (ADR-0035 D-13)
        this.workOrdersRepo           = workOrdersRepo;
        this.workOrderComponentsRepo  = workOrderComponentsRepo;
        this.workOrderOperationsRepo  = workOrderOperationsRepo;
        // cash count (ADR-0050 D-7 PR-A)
        this.cashCounts               = cashCounts;
        this.bankDeposits             = bankDeposits;
        // petty cash (ADR-0050 D-7 PR-B)
        this.pettyCashFunds           = pettyCashFunds;
        this.pettyCashTransactions    = pettyCashTransactions;
        this.audit               = audit;
    }

    /**
     * Resolve a target uid to its owning company id, per target type (ADR-0002 §2, ADR-0006 D-10,
     * ADR-0008 D-10, ADR-0011 D-10, ADR-0014 D-12). Extended with AR target types so that
     * {@code @perm.scoped(#uid,'arinvoice','AR.INVOICE.VIEW')} and
     * {@code @perm.scoped(#uid,'arreceipt','AR.VIEW')} gates work correctly.
     */
    public Optional<Long> companyIdOf(String targetType, String uid) {
        if (targetType == null || uid == null) {
            return Optional.empty();
        }
        return switch (targetType.toLowerCase()) {
            case "company"        -> companies.findByUid(uid).map(c -> c.getId());
            case "branch"         -> branches.findByUid(uid).map(b -> b.getCompany().getId());
            case "customer"       -> customers.findCompanyIdByUid(uid);
            case "supplier"       -> suppliers.findCompanyIdByUid(uid);
            case "agent"          -> agents.findCompanyIdByUid(uid);
            case "otherparty"     -> otherParties.findCompanyIdByUid(uid);
            case "product"        -> products.findCompanyIdByUid(uid);
            case "pricelist"      -> priceLists.findCompanyIdByUid(uid);
            case "unit"           -> units.findCompanyIdByUid(uid);
            case "invoice"        -> salesInvoices.findCompanyIdByUid(uid);
            case "taxrate"        -> taxRates.findCompanyIdByUid(uid);
            case "stockonhand"    -> stockOnHands.findCompanyIdByUid(uid);
            case "stockmovement"  -> stockMovements.findCompanyIdByUid(uid);
            // Purchases target types (ADR-0011 D-10)
            case "purchaseorder"  -> purchaseOrders.findCompanyIdByUid(uid);
            case "goodsreceipt"   -> goodsReceipts.findCompanyIdByUid(uid);
            // Routes target type (ADR-0012 D-9)
            case "route"          -> routes.findCompanyIdByUid(uid);
            // GL target types (ADR-0013 D-10 + ADR-0019 D-1)
            case "account"        -> glAccounts.findCompanyIdByUid(uid);
            case "fiscalperiod"   -> fiscalPeriods.findCompanyIdByUid(uid);
            case "fiscalyear"     -> fiscalYears.findCompanyIdByUid(uid);
            case "journalentry"   -> journalEntries.findCompanyIdByUid(uid);
            case "glconfig"       -> glConfigs.findCompanyIdByUid(uid);
            // AR target types (ADR-0014 D-12)
            case "arinvoice"      -> arInvoices.findCompanyIdByUid(uid);
            case "arreceipt"      -> arReceipts.findCompanyIdByUid(uid);
            // AP target types (ADR-0015 D-12)
            case "supplierbill"        -> supplierBills.findCompanyIdByUid(uid);
            case "appayment"           -> apPayments.findCompanyIdByUid(uid);
            case "apdebitnote"         -> apDebitNotes.findCompanyIdByUid(uid);
            // Cash & Bank target types (ADR-0016 D-12)
            case "cashbankaccount"     -> cashBankAccounts.findCompanyIdByUid(uid);
            case "cashtransaction"     -> cashTransactions.findCompanyIdByUid(uid);
            case "cashtransfer"        -> cashTransfers.findCompanyIdByUid(uid);
            case "cheque"              -> cheques.findCompanyIdByUid(uid);
            case "bankreconciliation"  -> bankReconciliations.findCompanyIdByUid(uid);
            // VAT / WHT target types (ADR-0017 D-11)
            case "vatreturn"           -> vatReturns.findCompanyIdByUid(uid);
            case "vatadjustment"       -> vatAdjustments.findCompanyIdByUid(uid);
            case "whttype"             -> whtTypes.findCompanyIdByUid(uid);
            case "whttransaction"      -> whtTransactions.findCompanyIdByUid(uid);
            // Sales Orders target types (ADR-0021 D-10)
            case "quotation"           -> quotations.findCompanyIdByUid(uid);
            case "salesorder"          -> salesOrders.findCompanyIdByUid(uid);
            case "delivery"            -> deliveryRepo.findCompanyIdByUid(uid);
            // Sales Returns target types (ADR-0021 D-11, Stage 2)
            case "salesreturn"         -> salesReturns.findCompanyIdByUid(uid);
            // approvals (ADR-0022)
            case "approvalpolicy"      -> approvalPolicies.findCompanyIdByUid(uid);
            case "approvalrequest"     -> approvalRequests.findCompanyIdByUid(uid);
            case "pendingoperation"    -> pendingOperations.findCompanyIdByUid(uid);
            // documents (ADR-0023)
            case "generateddocument"   -> generatedDocuments.findCompanyIdByUid(uid);
            case "documenttemplate"    -> documentTemplates.findCompanyIdByUid(uid);
            case "documentbranding"    -> documentBrandings.findCompanyIdByUid(uid);
            // products-bom (ADR-0026 D-11)
            case "bom"                 -> bomsRepo.findCompanyIdByUid(uid);
            // barcode symbology (ADR-0044 D-1a)
            case "symbologyrule"       -> symbologyRules.findCompanyIdByUid(uid);
            // cost-centre target types (ADR-0025 D-5)
            case "dimension"           -> dimensions.findCompanyIdByUid(uid);
            case "dimensionvalue"      -> dimensionValues.findCompanyIdByUid(uid);
            // inventory-depth (ADR-0028 D-10)
            case "stocklocation"       -> stockLocations.findCompanyIdByUid(uid);
            case "stocktransfer"       -> stockTransfers.findCompanyIdByUid(uid);
            case "stockcount"          -> stockCounts.findCompanyIdByUid(uid);
            case "stockbatch"          -> stockBatches.findCompanyIdByUid(uid);
            case "stockserial"         -> stockSerials.findCompanyIdByUid(uid);
            // van-stock reconciliation (D-8, ADR-0051)
            case "vanreconciliation"   -> vanReconciliations.findCompanyIdByUid(uid);
            // fixed-assets (ADR-0030 D-14)
            case "assetcategory"       -> assetCategories.findCompanyIdByUid(uid);
            case "fixedasset"          -> fixedAssets.findCompanyIdByUid(uid);
            case "depreciationrun"     -> depreciationRuns.findCompanyIdByUid(uid);
            // CRM target types (ADR-0031 D-11)
            case "lead"                -> crmLeads.findCompanyIdByUid(uid);
            case "opportunity"         -> crmOpportunities.findCompanyIdByUid(uid);
            case "activity"            -> crmActivities.findCompanyIdByUid(uid);
            case "pipelinestage"       -> crmPipelineStages.findCompanyIdByUid(uid);
            // procurement-depth (ADR-0027 D-10)
            case "requisition"         -> purchaseRequisitions.findCompanyIdByUid(uid);
            case "rfq"                 -> rfqs.findCompanyIdByUid(uid);
            case "supplierquote"       -> supplierQuotes.findCompanyIdByUid(uid);
            case "landedcost"          -> landedCosts.findCompanyIdByUid(uid);
            case "purchasereturn"      -> purchaseReturns.findCompanyIdByUid(uid);
            // sales-depth target types (ADR-0029)
            case "postill"             -> posTills.findCompanyIdByUid(uid);
            case "possession"          -> posSessions.findCompanyIdByUid(uid);
            case "blanketorder"        -> blanketOrders.findCompanyIdByUid(uid);
            case "standingorder"       -> standingOrders.findCompanyIdByUid(uid);
            case "pricetier"           -> priceTiers.findCompanyIdByUid(uid);
            case "customerprice"       -> customerPrices.findCompanyIdByUid(uid);
            case "promotion"           -> promotions.findCompanyIdByUid(uid);
            // HR & Payroll target types (ADR-0032 D-10)
            case "hrdepartment"        -> hrDepartments.findCompanyIdByUid(uid);
            case "employee"            -> hrEmployees.findCompanyIdByUid(uid);
            case "employmentcontract"  -> hrContracts.findCompanyIdByUid(uid);
            case "paycomponent"        -> hrPayComponents.findCompanyIdByUid(uid);
            case "leavetype"           -> hrLeaveTypes.findCompanyIdByUid(uid);
            case "leaverequest"        -> hrLeaveRequests.findCompanyIdByUid(uid);
            case "employeeloan"        -> hrLoans.findCompanyIdByUid(uid);
            case "payebandset"         -> hrPayeBandSets.findCompanyIdByUid(uid);
            case "statutoryrateset"    -> hrStatutoryRateSets.findCompanyIdByUid(uid);
            case "payrollrun"          -> hrPayrollRuns.findCompanyIdByUid(uid);
            case "payslip"             -> hrPayslips.findCompanyIdByUid(uid);
            // notifications (ADR-0024)
            case "notification"        -> notificationsRepo.findCompanyIdByUid(uid);
            case "notificationtype"    -> notificationTypesRepo.findCompanyIdByUid(uid);
            case "notificationpref"    -> notificationPrefsRepo.findCompanyIdByUid(uid);
            // projects (ADR-0033 D-4)
            case "project"             -> projectsRepo.findCompanyIdByUid(uid);
            case "projecttask"         -> projectTasksRepo.findCompanyIdByUid(uid);
            // budgeting target types (ADR-0034 D-13)
            case "budget"              -> budgetsRepo.findCompanyIdByUid(uid);
            case "budgetversion"       -> budgetVersionsRepo.findCompanyIdByUid(uid);
            // manufacturing target types (ADR-0035 D-13)
            case "workorder"           -> workOrdersRepo.findCompanyIdByUid(uid);
            case "workordercomponent"  -> workOrderComponentsRepo.findCompanyIdByUid(uid);
            case "workorderoperation"  -> workOrderOperationsRepo.findCompanyIdByUid(uid);
            // cash count (ADR-0050 D-7 PR-A)
            case "cashcount"           -> cashCounts.findCompanyIdByUid(uid);
            case "bankdeposit"         -> bankDeposits.findCompanyIdByUid(uid);
            // petty cash (ADR-0050 D-7 PR-B)
            case "pettycashfund"        -> pettyCashFunds.findCompanyIdByUid(uid);
            case "pettycashtransaction" -> pettyCashTransactions.findCompanyIdByUid(uid);
            // organisation is global (root-only, not company-scoped); unknown types deny.
            default -> Optional.empty();
        };
    }

    /** True if the caller may act in {@code companyId}: root, or it is their active company. */
    public boolean canActIn(RequestContext.Principal principal, Long companyId) {
        if (principal == null || companyId == null) {
            return false;
        }

        // P3-11 (ADR-0062). THE TENANT CHECK COMES FIRST, AND IT APPLIES TO ROOT.
        //
        // The `root ||` below short-circuits the company comparison, and `is_root` is
        // deployment-global. Guarding only the X-Branch-Uid header - as the plan originally framed
        // this - leaves the far larger surface open: 89 controllers take `@RequestParam Long
        // companyId` straight from the caller, and every one of them reaches here. One is_root row
        // would otherwise turn a query parameter into a read/write API over every tenant's ledger,
        // with no header and no exploit, writing rows that carry the victim's company_id and so look
        // native in every report.
        //
        // D-2 re-bounds root to "full authority inside my own organisation". This line is where that
        // sentence becomes true.
        //
        // isForeignTenant, not !isSameTenant: it fires only on a POSITIVE mismatch (both sides known
        // and different). A null organisation on either side is a data gap, not evidence, and denying
        // on it here would lock an unattributed account out of the entire product. See the method's
        // javadoc for why that trade costs nothing reachable. SYSTEM principals (null userId - the
        // eighteen outbox handlers) are exempt inside it, so replaying a committed event still works.
        if (tenancy.isForeignTenant(principal, companyTenants.organisationOf(companyId))) {
            return false;
        }

        return principal.root() || companyId.equals(principal.companyId());
    }

    /**
     * Whether the caller may act on the given target uid (root, or same active company). An
     * unresolvable target denies — never "allow because unknown".
     */
    public boolean canActOn(RequestContext.Principal principal, String targetType, String uid) {
        var targetCompany = companyIdOf(targetType, uid);

        if (principal != null && principal.root()) {
            // P3-11 (ADR-0062). Root's short-circuit used to return true before canActIn was ever
            // reached, which would have made the tenant check there dead code for every uid-addressed
            // operation - the larger half of the API. Root keeps exactly what it had inside its own
            // organisation, including acting across companies; what it loses is reach into another
            // tenant's row.
            //
            // An unresolvable target (a targetType companyIdOf does not know) still returns true, as
            // before. That is deliberate: making it deny would 403 root on endpoints that have
            // nothing to do with tenancy, and a target that cannot be resolved to a company cannot be
            // shown to belong to another tenant either.
            return targetCompany
                    .map(companyId ->
                            !tenancy.isForeignTenant(principal, companyTenants.organisationOf(companyId)))
                    .orElse(true);
        }

        return targetCompany
                .map(companyId -> canActIn(principal, companyId))
                .orElse(false);
    }

    /** Imperative form for the service layer (body-scoped ops): throw 403 if the caller can't act. */
    public void assertCanActIn(RequestContext.Principal principal, Long companyId) {
        if (!canActIn(principal, companyId)) {
            throw ForbiddenException.notPermitted();
        }
        // Audit the security-interesting bypass: root acting OUTSIDE its active company (a non-root
        // caller would have been denied here). Root acting within its own company is ordinary and is
        // already captured by the action's own audit row (ADR-0004 D-9).
        // Use recordIndependent (REQUIRES_NEW): assertCanActIn is also called from
        // @Transactional(readOnly = true) query paths (AR ageing/statement/balance, GL trial
        // balance), where a MANDATORY INSERT fails "cannot execute INSERT in a read-only
        // transaction" — turning a root cross-company report view into a 500 (ISSUES-REGISTER #11).
        // The bypass audit is an independent security record and commits in its own transaction.
        if (principal != null && principal.root() && companyId != null
                && !companyId.equals(principal.companyId())) {
            audit.recordIndependent(AuditEvent.of(AuditActions.ROOT_BYPASS, "companies", companyId, null)
                    .detail(Map.of("activeCompanyId", String.valueOf(principal.companyId()),
                            "targetCompanyId", String.valueOf(companyId))));
        }
    }
}
