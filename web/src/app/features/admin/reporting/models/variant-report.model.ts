import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/** Stock and Sales by Variant — GET /api/v1/reports/variants. */
export interface VariantReportAttributeDto {
  readonly attributeUid: string;
  readonly name: string;
  readonly valueUid: string;
  readonly value: string;
  readonly sortOrder: number;
}

export interface VariantReportRowDto {
  readonly productUid: string;
  readonly productCode: string;
  readonly productName: string;
  readonly attributes: readonly VariantReportAttributeDto[];
  readonly baseUnit: string | null;
  /** Null when the caller may not see stock. */
  readonly onHand: number | null;
  /** Null when the caller may not see sales. */
  readonly qtySold: number | null;
  readonly salesAmount: number | null;
}

export interface VariantReportGroupDto {
  readonly groupUid: string;
  readonly groupName: string;
  /** Null when the variants are kept in different units. */
  readonly baseUnit: string | null;
  /** True: quantities are not added together, so the group's quantity totals are null. */
  readonly mixedUnits: boolean;
  readonly onHand: number | null;
  readonly qtySold: number | null;
  readonly salesAmount: number | null;
  readonly variants: readonly VariantReportRowDto[];
}

export interface VariantReportValueOptionDto {
  readonly valueUid: string;
  readonly attributeName: string;
  readonly value: string;
}

export interface VariantReportDto {
  readonly company: ReportCompanyHeaderDto;
  readonly fromDate: string | null;
  readonly toDate: string | null;
  readonly branchLabel: string;
  readonly groupSearch: string | null;
  readonly attributeFilter: string | null;
  readonly currency: string;
  readonly stockVisible: boolean;
  readonly salesVisible: boolean;
  readonly groups: readonly VariantReportGroupDto[];
  readonly variantCount: number;
  readonly totalSalesAmount: number | null;
  readonly attributeOptions: readonly VariantReportValueOptionDto[];
  readonly generatedAt: string;
}

export interface VariantReportFilter {
  /** Null for a caller who sees stock only: the server asks for dates only for the sales side. */
  readonly fromDate: string | null;
  readonly toDate: string | null;
  readonly branchUid: string | null;
  readonly groupSearch: string | null;
  readonly attributeValueUid: string | null;
}
