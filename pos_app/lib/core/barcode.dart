/// Whether [input] looks like a scanned barcode rather than a typed product
/// name/code search.
///
/// A barcode is all-digits and at least 6 characters long (EAN-8/UPC-E are 8,
/// EAN-13/UPC-A are 12–13, and embedded weight/price labels are longer still),
/// so name searches like "oil" or "cement" skip the barcode-lookup round-trip
/// that would otherwise always 404 on the server.
bool looksLikeBarcode(String input) {
  final s = input.trim();
  if (s.length < 6) return false;
  for (final unit in s.codeUnits) {
    if (unit < 0x30 || unit > 0x39) return false; // outside '0'–'9'
  }
  return true;
}

/// Whether [input] could still be a barcode although [looksLikeBarcode] says
/// no: an alphanumeric label (Code 39 / Code 128 cartons often carry letters,
/// e.g. `CTN-4471A`) or a short numeric code (POS-G27).
///
/// Such input is ambiguous — it may equally be a product code typed by hand —
/// so the registers search first and let an exact product-code match win, and
/// only then ask the barcode lookup, which is what keeps a carton label's pack
/// unit. A plain word ("oil", "sugar") has no digit and never qualifies, so
/// name searches still skip the lookup round-trip.
bool mayBeBarcode(String input) {
  final s = input.trim();
  if (s.isEmpty || s.length > 64 || looksLikeBarcode(s)) return false;
  var digit = false;
  for (final unit in s.codeUnits) {
    if (unit <= 0x20 || unit > 0x7E) return false; // whitespace / non-ASCII
    if (unit >= 0x30 && unit <= 0x39) digit = true;
  }
  return digit;
}
