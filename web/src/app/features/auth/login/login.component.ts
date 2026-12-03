import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { BrandThemeService } from '../../../core/theme/brand-theme.service';

/**
 * Login screen (theme adopted from the Orbix Engine reference). On success, routes to the admin
 * area — or back to the `returnUrl` the user was bounced from (session timeout / protected-route
 * guard), if one was supplied. Shows a single generic error for any auth failure (the backend never
 * discloses which factor failed) and a clear "locked" message when the account is locked.
 */
@Component({
  selector: 'app-login',
  imports: [FormsModule],
  templateUrl: './login.component.html',
  styleUrl: './login.component.scss',
})
export class LoginComponent {
  /** Shown after a failed sign-in with a name typed without its "@organisation" part. */
  static readonly FULL_NAME_HINT =
    'If your sign-in name has a part after "@" (for example name@your-company), type it in full.';

  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  constructor() {
    // Before sign-in no tenant is known; wear the brand this browser last saw (V118).
    inject(BrandThemeService).applyRemembered();
  }

  readonly username = signal('');
  readonly password = signal('');
  readonly submitting = signal(false);
  readonly showPassword = signal(false);
  readonly error = signal<string | null>(null);
  readonly year = new Date().getFullYear();

  submit(): void {
    if (!this.username().trim() || !this.password()) {
      this.error.set('Enter your username and password.');
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    this.auth.login({ username: this.username().trim(), password: this.password() }).subscribe({
      next: () => this.router.navigateByUrl(this.returnTarget()),
      error: (err) => {
        // LUI-16: on a shared installation a bare name is not resolved server-side, so a clerk
        // who typed "asha" instead of "asha@duka" needs to be told the name has two parts.
        const bareName = !this.username().includes('@');
        const status = (err as { status?: number })?.status;
        this.error.set(
          bareName && status === 401
            ? `${this.messageFrom(err)} ${LoginComponent.FULL_NAME_HINT}`
            : this.messageFrom(err),
        );
        this.submitting.set(false);
      },
    });
  }

  /**
   * The post-login destination: the `returnUrl` query param if present and safe, else the admin
   * dashboard. Only same-origin relative paths are honoured — anything not starting with a single
   * '/' (e.g. a protocol-relative '//evil.com') is rejected to close an open-redirect vector.
   */
  private returnTarget(): string {
    const target = this.route.snapshot.queryParamMap.get('returnUrl');
    return target && target.startsWith('/') && !target.startsWith('//') ? target : '/admin';
  }

  private messageFrom(err: unknown): string {
    const errors = (err as { error?: { errors?: string[] } })?.error?.errors;
    return errors?.length ? errors[0] : 'Sign-in failed. Please try again.';
  }
}
