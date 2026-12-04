import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/main.dart';
import 'package:travel_app/screens/statistics_screen.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/services/token_storage.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/app_theme.dart';
import 'package:travel_app/widgets/app_map.dart';
import 'package:travel_app/theme/transport_mode.dart';
import 'package:travel_app/widgets/country_shapes.dart';
import 'package:travel_app/widgets/visited_countries_bar.dart';

import 'fake_countries_api.dart';
import 'fake_statistics_api.dart';
import 'fake_trips_api.dart';
import 'memory_token_storage.dart';
import 'silent_map_tile_provider.dart';

TravelStatistics _stats({
  int trips = 4,
  double distanceKm = 11628,
  int countries = 8,
  int places = 12,
  List<int> years = const [2026, 2025, 2024],
}) {
  return TravelStatistics(
    totalTrips: trips,
    totalDistanceKm: distanceKm,
    distanceByTransportMode: const {
      TransportMode.car: 1030.0,
      TransportMode.plane: 9043.0,
      TransportMode.train: 1510.0,
      TransportMode.other: 45.0,
    },
    visitedCountriesCount: countries,
    visitedCountries: const [],
    visitedPlacesCount: places,
    availableYears: years,
  );
}

void main() {
  testWidgets('cards show trips, countries, distance and places', (
    tester,
  ) async {
    await _pump(tester, FakeStatisticsApi(_stats()));

    expect(find.text('Statystyki'), findsOneWidget);
    expect(find.text('Cała historia podróży'), findsOneWidget);
    expect(find.text('4'), findsOneWidget);
    expect(find.text('podróże'), findsOneWidget);
    expect(find.text('8'), findsOneWidget);
    expect(find.text('krajów'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('łączny dystans'), findsOneWidget);
    expect(find.text('12'), findsOneWidget);
    expect(find.text('odwiedzonych miejsc'), findsOneWidget);
    expect(find.text('Pokaż na mapie'), findsOneWidget);
  });

  testWidgets('show on map opens the whole history', (tester) async {
    final router = await _pump(tester, FakeStatisticsApi(_stats()));

    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await tester.pumpAndSettle();

    expect(router.state.uri.toString(), '/map');
    expect(find.text('map-all'), findsOneWidget);
  });

  testWidgets('a new account sees the empty state', (tester) async {
    final api = FakeStatisticsApi();
    final router = await _pump(tester, api);

    expect(find.text('Brak danych'), findsOneWidget);
    expect(find.text('Brak statystyk'), findsOneWidget);
    expect(
      find.text(
        'Dodaj pierwszą podróż, aby zobaczyć swoje kilometry, '
        'kraje i miejsca.',
      ),
      findsOneWidget,
    );
    expect(find.text('Pokaż na mapie'), findsNothing);
    expect(api.calls, 1);

    await tester.tap(find.text('Dodaj podróż'));
    await tester.pumpAndSettle();
    expect(find.text('Nowa podróż'), findsOneWidget);

    router.pop();
    await tester.pumpAndSettle();
    expect(api.calls, 2);
  });

  testWidgets('failed load can be retried', (tester) async {
    final api = FakeStatisticsApi()
      ..error = const ApiException('Brak połączenia z serwerem.');
    await _pump(tester, api);

    expect(find.text('Nie udało się wczytać statystyk'), findsOneWidget);
    expect(find.text('Brak połączenia z serwerem.'), findsOneWidget);

    api.error = null;
    api.result = _stats();
    await tester.tap(find.text('Spróbuj ponownie'));
    await tester.pumpAndSettle();

    expect(find.text('11 628 km'), findsOneWidget);
    expect(api.calls, 2);
  });

  testWidgets('show on map opens the global map with countries', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final countries = FakeCountriesApi()
      ..countries = const [
        VisitedCountry(code: 'PL', name: 'Polska', tripCount: 2),
        VisitedCountry(code: 'DE', name: 'Niemcy', tripCount: 1),
      ];

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tokenStorageProvider.overrideWithValue(MemoryTokenStorage('jwt')),
          tripsApiProvider.overrideWithValue(FakeTripsApi()),
          countriesApiProvider.overrideWithValue(countries),
          statisticsApiProvider.overrideWithValue(FakeStatisticsApi(_stats())),
          countryShapesProvider.overrideWith((ref) => Future.value(const {})),
        ],
        child: const TravelApp(),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Statystyki'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await tester.pumpAndSettle();

    expect(find.byType(FlutterMap), findsOneWidget);
    expect(find.text('2 kraje · wszystkie lata'), findsOneWidget);
    expect(countries.lastYear, isNull);
    await tester.pump(appMapTileThrottle);
    await tester.pump(appMapTileThrottle);
  });

  testWidgets('show on map turns the countries layer back on', (tester) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tokenStorageProvider.overrideWithValue(MemoryTokenStorage('jwt')),
          tripsApiProvider.overrideWithValue(FakeTripsApi()),
          countriesApiProvider.overrideWithValue(FakeCountriesApi()),
          statisticsApiProvider.overrideWithValue(FakeStatisticsApi(_stats())),
          countryShapesProvider.overrideWith((ref) => Future.value(const {})),
        ],
        child: const TravelApp(),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Statystyki'));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await _settleMap(tester);
    expect(find.byKey(visitedCountriesLayerKey), findsOneWidget);

    await tester.tap(find.byKey(visitedCountriesSwitchKey));
    await tester.pump();
    expect(find.byKey(visitedCountriesLayerKey), findsNothing);

    await tester.tap(find.text('Statystyki').last);
    await tester.pump();
    await tester.pump();
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await _settleMap(tester);

    expect(find.byKey(visitedCountriesLayerKey), findsOneWidget);
  });
}

Future<void> _settleMap(WidgetTester tester) async {
  await tester.pump();
  await tester.pump(appMapTileThrottle);
  await tester.pump(appMapTileThrottle);
}

void _useView(WidgetTester tester) {
  tester.view.physicalSize = const Size(360, 800);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Future<GoRouter> _pump(WidgetTester tester, FakeStatisticsApi api) async {
  _useView(tester);
  final router = GoRouter(
    initialLocation: '/statistics',
    routes: [
      GoRoute(
        path: '/statistics',
        builder: (context, state) => const StatisticsScreen(),
      ),
      GoRoute(
        path: '/map',
        builder: (context, state) {
          final year = state.uri.queryParameters['year'];
          return Text('map-${year ?? 'all'}');
        },
      ),
      GoRoute(
        path: '/trips/new',
        builder: (context, state) => const Text('Nowa podróż'),
      ),
    ],
  );
  addTearDown(router.dispose);

  await tester.pumpWidget(
    ProviderScope(
      overrides: [statisticsApiProvider.overrideWithValue(api)],
      child: MaterialApp.router(theme: AppTheme.light, routerConfig: router),
    ),
  );
  await tester.pumpAndSettle();
  return router;
}
