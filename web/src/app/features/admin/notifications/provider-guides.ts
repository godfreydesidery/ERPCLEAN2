/** Help shown while adding a sending account. Keyed by the provider code the server sends. */
export interface ProviderPreset {
  code: string;
  label: string;
  /** Filled in when chosen; the user can still change them. */
  values: Record<string, string>;
  note?: string;
}

export interface FieldGuide {
  /** An example, shown inside the empty box. */
  placeholder?: string;
  /** A rule that must stay readable while typing. */
  hint?: string;
  /** Offered in a dropdown, with "Other" for anything else. */
  options?: { value: string; label: string }[];
}

export interface ProviderGuide {
  fields: Record<string, FieldGuide>;
  presets: ProviderPreset[];
  /** Always shown for this provider. */
  note?: string;
  /** When a saved secret must be typed again. */
  reenter?: string;
}

export const PROVIDER_GUIDES: Readonly<Record<string, ProviderGuide>> = {
  smtp: {
    fields: {
      host: { placeholder: 'smtp.example.com' },
      port: {
        placeholder: '587',
        options: [
          { value: '587', label: '587 (most providers)' },
          { value: '465', label: '465 (SSL)' },
          { value: '2525', label: '2525' },
          { value: '25', label: '25' },
        ],
      },
      username: { placeholder: 'alerts@yourcompany.com' },
      password: { placeholder: 'Password or app password' },
      from: { placeholder: 'alerts@yourcompany.com', hint: 'Most providers only accept the same address as the user name.' },
    },
    presets: [
      {
        code: 'gmail',
        label: 'Gmail or Google Workspace',
        values: { host: 'smtp.gmail.com', port: '587' },
        note: 'Use an app password, not your normal password. Turn on 2-Step Verification in the Google account, then create an app password there.',
      },
      {
        code: 'microsoft',
        label: 'Microsoft 365',
        values: { host: 'smtp.office365.com', port: '587' },
        note: 'This works only if your Microsoft administrator allows SMTP sign-in with a password for this mailbox. Microsoft is phasing it out, so another provider is safer for a new account.',
      },
      { code: 'other', label: 'Another provider', values: {} },
    ],
    reenter: 'If you change the server, port or user name, type it again.',
  },
  beem: {
    fields: {
      senderId: { placeholder: 'MYSHOP', hint: 'Up to 11 characters, exactly as approved in your Beem account.' },
      apiKey: { placeholder: 'Copy it from your Beem account' },
      secretKey: { placeholder: 'Copy it from your Beem account' },
    },
    presets: [],
    note: 'Beem charges your Beem account for every SMS, including the test.',
  },
};

/** The dropdown entry that opens a box for typing something else. */
export const OTHER = 'other';
