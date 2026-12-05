import 'dart:async';

import 'package:fl_chart/fl_chart.dart';
import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/main.dart';
import 'package:travel_app/screens/map_screen.dart';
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
  List<VisitedCountry> countryList = const [
    VisitedCountry(code: 'PL', name: 'Polska', tripCount: 3),
  ],
  Map<TransportMode, double>? distances,
}) {
  return TravelStatistics(
    totalTrips: trips,
    totalDistanceKm: distanceKm,
    distanceByTransportMode:
        distances ??
        (distanceKm == 11628
            ? const {
                TransportMode.car: 1030.0,
                TransportMode.plane: 9043.0,
                TransportMode.train: 1510.0,
                TransportMode.other: 45.0,
              }
            : {
                TransportMode.car: 0,
                TransportMode.plane: distanceKm,
                TransportMode.train: 0,
                TransportMode.other: 0,
              }),
    visitedCountriesCount: countries,
    visitedCountries: countryList,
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
    expect(find.text('Wszystko'), findsOneWidget);
    expect(find.text('2026'), findsOneWidget);
    expect(find.text('4'), findsOneWidget);
    expect(find.text('podróże'), findsOneWidget);
    expect(find.text('8'), findsNWidgets(2));
    expect(find.text('krajów'), findsOneWidget);
    expect(find.text('Dystans wg transportu'), findsOneWidget);
    expect(find.byType(PieChart), findsOneWidget);
    expect(find.text('Samolot'), findsOneWidget);
    expect(find.text('9 043 km · 77,8%'), findsOneWidget);
    expect(find.text('Odwiedzone kraje'), findsOneWidget);
    expect(find.text('Polska'), findsOneWidget);
    expect(find.text('3 podróże'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('łączny dystans'), findsOneWidget);
    expect(find.text('12'), findsOneWidget);
    expect(find.text('odwiedzonych miejsc'), findsOneWidget);
    await _scrollToMap(tester);
    expect(find.text('Pokaż na mapie'), findsOneWidget);
  });

  testWidgets('a year chip reloads that year', (tester) async {
    final api = FakeStatisticsApi(_stats())
      ..byYear[2026] = _stats(
        trips: 1,
        distanceKm: 100,
        countries: 1,
        places: 3,
        distances: const {
          TransportMode.car: 0,
          TransportMode.plane: 100,
          TransportMode.train: 0,
          TransportMode.other: 0,
        },
        countryList: const [
          VisitedCountry(code: 'ES', name: 'Hiszpania', tripCount: 1),
        ],
      );
    await _pump(tester, api);

    await tester.tap(find.text('2026'));
    await tester.pumpAndSettle();

    expect(api.lastYear, 2026);
    expect(api.calls, 2);
    expect(find.text('Podróże z 2026'), findsOneWidget);
    expect(find.text('podróż'), findsOneWidget);
    expect(find.text('1 podróż'), findsOneWidget);
    expect(find.text('kraj'), findsOneWidget);
    expect(find.text('100 km'), findsOneWidget);
    expect(find.text('100 km · 100,0%'), findsOneWidget);
    expect(find.text('Hiszpania'), findsOneWidget);
    expect(find.text('Polska'), findsNothing);
    expect(find.text('9 043 km · 77,8%'), findsNothing);
    expect(find.text('3'), findsOneWidget);
    expect(find.text('odwiedzone miejsca'), findsOneWidget);

    await tester.tap(find.text('Wszystko'));
    await tester.pumpAndSettle();

    expect(api.lastYear, isNull);
    expect(find.text('Cała historia podróży'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('9 043 km · 77,8%'), findsOneWidget);
    expect(find.text('Polska'), findsOneWidget);
    expect(find.text('Hiszpania'), findsNothing);
  });

  testWidgets('a year chip waits for the response', (tester) async {
    final api = FakeStatisticsApi(_stats());
    await _pump(tester, api);
    final gate = Completer<void>();
    api.gate = gate.future;
    api.byYear[2026] = _stats(
      trips: 1,
      distanceKm: 100,
      countries: 2,
      places: 3,
    );

    await tester.tap(find.text('2026'));
    await tester.pump();

    expect(find.text('Cała historia podróży'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('Podróże z 2026'), findsNothing);

    gate.complete();
    await tester.pumpAndSettle();

    expect(find.text('Podróże z 2026'), findsOneWidget);
    expect(find.text('100 km'), findsOneWidget);
  });

  testWidgets('a failed year switch keeps the previous totals', (tester) async {
    final api = FakeStatisticsApi(_stats());
    await _pump(tester, api);
    api.error = const ApiException('Brak połączenia');

    await tester.tap(find.text('2025'));
    await tester.pump();
    await tester.pump();

    expect(api.lastYear, 2025);
    expect(find.text('Brak połączenia'), findsOneWidget);
    expect(find.text('Cała historia podróży'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('Nie udało się wczytać statystyk'), findsNothing);
    await tester.pumpAndSettle();
  });

  testWidgets('a year missing from the history falls back to everything', (
    tester,
  ) async {
    final api = FakeStatisticsApi(_stats())
      ..byYear[2025] = _stats(
        trips: 0,
        distanceKm: 0,
        countries: 0,
        places: 0,
        years: const [2026, 2024],
      );
    await _pump(tester, api);

    await tester.tap(find.text('2025'));
    await tester.pumpAndSettle();

    expect(api.calls, 3);
    expect(api.lastYear, isNull);
    expect(find.text('Cała historia podróży'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('Podróże z 2025'), findsNothing);
  });

  testWidgets('show on map opens the selected period', (tester) async {
    final router = await _pump(tester, FakeStatisticsApi(_stats()));

    await tester.tap(find.text('2026'));
    await tester.pumpAndSettle();
    await _scrollToMap(tester);
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await tester.pumpAndSettle();

    expect(router.state.uri.toString(), '/map?year=2026');
    expect(find.text('map-2026'), findsOneWidget);
  });

  testWidgets('show on map without a year opens the whole history', (
    tester,
  ) async {
    final router = await _pump(tester, FakeStatisticsApi(_stats()));

    await _scrollToMap(tester);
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
    expect(find.text('Wszystko'), findsNothing);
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
    await _scrollToMap(tester);
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await tester.pumpAndSettle();

    expect(find.byType(FlutterMap), findsOneWidget);
    expect(find.text('2 kraje · wszystkie lata'), findsOneWidget);
    expect(countries.lastYear, isNull);
    await tester.pump(appMapTileThrottle);
    await tester.pump(appMapTileThrottle);
  });

  testWidgets('the map tab keeps the year chosen in statistics', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final statistics = FakeStatisticsApi(_stats())
      ..byYear[2026] = _stats(
        trips: 1,
        distanceKm: 100,
        countries: 1,
        places: 2,
      );
    final countries = FakeCountriesApi()
      ..countries = const [
        VisitedCountry(code: 'PL', name: 'Polska', tripCount: 2),
        VisitedCountry(code: 'DE', name: 'Niemcy', tripCount: 1),
      ]
      ..byYear[2026] = const [
        VisitedCountry(code: 'ES', name: 'Hiszpania', tripCount: 1),
      ];

    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tokenStorageProvider.overrideWithValue(MemoryTokenStorage('jwt')),
          tripsApiProvider.overrideWithValue(FakeTripsApi()),
          countriesApiProvider.overrideWithValue(countries),
          statisticsApiProvider.overrideWithValue(statistics),
          countryShapesProvider.overrideWith((ref) => Future.value(const {})),
        ],
        child: const TravelApp(),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Statystyki'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('2026'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Mapa').last);
    await _settleMap(tester);

    expect(find.text('1 kraj · 2026'), findsOneWidget);
    expect(countries.lastYear, 2026);
    expect(find.text('Wyczyść filtry'), findsOneWidget);

    await tester.tap(find.byKey(mapClearFiltersKey));
    await _settleMap(tester);
    await tester.tap(find.text('Statystyki').last);
    await tester.pumpAndSettle();

    expect(find.text('Cała historia podróży'), findsOneWidget);
    expect(find.text('11 628 km'), findsOneWidget);
    expect(find.text('Podróże z 2026'), findsNothing);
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
    await _scrollToMap(tester);
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await _settleMap(tester);
    expect(find.byKey(visitedCountriesLayerKey), findsOneWidget);

    await tester.tap(find.byKey(visitedCountriesSwitchKey));
    await tester.pump();
    expect(find.byKey(visitedCountriesLayerKey), findsNothing);

    await tester.tap(find.text('Statystyki').last);
    await tester.pump();
    await tester.pump();
    await _scrollToMap(tester);
    await tester.tap(find.byKey(statisticsShowOnMapKey));
    await _settleMap(tester);

    expect(find.byKey(visitedCountriesLayerKey), findsOneWidget);
  });
}

Future<void> _scrollToMap(WidgetTester tester) {
  return tester.scrollUntilVisible(
    find.byKey(statisticsShowOnMapKey),
    400,
    scrollable: find.descendant(
      of: find.byKey(statisticsListKey),
      matching: find.byType(Scrollable),
    ),
  );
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
