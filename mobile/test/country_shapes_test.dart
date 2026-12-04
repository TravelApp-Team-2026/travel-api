import 'package:flutter_test/flutter_test.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/widgets/country_shapes.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('matches ISO codes and keeps a hole', () {
    final shapes = countryShapesFromGeoJson('''
      {"type":"FeatureCollection","features":[
        {"type":"Feature","properties":{"ISO_A2":"za"},"geometry":{"type":"Polygon","coordinates":[[[10,0],[20,0],[20,10],[10,10],[10,0]],[[12,2],[14,2],[14,4],[12,4],[12,2]]]}},
        {"type":"Feature","properties":{"ISO_A2":"-99"},"geometry":{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,0]]]}},
        {"type":"Feature","properties":{"ISO_A2":"XX"},"geometry":{"type":"GeometryCollection"}}
      ]}
      ''');

    expect(shapes.keys, ['ZA']);
    expect(shapes['ZA']!.single.holes, hasLength(1));
    expect(shapes['ZA']!.single.holes.single.first, const LatLng(2, 12));
  });

  test('visited polygons use the palette fill and only the asked codes', () {
    final shapes = countryShapesFromGeoJson('''
      {"type":"FeatureCollection","features":[
        {"type":"Feature","properties":{"ISO_A2":"PL"},"geometry":{"type":"Polygon","coordinates":[[[14,49],[24,49],[24,55],[14,55],[14,49]]]}},
        {"type":"Feature","properties":{"ISO_A2":"DE"},"geometry":{"type":"Polygon","coordinates":[[[6,47],[15,47],[15,55],[6,55],[6,47]]]}}
      ]}
      ''');

    final polygons = visitedCountryPolygons(shapes, const ['pl']);

    expect(polygons, hasLength(1));
    expect(polygons.single.color, AppColors.visitedCountry);
    expect(polygons.single.borderColor, AppColors.primary);
    expect(polygons.single.borderStrokeWidth, 1.2);
    expect(polygons.single.boundingBox.contains(const LatLng(52, 19)), isTrue);
  });

  test('bundled countries match ISO codes', () async {
    final shapes = await bundledCountryShapes();

    expect(shapes['PL'], isNotEmpty);
    expect(shapes['FR'], isNotEmpty);
    expect(shapes['NO'], isNotEmpty);
    expect(shapes['DE'], isNotEmpty);
    expect(shapes['JP'], isNotEmpty);
    expect(shapes.containsKey('-99'), isFalse);
    expect(shapes['ZA']!.any((shape) => shape.holes.isNotEmpty), isTrue);
    expect(
      shapes['PL']!.first.boundingBoxContains(const LatLng(52, 19)),
      isTrue,
    );
  });
}

extension on CountryShape {
  bool boundingBoxContains(LatLng point) {
    var west = points.first.longitude;
    var east = west;
    var south = points.first.latitude;
    var north = south;
    for (final point in points) {
      west = west < point.longitude ? west : point.longitude;
      east = east > point.longitude ? east : point.longitude;
      south = south < point.latitude ? south : point.latitude;
      north = north > point.latitude ? north : point.latitude;
    }
    return point.latitude >= south &&
        point.latitude <= north &&
        point.longitude >= west &&
        point.longitude <= east;
  }
}
