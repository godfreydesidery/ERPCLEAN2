import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { NotificationDeliveryLogComponent } from './notification-delivery-log.component';

describe('NotificationDeliveryLogComponent', () => {
  it('says in plain words why a message was not sent', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    const comp = TestBed.createComponent(NotificationDeliveryLogComponent).componentInstance;
    expect(comp.reasonText('NO_CREDIT')).toBe('No SMS messages left');
    expect(comp.reasonText('DAILY_LIMIT')).toBe('Daily limit');
    expect(comp.reasonText(null)).toBe('—');
  });
});
