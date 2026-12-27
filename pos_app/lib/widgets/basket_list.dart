import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';

import '../app/theme.dart';
import '../state/cart_controller.dart';

/// The lines of the basket. A line just added or changed is scrolled into view
/// and marked for a moment, so the cashier always sees what was rung.
class BasketList extends StatefulWidget {
  const BasketList(
      {super.key, required this.lines, required this.itemBuilder, this.divider});

  final List<CartLine> lines;
  final Widget Function(int index) itemBuilder;

  /// Colour of the hairline between lines; null draws none.
  final Color? divider;

  @override
  State<BasketList> createState() => _BasketListState();
}

class _BasketListState extends State<BasketList> with SingleTickerProviderStateMixin {
  final _scroll = ScrollController();
  late final AnimationController _mark;
  String? _markedId;

  @override
  void initState() {
    super.initState();
    _mark = AnimationController(
        vsync: this, duration: const Duration(milliseconds: 1200), value: 1);
    // A basket that comes back whole (from hold) opens at its last line.
    if (widget.lines.length > 1) {
      _markedId = widget.lines.last.localId;
      _follow();
    }
  }

  @override
  void didUpdateWidget(BasketList old) {
    super.didUpdateWidget(old);
    final before = {for (final l in old.lines) l.localId: l};
    CartLine? changed;
    for (final l in widget.lines) {
      final was = before[l.localId];
      if (was == null ||
          was.quantity != l.quantity ||
          was.saleAmount != l.saleAmount ||
          was.unit.id != l.unit.id) {
        changed = l;
      }
    }
    if (changed != null) {
      _markedId = changed.localId;
      _mark.forward(from: 0);
      _follow();
    } else if (_mark.isAnimating) {
      // Its price or offer arrived and may have made the line taller.
      _follow();
    }
  }

  @override
  void dispose() {
    _mark.dispose();
    _scroll.dispose();
    super.dispose();
  }

  static RenderSliverMultiBoxAdaptor? _listOf(RenderObject root) {
    if (root is RenderSliverMultiBoxAdaptor) return root;
    RenderSliverMultiBoxAdaptor? found;
    root.visitChildren((c) => found ??= _listOf(c));
    return found;
  }

  /// Brings the marked line into view after this frame. Only the lines near the
  /// view are laid out, so a far one is reached in steps.
  void _follow({int step = 0}) {
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted || !_scroll.hasClients) return;
      final index = widget.lines.indexWhere((l) => l.localId == _markedId);
      final list = _listOf(context.findRenderObject()!);
      final first = list?.firstChild;
      if (index < 0 || list == null || first == null) return;
      final pos = _scroll.position;
      RenderBox? row = first;
      while (row != null && list.indexOf(row) < index) {
        row = list.childAfter(row);
      }
      if (row != null && list.indexOf(row) == index) {
        pos.ensureVisible(row, alignmentPolicy: ScrollPositionAlignmentPolicy.keepVisibleAtEnd);
        pos.ensureVisible(row, alignmentPolicy: ScrollPositionAlignmentPolicy.keepVisibleAtStart);
        return;
      }
      if (step > 60) return;
      final to = step == 0
          ? pos.maxScrollExtent * index / (widget.lines.length - 1)
          : pos.pixels + (index < list.indexOf(first) ? -1 : 1) * pos.viewportDimension;
      pos.jumpTo(to.clamp(pos.minScrollExtent, pos.maxScrollExtent));
      _follow(step: step + 1);
    });
  }

  @override
  Widget build(BuildContext context) {
    return ListView.builder(
      controller: _scroll,
      itemCount: widget.lines.length,
      itemBuilder: (context, i) {
        final marked = widget.lines[i].localId == _markedId;
        final row = AnimatedBuilder(
          animation: marked ? _mark : kAlwaysCompleteAnimation,
          builder: (context, child) => DecoratedBox(
            position: DecorationPosition.foreground,
            decoration: BoxDecoration(
                color: marked && _mark.value < 1
                    ? AppColors.brand.withValues(alpha: .22 * (1 - _mark.value))
                    : null),
            child: child,
          ),
          child: widget.itemBuilder(i),
        );
        if (widget.divider == null || i == widget.lines.length - 1) return row;
        return Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [row, Divider(height: 1, color: widget.divider)],
        );
      },
    );
  }
}
