import 'dart:async';

import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../app/theme.dart';
import '../../core/api/erp_tls.dart';
import '../../core/config/app_config.dart';
import '../../core/config/till_language.dart';
import '../../l10n/l10n.dart';
import '../../offline/offline_providers.dart';
import '../../services/customer_display/customer_display.dart';
import '../../services/customer_display/display_settings.dart';
import '../../services/receipt_printer.dart';
import '../receipt/receipt_text.dart';
import '../../state/providers.dart';
import '../../widgets/ui.dart';
import 'customer_display_fields.dart';

/// Setup / diagnostics: configure the ERP host and the receipt printer, and test
/// both before go-live (integrator persona). Persists everything to AppConfig.
Future<void> showSetupDialog(BuildContext context, WidgetRef ref) async {
  // Android: the paired Bluetooth printers, read before the picker builds.
  await const ReceiptPrinter().refresh();
  if (!context.mounted) return;
  return showDialog(
    context: context,
    builder: (_) => const _SetupDialog(),
  );
}

class _SetupDialog extends ConsumerStatefulWidget {
  const _SetupDialog();
  @override
  ConsumerState<_SetupDialog> createState() => _SetupDialogState();
}

class _SetupDialogState extends ConsumerState<_SetupDialog> {
  late final TextEditingController _host;
  String? _status;
  bool _ok = false;
  bool _testing = false;

  // Receipt-printer settings.
  List<String> _printers = const [];
  String? _printerName;
  int _width = AppConfig.defaultWidthCols;
  String _mode = AppConfig.defaultPrintMode;
  bool _kick = false;
  bool _kickEvery = false;
  bool _autoPrint = false;
  bool _printing = false;

  // POS-G37: the customer display (Windows only).
  DisplaySettings _display = const DisplaySettings();

  // G-64: this till's screen and receipt languages.
  TillLanguage _language = const TillLanguage();

  @override
  void initState() {
    super.initState();
    _host = TextEditingController(text: ref.read(baseHostProvider));
    _language = ref.read(tillLanguageProvider);
    _printers = const ReceiptPrinter().listPrinters();
    _loadConfig();
  }

  Future<void> _loadConfig() async {
    final cfg = await AppConfig.load();
    if (!mounted) return;
    setState(() {
      _printerName = cfg.receiptPrinterName;
      _width = cfg.receiptWidthCols;
      _mode = cfg.printMode;
      _kick = cfg.kickDrawer;
      _kickEvery = cfg.drawerEverySale;
      _autoPrint = cfg.autoPrintReceipt;
      _display = cfg.customerDisplay;
    });
  }

  @override
  void dispose() {
    _host.dispose();
    super.dispose();
  }

  String _trim(String h) => h.trim().endsWith('/')
      ? h.trim().substring(0, h.trim().length - 1)
      : h.trim();

  Future<void> _test() async {
    setState(() {
      _testing = true;
      _status = null;
    });
    final base = '${_trim(_host.text)}/api/v1';
    try {
      final dio = Dio(BaseOptions(
          connectTimeout: const Duration(seconds: 8),
          receiveTimeout: const Duration(seconds: 8)));
      applyErpTls(dio);
      final res = await dio.get('$base/health');
      final up = (res.data is Map) &&
          ((res.data['data']?['status'] ?? res.data['status']) == 'UP');
      setState(() {
        _ok = up;
        _status = up
            ? context.l10n.setupReachableUp
            : context.l10n.setupReachableUnclear;
      });
    } catch (_) {
      setState(() {
        _ok = false;
        _status = context.l10n.setupUnreachable;
      });
    } finally {
      setState(() => _testing = false);
    }
  }

  Widget _check(String label, bool value, ValueChanged<bool> onChanged) => InkWell(
        borderRadius: AppRadii.brSm,
        onTap: () => onChanged(!value),
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 4),
          child: Row(
            children: [
              Checkbox(value: value, onChanged: (v) => onChanged(v ?? false)),
              Expanded(child: Text(label, style: const TextStyle(fontSize: 13.5))),
            ],
          ),
        ),
      );

  Future<void> _testPrint() async {
    final printer = _printerName;
    if (printer == null || printer.isEmpty) {
      showToast(context, context.l10n.setupChoosePrinterFirst);
      return;
    }
    setState(() => _printing = true);
    try {
      final text = sampleReceiptText(
          width: _width, strings: L10n.of(_language.receiptLanguage));
      final bytes = _mode == 'plain'
          ? encodePlainText(text)
          : encodeEscPos(text, kickDrawer: _kick);
      await const ReceiptPrinter().printRaw(printer, bytes);
      if (mounted) showToast(context, context.l10n.setupTestSent(printer), ok: true);
    } on ReceiptPrinterException catch (e) {
      if (mounted) showToast(context, e.message);
    } catch (_) {
      if (mounted) showToast(context, context.l10n.setupTestPrintFailed);
    } finally {
      if (mounted) setState(() => _printing = false);
    }
  }

  Future<void> _save() async {
    if (_display.enabled && _display.port.isEmpty) {
      showToast(context, context.l10n.displayChoosePort);
      return;
    }
    final host = _trim(_host.text);
    // ERP ADR-0068: offline sales on this device belong to the server they were
    // rung for. Pointing the till at another server now would strand them, so
    // the change waits until they have synced.
    if (host != ref.read(baseHostProvider)) {
      final queue = ref.read(offlineQueueProvider);
      await queue.load();
      final waiting = queue.snapshot.waiting;
      if (waiting > 0 || !queue.readable) {
        if (mounted) {
          showToast(
              context,
              context.l10n.setupOfflineSalesWaiting(waiting),
              duration: const Duration(seconds: 6));
        }
        return;
      }
    }
    ref.read(baseHostProvider.notifier).set(host);
    // Start from the stored settings so the ones this dialog does not show
    // (kitchen printers, waiter prompt, waiter tiles) are kept.
    final cfg = await AppConfig.load();
    cfg
      ..baseHost = host
      ..receiptPrinterName = _printerName
      ..receiptWidthCols = _width
      ..printMode = _mode
      ..kickDrawer = _kick
      ..drawerEverySale = _kickEvery
      ..autoPrintReceipt = _autoPrint
      ..customerDisplay = _display;
    await cfg.save();
    // G-64: the language takes effect at once, no restart.
    await ref.read(tillLanguageProvider.notifier).set(_language);
    unawaited(ref.read(customerDisplayProvider).reload());
    if (mounted) Navigator.of(context).pop();
  }

  @override
  Widget build(BuildContext context) {
    return Dialog(
      shape: RoundedRectangleBorder(borderRadius: AppRadii.brLg),
      child: ConstrainedBox(
        constraints: const BoxConstraints(maxWidth: 460, maxHeight: 660),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(22, 22, 22, 0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(children: [
                    const Icon(Icons.dns_outlined, color: AppColors.brand),
                    const SizedBox(width: 10),
                    Text(context.l10n.setupTitle,
                        style: const TextStyle(
                            fontSize: 18, fontWeight: FontWeight.w700)),
                  ]),
                  const SizedBox(height: 4),
                  Text(context.l10n.setupSubtitle,
                      style: TextStyle(color: AppColors.ink2, fontSize: 13)),
                ],
              ),
            ),
            Flexible(
              child: SingleChildScrollView(
                padding: const EdgeInsets.fromLTRB(22, 18, 22, 4),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    OrbixField(
                      label: context.l10n.setupHostLabel,
                      controller: _host,
                      hint: 'http://localhost:8081',
                      prefixIcon: Icons.link,
                    ),
                    const SizedBox(height: 6),
                    Text(context.l10n.setupHostHelp,
                        style: TextStyle(color: AppColors.ink3, fontSize: 11)),
                    if (_status != null) ...[
                      const SizedBox(height: 14),
                      Container(
                        width: double.infinity,
                        padding: const EdgeInsets.symmetric(
                            horizontal: 14, vertical: 11),
                        decoration: BoxDecoration(
                          color: _ok ? AppColors.okSoft : AppColors.dangerSoft,
                          borderRadius: AppRadii.brSm,
                          border: Border.all(
                              color: _ok
                                  ? const Color(0xFFBBF7D0)
                                  : const Color(0xFFFECACA)),
                        ),
                        child: Text(_status!,
                            style: TextStyle(
                                color: _ok ? AppColors.payD : AppColors.danger,
                                fontWeight: FontWeight.w600,
                                fontSize: 13.5)),
                      ),
                    ],
                    const SizedBox(height: 10),
                    OrbixButton(
                        label: context.l10n.setupTestConnection,
                        icon: Icons.wifi_tethering,
                        kind: BtnKind.ghost,
                        busy: _testing,
                        onPressed: _test),
                    const SizedBox(height: 22),
                    const Divider(height: 1),
                    const SizedBox(height: 16),
                    SectionLabel(context.l10n.setupReceiptPrinter),
                    _labeled(
                      context.l10n.setupPrinter,
                      _dropdown<String?>(
                        value: _printerName,
                        items: _printerItems(),
                        onChanged: (v) => setState(() => _printerName = v),
                      ),
                    ),
                    if (_printers.isEmpty)
                      Padding(
                        padding: const EdgeInsets.only(top: 6),
                        child: Text(
                            defaultTargetPlatform == TargetPlatform.android
                                ? context.l10n.setupNoPairedPrinters
                                : context.l10n.setupNoPrinters,
                            style:
                                const TextStyle(color: AppColors.ink3, fontSize: 11)),
                      ),
                    const SizedBox(height: 14),
                    _labeled(
                      context.l10n.setupPaperWidth,
                      _dropdown<int>(
                        value: _width,
                        items: [
                          DropdownMenuItem(
                              value: kCols58mm,
                              child: Text(context.l10n.setupPaper58)),
                          DropdownMenuItem(
                              value: kCols80mm,
                              child: Text(context.l10n.setupPaper80)),
                        ],
                        onChanged: (v) =>
                            setState(() => _width = v ?? AppConfig.defaultWidthCols),
                      ),
                    ),
                    const SizedBox(height: 14),
                    _labeled(
                      context.l10n.setupPrintMode,
                      _dropdown<String>(
                        value: _mode,
                        items: [
                          DropdownMenuItem(
                              value: 'escpos',
                              child: Text(context.l10n.setupModeThermal)),
                          DropdownMenuItem(
                              value: 'plain',
                              child: Text(context.l10n.setupModePlain)),
                        ],
                        onChanged: (v) => setState(
                            () => _mode = v ?? AppConfig.defaultPrintMode),
                      ),
                    ),
                    const SizedBox(height: 6),
                    _check(context.l10n.setupKickDrawer, _kick,
                        (v) => setState(() => _kick = v)),
                    if (_kick)
                      _check(context.l10n.setupDrawerEverySale, _kickEvery,
                          (v) => setState(() => _kickEvery = v)),
                    _check(context.l10n.setupAutoPrint, _autoPrint,
                        (v) => setState(() => _autoPrint = v)),
                    const SizedBox(height: 8),
                    OrbixButton(
                        label: context.l10n.setupTestPrint,
                        icon: Icons.print_outlined,
                        kind: BtnKind.ghost,
                        busy: _printing,
                        onPressed: _testPrint),
                    const SizedBox(height: 22),
                    const Divider(height: 1),
                    const SizedBox(height: 16),
                    if (ref.read(displayPlatformProvider).supported) ...[
                      CustomerDisplayFields(
                          value: _display,
                          onChanged: (v) => setState(() => _display = v)),
                      const SizedBox(height: 22),
                      const Divider(height: 1),
                      const SizedBox(height: 16),
                    ],
                    ..._languageSection(context),
                  ],
                ),
              ),
            ),
            const Divider(height: 1),
            Padding(
              padding: const EdgeInsets.all(16),
              child: Row(
                children: [
                  const Spacer(),
                  OrbixButton(
                      label: context.l10n.commonCancel,
                      kind: BtnKind.ghost,
                      onPressed: () => Navigator.of(context).pop()),
                  const SizedBox(width: 10),
                  OrbixButton(label: context.l10n.commonSave, onPressed: _save),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  /// G-64: screen language and receipt language, each in its own name.
  List<Widget> _languageSection(BuildContext context) {
    final t = context.l10n;
    String name(String code) =>
        code == 'sw' ? t.languageSwahili : t.languageEnglish;
    return [
      SectionLabel(t.languageSectionTitle),
      _labeled(
        t.languageScreen,
        _dropdown<String>(
          value: _language.screen,
          items: [
            for (final code in kTillLanguages)
              DropdownMenuItem(value: code, child: Text(name(code))),
          ],
          onChanged: (v) =>
              setState(() => _language = _language.copyWith(screen: v)),
        ),
      ),
      const SizedBox(height: 14),
      _labeled(
        t.languageReceipt,
        _dropdown<String>(
          value: _language.receipt,
          items: [
            DropdownMenuItem(value: '', child: Text(t.languageReceiptSameAsScreen)),
            for (final code in kTillLanguages)
              DropdownMenuItem(value: code, child: Text(name(code))),
          ],
          onChanged: (v) =>
              setState(() => _language = _language.copyWith(receipt: v ?? '')),
        ),
      ),
      const SizedBox(height: 6),
      Text(t.languageReceiptHint,
          style: const TextStyle(color: AppColors.ink3, fontSize: 11)),
    ];
  }

  List<DropdownMenuItem<String?>> _printerItems() {
    final names = <String>{..._printers};
    if (_printerName != null && _printerName!.isNotEmpty) {
      names.add(_printerName!);
    }
    return [
      DropdownMenuItem<String?>(
          value: null, child: Text(context.l10n.commonNoneOption)),
      ...names.map((n) => DropdownMenuItem<String?>(
            value: n,
            child: Text(n, overflow: TextOverflow.ellipsis),
          )),
    ];
  }

  Widget _labeled(String label, Widget child) => Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisSize: MainAxisSize.min,
        children: [
          Padding(
            padding: const EdgeInsets.only(bottom: 6),
            child: Text(label,
                style: const TextStyle(
                    fontSize: 12.5,
                    fontWeight: FontWeight.w600,
                    color: AppColors.ink2)),
          ),
          child,
        ],
      );

  Widget _dropdown<T>({
    required T value,
    required List<DropdownMenuItem<T>> items,
    required ValueChanged<T?> onChanged,
  }) =>
      Container(
        width: double.infinity,
        padding: const EdgeInsets.symmetric(horizontal: 12),
        decoration: BoxDecoration(
          color: AppColors.panel,
          borderRadius: AppRadii.brSm,
          border: Border.all(color: AppColors.line2),
        ),
        child: DropdownButtonHideUnderline(
          child: DropdownButton<T>(
            value: value,
            isExpanded: true,
            items: items,
            onChanged: onChanged,
          ),
        ),
      );
}
