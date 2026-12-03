import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';

/** Remembered per browser so the sign-in screen (before any tenant is known) wears the last brand. */
const STORAGE_KEY = 'erp.brandColor';
const HEX = /^#[0-9a-fA-F]{6}$/;

/** Every custom property apply() writes, so a reset removes exactly these. */
const PROPS = [
  '--erp-primary',
  '--erp-primary-hover',
  '--erp-primary-active',
  '--erp-primary-soft',
  '--erp-accent',
  '--erp-ring',
  '--bs-primary-rgb',
  '--bs-link-color-rgb',
  '--bs-info-rgb',
  '--bs-info-border-subtle',
] as const;

/**
 * Applies a tenant's brand colour (V118, set by the platform operator) to the whole app by
 * overriding the brand tokens on <html>. styles.scss derives every primary button, link, focus ring
 * and active-menu accent from these tokens, so nothing else needs to know a brand exists.
 *
 * Status colours (ok / warn / danger) are deliberately NOT touched: "Overdue" must mean the same in
 * every client's app. The server already refuses colours too light for white text (WCAG AA).
 */
@Injectable({ providedIn: 'root' })
export class BrandThemeService {
  private readonly doc = inject(DOCUMENT);

  /** Applies `color` (#rrggbb), or restores the product default for null / anything malformed. */
  apply(color: string | null | undefined): void {
    const style = this.doc.documentElement.style;
    if (!color || !HEX.test(color)) {
      PROPS.forEach((p) => style.removeProperty(p));
      this.remember(null);
      return;
    }
    const rgb = toRgb(color);
    const csv = rgb.join(', ');
    style.setProperty('--erp-primary', color);
    style.setProperty('--erp-primary-hover', toHex(mix(rgb, [0, 0, 0], 0.12)));
    style.setProperty('--erp-primary-active', toHex(mix(rgb, [0, 0, 0], 0.24)));
    style.setProperty('--erp-primary-soft', toHex(mix(rgb, [255, 255, 255], 0.92)));
    style.setProperty('--erp-accent', toHex(mix(rgb, [0, 0, 0], 0.12)));
    style.setProperty('--erp-ring', `0 0 0 3px rgba(${csv}, 0.18)`);
    style.setProperty('--bs-primary-rgb', csv);
    style.setProperty('--bs-link-color-rgb', csv);
    style.setProperty('--bs-info-rgb', csv);
    style.setProperty('--bs-info-border-subtle', toHex(mix(rgb, [255, 255, 255], 0.75)));
    this.remember(color.toLowerCase());
  }

  /** Re-applies the colour this browser last saw, without waiting for the server. */
  applyRemembered(): void {
    const stored = this.read();
    if (stored && HEX.test(stored)) {
      this.apply(stored);
    }
  }

  private read(): string | null {
    try {
      return localStorage.getItem(STORAGE_KEY);
    } catch {
      return null; // storage blocked (private mode, policy) — the default theme is fine
    }
  }

  private remember(color: string | null): void {
    try {
      if (color) localStorage.setItem(STORAGE_KEY, color);
      else localStorage.removeItem(STORAGE_KEY);
    } catch {
      // storage blocked — remembering is a convenience only
    }
  }
}

type Rgb = [number, number, number];

function toRgb(hex: string): Rgb {
  const n = parseInt(hex.slice(1), 16);
  return [(n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff];
}

/** Moves `from` toward `to` by `amount` (0..1), per channel. */
function mix(from: Rgb, to: Rgb, amount: number): Rgb {
  return from.map((c, i) => Math.round(c + (to[i] - c) * amount)) as Rgb;
}

function toHex(rgb: Rgb): string {
  return '#' + rgb.map((c) => c.toString(16).padStart(2, '0')).join('');
}
