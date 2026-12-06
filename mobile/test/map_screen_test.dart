import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/screens/map_screen.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/services/place_search_api.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/theme/app_theme.dart';
import 'package:travel_app/theme/transport_mode.dart';
import 'package:travel_app/widgets/app_map.dart';
import 'package:travel_app/widgets/country_shapes.dart';
import 'package:travel_app/widgets/error_view.dart';
import 'package:travel_app/widgets/map_legend.dart';
import 'package:travel_app/widgets/map_route_layer.dart';
import 'package:travel_app/widgets/visited_countries_bar.dart';

import 'fake_countries_api.dart';
import 'fake_trips_api.dart';
import 'silent_map_tile_provider.dart';

const _legnica = Place(
  placeName: 'Legnica',
  latitude: 51.21,
  longitude: 16.16,
  countryName: 'Polska',
  countryCode: 'PL',
);

const _berlin = Place(
  placeName: 'Berlin',
  latitude: 52.52,
  longitude: 13.40,
  countryName: 'Niemcy',
  countryCode: 'DE',
);

const _palma = Place(
  placeName: 'Palma',
  latitude: 39.57,
  longitude: 2.65,
  countryName: 'Hiszpania',
  countryCode: 'ES',
);

const _prague = Place(
  placeName: 'Praga',
  latitude: 50.08,
  longitude: 14.44,
  countryName: 'Czechy',
  countryCode: 'CZ',
);

const _valldemossa = Place(
  placeName: 'Valldemossa',
  latitude: 39.71,
  longitude: 2.62,
  countryName: 'Hiszpania',
  countryCode: 'ES',
);

final _trip = TripDetails(
  id: 1,
  title: 'Europa',
  startDate: DateTime(2026, 8, 12),
  totalDistanceKm: 2000,
  waypoints: const [_legnica, _berlin, _palma, _prague, _valldemossa],
  legs: const [
    TripLeg(
      mode: TransportMode.car,
      geometry: [
        LatLng(51.21, 16.16),
        LatLng(51.9, 15.2),
        LatLng(52.52, 13.40),
      ],
    ),
    TripLeg(mode: TransportMode.plane),
    TripLeg(mode: TransportMode.train),
    TripLeg(mode: TransportMode.other),
  ],
);

TripOnMap _onMap(TripDetails trip) {
  return TripOnMap(
    id: trip.id,
    title: trip.title,
    startDate: trip.startDate,
    endDate: trip.endDate,
    waypoints: trip.waypoints,
    legs: trip.legs,
  );
}

final _tokyo = TripOnMap(
  id: 2,
  title: 'Tokio',
  startDate: DateTime(2026, 3, 1),
  endDate: DateTime(2026, 3, 8),
  waypoints: const [
    Place(
      placeName: 'Tokio',
      latitude: 35.68,
      longitude: 139.69,
      countryName: 'Japonia',
      countryCode: 'JP',
    ),
    Place(
      placeName: 'Kioto',
      latitude: 35.01,
      longitude: 135.77,
      countryName: 'Japonia',
      countryCode: 'JP',
    ),
  ],
  legs: const [TripLeg(mode: TransportMode.train, distanceKm: 500)],
);

Widget _mapHost(FakeTripsApi api, GlobalKey<_MapHostState> key) {
  return ProviderScope(
    overrides: [
      silentMapTilesOverride,
      tripsApiProvider.overrideWithValue(api),
      countriesApiProvider.overrideWithValue(FakeCountriesApi()),
      countryShapesProvider.overrideWith((ref) => Future.value(const {})),
    ],
    child: MaterialApp(
      theme: AppTheme.light,
      home: _MapHost(key: key),
    ),
  );
}

class _MapHost extends StatefulWidget {
  const _MapHost({super.key});

  @override
  State<_MapHost> createState() => _MapHostState();
}

class _MapHostState extends State<_MapHost> {
  var _visible = true;

  void setVisible(bool value) {
    setState(() => _visible = value);
  }

  @override
  Widget build(BuildContext context) {
    return TickerMode(enabled: _visible, child: const MapScreen());
  }
}

const _shapeJson = '''
{"type":"FeatureCollection","features":[
  {"type":"Feature","properties":{"ISO_A2":"PL"},"geometry":{"type":"Polygon","coordinates":[[[14,49],[24,49],[24,55],[14,55],[14,49]]]}},
  {"type":"Feature","properties":{"ISO_A2":"DE"},"geometry":{"type":"Polygon","coordinates":[[[6,47],[15,47],[15,55],[6,55],[6,47]]]}}
]}
''';

Widget _mapApp(
  FakeTripsApi api, {
  bool visible = true,
  FakeCountriesApi? countries,
  Map<String, List<CountryShape>> shapes = const {},
}) {
  return ProviderScope(
    overrides: [
      silentMapTilesOverride,
      tripsApiProvider.overrideWithValue(api),
      countriesApiProvider.overrideWithValue(countries ?? FakeCountriesApi()),
      countryShapesProvider.overrideWith((ref) => Future.value(shapes)),
    ],
    child: TickerMode(
      enabled: visible,
      child: MaterialApp(theme: AppTheme.light, home: const MapScreen()),
    ),
  );
}

Future<void> _settleMap(WidgetTester tester) async {
  await tester.pump();
  await tester.pump(appMapTileThrottle);
  await tester.pump(appMapTileThrottle);
}

void main() {
  testWidgets('draws each transport style and the legend', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final api = FakeTripsApi()..mapTrips = [_onMap(_trip)];

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);

    expect(api.maps, 1);
    expect(api.lists, 0);
    expect(find.byType(MapLegend), findsOneWidget);
    expect(find.text('Samochód'), findsOneWidget);
    expect(find.text('Samolot'), findsOneWidget);
    expect(find.text('Pociąg'), findsOneWidget);
    expect(find.text('Inne'), findsOneWidget);

    final layer = tester.widget<PolylineLayer<int>>(
      find.byType(PolylineLayer<int>),
    );
    expect(layer.polylines, hasLength(4));
    expect(layer.polylines[0].points, hasLength(3));
    expect(layer.polylines[0].color, TransportMode.car.color);
    expect(layer.polylines[1].points.length, greaterThan(2));
    expect(layer.polylines[1].color, TransportMode.plane.color);
    expect(layer.polylines[2].points, hasLength(2));
    expect(layer.polylines[2].color, TransportMode.train.color);
    expect(
      layer.polylines[3].pattern,
      StrokePattern.dashed(segments: TransportMode.other.stroke.dashPattern),
    );
    expect(find.byKey(mapTrainTicksKey), findsOneWidget);
    expect(
      tester.widget<IgnorePointer>(find.byKey(mapTrainTicksKey)).ignoring,
      isTrue,
    );
  });

  testWidgets('failed load shows retry', (tester) async {
    final api = FakeTripsApi()..mapError = const ApiException('Brak sieci.');

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);

    expect(find.byType(ErrorView), findsOneWidget);
    expect(find.text('Nie udało się wczytać tras'), findsOneWidget);
    expect(find.text('Brak sieci.'), findsOneWidget);
  });

  testWidgets('draws every trip and fits the camera to all of them', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final api = FakeTripsApi()..mapTrips = [_onMap(_trip), _tokyo];

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);

    expect(find.byType(ErrorView), findsNothing);
    final layer = tester.widget<PolylineLayer<int>>(
      find.byType(PolylineLayer<int>),
    );
    expect(layer.polylines, hasLength(5));
    final camera = MapCamera.of(
      tester.element(find.byType(PolylineLayer<int>)),
    );
    expect(
      camera.zoom,
      greaterThanOrEqualTo(mapZoomThatFillsHeight(800) - 0.05),
    );
    expect(camera.center.longitude, greaterThan(10));
    expect(camera.center.longitude, lessThan(140));
  });

  testWidgets('a new trip outside the view refits, the same trips do not', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final api = FakeTripsApi()..mapTrips = [_onMap(_trip)];
    final host = GlobalKey<_MapHostState>();
    await tester.pumpWidget(_mapHost(api, host));
    await _settleMap(tester);

    await tester.drag(
      find.byKey(const Key('global-map')),
      const Offset(0, -80),
    );
    await tester.pump();
    await tester.pump(appMapTileThrottle);
    final moved = MapCamera.of(
      tester.element(find.byType(PolylineLayer<int>)),
    ).center;

    host.currentState!.setVisible(false);
    await tester.pump();
    host.currentState!.setVisible(true);
    await _settleMap(tester);

    final kept = MapCamera.of(
      tester.element(find.byType(PolylineLayer<int>)),
    ).center;
    expect(kept.latitude, closeTo(moved.latitude, 0.2));
    expect(kept.longitude, closeTo(moved.longitude, 0.2));

    api.mapTrips = [_onMap(_trip), _tokyo];
    host.currentState!.setVisible(false);
    await tester.pump();
    host.currentState!.setVisible(true);
    await _settleMap(tester);

    final camera = MapCamera.of(
      tester.element(find.byType(PolylineLayer<int>)),
    );
    expect(
      camera.zoom,
      greaterThanOrEqualTo(mapZoomThatFillsHeight(800) - 0.05),
    );
    expect(camera.center.longitude, greaterThan(moved.longitude));
  });

  testWidgets('returning to the tab reloads trips', (tester) async {
    final api = FakeTripsApi();

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);
    expect(api.maps, 1);
    expect(api.lists, 0);
    expect(
      tester
          .widget<PolylineLayer<int>>(find.byType(PolylineLayer<int>))
          .polylines,
      isEmpty,
    );

    await tester.pumpWidget(_mapApp(api, visible: false));
    await tester.pump();

    api.mapTrips = [_onMap(_trip)];

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);

    expect(api.maps, 2);
    expect(
      tester
          .widget<PolylineLayer<int>>(find.byType(PolylineLayer<int>))
          .polylines,
      hasLength(4),
    );
  });

  testWidgets('reload error keeps already drawn routes', (tester) async {
    final api = FakeTripsApi()..mapTrips = [_onMap(_trip)];

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);
    expect(
      tester
          .widget<PolylineLayer<int>>(find.byType(PolylineLayer<int>))
          .polylines,
      hasLength(4),
    );

    await tester.pumpWidget(_mapApp(api, visible: false));
    await tester.pump();
    api.mapError = const ApiException('Brak sieci.');

    await tester.pumpWidget(_mapApp(api));
    await _settleMap(tester);

    expect(find.byType(ErrorView), findsNothing);
    expect(find.text('Brak sieci.'), findsOneWidget);
    expect(
      tester
          .widget<PolylineLayer<int>>(find.byType(PolylineLayer<int>))
          .polylines,
      hasLength(4),
    );
  });

  testWidgets('tapping a route shows its title and the card opens details', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final api = FakeTripsApi()..mapTrips = [_onMap(_trip)];
    final router = GoRouter(
      initialLocation: '/map',
      routes: [
        GoRoute(path: '/map', builder: (_, _) => const MapScreen()),
        GoRoute(
          path: '/trips/:id',
          builder: (_, state) => Text('trip-${state.pathParameters['id']}'),
        ),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tripsApiProvider.overrideWithValue(api),
          countriesApiProvider.overrideWithValue(FakeCountriesApi()),
          countryShapesProvider.overrideWith((ref) => Future.value(const {})),
        ],
        child: MaterialApp.router(theme: AppTheme.light, routerConfig: router),
      ),
    );
    await _settleMap(tester);

    final layer = tester.widget<PolylineLayer<int>>(
      find.byType(PolylineLayer<int>),
    );
    final car = layer.polylines.firstWhere(
      (line) => line.color == TransportMode.car.color,
    );
    await _tapMap(tester, car.points[car.points.length ~/ 2]);

    expect(find.byKey(mapTripCardKey), findsOneWidget);
    expect(find.text('Europa'), findsOneWidget);
    expect(find.text('12 sie 2026'), findsOneWidget);
    expect(find.text('5 przystanków'), findsOneWidget);
    expect(find.byType(MapLegend), findsNothing);

    final origin = tester.getTopLeft(find.byKey(const Key('global-map')));
    await tester.tapAt(origin + const Offset(4, 4));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 250));
    expect(find.byType(MapLegend), findsOneWidget);
    expect(find.byKey(mapTripCardKey), findsNothing);

    await _tapMap(tester, car.points[car.points.length ~/ 2]);
    await tester.tap(find.byKey(mapTripCardKey));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 300));

    expect(find.text('trip-1'), findsOneWidget);
  });

  test('map year query accepts 1900-2100', () {
    expect(mapYearQuery(Uri.parse('/map')), isNull);
    expect(mapYearQuery(Uri.parse('/map?year=2024')), 2024);
    expect(mapYearQuery(Uri.parse('/map?year=1899')), isNull);
    expect(mapYearQuery(Uri.parse('/map?year=2101')), isNull);
    expect(mapYearQuery(Uri.parse('/map?year=nope')), isNull);
  });

  testWidgets('shades visited countries and the switch hides the layer', (
    tester,
  ) async {
    final countries = FakeCountriesApi()
      ..countries = const [
        VisitedCountry(code: 'PL', name: 'Polska', tripCount: 2),
        VisitedCountry(code: 'DE', name: 'Niemcy', tripCount: 1),
      ];

    await tester.pumpWidget(
      _mapApp(
        FakeTripsApi(),
        countries: countries,
        shapes: countryShapesFromGeoJson(_shapeJson),
      ),
    );
    await _settleMap(tester);

    expect(find.text('Odwiedzone kraje'), findsOneWidget);
    expect(find.text('2 kraje · wszystkie lata'), findsOneWidget);
    expect(countries.lastYear, isNull);

    final layer = tester.widget<PolygonLayer<Object>>(
      find.byKey(visitedCountriesLayerKey),
    );
    expect(layer.polygons, hasLength(2));
    expect(layer.polygons.first.color, AppColors.visitedCountry);
    expect(layer.polygons.first.borderColor, AppColors.primary);
    expect(
      layer.polygons.any(
        (polygon) => polygon.boundingBox.contains(const LatLng(52.0, 19.0)),
      ),
      isTrue,
    );
    expect(
      layer.polygons.any(
        (polygon) => polygon.boundingBox.contains(const LatLng(52.5, 13.4)),
      ),
      isTrue,
    );

    await tester.tap(find.byKey(visitedCountriesSwitchKey));
    await tester.pump();
    expect(find.byKey(visitedCountriesLayerKey), findsNothing);
    expect(find.text('2 kraje · wszystkie lata'), findsOneWidget);

    await tester.tap(find.byKey(visitedCountriesSwitchKey));
    await tester.pump();
    expect(find.byKey(visitedCountriesLayerKey), findsOneWidget);
  });

  testWidgets('a year from statistics shades only that year', (tester) async {
    final countries = FakeCountriesApi()
      ..byYear = {
        2024: const [VisitedCountry(code: 'DE', name: 'Niemcy', tripCount: 1)],
      };

    final router = GoRouter(
      initialLocation: '/map?year=2024',
      routes: [
        GoRoute(
          path: '/map',
          builder: (_, state) => MapScreen(year: mapYearQuery(state.uri)),
        ),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tripsApiProvider.overrideWithValue(FakeTripsApi()),
          countriesApiProvider.overrideWithValue(countries),
          countryShapesProvider.overrideWith(
            (ref) => Future.value(countryShapesFromGeoJson(_shapeJson)),
          ),
        ],
        child: MaterialApp.router(theme: AppTheme.light, routerConfig: router),
      ),
    );
    await _settleMap(tester);

    expect(countries.lastYear, 2024);
    expect(find.text('1 kraj · 2024'), findsOneWidget);
    final layer = tester.widget<PolygonLayer<Object>>(
      find.byKey(visitedCountriesLayerKey),
    );
    expect(
      layer.polygons.any(
        (polygon) => polygon.boundingBox.contains(const LatLng(52.5, 13.4)),
      ),
      isTrue,
    );
    expect(
      layer.polygons.any(
        (polygon) => polygon.boundingBox.contains(const LatLng(52.2, 21.0)),
      ),
      isFalse,
    );
  });

  testWidgets('a year draws only trips started that year', (tester) async {
    final trips = FakeTripsApi()
      ..mapTrips = [
        _onMap(_trip),
        TripOnMap(
          id: 3,
          title: 'Warszawa — Kijów',
          startDate: DateTime(2024, 6, 1),
          waypoints: const [
            Place(
              placeName: 'Warszawa',
              latitude: 52.23,
              longitude: 21.01,
              countryName: 'Polska',
              countryCode: 'PL',
            ),
            Place(
              placeName: 'Kijów',
              latitude: 50.45,
              longitude: 30.52,
              countryName: 'Ukraina',
              countryCode: 'UA',
            ),
          ],
          legs: const [TripLeg(mode: TransportMode.train, distanceKm: 800)],
        ),
      ];
    final countries = FakeCountriesApi()
      ..countries = const [
        VisitedCountry(code: 'PL', name: 'Polska', tripCount: 2),
        VisitedCountry(code: 'DE', name: 'Niemcy', tripCount: 1),
      ]
      ..byYear[2024] = const [
        VisitedCountry(code: 'PL', name: 'Polska', tripCount: 1),
        VisitedCountry(code: 'UA', name: 'Ukraina', tripCount: 1),
      ];
    final router = GoRouter(
      initialLocation: '/map?year=2024',
      routes: [
        GoRoute(
          path: '/map',
          builder: (_, state) => MapScreen(year: mapYearQuery(state.uri)),
        ),
      ],
    );
    addTearDown(router.dispose);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tripsApiProvider.overrideWithValue(trips),
          countriesApiProvider.overrideWithValue(countries),
          countryShapesProvider.overrideWith((ref) => Future.value(const {})),
        ],
        child: MaterialApp.router(theme: AppTheme.light, routerConfig: router),
      ),
    );
    await _settleMap(tester);

    expect(find.text('2 kraje · 2024'), findsOneWidget);
    expect(_circleCount(tester), 2);
    expect(find.text('Wyczyść filtry'), findsOneWidget);

    await tester.tap(find.byKey(mapClearFiltersKey));
    await _settleMap(tester);

    expect(find.text('Wyczyść filtry'), findsNothing);
    expect(find.text('2 kraje · wszystkie lata'), findsOneWidget);
    expect(countries.lastYear, isNull);
    expect(_circleCount(tester), 7);
    expect(router.state.uri.toString(), '/map');
  });

  testWidgets('a failed country load keeps the routes', (tester) async {
    final api = FakeTripsApi()..mapTrips = [_onMap(_trip)];
    final countries = FakeCountriesApi()
      ..error = const ApiException('Brak sieci.');

    await tester.pumpWidget(_mapApp(api, countries: countries));
    await _settleMap(tester);

    expect(find.byType(ErrorView), findsNothing);
    expect(find.text('Brak sieci.'), findsOneWidget);
    expect(
      tester
          .widget<PolylineLayer<int>>(find.byType(PolylineLayer<int>))
          .polylines,
      hasLength(4),
    );
    expect(find.byKey(visitedCountriesLayerKey), findsOneWidget);
    expect(
      tester
          .widget<PolygonLayer<Object>>(find.byKey(visitedCountriesLayerKey))
          .polygons,
      isEmpty,
    );
  });
}

int _circleCount(WidgetTester tester) {
  return tester
      .widget<CircleLayer<Object>>(find.byType(CircleLayer<Object>))
      .circles
      .length;
}

Future<void> _tapMap(WidgetTester tester, LatLng point) async {
  final camera = MapCamera.of(tester.element(find.byType(PolylineLayer<int>)));
  final origin = tester.getTopLeft(find.byKey(const Key('global-map')));
  await tester.tapAt(origin + camera.latLngToScreenOffset(point));
  await tester.pump();
  await tester.pump(const Duration(milliseconds: 250));
}
