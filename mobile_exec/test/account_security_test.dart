// G-33 / HQ-G03 / HQ-G24 against a stand-in ERP: the must-change-password
// flag, the password change, the PIN asked for after sign-in, and
// "sign out all devices".
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/core/api/api_exception.dart';
import 'package:orbix_hq/core/session.dart';

int _epoch(Duration fromNow) =>
    DateTime.now().add(fromNow).millisecondsSinceEpoch ~/ 1000;

Map<String, Object?> _token(String refresh) => {
      'accessToken': 'access-$refresh',
      'accessTokenExpiresAt': _epoch(const Duration(minutes: 15)),
      'refreshToken': refresh,
      'user': {'uid': 'U1', 'username': 'owner'},
    };

/// Records every call; [mustChange] drives `/auth/me`, [logoutAllStatus]
/// the answer to "sign out all devices".
Future<(HttpServer, List<(String, String)>)> _fakeErp({
  bool mustChange = false,
  int logoutAllStatus = 204,
}) async {
  final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
  final calls = <(String, String)>[];
  var mustChangeNow = mustChange;
  server.listen((req) async {
    final body = await utf8.decoder.bind(req).join();
    final path = req.uri.path.replaceFirst('/api/v1', '');
    calls.add((path, body));
    Object? data;
    var status = 200;
    switch (path) {
      case '/auth/login':
        data = _token('refresh-1');
      case '/auth/me':
        data = {
          'uid': 'U1',
          'username': 'owner',
          'isRoot': false,
          'activeCompanyUid': 'C1',
          'permissions': ['SALES.INVOICE.VIEW'],
          'mustChangePassword': mustChangeNow,
        };
      case '/auth/my-branches':
        data = [
          {'branchUid': 'B1', 'branchName': 'Mbezi', 'companyUid': 'C1', 'isDefault': true},
        ];
      case '/auth/me/password':
        final j = jsonDecode(body) as Map;
        if (j['currentPassword'] != 'Temp-pass-123') {
          status = 400;
          data = null;
        } else {
          mustChangeNow = false;
          data = _token('refresh-2');
        }
      case '/auth/me/logout-all':
        status = logoutAllStatus;
      case '/auth/logout':
        status = 204;
      default:
        status = 404;
    }
    req.response.statusCode = status;
    if (status != 204) {
      req.response.headers.contentType = ContentType.json;
      req.response.write(jsonEncode({
        'data': data,
        'errors': status == 400
            ? ['Your current password is not correct.']
            : status >= 300
                ? ['Something went wrong']
                : [],
      }));
    }
    await req.response.close();
  });
  return (server, calls);
}

Future<Session> _session(HttpServer server) async {
  SharedPreferences.setMockInitialValues(<String, Object>{
    'hq.base_host': 'http://127.0.0.1:${server.port}',
  });
  return Session.create();
}

void main() {
  test('a temporary password is flagged, and changing it clears the flag',
      () async {
    final (server, calls) = await _fakeErp(mustChange: true);
    addTearDown(() => server.close(force: true));
    final session = await _session(server);

    await session.signIn('owner', 'Temp-pass-123');
    expect(session.mustChangePassword, isTrue);

    await expectLater(
      session.changePassword('wrong', 'My-new-pass-456'),
      throwsA(isA<ApiException>().having(
          (e) => e.message, 'message', contains('not correct'))),
    );
    expect(session.mustChangePassword, isTrue);

    await session.changePassword('Temp-pass-123', 'My-new-pass-456');
    expect(session.mustChangePassword, isFalse);
    final sent = calls.lastWhere((c) => c.$1 == '/auth/me/password').$2;
    expect(jsonDecode(sent), {
      'currentPassword': 'Temp-pass-123',
      'newPassword': 'My-new-pass-456',
    });
    // The fresh session the server returned is the one kept.
    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), 'refresh-2');
  });

  test('a password sign-in asks for a PIN but does not lock', () async {
    final (server, _) = await _fakeErp();
    addTearDown(() => server.close(force: true));
    final session = await _session(server);

    await session.signIn('owner', 'pw');
    expect(session.lock.needsPin, isTrue);
    expect(session.lock.needsPasswordFirst, isFalse);
    expect(session.lock.locked, isFalse);
  });

  test('sign out all devices asks the server, then signs this phone out',
      () async {
    final (server, calls) = await _fakeErp();
    addTearDown(() => server.close(force: true));
    final session = await _session(server);
    await session.signIn('owner', 'pw');

    await session.signOutEverywhere();
    expect(calls.map((c) => c.$1), contains('/auth/me/logout-all'));
    expect(session.signedIn, isFalse);
    expect(session.lock.active, isFalse);
    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), isNull);
  });

  test('when the server refuses, this phone stays signed in and says so',
      () async {
    final (server, _) = await _fakeErp(logoutAllStatus: 500);
    addTearDown(() => server.close(force: true));
    final session = await _session(server);
    await session.signIn('owner', 'pw');

    await expectLater(
        session.signOutEverywhere(), throwsA(isA<ApiException>()));
    expect(session.signedIn, isTrue);
  });
}
