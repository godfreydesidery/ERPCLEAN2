import 'dart:async';

import 'package:flutter/foundation.dart';

import 'api/api_client.dart';
import 'api/api_exception.dart';
import '../models/auth.dart';
import '../models/subscription.dart';
import 'api/token_manager.dart';
import 'config/hq_config.dart';
import 'json.dart';
import 'jwt.dart';
import 'lock/app_lock.dart';
import 'scope.dart';
import 'storage/secure_store.dart';

export 'scope.dart'
    show
        AllBranchesUnavailable,
        BranchRef,
        CompanyRef,
        kAllBranchesUnavailable,
        kAllBranchesUnavailableDetail;

/// The signed-in user, their permissions and the active company/branch.
///
/// Every screen reads this. Nothing here is cached across sign-outs: the token
/// manager clears storage and this object resets with it.
class Session extends ChangeNotifier {
  Session._(this._config, this._tokens, this._store, this.lock) {
    lock.onLockout = signOut;
  }

  /// [store] and [lock] are for tests; the app takes the platform's own.
  static Future<Session> create({SecureStore? store, AppLock? lock}) async {
    final config = await HqConfig.load();
    final s = store ?? SecureStore();
    final tokens = TokenManager(apiBase: config.apiBase, store: s);
    await tokens.load();
    return Session._(config, tokens, s, lock ?? AppLock(store: s));
  }

  /// The PIN / idle lock over the app (G-33).
  final AppLock lock;

  HqConfig _config;
  final TokenManager _tokens;
  final SecureStore _store;

  ApiClient? _api;

  String? userUid;

  /// The numeric user id, from the token. Shifts name their cashier by it.
  /// Null when the token does not say.
  String? userId;
  String? username;
  String? displayName;
  bool isRoot = false;
  String? companyUid;

  /// Numeric company id. Several list endpoints still take `companyId` as a
  /// query parameter rather than a uid, so the app resolves it once at sign-in.
  int? companyId;

  List<String> permissions = const [];

  /// An administrator set a temporary password: the user must choose their
  /// own before using the app (HQ-G24). From `/auth/me`.
  bool mustChangePassword = false;

  /// The company's subscription, for the banner (#455). From `/auth/me`.
  SubscriptionSummary? subscription;

  List<BranchRef> branches = const [];
  BranchRef? activeBranch;

  /// The companies the user may act in, keyed by uid. Best-effort: filled from
  /// `/companies/accessible`, plus the sign-in company from the token.
  Map<String, CompanyRef> companies = const {};

  HqConfig get config => _config;

  /// Name of the company the app is working in, when known.
  String? get companyName => companies[companyUid]?.name;

  /// The user's branches span more than one company — screens then name the
  /// company beside the branch so a figure is never read against the wrong one.
  bool get spansCompanies =>
      branches.map((b) => b.companyUid).toSet().length > 1;

  /// True while the user looks at every branch of the active company.
  ///
  /// [activeBranch] then stays set as the *anchor*: it is still sent as
  /// `X-Branch-Uid`, because the server takes the request's company from it,
  /// but reports are asked for without a branch so they cover the company
  /// (as far as the user may see it — the server applies its own branch rule).
  bool allBranches = false;

  /// The user's branches in the active company.
  List<BranchRef> get branchesInCompany =>
      branches.where((b) => b.companyUid == companyUid).toList(growable: false);

  /// Whether "All branches" is offered for [company]: only when the user has
  /// more than one branch there — with one it would be the same figures.
  bool canSeeAllBranchesOf(String company) =>
      branches.where((b) => b.companyUid == company).length > 1;

  /// The `branchUid` a report should be asked for: the active branch, or null
  /// (every branch) in the all-branches view.
  String? get reportBranchUid => allBranches ? null : activeBranch?.uid;

  /// What the figures on screen cover, e.g. "Mbezi", "All branches", or
  /// "Shayo Ltd · All branches" when the user works across companies.
  String get scopeLabel {
    final where =
        allBranches ? 'All branches' : (activeBranch?.name ?? 'No branch');
    final company = companyName;
    return spansCompanies && company != null && company.isNotEmpty
        ? '$company · $where'
        : where;
  }

  /// Changes whenever the company, branch or all-branches view does. The shell
  /// keys its pages on it so every screen reloads in the new scope.
  String get scopeKey =>
      scopeKeyOf(companyUid, allBranches ? '*' : activeBranch?.uid);

  bool get signedIn => _api != null && userUid != null;

  /// Permission check mirroring the backend: root short-circuits to allowed.
  /// Screens gate on this so a user without a code sees a clear message rather
  /// than a 403 that reads as "the app is broken".
  bool can(String code) => isRoot || permissions.contains(code);

  ApiClient get api {
    final a = _api;
    if (a == null) {
      throw StateError('Not signed in');
    }
    return a;
  }

  void _buildClient() {
    _api = ApiClient(apiBase: _config.apiBase, tokens: _tokens)
      ..branchUidOverride = activeBranch?.uid;
  }

  Future<void> setHost(String host) async {
    _config = HqConfig(baseHost: HqConfig.normaliseHost(host));
    await _config.save();
    _tokens.rebase(_config.apiBase);
    notifyListeners();
  }

  /// Sign in, then load identity, permissions and branch assignments.
  Future<void> signIn(String username, String password) async {
    final bare = ApiClient(apiBase: _config.apiBase, tokens: _tokens);
    final res = await bare.post(
      '/auth/login',
      body: {'username': username, 'password': password},
      noAuth: true,
    );
    final map = asMap(res);
    await _tokens.setSession(TokenBundle.fromJson(map));

    _buildClient();
    await _loadIdentity();
    final uid = userUid;
    if (uid != null) await lock.attach(uid, restored: false);
  }

  /// Changes the user's own password (`POST /auth/me/password`). The server
  /// signs out every other session and returns a fresh one for this phone.
  /// Throws [ApiException] — a wrong current password or a weak new one
  /// comes back with the server's own user-safe message.
  Future<void> changePassword(String current, String next) async {
    final res = await api.post('/auth/me/password',
        body: {'currentPassword': current, 'newPassword': next});
    await _tokens.setSession(TokenBundle.fromJson(asMap(res)));
    mustChangePassword = false;
    notifyListeners();
  }

  /// Confirms the signed-in user's password (`POST /auth/me/confirm-password`)
  /// — before choosing a PIN on a phone that was signed in without one. A
  /// wrong password counts towards the account's lockout, like a sign-in.
  Future<void> confirmPassword(String password) async {
    await api.post('/auth/me/confirm-password', body: {'password': password});
  }

  /// "Sign out all devices" (G-33): the server revokes every session this
  /// user has, on every phone and browser, then this phone signs out too.
  ///
  /// Unlike [signOut] this waits for the server and throws [ApiException]
  /// when it cannot be reached: the point is the other devices, so it must
  /// not look done when it is not.
  Future<void> signOutEverywhere() async {
    await api.post('/auth/me/logout-all');
    await signOut();
  }

  Future<void> _loadIdentity() async {
    final me = asMap(await api.get('/auth/me'));
    userUid = asStr(me['uid']);
    username = asStr(me['username']);
    displayName = asStr(me['displayName']);
    isRoot = asBool(me['isRoot']);
    mustChangePassword = asBool(me['mustChangePassword']);
    subscription = SubscriptionSummary.fromJson(me['subscription']);
    companyUid = asStr(me['activeCompanyUid']);
    permissions = (me['permissions'] as List?)
            ?.map((e) => e.toString())
            .toList(growable: false) ??
        const [];

    final list = await api.get('/auth/my-branches');
    branches = asList(list, BranchRef.fromJson)
        .where((b) => b.uid.isNotEmpty)
        .toList(growable: false);

    // Land where the user last worked on this device, if still assigned.
    final saved = await _store.readBranchUid(userUid);
    final initial = pickInitialBranch(branches, saved);
    final savedAll = await _store.readAllBranches(userUid);

    // Ask in the branch's scope, so "my organisation" is the branch's one.
    _api?.branchUidOverride = initial?.uid;
    await _loadCompanies();
    await _enter(initial);
    allBranches = savedAll &&
        initial != null &&
        canSeeAllBranchesOf(initial.companyUid);
    notifyListeners();
  }

  /// The sign-in company from the token (it carries `companyId` as a claim),
  /// then every company the user may act in from `/companies/accessible`.
  ///
  /// The second call is best-effort: without it the app still works in the
  /// sign-in company, and [_enter] falls back to the branch record for another.
  Future<void> _loadCompanies() async {
    final known = <String, CompanyRef>{};
    final token = await _tokens.accessTokenForRequest();
    userId = jwtSub(token);
    final claims = jwtClaims(token);
    final tokenCompanyId = asInt(claims?['companyId']);
    final signInCompany = companyUid;
    if (signInCompany != null && tokenCompanyId != null) {
      known[signInCompany] =
          CompanyRef(uid: signInCompany, id: tokenCompanyId, name: '');
    }

    try {
      final org = asMap(await api.get('/organisations/current'));
      final orgUid = asStr(org['uid']);
      if (orgUid != null) {
        final list = await api.get(
          '/companies/accessible',
          query: {'organisationUid': orgUid},
        );
        for (final c in asList(list, CompanyRef.fromJson)) {
          if (c.uid.isEmpty) continue;
          final prior = known[c.uid];
          known[c.uid] = CompanyRef(
            uid: c.uid,
            id: c.id ?? prior?.id,
            name: c.name,
          );
        }
      }
    } on ApiException {
      // Keep the sign-in company; names stay unknown.
    }
    companies = known;
  }

  /// Make [branch] the scope of every request, and the company with it.
  ///
  /// The server moves the request into the branch's company when it sees the
  /// header, so the `companyUid` / `companyId` the app sends must follow too.
  Future<void> _enter(BranchRef? branch) async {
    activeBranch = branch;
    _api?.branchUidOverride = branch?.uid;
    if (branch == null) {
      // No branch assignment: stay in the sign-in company, as before.
      companyId = companies[companyUid]?.id;
      return;
    }

    if (branch.companyUid.isNotEmpty) companyUid = branch.companyUid;
    var id = companies[companyUid]?.id;
    if (id == null) {
      // Not in the accessible list (older server, or the call failed): the
      // branch record names its company id. Needs BRANCH.VIEW; if that is
      // refused too, the id stays unknown and company lists show nothing
      // rather than another company's rows.
      try {
        final b = asMap(await api.get('/branches/uid/${branch.uid}'));
        id = asInt(b['companyId']);
        final bid = asStr(b['id']);
        if (bid != null && bid.isNotEmpty) _branchIds[branch.uid] = bid;
        final cu = companyUid;
        if (id != null && cu != null) {
          companies = {
            ...companies,
            cu: CompanyRef(uid: cu, id: id, name: companies[cu]?.name ?? ''),
          };
        }
      } on ApiException {
        id = null;
      }
    }
    companyId = id;
  }

  final Map<String, String> _branchIds = {};

  /// Numeric id of the active branch (`GET /branches/uid/{uid}`), for the few
  /// lists that only carry a branch id. Null when it cannot be read — the
  /// caller then matches on the branch name instead.
  Future<String?> activeBranchId() async {
    final uid = activeBranch?.uid;
    if (uid == null) return null;
    return branchIdOf(uid);
  }

  /// Numeric ids of the user's branches in the active company, keyed by id,
  /// valued by branch name — for lists that carry only a branch id. Branches
  /// whose id cannot be read are left out.
  Future<Map<String, String>> branchNamesById() async {
    final out = <String, String>{};
    for (final b in branchesInCompany) {
      final id = await branchIdOf(b.uid);
      if (id != null) out[id] = b.name;
    }
    return out;
  }

  /// Numeric id of branch [uid] (`GET /branches/uid/{uid}`), cached; null
  /// when it cannot be read.
  Future<String?> branchIdOf(String uid) async {
    final known = _branchIds[uid];
    if (known != null) return known;
    try {
      final id = asStr(asMap(await api.get('/branches/uid/$uid'))['id']);
      if (id != null && id.isNotEmpty) _branchIds[uid] = id;
      return id;
    } on ApiException {
      return null;
    }
  }

  /// Work in one branch.
  Future<void> switchBranch(BranchRef branch) async {
    if (branch.uid == activeBranch?.uid && !allBranches) return;
    allBranches = false;
    if (branch.uid != activeBranch?.uid) await _enter(branch);
    await _store.saveBranchUid(userUid, branch.uid);
    await _store.saveAllBranches(userUid, false);
    notifyListeners();
  }

  /// Look at every branch of [company]. The anchor branch is the current one
  /// if it is in that company, else the user's default there, else the first.
  Future<void> showAllBranches(String company) async {
    if (!canSeeAllBranchesOf(company)) return;
    final inCompany =
        branches.where((b) => b.companyUid == company).toList(growable: false);
    final current = activeBranch;
    final anchor = current != null && current.companyUid == company
        ? current
        : pickInitialBranch(inCompany, null)!;
    if (anchor.uid != activeBranch?.uid) await _enter(anchor);
    allBranches = true;
    await _store.saveBranchUid(userUid, anchor.uid);
    await _store.saveAllBranches(userUid, true);
    notifyListeners();
  }

  /// Restore a session saved on this device, if the refresh token still works.
  Future<bool> restore() async {
    final saved = await _store.readSession();
    if (saved == null || saved.refreshToken.isEmpty) return false;
    _buildClient();
    try {
      await _loadIdentity();
      final uid = userUid;
      if (uid != null) await lock.attach(uid, restored: true);
      return signedIn;
    } on ApiException {
      await signOut();
      return false;
    }
  }

  /// Sign out on this phone, and end the session on the server too.
  ///
  /// The refresh token is revoked server-side (`/auth/logout`) without waiting
  /// for the answer: local storage is cleared at once whether or not the
  /// server can be reached, so sign-out never hangs on a weak network.
  Future<void> signOut() async {
    final refresh = _tokens.bundle?.refreshToken;
    if (refresh != null && refresh.isNotEmpty) {
      unawaited(_tokens.revoke(refresh));
    }
    await _tokens.clear();
    await lock.detach();
    _api = null;
    userUid = null;
    userId = null;
    username = null;
    displayName = null;
    isRoot = false;
    companyUid = null;
    companyId = null;
    permissions = const [];
    mustChangePassword = false;
    subscription = null;
    branches = const [];
    activeBranch = null;
    allBranches = false;
    companies = const {};
    notifyListeners();
  }
}
