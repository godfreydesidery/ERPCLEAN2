/**
 * StockMovementReportService — B-26 row filters (movement type, adjustment reason, posted by).
 * They are sent only in DETAIL mode; SUMMARY ignores them server-side, so they are not sent.
 */
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { StockMovementReportService } from './stock-movement-report.service';

describe('StockMovementReportService', () => {
  let service: StockMovementReportService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(StockMovementReportService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    TestBed.resetTestingModule();
  });

  it('sends the row filters in DETAIL mode', () => {
    service
      .report({
        fromDate: '2026-12-01',
        toDate: '2026-12-22',
        mode: 'DETAIL',
        movementType: 'ADJUSTMENT',
        reason: 'DAMAGE',
        userUid: 'U1',
      })
      .subscribe();

    const req = httpMock.expectOne((r) => r.url.endsWith('/reports/stock-movement'));
    expect(req.request.params.get('movementType')).toBe('ADJUSTMENT');
    expect(req.request.params.get('reason')).toBe('DAMAGE');
    expect(req.request.params.get('userUid')).toBe('U1');
    req.flush({});
  });

  it('drops the row filters in SUMMARY mode', () => {
    service
      .export(
        {
          fromDate: '2026-12-01',
          toDate: '2026-12-22',
          mode: 'SUMMARY',
          movementType: 'ADJUSTMENT',
          reason: 'DAMAGE',
          userUid: 'U1',
        },
        'XLSX',
      )
      .subscribe();

    const req = httpMock.expectOne((r) => r.url.endsWith('/reports/stock-movement/export'));
    expect(req.request.params.has('movementType')).toBe(false);
    expect(req.request.params.has('reason')).toBe(false);
    expect(req.request.params.has('userUid')).toBe(false);
    expect(req.request.params.get('format')).toBe('XLSX');
    req.flush(new Blob());
  });
});
