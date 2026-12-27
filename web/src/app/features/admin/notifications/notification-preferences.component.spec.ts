import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { AlertService } from '../../../core/feedback/alert.service';
import { SessionStore } from '../../../core/auth/session.store';
import { NotificationPreferencesComponent } from './notification-preferences.component';
import { NotificationsService } from './notifications.service';

describe('NotificationPreferencesComponent — words instead of codes (W19)', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('names the notification and offers tick boxes that save the same channel codes', async () => {
    const upsertPreference = vi.fn(() => of({ typeKey: 'LOW_STOCK', muted: false, channelsEnabled: 'IN_APP,EMAIL' }));
    TestBed.configureTestingModule({
      imports: [NotificationPreferencesComponent],
      providers: [
        { provide: NotificationsService, useValue: {
          listPreferences: () => of([{ typeKey: 'LOW_STOCK', muted: false, channelsEnabled: 'IN_APP' }]),
          upsertPreference,
        } },
        { provide: AlertService, useValue: { success: vi.fn(), error: vi.fn() } },
        { provide: SessionStore, useValue: { hasPermission: () => true, permissions: signal([]), user: signal(null) } },
      ],
    });
    const fixture = TestBed.createComponent(NotificationPreferencesComponent);
    await Promise.resolve();
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Low stock');
    expect(el.textContent).not.toContain('LOW_STOCK');

    const boxes = Array.from(el.querySelectorAll<HTMLInputElement>('.form-check-inline input'));
    expect(boxes.map((b) => b.checked)).toEqual([true, false]);
    boxes[1].click();
    fixture.componentInstance.save('LOW_STOCK');
    expect(upsertPreference).toHaveBeenCalledWith('LOW_STOCK', { muted: false, channelsEnabled: 'IN_APP,EMAIL' });
  });
});
