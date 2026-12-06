import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/material.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/theme/transport_mode.dart';
import 'package:travel_app/widgets/map_geometry.dart';

const routeThumbnailSize = 72.0;

/// 72×72 route sketch from the trip-card mockup. No map tiles.
class RouteThumbnail extends StatelessWidget {
  const RouteThumbnail({super.key, required this.legs});

  final List<MapLeg> legs;

  @override
  Widget build(BuildContext context) {
    return RepaintBoundary(
      child: ClipRRect(
        borderRadius: BorderRadius.circular(14),
        child: ColoredBox(
          color: AppColors.surfaceVariant,
          child: CustomPaint(
            size: const Size.square(routeThumbnailSize),
            painter: _RouteThumbnailPainter(legs),
          ),
        ),
      ),
    );
  }
}

/// Transport icons that sit on the date row of a trip card.
class TripModeIcons extends StatelessWidget {
  const TripModeIcons({super.key, required this.modes});

  final List<TransportMode> modes;

  @override
  Widget build(BuildContext context) {
    if (modes.isEmpty) {
      return const SizedBox.shrink();
    }
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        for (final mode in modes)
          Padding(
            padding: const EdgeInsets.only(left: 4),
            child: Icon(mode.icon, size: 18, color: mode.onColor),
          ),
      ],
    );
  }
}

List<TransportMode> uniqueModes(List<MapLeg> legs) {
  final seen = <TransportMode>{};
  return [
    for (final leg in legs)
      if (seen.add(leg.mode)) leg.mode,
  ];
}

class _RouteThumbnailPainter extends CustomPainter {
  _RouteThumbnailPainter(this.legs);

  final List<MapLeg> legs;

  @override
  void paint(Canvas canvas, Size size) {
    final drawn = [
      for (final leg in legs)
        if (leg.points.length >= 2) (mode: leg.mode, points: _thin(leg.points)),
    ];
    if (drawn.isEmpty) {
      return;
    }
    final all = [for (final leg in drawn) ...leg.points];
    var minLat = all.first.latitude;
    var maxLat = minLat;
    var minLon = all.first.longitude;
    var maxLon = minLon;
    for (final point in all) {
      minLat = math.min(minLat, point.latitude);
      maxLat = math.max(maxLat, point.latitude);
      minLon = math.min(minLon, point.longitude);
      maxLon = math.max(maxLon, point.longitude);
    }
    final cosLat = math
        .cos((minLat + maxLat) / 2 * math.pi / 180)
        .clamp(0.2, 1.0);
    final spanX = math.max((maxLon - minLon) * cosLat, 1e-6);
    final spanY = math.max(maxLat - minLat, 1e-6);
    const pad = 10.0;
    final scale = math.min(
      (size.width - pad * 2) / spanX,
      (size.height - pad * 2) / spanY,
    );
    final origin = Offset(
      (size.width - spanX * scale) / 2,
      (size.height - spanY * scale) / 2,
    );
    Offset project(LatLng point) {
      return origin +
          Offset(
            (point.longitude - minLon) * cosLat * scale,
            (maxLat - point.latitude) * scale,
          );
    }

    for (final leg in drawn) {
      final path = ui.Path();
      final first = project(leg.points.first);
      path.moveTo(first.dx, first.dy);
      for (final point in leg.points.skip(1)) {
        final offset = project(point);
        path.lineTo(offset.dx, offset.dy);
      }
      canvas.drawPath(
        path,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 5
          ..strokeCap = StrokeCap.round
          ..strokeJoin = StrokeJoin.round
          ..color = AppColors.routeHalo,
      );
      final stroke = Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2.5
        ..strokeCap = StrokeCap.round
        ..strokeJoin = StrokeJoin.round
        ..color = leg.mode.color;
      if (leg.mode.lineStyle == TransportLineStyle.dashed) {
        _dash(canvas, leg.points.map(project).toList(), stroke);
      } else {
        canvas.drawPath(path, stroke);
      }
    }

    final ring = Paint()..color = AppColors.routeHalo;
    final dot = Paint()..color = AppColors.marker;
    final stops = <LatLng>[
      drawn.first.points.first,
      for (final leg in drawn) leg.points.last,
    ];
    for (final stop in stops) {
      final offset = project(stop);
      canvas.drawCircle(offset, 3.4, ring);
      canvas.drawCircle(offset, 2.2, dot);
    }
  }

  void _dash(Canvas canvas, List<Offset> points, Paint paint) {
    const on = 3.0;
    const off = 4.0;
    var draw = true;
    var left = on;
    for (var i = 0; i < points.length - 1; i++) {
      final start = points[i];
      final end = points[i + 1];
      final delta = end - start;
      final length = delta.distance;
      if (length == 0) {
        continue;
      }
      final step = delta / length;
      var walked = 0.0;
      while (walked < length) {
        final piece = math.min(left, length - walked);
        final a = start + step * walked;
        final b = start + step * (walked + piece);
        if (draw) {
          canvas.drawLine(a, b, paint);
        }
        walked += piece;
        left -= piece;
        if (left <= 0) {
          draw = !draw;
          left = draw ? on : off;
        }
      }
    }
  }

  @override
  bool shouldRepaint(covariant _RouteThumbnailPainter oldDelegate) {
    return oldDelegate.legs != legs;
  }
}

/// A 72 px square cannot show a road point every few metres.
List<LatLng> _thin(List<LatLng> points) {
  const cap = 32;
  if (points.length <= cap) {
    return points;
  }
  final step = (points.length - 1) / (cap - 1);
  return [for (var i = 0; i < cap; i++) points[(i * step).round()]];
}
