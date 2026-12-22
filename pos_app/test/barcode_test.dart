import 'package:flutter_test/flutter_test.dart';
import 'package:pos_app/core/barcode.dart';

void main() {
  group('looksLikeBarcode', () {
    test('typed names are not barcodes', () {
      expect(looksLikeBarcode('oil'), isFalse);
      expect(looksLikeBarcode('cement'), isFalse);
      expect(looksLikeBarcode('cooking oil'), isFalse);
    });

    test('short digit strings are not barcodes', () {
      expect(looksLikeBarcode(''), isFalse);
      expect(looksLikeBarcode('123'), isFalse);
      expect(looksLikeBarcode('12345'), isFalse);
    });

    test('long all-digit strings are barcodes', () {
      expect(looksLikeBarcode('123456'), isTrue); // 6 digits (min length)
      expect(looksLikeBarcode('5901234123457'), isTrue); // EAN-13
      expect(looksLikeBarcode('00012345678905'), isTrue); // embedded/UPC-style
    });

    test('surrounding whitespace is trimmed before the check', () {
      expect(looksLikeBarcode('  5901234123457  '), isTrue);
      expect(looksLikeBarcode('   123   '), isFalse);
    });

    test('alphanumeric or punctuated codes are not barcodes', () {
      expect(looksLikeBarcode('ABC123'), isFalse);
      expect(looksLikeBarcode('SKU-000123'), isFalse);
      expect(looksLikeBarcode('123456A'), isFalse);
      expect(looksLikeBarcode('12 34 56'), isFalse);
    });
  });

  group('mayBeBarcode (POS-G27)', () {
    test('alphanumeric labels may be barcodes', () {
      expect(mayBeBarcode('CTN-4471A'), isTrue);
      expect(mayBeBarcode('ABC123'), isTrue);
      expect(mayBeBarcode('123456A'), isTrue);
    });

    test('short numeric codes may be barcodes', () {
      expect(mayBeBarcode('123'), isTrue);
      expect(mayBeBarcode('12345'), isTrue);
    });

    test('words, phrases and blanks are not', () {
      expect(mayBeBarcode('oil'), isFalse);
      expect(mayBeBarcode('cooking oil 5L'), isFalse);
      expect(mayBeBarcode(''), isFalse);
      expect(mayBeBarcode('   '), isFalse);
    });

    test('numeric barcodes stay with looksLikeBarcode', () {
      expect(mayBeBarcode('5901234123457'), isFalse);
      expect(mayBeBarcode('  5901234123457 '), isFalse);
    });
  });
}
