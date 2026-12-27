// A small ERP on the loopback address, for tests that need a screen signed in
// and loaded. Use inside `tester.runAsync`.
import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'package:orbix_hq/app/app_scope.dart';
import 'package:orbix_hq/app/theme.dart';
import 'package:orbix_hq/core/session.dart';

/// An answer other than 200.
class Refuse {
  const Refuse(this.status, [this.message = 'Refused', this.data]);
  final int status;
  final String message;

  /// What the envelope's `data` carries beside the message.
  final Object? data;
}

class Call {
  Call(this.method, this.path, this.query, this.body);
  final String method;
  final String path;
  final Map<String, String> query;
  final Object? body;
}

class FakeErp {
  FakeErp._(this.session, this.calls);

  final Session session;
  final List<Call> calls;

  Iterable<Call> to(String path) => calls.where((c) => c.path == path);

  /// [answer] gives the `data` for a call, a [Refuse], or null for the usual
  /// sign-in answers and an empty list for everything else. [userId] is the
  /// numeric id the token carries.
  static Future<FakeErp> start({
    required List<String> permissions,
    String? userId,
    FutureOr<Object?> Function(Call call)? answer,
  }) async {
    HttpOverrides.global = null;
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    addTearDown(() => server.close(force: true));
    final calls = <Call>[];
    server.listen((req) async {
      final text = await utf8.decoder.bind(req).join();
      final call = Call(
        req.method,
        req.uri.path.replaceFirst('/api/v1', ''),
        req.uri.queryParameters,
        text.isEmpty ? null : jsonDecode(text),
      );
      calls.add(call);
      final data = await answer?.call(call) ??
          switch (call.path) {
            '/auth/me' => {
                'uid': 'U1',
                'username': 'owner',
                'isRoot': false,
                'activeCompanyUid': 'C1',
                'permissions': permissions,
              },
            '/auth/my-branches' => [
                {
                  'branchUid': 'B1',
                  'branchName': 'Main',
                  'companyUid': 'C1',
                  'isDefault': true,
                },
              ],
            '/branches/uid/B1' => {'id': '5', 'companyId': '1'},
            _ => <Object>[],
          };
      try {
        final refused = data is Refuse ? data : null;
        if (refused != null) req.response.statusCode = refused.status;
        req.response.headers.contentType = ContentType.json;
        req.response.write(jsonEncode({
          'data': refused == null ? data : refused.data,
          'errors': [if (refused != null) refused.message],
        }));
        await req.response.close();
      } catch (_) {
        // The test ended first.
      }
    });
    SharedPreferences.setMockInitialValues(<String, Object>{
      'hq.base_host': 'http://127.0.0.1:${server.port}',
      'hq.access_token': userId == null
          ? 'access-1'
          : 'h.${base64Url.encode(utf8.encode(jsonEncode({'sub': userId})))}.s',
      'hq.access_expires': DateTime.now()
          .toUtc()
          .add(const Duration(minutes: 10))
          .toIso8601String(),
      'hq.refresh_token': 'refresh-1',
      'hq.auth_user': jsonEncode({'uid': 'U1', 'username': 'owner'}),
    });
    final session = await Session.create();
    expect(await session.restore(), isTrue);
    return FakeErp._(session, calls);
  }
}

extension FakeErpTester on WidgetTester {
  void phone([Size size = const Size(360, 1400)]) {
    view.physicalSize = size;
    view.devicePixelRatio = 1.0;
    addTearDown(view.reset);
  }

  Future<void> open(FakeErp erp, Widget screen) => pumpWidget(
        AppScope(
          session: erp.session,
          child: MaterialApp(theme: buildHqTheme(), home: screen),
        ),
      );

  /// Lets real socket traffic run and frames draw until [f] is on screen (or
  /// off it, with [gone]).
  Future<void> until(Finder f, {bool gone = false}) async {
    for (var i = 0; i < 80 && f.evaluate().isEmpty != gone; i++) {
      await Future<void>.delayed(const Duration(milliseconds: 25));
      await pump(const Duration(milliseconds: 200));
    }
    if (f.evaluate().isEmpty != gone) {
      debugPrint([for (final t in widgetList<Text>(find.byType(Text))) t.data].join(" / "));
    }
    expect(f, gone ? findsNothing : findsWidgets);
    await pump(const Duration(milliseconds: 400));
  }
}
