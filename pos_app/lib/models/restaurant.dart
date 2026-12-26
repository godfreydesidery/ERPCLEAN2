import '../core/json.dart';
import '../l10n/l10n.dart';
import 'restaurant_extras.dart';
import 'sale.dart';

export 'restaurant_extras.dart';

/// Restaurant orders on the server (ERP ADR-0065): tables, prep stations, the
/// open order ("check"), the slips the till prints at the kitchen and bar, and
/// the bill. The server is the only copy of an open order — the till keeps
/// nothing about it locally.

/// A table's live state on the floor, derived by the server from its orders.
enum TableState {
  free,
  occupied,
  billed;

  static TableState parse(String? s) => switch (s) {
        'OCCUPIED' => TableState.occupied,
        'BILLED' => TableState.billed,
        _ => TableState.free,
      };
}

enum OrderStatus {
  open,
  billed,
  paid,
  cancelled;

  static OrderStatus parse(String? s) => switch (s) {
        'BILLED' => OrderStatus.billed,
        'PAID' => OrderStatus.paid,
        'CANCELLED' => OrderStatus.cancelled,
        _ => OrderStatus.open,
      };

  bool get isLive => this == OrderStatus.open || this == OrderStatus.billed;
}

enum OrderLineStatus {
  pending,
  sent,
  voided;

  static OrderLineStatus parse(String? s) => switch (s) {
        'SENT' => OrderLineStatus.sent,
        'VOIDED' => OrderLineStatus.voided,
        _ => OrderLineStatus.pending,
      };
}

class RestaurantTable {
  RestaurantTable({
    required this.uid,
    required this.name,
    required this.seats,
    this.area,
    required this.active,
    required this.state,
    required this.liveOrderCount,
    this.readyItemCount = 0,
    this.nextReservation,
  });

  final String uid;
  final String name;
  final int seats;
  final String? area;
  final bool active;
  final TableState state;
  final int liveOrderCount;

  /// Items the kitchen marked ready (ADR-0066 D-6): the floor says "Food ready".
  final int readyItemCount;

  /// A booking due within the hour, or running and not seated (ADR-0085 C-1).
  final NextReservation? nextReservation;

  factory RestaurantTable.fromJson(Map<String, dynamic> j) => RestaurantTable(
        uid: asStrOr(j['uid']),
        name: asStrOr(j['name']),
        seats: asIntOr(j['seats'], 4),
        area: asStr(j['area']),
        active: asStr(j['status']) == 'ACTIVE',
        state: TableState.parse(asStr(j['state'])),
        liveOrderCount: asIntOr(j['liveOrderCount']),
        readyItemCount: asIntOr(j['readyItemCount']),
        nextReservation: NextReservation.parse(j['nextReservation']),
      );
}

class PrepStation {
  PrepStation({
    required this.uid,
    required this.name,
    this.printerHost,
    required this.printerPort,
    required this.isDefault,
    required this.active,
  });

  final String uid;
  final String name;
  final String? printerHost;
  final int printerPort;
  final bool isDefault;
  final bool active;

  String get address =>
      (printerHost == null || printerHost!.isEmpty) ? '' : '$printerHost:$printerPort';

  factory PrepStation.fromJson(Map<String, dynamic> j) => PrepStation(
        uid: asStrOr(j['uid']),
        name: asStrOr(j['name']),
        printerHost: asStr(j['printerHost']),
        printerPort: asIntOr(j['printerPort'], 9100),
        isDefault: asBool(j['defaultStation']),
        active: asStr(j['status']) == 'ACTIVE',
      );
}

/// Where one product department prints (ERP prep_station_categories): items
/// whose department matches [category] go to [stationUid]; anything else goes
/// to the branch's default station.
class CategoryRoute {
  CategoryRoute({required this.category, this.stationUid, this.stationName});

  final String category;
  final String? stationUid;
  final String? stationName;

  factory CategoryRoute.fromJson(Map<String, dynamic> j) => CategoryRoute(
        category: asStrOr(j['category']),
        stationUid: asStr(j['prepStationUid']),
        stationName: asStr(j['prepStationName']),
      );

  /// The server's matching key: trimmed, inner spaces collapsed, any case.
  static String key(String department) =>
      department.trim().replaceAll(RegExp(r'\s+'), ' ').toLowerCase();

  /// The route for [department], or null when it has none (blank included).
  static CategoryRoute? find(List<CategoryRoute> routes, String department) {
    final k = key(department);
    if (k.isEmpty) return null;
    for (final r in routes) {
      if (key(r.category) == k) return r;
    }
    return null;
  }
}

class RestaurantOrderLine {
  RestaurantOrderLine({
    required this.uid,
    required this.productId,
    required this.productUid,
    required this.productName,
    required this.unitId,
    required this.quantity,
    this.note,
    required this.status,
    this.fireRound,
    this.prepStationName,
    this.voidReason,
    this.parentLineUid,
    this.course = 1,
    this.held = false,
    this.readyAt,
  });

  final String uid;
  final String productId;
  final String? productUid;
  final String productName;
  final String unitId;
  final double quantity;
  final String? note;
  final OrderLineStatus status;
  final int? fireRound;
  final String? prepStationName;
  final String? voidReason;

  /// Set on a priced add-on: the item it was chosen on (ADR-0066 D-4). An add-on
  /// follows its item — it is never changed, removed or voided on its own.
  final String? parentLineUid;

  /// 1 = starters/drinks, 2 = mains, 3 = dessert (ADR-0066 D-5).
  final int course;

  /// Held back from Send until fired.
  final bool held;

  /// When the kitchen display marked it ready (ADR-0066 D-6).
  final DateTime? readyAt;

  bool get isAddOn => parentLineUid != null;
  bool get isReady => readyAt != null;

  bool get isPending => status == OrderLineStatus.pending;
  bool get isSent => status == OrderLineStatus.sent;
  bool get isVoided => status == OrderLineStatus.voided;

  factory RestaurantOrderLine.fromJson(Map<String, dynamic> j) =>
      RestaurantOrderLine(
        uid: asStrOr(j['uid']),
        productId: asStrOr(j['productId']),
        productUid: asStr(j['productUid']),
        productName: asStrOr(j['productName'], 'Item'),
        unitId: asStrOr(j['unitId']),
        quantity: asNumOr(j['quantity']),
        note: asStr(j['note']),
        status: OrderLineStatus.parse(asStr(j['status'])),
        fireRound: asInt(j['fireRound']),
        prepStationName: asStr(j['prepStationName']),
        voidReason: asStr(j['voidReason']),
        parentLineUid: asStr(j['parentLineUid']),
        course: asIntOr(j['course'], 1),
        held: asBool(j['held']),
        readyAt: asDate(j['readyAt']),
      );
}

class RestaurantOrder {
  RestaurantOrder({
    required this.uid,
    required this.orderNumber,
    required this.takeaway,
    required this.status,
    this.tableUid,
    this.tableName,
    this.guestCount,
    this.customerName,
    required this.openedByName,
    this.waiterUid,
    String waiterName = '',
    this.openedAt,
    this.billedTotal,
    required this.billPrintCount,
    this.salesInvoiceUid,
    required this.pendingLineCount,
    required this.lines,
    this.delivery,
    this.charges,
    this.openedOffline = false,
    this.offlineNumber,
    this.offlinePaymentHeld = false,
  }) : _waiterName = waiterName;

  final String _waiterName;
  final String uid;
  final String orderNumber;
  final bool takeaway;
  final OrderStatus status;
  final String? tableUid;
  final String? tableName;
  final int? guestCount;

  /// Whose table it is, as typed (a person or a company). Null when not
  /// given, or from a server older than 1.11.3.
  final String? customerName;
  final String openedByName;

  /// The waiter holding the order now (ADR-0067): the last one it was moved
  /// to, else whoever opened it. Null from a server older than 1.7.2.
  final String? waiterUid;
  final DateTime? openedAt;
  final double? billedTotal;
  final int billPrintCount;
  final String? salesInvoiceUid;
  final int pendingLineCount;
  final List<RestaurantOrderLine> lines;

  /// Set on a delivery order (ADR-0085 C-4): where it goes and who carries it.
  final DeliveryInfo? delivery;

  /// Service charge, delivery fee and deposit; null from an older server.
  final BillCharges? charges;

  /// Opened on the main till without internet (ADR-0085 D), under
  /// [offlineNumber].
  final bool openedOffline;
  final String? offlineNumber;

  /// It was paid without internet and a manager still has to post that payment:
  /// until then the server takes no other.
  final bool offlinePaymentHeld;

  bool get isDelivery => delivery != null;

  /// Eaten at a table: only such an order can be moved to another one.
  bool get dineIn => !takeaway && !isDelivery;

  /// The waiter holding the order, named everywhere the till says "waiter".
  String get waiterName => _waiterName.isNotEmpty ? _waiterName : openedByName;

  /// Where the order is being served, for headers and slips.
  String get where => isDelivery
      ? 'Delivery'
      : takeaway
          ? 'Takeaway'
          : 'Table ${tableName ?? ''}'.trim();

  /// [where] in the strings [t], for the screen (`context.l10n` / `L10n.ui`).
  /// [where] itself stays English: it is printed on receipts and slips.
  String whereIn(AppLocalizations t) => isDelivery
      ? t.msgOrderDelivery
      : takeaway ? t.msgOrderTakeaway : t.msgOrderTable(tableName ?? '').trim();

  List<RestaurantOrderLine> get activeLines =>
      lines.where((l) => !l.isVoided).toList();

  factory RestaurantOrder.fromJson(Map<String, dynamic> j) => RestaurantOrder(
        uid: asStrOr(j['uid']),
        orderNumber: asStrOr(j['orderNumber']),
        takeaway: asStr(j['orderType']) == 'TAKEAWAY',
        status: OrderStatus.parse(asStr(j['status'])),
        tableUid: asStr(j['tableUid']),
        tableName: asStr(j['tableName']),
        guestCount: asInt(j['guestCount']),
        customerName: asStr(j['customerName']),
        openedByName: asStrOr(j['openedByName']),
        waiterUid: asStr(j['waiterUid']),
        waiterName: asStrOr(j['waiterName']),
        openedAt: asDate(j['openedAt']),
        billedTotal: asNum(j['billedTotalAmount']),
        billPrintCount: asIntOr(j['billPrintCount']),
        salesInvoiceUid: asStr(j['salesInvoiceUid']),
        pendingLineCount: asIntOr(j['pendingLineCount']),
        lines: asList(j['lines'], RestaurantOrderLine.fromJson),
        delivery: _deliveryOf(j),
        charges: BillCharges.parse(j),
        openedOffline: asBool(j['openedOffline']),
        offlineNumber: asStr(j['offlineNumber']),
        offlinePaymentHeld: asBool(j['offlinePaymentHeld']),
      );
}

/// The delivery of an order, slip or bill; an empty one when only its type says
/// DELIVERY, so it never reads as a table.
DeliveryInfo? _deliveryOf(Map<String, dynamic> j) =>
    DeliveryInfo.parse(j['delivery']) ??
    (asStr(j['orderType']) == 'DELIVERY' ? const DeliveryInfo() : null);

/// One slip for one prep station. The till prints it; the server never does.
class PrepSlip {
  PrepSlip({
    required this.isVoid,
    required this.stationUid,
    required this.stationName,
    this.printerHost,
    required this.printerPort,
    required this.orderNumber,
    required this.takeaway,
    this.tableName,
    this.guestCount,
    required this.round,
    required this.reprint,
    required this.byName,
    this.at,
    required this.lines,
    this.lineUids = const [],
    this.delivery,
    this.customerName,
  });

  final bool isVoid;
  final String stationUid;
  final String stationName;
  final String? printerHost;
  final int printerPort;
  final String orderNumber;
  final bool takeaway;
  final String? tableName;
  final int? guestCount;
  final int round;
  final bool reprint;
  final String byName;
  final DateTime? at;
  final List<PrepSlipLine> lines;

  /// The order lines on the slip — how a device recognises a slip it has
  /// already printed.
  final List<String> lineUids;

  /// Set on a delivery order's slip: the address and phone are printed on it.
  final DeliveryInfo? delivery;
  final String? customerName;

  /// This slip with [order]'s delivery details, when the server left them out.
  PrepSlip forOrder(RestaurantOrder order) {
    final own = delivery;
    if (order.delivery == null || (own != null && own.address.isNotEmpty)) return this;
    return PrepSlip(
      isVoid: isVoid,
      stationUid: stationUid,
      stationName: stationName,
      printerHost: printerHost,
      printerPort: printerPort,
      orderNumber: orderNumber,
      takeaway: takeaway,
      tableName: tableName,
      guestCount: guestCount,
      round: round,
      reprint: reprint,
      byName: byName,
      at: at,
      lines: lines,
      lineUids: lineUids,
      delivery: order.delivery,
      customerName: customerName ?? order.customerName,
    );
  }

  /// Identity of this slip's paper: kind, station and the lines on it.
  String get key => '${isVoid ? 'V' : 'F'}:$stationUid:${([...lineUids]..sort()).join(',')}';

  factory PrepSlip.fromJson(Map<String, dynamic> j) => PrepSlip(
        isVoid: asStr(j['kind']) == 'VOID',
        stationUid: asStrOr(j['stationUid']),
        stationName: asStrOr(j['stationName']),
        printerHost: asStr(j['printerHost']),
        printerPort: asIntOr(j['printerPort'], 9100),
        orderNumber: asStrOr(j['orderNumber']),
        takeaway: asStr(j['orderType']) == 'TAKEAWAY',
        tableName: asStr(j['tableName']),
        guestCount: asInt(j['guestCount']),
        round: asIntOr(j['round']),
        reprint: asBool(j['reprint']),
        byName: asStrOr(j['byName']),
        at: asDate(j['at']),
        lines: asList(j['lines'], PrepSlipLine.fromJson),
        lineUids: (j['lineUids'] as List? ?? const []).map((e) => e.toString()).toList(),
        delivery: _deliveryOf(j),
        customerName: asStr(j['customerName']),
      );
}

class PrepSlipLine {
  PrepSlipLine({
    required this.productName,
    this.unitName,
    required this.quantity,
    this.note,
    this.voidReason,
    this.addOn = false,
    this.course = 1,
  });

  final String productName;
  final String? unitName;
  final double quantity;
  final String? note;
  final String? voidReason;

  /// A priced add-on, printed indented under the item before it.
  final bool addOn;
  final int course;

  factory PrepSlipLine.fromJson(Map<String, dynamic> j) => PrepSlipLine(
        productName: asStrOr(j['productName'], 'Item'),
        unitName: asStr(j['unitName']),
        quantity: asNumOr(j['quantity']),
        note: asStr(j['note']),
        voidReason: asStr(j['voidReason']),
        addOn: asBool(j['addOn']),
        course: asIntOr(j['course'], 1),
      );
}

/// The bill: NOT a receipt. Priced by the server exactly as payment will charge.
class RestaurantBill {
  RestaurantBill({
    required this.orderUid,
    required this.orderNumber,
    required this.takeaway,
    this.tableName,
    this.guestCount,
    required this.serverName,
    this.billedAt,
    required this.printCount,
    required this.currency,
    required this.lines,
    required this.netTotal,
    required this.vatTotal,
    required this.grossTotal,
    required this.unsentLineCount,
    this.customerName,
    this.delivery,
    this.charges,
    this.offerSaving = 0,
  });

  /// What offers took off, VAT included (ERP ADR-0086).
  final double offerSaving;

  final String orderUid;
  final String orderNumber;
  final bool takeaway;
  final String? tableName;
  final int? guestCount;
  final String serverName;
  final DateTime? billedAt;
  final int printCount;
  final String currency;
  final List<BillLine> lines;
  final double netTotal;
  final double vatTotal;
  final double grossTotal;
  final int unsentLineCount;

  /// Whose table it is, printed under the table; null when not given.
  final String? customerName;

  final DeliveryInfo? delivery;

  /// Service charge, delivery fee and deposit; null from an older server.
  final BillCharges? charges;

  /// This bill with [order]'s delivery details, when the server left them out.
  RestaurantBill forOrder(RestaurantOrder order) {
    final own = delivery;
    if (order.delivery == null || (own != null && own.address.isNotEmpty)) return this;
    return RestaurantBill(
      orderUid: orderUid,
      orderNumber: orderNumber,
      takeaway: takeaway,
      tableName: tableName,
      guestCount: guestCount,
      serverName: serverName,
      billedAt: billedAt,
      printCount: printCount,
      currency: currency,
      lines: lines,
      netTotal: netTotal,
      vatTotal: vatTotal,
      grossTotal: grossTotal,
      unsentLineCount: unsentLineCount,
      customerName: customerName ?? order.customerName,
      delivery: order.delivery,
      charges: charges,
      offerSaving: offerSaving,
    );
  }

  factory RestaurantBill.fromJson(Map<String, dynamic> j) => RestaurantBill(
        orderUid: asStrOr(j['orderUid']),
        orderNumber: asStrOr(j['orderNumber']),
        takeaway: asStr(j['orderType']) == 'TAKEAWAY',
        tableName: asStr(j['tableName']),
        guestCount: asInt(j['guestCount']),
        serverName: asStrOr(j['serverName']),
        billedAt: asDate(j['billedAt']),
        printCount: asIntOr(j['printCount'], 1),
        currency: asStrOr(j['currency']),
        lines: asList(j['lines'], BillLine.fromJson),
        netTotal: asNumOr(j['netTotal']),
        vatTotal: asNumOr(j['vatTotal']),
        grossTotal: asNumOr(j['grossTotal']),
        unsentLineCount: asIntOr(j['unsentLineCount']),
        customerName: asStr(j['customerName']),
        delivery: _deliveryOf(j),
        charges: BillCharges.parse(j),
        offerSaving: asNumOr(j['offerSaving']),
      );
}

class BillLine {
  BillLine({
    required this.productName,
    required this.quantity,
    required this.unitPrice,
    required this.amount,
    this.offerName,
    this.offerSaving = 0,
  });

  final String productName;
  final double quantity;
  final double unitPrice;
  final double amount;

  /// The offer already taken off [unitPrice] and [amount].
  final String? offerName;
  final double offerSaving;

  factory BillLine.fromJson(Map<String, dynamic> j) => BillLine(
        productName: asStrOr(j['productName'], 'Item'),
        quantity: asNumOr(j['quantity']),
        unitPrice: asNumOr(j['unitPrice']),
        amount: asNumOr(j['amount']),
        offerName: asStr(j['offerName']),
        offerSaving: asNumOr(j['offerSaving']),
      );
}

/// Result of Send, void or cancel: the order afterwards and the slips to print.
class OrderWithSlips {
  OrderWithSlips(this.order, this.slips);
  final RestaurantOrder order;
  final List<PrepSlip> slips;

  factory OrderWithSlips.fromJson(Map<String, dynamic> j) => OrderWithSlips(
        RestaurantOrder.fromJson(asMap(j['order'])),
        asList(j['slips'], PrepSlip.fromJson),
      );
}

/// Result of payment: the PAID order and the sale it became.
class RestaurantPayment {
  RestaurantPayment(this.order, this.invoice);
  final RestaurantOrder order;
  final SalesInvoice invoice;

  factory RestaurantPayment.fromJson(Map<String, dynamic> j) => RestaurantPayment(
        RestaurantOrder.fromJson(asMap(j['order'])),
        SalesInvoice.fromJson(asMap(j['invoice'])),
      );
}

// ---------------------------------------------------------------- modifiers (ADR-0066 D-4)

class ModifierOption {
  ModifierOption({required this.uid, required this.label, this.productName, required this.priced});

  final String uid;
  final String label;
  final String? productName;

  /// A priced add-on (charged, its own line) rather than a free instruction.
  final bool priced;

  factory ModifierOption.fromJson(Map<String, dynamic> j) => ModifierOption(
        uid: asStrOr(j['uid']),
        label: asStrOr(j['label']),
        productName: asStr(j['productName']),
        priced: asStr(j['productUid']) != null,
      );
}

/// A choice offered on menu items: "Milk" (choose one), "Extras" (any).
class ModifierGroup {
  ModifierGroup({
    required this.uid,
    required this.name,
    required this.minSelect,
    this.maxSelect,
    required this.options,
  });

  final String uid;
  final String name;
  final int minSelect;

  /// Null = no upper limit.
  final int? maxSelect;
  final List<ModifierOption> options;

  bool get single => maxSelect == 1;

  /// The rule in words, for the dialog: "Choose 1", "Optional".
  String get rule {
    final t = L10n.ui;
    if (minSelect == 0 && maxSelect == null) return t.msgModifierOptional;
    if (minSelect == 0) return t.msgModifierOptionalUpTo(maxSelect!);
    if (minSelect == maxSelect) return t.msgModifierChoose(minSelect);
    final max = maxSelect;
    return max == null ? t.msgModifierChooseAny(minSelect) : t.msgModifierChooseRange(minSelect, max);
  }

  factory ModifierGroup.fromJson(Map<String, dynamic> j) => ModifierGroup(
        uid: asStrOr(j['uid']),
        name: asStrOr(j['name']),
        minSelect: asIntOr(j['minSelect']),
        maxSelect: asInt(j['maxSelect']),
        options: asList(j['options'], ModifierOption.fromJson)
            .where((o) => o.uid.isNotEmpty)
            .toList(),
      );

  /// Groups as the server sends them, keeping active ones with active options.
  static List<ModifierGroup> activeFrom(dynamic data) => (data is List ? data : const [])
      .whereType<Map>()
      .map((m) => m.cast<String, dynamic>())
      .where((m) => m['status'] == 'ACTIVE')
      .map((m) {
        final g = ModifierGroup.fromJson({
          ...m,
          'options': (m['options'] as List? ?? const [])
              .whereType<Map>()
              .where((o) => o['status'] == 'ACTIVE')
              .toList(),
        });
        return g;
      })
      .where((g) => g.options.isNotEmpty)
      .toList();
}

/// A waiter of the branch, as a sign-in tile (J COB 2026-10-30). The till keeps
/// the list so the tiles are there while nobody is signed in; the password is
/// still typed and checked by the ERP.
class RestaurantWaiter {
  const RestaurantWaiter(
      {required this.uid, required this.name, required this.username, this.hasPin = false});

  final String uid;
  final String name;
  final String username;

  /// Signs in with a 4-digit PIN instead of the password (V111).
  final bool hasPin;

  factory RestaurantWaiter.fromJson(Map<String, dynamic> j) => RestaurantWaiter(
        uid: asStrOr(j['uid']),
        name: asStrOr(j['name']),
        username: asStrOr(j['username']),
        hasPin: asBool(j['hasPin']),
      );

  Map<String, dynamic> toJson() =>
      {'uid': uid, 'name': name, 'username': username, 'hasPin': hasPin};

  /// Whether a search for [q] (name or username, any case) finds this waiter.
  bool matches(String q) {
    final t = q.trim().toLowerCase();
    return t.isEmpty || name.toLowerCase().contains(t) || username.toLowerCase().contains(t);
  }
}


/// `POST /restaurant/orders/uid/{uid}/quote` — the order priced as it would be
/// paid, with an order discount; [grossTotal] goes back as `expectedTotal`.
class RestaurantQuote {
  RestaurantQuote({
    required this.undiscountedTotal,
    required this.discountTotal,
    required this.grossTotal,
    this.charges,
  });

  final double undiscountedTotal;
  final double discountTotal;
  final double grossTotal;

  /// Service charge, delivery fee and deposit; null from an older server.
  final BillCharges? charges;

  factory RestaurantQuote.fromJson(Map<String, dynamic> j) => RestaurantQuote(
        undiscountedTotal: asNumOr(j['undiscountedTotal']),
        discountTotal: asNumOr(j['discountTotal']),
        grossTotal: asNumOr(j['grossTotal']),
        charges: BillCharges.parse(j),
      );
}

/// A completed order (`GET /restaurant/orders/paid`) with what was paid.
class PaidOrder {
  PaidOrder({required this.order, this.invoiceNumber, this.paidTotal});

  final RestaurantOrder order;
  final String? invoiceNumber;
  final double? paidTotal;

  factory PaidOrder.fromJson(Map<String, dynamic> j) => PaidOrder(
        order: RestaurantOrder.fromJson(asMap(j['order'])),
        invoiceNumber: asStr(j['invoiceNumber']),
        paidTotal: j['paidTotal'] == null ? null : asNumOr(j['paidTotal']),
      );
}
