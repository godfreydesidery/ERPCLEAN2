import 'package:flutter/material.dart';

import '../app/theme.dart';
import 'scan_screen.dart';

/// One spelling per IMEI / serial number, as the server stores it.
String normaliseSerial(String raw) => raw.trim().toUpperCase();

/// Asks for the IMEI / serial number of each of [needed] units of [name]
/// (ERP ADR-0078): scanned with the camera, or typed. Closes itself when all
/// are in. Null when the user backs out; the numbers so far on Done.
Future<List<String>?> askSerialNumbers(
  BuildContext context, {
  required String name,
  required int needed,
  List<String> initial = const [],
  Set<String> elsewhere = const {},
}) =>
    showDialog<List<String>>(
      context: context,
      builder: (_) => SerialNumbersDialog(
        name: name,
        needed: needed,
        initial: initial,
        elsewhere: elsewhere,
      ),
    );

class SerialNumbersDialog extends StatefulWidget {
  const SerialNumbersDialog({
    super.key,
    required this.name,
    required this.needed,
    this.initial = const [],
    this.elsewhere = const {},
  });

  final String name;
  final int needed;
  final List<String> initial;

  /// Numbers already on other lines.
  final Set<String> elsewhere;

  @override
  State<SerialNumbersDialog> createState() => _SerialNumbersDialogState();
}

class _SerialNumbersDialogState extends State<SerialNumbersDialog> {
  late final List<String> _numbers = [...widget.initial];
  final _text = TextEditingController();
  final _focus = FocusNode();
  String? _error;

  @override
  void dispose() {
    _text.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _add(String raw) {
    final n = normaliseSerial(raw);
    if (n.isEmpty) return;
    String? error;
    if (_numbers.contains(n) || widget.elsewhere.contains(n)) {
      error = '$n is already entered.';
    } else if (n.length > 80) {
      error = 'That number is too long.';
    } else if (_numbers.length >= widget.needed) {
      error = 'All ${widget.needed} are entered. Remove one to change it.';
    }
    if (error == null) {
      _numbers.add(n);
      if (_numbers.length == widget.needed) {
        Navigator.of(context).pop(_numbers);
        return;
      }
    }
    setState(() => _error = error);
    _text.clear();
    _focus.requestFocus();
  }

  Future<void> _scan() async {
    final code = await scanBarcode(context);
    if (code != null && mounted) _add(code);
  }

  @override
  Widget build(BuildContext context) => AlertDialog(
        title: const Text('IMEI / serial number'),
        content: SizedBox(
          width: 360,
          child: SingleChildScrollView(
            child: Column(
              mainAxisSize: MainAxisSize.min,
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                Text(
                  'Scan or type the number of each ${widget.name}. '
                  '${_numbers.length} of ${widget.needed} entered.',
                  style: HqText.body,
                ),
                const SizedBox(height: 10),
                TextField(
                  key: const Key('serial-input'),
                  controller: _text,
                  focusNode: _focus,
                  autofocus: true,
                  textInputAction: TextInputAction.done,
                  onSubmitted: _add,
                  decoration: InputDecoration(
                    labelText: 'IMEI / serial number',
                    errorText: _error,
                    errorMaxLines: 3,
                    suffixIcon: IconButton(
                      tooltip: 'Scan with the camera',
                      onPressed: _scan,
                      icon: const Icon(Icons.qr_code_scanner_rounded),
                    ),
                  ),
                ),
                for (final n in _numbers)
                  Row(
                    children: [
                      Expanded(child: Text(n, overflow: TextOverflow.ellipsis)),
                      IconButton(
                        tooltip: 'Remove $n',
                        onPressed: () => setState(() {
                          _numbers.remove(n);
                          _error = null;
                        }),
                        icon: const Icon(Icons.close_rounded, size: 19),
                      ),
                    ],
                  ),
              ],
            ),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: hqInlineButton,
            onPressed: () => _text.text.trim().isEmpty
                ? Navigator.of(context).pop(_numbers)
                : _add(_text.text),
            child: const Text('Done'),
          ),
        ],
      );
}

/// "IMEI 1 of 2" under a line, amber until every unit is named; opens the list.
class SerialCount extends StatelessWidget {
  const SerialCount({
    super.key,
    required this.entered,
    required this.needed,
    required this.onTap,
  });

  final int entered;
  final int needed;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) => InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(6),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 6),
          child: Text(
            'IMEI $entered of $needed',
            style: TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w700,
              color: entered == needed ? HqColors.good : HqColors.warn,
            ),
          ),
        ),
      );
}
