import { ReportCompanyHeaderDto } from '../../models/report-company-header.model';

/**
 * Kitchen speed (RST-G27) — mirrors `GET /api/v1/reports/restaurant/kitchen-speed`. Minutes from
 * an item being sent to its prep station until it was marked ready; null when none was marked.
 */
export interface KitchenSpeedRowDto {
  label: string;
  linesSent: number;
  linesReady: number;
  avgMinutes: number | null;
  medianMinutes: number | null;
  maxMinutes: number | null;
}

export interface KitchenSpeedDto {
  company: ReportCompanyHeaderDto;
  fromDate: string;
  toDate: string;
  branchName: string | null;
  stations: KitchenSpeedRowDto[];
  days: KitchenSpeedRowDto[];
  total: KitchenSpeedRowDto;
  generatedAt: string;
}

export interface KitchenSpeedFilter {
  fromDate: string;
  toDate: string;
  branchUid: string | null;
}
