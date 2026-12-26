// A customer app built for an https:// server never uses an http:// address,
// not even one saved by an older version of the app (G-05).
import 'package:flutter_test/flutter_test.dart';

import 'package:orbix_hq/core/config/hq_config.dart';

void main() {
  const server = 'https://app.example.com';

  String start(String? saved, {required bool secureOnly}) =>
      HqConfig.startingHost(saved, fallback: server, secureOnly: secureOnly);

  test('an old http address is replaced by the app\'s own server', () {
    expect(start('http://10.0.0.5:8081', secureOnly: true), server);
    expect(start('10.0.0.5:8081', secureOnly: true), server);
  });

  test('another https address chosen by support is kept', () {
    expect(start('https://other.example.com', secureOnly: true),
        'https://other.example.com');
  });

  test('a new phone starts on the app\'s own server', () {
    expect(start(null, secureOnly: true), server);
  });

  test('the generic app keeps http, for a server on the shop\'s network', () {
    expect(HqConfig.httpsOnly, isFalse); // tests run as the generic brand
    expect(start('http://192.168.1.10:8081', secureOnly: false),
        'http://192.168.1.10:8081');
    expect(HqConfig.refusalFor('http://192.168.1.10:8081'), isNull);
  });

  test('typing an http address is refused with a reason', () {
    expect(HqConfig.refusalFor('http://10.0.0.5', secureOnly: true),
        contains('https://'));
    expect(HqConfig.refusalFor(' HTTPS://x.example.com ', secureOnly: true),
        isNull);
  });
}
