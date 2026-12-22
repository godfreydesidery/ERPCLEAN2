// Sign-out ends the session on the server too (HQ-G03): the refresh token is
// sent to /auth/logout so a copy of it stops working. It is best-effort — an
// unreachable server must never stop the phone from signing out.
import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/core/session.dart';

Map<String, Object> _savedSession(String host) => <String, Object>{
      'hq.base_host': host,
      'hq.access_token': 'access-1',
      'hq.access_expires':
          DateTime.now().toUtc().add(const Duration(minutes: 10)).toIso8601String(),
      'hq.refresh_token': 'refresh-1',
      'hq.auth_user': jsonEncode({'uid': 'U1', 'username': 'owner'}),
    };

void main() {
  test('sign-out sends the refresh token to /auth/logout', () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    addTearDown(() => server.close(force: true));
    final got = Completer<(String, String)>();
    server.listen((req) async {
      final body = await utf8.decoder.bind(req).join();
      if (!got.isCompleted) got.complete((req.uri.path, body));
      req.response.statusCode = 204;
      await req.response.close();
    });

    SharedPreferences.setMockInitialValues(
        _savedSession('http://127.0.0.1:${server.port}'));
    final session = await Session.create();
    await session.signOut();

    final (path, body) = await got.future.timeout(const Duration(seconds: 5));
    expect(path, '/api/v1/auth/logout');
    expect(jsonDecode(body), {'refreshToken': 'refresh-1'});

    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), isNull);
    expect(session.signedIn, isFalse);
  });

  test('sign-out does not wait on an unreachable server', () async {
    // Bind and close at once: the port is then (almost certainly) refused.
    final probe = await ServerSocket.bind(InternetAddress.loopbackIPv4, 0);
    final port = probe.port;
    await probe.close();

    SharedPreferences.setMockInitialValues(
        _savedSession('http://127.0.0.1:$port'));
    final session = await Session.create();

    final watch = Stopwatch()..start();
    await session.signOut();
    watch.stop();

    expect(watch.elapsed, lessThan(const Duration(seconds: 2)));
    final prefs = await SharedPreferences.getInstance();
    expect(prefs.getString('hq.refresh_token'), isNull);
    expect(prefs.getString('hq.access_token'), isNull);
  });
}
