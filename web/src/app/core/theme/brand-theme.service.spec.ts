import { TestBed } from '@angular/core/testing';
import { BrandThemeService } from './brand-theme.service';

describe('BrandThemeService (V118 brand colour)', () => {
  let service: BrandThemeService;
  const root = () => document.documentElement.style;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({});
    service = TestBed.inject(BrandThemeService);
  });

  afterEach(() => {
    service.apply(null);
    localStorage.clear();
  });

  it('paints the brand tokens Bootstrap and the kit read', () => {
    service.apply('#9b1c3c');

    expect(root().getPropertyValue('--erp-primary')).toBe('#9b1c3c');
    expect(root().getPropertyValue('--bs-primary-rgb')).toBe('155, 28, 60');
    expect(root().getPropertyValue('--erp-ring')).toContain('rgba(155, 28, 60, 0.18)');
    // Hover is darker than the brand, soft is near-white — both derived, never hand-entered.
    expect(root().getPropertyValue('--erp-primary-hover')).toBe('#881935');
    expect(root().getPropertyValue('--erp-primary-soft')).toBe('#f7edef');
  });

  it('remembers the colour so the sign-in screen can wear it', () => {
    service.apply('#2B2D33');
    expect(localStorage.getItem('erp.brandColor')).toBe('#2b2d33');

    root().removeProperty('--erp-primary');
    service.applyRemembered();
    expect(root().getPropertyValue('--erp-primary')).toBe('#2B2D33'.toLowerCase());
  });

  it('null returns to the product default and forgets the colour', () => {
    service.apply('#9b1c3c');
    service.apply(null);

    expect(root().getPropertyValue('--erp-primary')).toBe('');
    expect(root().getPropertyValue('--bs-primary-rgb')).toBe('');
    expect(localStorage.getItem('erp.brandColor')).toBeNull();
  });

  it('ignores anything that is not #rrggbb rather than painting garbage', () => {
    service.apply('red; background: url(x)');
    expect(root().getPropertyValue('--erp-primary')).toBe('');
  });
});
