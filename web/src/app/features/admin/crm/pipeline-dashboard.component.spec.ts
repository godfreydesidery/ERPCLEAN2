import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { SessionStore } from '../../../core/auth/session.store';
import { BranchService } from '../branch/branch.service';
import { CompanyService } from '../company/company.service';
import { OrganisationService } from '../organisation/organisation.service';
import { PipelineDashboardComponent } from './pipeline-dashboard.component';

describe('PipelineDashboardComponent — branch it opens on (W26)', () => {
  afterEach(() => TestBed.resetTestingModule());

  function open(activeBranchUid: string | null) {
    TestBed.configureTestingModule({
      imports: [PipelineDashboardComponent],
      providers: [
        provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: OrganisationService, useValue: { current: () => of({ uid: 'ORG1' }) } },
        { provide: CompanyService, useValue: { list: () => of([{ uid: 'CO1', id: '10', name: 'Co' }]) } },
        { provide: BranchService, useValue: { list: () => of([
          { uid: 'B0', id: '1', name: 'Closed', status: 'ARCHIVED' },
          { uid: 'B1', id: '2', name: 'First', status: 'ACTIVE' },
          { uid: 'B2', id: '3', name: 'Second', status: 'ACTIVE' },
        ]) } },
        { provide: SessionStore, useValue: {
          hasPermission: () => true, isAuthenticated: signal(true), user: signal(null),
          permissions: signal([]), activeBranchUid: signal(activeBranchUid),
        } },
      ],
    });
    return TestBed.createComponent(PipelineDashboardComponent).componentInstance;
  }

  it('opens on the branch the user is working in', () => {
    expect(open('B2').selectedBranchId()).toBe('3');
  });

  it('never opens on, or offers, an archived branch', () => {
    const comp = open(null);
    expect(comp.selectedBranchId()).toBe('2');
    expect(comp.branches().map((b) => b.uid)).toEqual(['B1', 'B2']);
  });
});
