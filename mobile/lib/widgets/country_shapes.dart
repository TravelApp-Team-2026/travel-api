import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/theme/app_colors.dart';

const visitedCountriesLayerKey = Key('visited-countries');

/// Natural Earth 110m admin-0 countries, public domain, kept as GeoJSON and
/// matched on `ISO_A2`. France and Norway are stored as `FR` and `NO`
/// (the source file leaves those two as `-99`).
const bundledCountriesAsset = 'assets/geo/countries.geojson';

/// One outer ring and its holes, in degrees. Longitudes stay inside
/// -180..180. The only segment longer than 180° in the bundle is Antarctica's
/// south-pole seam, which Mercator draws along the bottom edge of the world.
class CountryShape {
  const CountryShape(this.points, [this.holes = const []]);

  final List<LatLng> points;
  final List<List<LatLng>> holes;
}

final countryShapesProvider = Provider<Future<Map<String, List<CountryShape>>>>(
  (ref) => bundledCountryShapes(),
);

Future<Map<String, List<CountryShape>>>? _bundledCountryShapes;

/// Parsed once. The key is the ISO 3166-1 alpha-2 code.
Future<Map<String, List<CountryShape>>> bundledCountryShapes() {
  return _bundledCountryShapes ??= _readBundledCountryShapes();
}

Future<Map<String, List<CountryShape>>> _readBundledCountryShapes() async {
  // loadString sends anything over 50 KB through compute(), and that isolate
  // never finishes inside a widget test. Decoding here stays on the caller.
  final data = await rootBundle.load(bundledCountriesAsset);
  final source = utf8.decode(
    data.buffer.asUint8List(data.offsetInBytes, data.lengthInBytes),
  );
  return countryShapesFromGeoJson(source);
}

Map<String, List<CountryShape>> countryShapesFromGeoJson(String source) {
  final data = jsonDecode(source);
  if (data is! Map ||
      data['type'] != 'FeatureCollection' ||
      data['features'] is! List) {
    throw const FormatException(
      'Bundled countries GeoJSON is not a FeatureCollection.',
    );
  }
  final shapes = <String, List<CountryShape>>{};
  for (final feature in data['features'] as List) {
    if (feature is! Map) {
      continue;
    }
    final properties = feature['properties'];
    final geometry = feature['geometry'];
    if (properties is! Map || geometry is! Map) {
      continue;
    }
    final iso = properties['ISO_A2'];
    if (iso is! String || iso.length != 2) {
      continue;
    }
    final parsed = _shapesOf(geometry);
    if (parsed.isEmpty) {
      continue;
    }
    (shapes[iso.toUpperCase()] ??= []).addAll(parsed);
  }
  return shapes;
}

List<CountryShape> _shapesOf(Map<dynamic, dynamic> geometry) {
  final type = geometry['type'];
  final coordinates = geometry['coordinates'];
  if (coordinates is! List) {
    return const [];
  }
  if (type == 'Polygon') {
    return _polygon(coordinates);
  }
  if (type == 'MultiPolygon') {
    final shapes = <CountryShape>[];
    for (final polygon in coordinates) {
      if (polygon is List) {
        shapes.addAll(_polygon(polygon));
      }
    }
    return shapes;
  }
  return const [];
}

List<CountryShape> _polygon(List<dynamic> rings) {
  if (rings.isEmpty) {
    return const [];
  }
  final outer = _ring(rings.first);
  if (outer == null) {
    return const [];
  }
  final holes = <List<LatLng>>[];
  for (final ring in rings.skip(1)) {
    final hole = _ring(ring);
    if (hole != null) {
      holes.add(hole);
    }
  }
  return [CountryShape(outer, holes)];
}

List<LatLng>? _ring(Object? raw) {
  if (raw is! List) {
    return null;
  }
  final points = <LatLng>[];
  for (final pair in raw) {
    if (pair is! List || pair.length < 2) {
      continue;
    }
    final longitude = pair[0];
    final latitude = pair[1];
    if (longitude is! num || latitude is! num) {
      continue;
    }
    points.add(LatLng(latitude.toDouble(), longitude.toDouble()));
  }
  if (points.length >= 2 && points.first == points.last) {
    points.removeLast();
  }
  if (points.length < 3) {
    return null;
  }
  return points;
}

/// Semi-transparent fill from the palette (`primary` at 25% plus a solid edge).
List<Polygon<Object>> visitedCountryPolygons(
  Map<String, List<CountryShape>> shapes,
  Iterable<String> codes,
) {
  return [
    for (final code in codes)
      for (final shape in shapes[code.toUpperCase()] ?? const <CountryShape>[])
        Polygon<Object>(
          points: shape.points,
          holePointsList: shape.holes.isEmpty ? null : shape.holes,
          color: AppColors.visitedCountry,
          borderColor: AppColors.primary,
          borderStrokeWidth: 1.2,
        ),
  ];
}
