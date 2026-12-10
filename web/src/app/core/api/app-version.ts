/**
 * The web client's identity on the wire (ADR-0075, ruling H): sent as X-Client-App / X-Client-Version
 * on every API call so the server can tell clients apart. The web app has no version source of its
 * own (package.json is 0.0.0), so this single constant is it: bump it with each release.
 */
export const CLIENT_APP = 'web';
export const APP_VERSION = '1.12.0';
