/**
 * Notifications module models — mirrors backend DTOs verbatim.
 * All Long/BigDecimal fields are typed string (wire serialisation).
 * Enums are typed as their literal string values.
 */

// ── Notification (inbox) ──────────────────────────────────────────────────────

export interface NotificationDto {
  id: string;
  uid: string;
  companyId: string;
  typeKey: string;
  channel: string;
  severity: string;
  title: string;
  body: string;
  sourceAggregateType: string;
  sourceUid: string;
  linkRoute: string;
  read: boolean;
  readAt: string | null;
  createdAt: string;
}

export interface UnreadCountDto {
  /** Long on the wire — serialised as string. */
  count: string;
}

// ── Notification Preference ────────────────────────────────────────────────────

export interface NotificationPreferenceDto {
  id: string;
  uid: string;
  companyId: string;
  userId: string;
  typeKey: string;
  muted: boolean;
  channelsEnabled: string | null;
}

export interface SetPreferenceRequest {
  muted: boolean;
  channelsEnabled: string;
}

// ── Admin: Notification Type ───────────────────────────────────────────────────

export type NotificationTypeStatus = 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';

export interface NotificationTypeDto {
  id: string;
  uid: string;
  companyId: string;
  typeKey: string;
  displayName: string;
  description: string;
  audiencePermission: string;
  branchScoped: boolean;
  defaultChannels: string;
  severity: string;
  titleTemplate: string;
  bodyTemplate: string;
  linkRouteTemplate: string;
  companyEnabled: boolean;
  /** Users cannot mute it. */
  required: boolean;
  /** Whether this alert can be sent by email or SMS yet. */
  emailAvailable: boolean;
  /** Both empty: everyone who holds the alert's permission gets the email. */
  emailRoleUids: string[];
  emailUserUids: string[];
  /** SMS goes only to these. */
  smsRoleUids: string[];
  smsUserUids: string[];
  status: NotificationTypeStatus;
}

export interface SaveAlertSettingsRequest {
  email: boolean;
  required: boolean;
  emailRoleUids: string[];
  emailUserUids: string[];
  sms: boolean;
  smsRoleUids: string[];
  smsUserUids: string[];
}

export interface AlertRecipientOptionsDto {
  roles: { uid: string; name: string }[];
  users: { uid: string; name: string; hasEmail: boolean; hasPhone: boolean }[];
}

export interface SetCompanyTypeStateRequest {
  enabled: boolean;
}

// ── Admin: Notification Delivery ──────────────────────────────────────────────

export interface NotificationDeliveryDto {
  id: string;
  uid: string;
  /** Nullable — null for company-level NO_AUDIENCE diagnostics. */
  notificationId: string | null;
  companyId: string;
  typeKey: string;
  /** Nullable. */
  recipientUserId: string | null;
  recipientName?: string | null;
  channel: string;
  outcome: string;
  suppressionReason: string | null;
  /** Java short serialised as number. */
  attemptNo: number;
  error: string | null;
  triggerKey: string;
  attemptedAt: string;
  completedAt: string | null;
}

// ── Sending accounts ──────────────────────────────────────────────────────────

export type ChannelMode = 'OFF' | 'PLATFORM' | 'OWN';
export type NotificationAccountStatus = 'DRAFT' | 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';

export interface NotificationAccountDto {
  uid: string;
  channel: string;
  provider: string;
  name: string;
  priority: number;
  status: NotificationAccountStatus;
  companyOnly: boolean;
  editable: boolean;
  settings: Record<string, string>;
  /** Only the last characters of each saved secret; the server never sends the secret. */
  savedSecrets: Record<string, string>;
  secretsUnreadable: boolean;
  lastTestedAt: string | null;
  lastSentAt: string | null;
  lastFailedAt: string | null;
  lastError: string | null;
}

export interface ProviderField {
  key: string;
  label: string;
  secret: boolean;
  required: boolean;
}

export interface NotificationProvider {
  channel: string;
  code: string;
  name: string;
  fields: ProviderField[];
}

export interface NotificationAccountsDto {
  canManageTenant: boolean;
  secretsReady: boolean;
  channels: { channel: string; mode: ChannelMode; platformReady: boolean; platformOffered: boolean;
    /** Messages a day through the tenant's own accounts; null: no limit. */
    ownDailyLimit: number | null; ownSentToday: number;
    /** Prepaid messages left for the OrbixERP account; null: the channel is not prepaid. */
    credit: number | null }[];
  providers: NotificationProvider[];
  accounts: NotificationAccountDto[];
}

export interface SaveNotificationAccountRequest {
  channel: string;
  provider: string;
  name: string;
  priority: number;
  companyOnly: boolean;
  settings: Record<string, string>;
  secrets: Record<string, string>;
}

export interface TestAccountResultDto {
  accepted: boolean;
  error: string | null;
  account: NotificationAccountDto;
}

/** Messages on one day: sent (or possibly sent), refused by the mail server, not sent. */
export interface SendingCount {
  used: number;
  refused: number;
  heldBack: number;
}

export interface TenantSendingDto {
  organisationUid: string;
  name: string;
  stopped: boolean;
  stopReason: string | null;
  /** Null: the default applies. */
  ownDailyLimit: number | null;
  dailyLimit: number;
  platform: SendingCount;
  own: SendingCount;
  /** Set by the tenant for its own accounts; null: no limit. */
  ownAccountLimit: number | null;
  last30Days: number;
  /** Prepaid messages left; null: it never had any. Always null for email. */
  credit: number | null;
}

/** One channel as the platform operator sees it. */
export interface PlatformSendingDto {
  day: string;
  today: string;
  stopped: boolean;
  stopReason: string | null;
  defaultDailyLimit: number;
  tenants: TenantSendingDto[];
}
