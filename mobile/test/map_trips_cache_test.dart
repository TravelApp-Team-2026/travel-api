import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:travel_app/main.dart';
import 'package:travel_app/services/auth_session.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/services/map_trips_cache.dart';
import 'package:travel_app/services/place_search_api.dart';
import 'package:travel_app/services/token_storage.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/transport_mode.dart';
import 'package:travel_app/widgets/app_map.dart';
import 'package:travel_app/widgets/country_shapes.dart';

import 'fake_countries_api.dart';
import 'fake_trips_api.dart';
import 'memory_token_storage.dart';
import 'silent_map_tile_provider.dart';

void main() {
  final trip = TripOnMap(
    id: 1,
    title: 'Majorka',
    startDate: DateTime(2026, 8, 12),
    endDate: DateTime(2026, 8, 19),
    waypoints: const [
      Place(
        placeName: 'Legnica',
        latitude: 51.21,
        longitude: 16.16,
        countryName: 'Polska',
        countryCode: 'PL',
      ),
      Place(
        placeName: 'Berlin',
        latitude: 52.52,
        longitude: 13.40,
        countryName: 'Niemcy',
        countryCode: 'DE',
      ),
    ],
    legs: const [TripLeg(mode: TransportMode.car, distanceKm: 340)],
  );

  test('a fresh payload is reused until it expires or is dropped', () async {
    final api = FakeTripsApi()..mapTrips = [trip];
    var now = DateTime(2026, 1, 1, 12);
    final cache = MapTripsCache(api, now: () => now);

    final first = await cache.load();
    final second = await cache.load();

    expect(api.maps, 1);
    expect(identical(first, second), isTrue);

    now = now.add(mapTripsCacheLifetime);
    await cache.load();
    expect(api.maps, 2);

    await cache.load(refresh: true);
    expect(api.maps, 3);

    cache.invalidate();
    await cache.load();
    expect(api.maps, 4);
  });

  test('signing out drops the cached routes', () async {
    final api = FakeTripsApi()..mapTrips = [trip];
    final container = ProviderContainer(
      overrides: [
        tripsApiProvider.overrideWithValue(api),
        tokenStorageProvider.overrideWithValue(MemoryTokenStorage('jwt')),
      ],
    );
    addTearDown(container.dispose);

    container.read(authSessionProvider);
    await Future<void>.delayed(Duration.zero);
    expect(container.read(authSessionProvider), AuthStatus.signedIn);

    final signedIn = container.read(mapTripsCacheProvider);
    await signedIn.load();
    expect(api.maps, 1);

    await container.read(authSessionProvider.notifier).signOut();
    final signedOut = container.read(mapTripsCacheProvider);
    expect(identical(signedIn, signedOut), isFalse);

    container.read(authSessionProvider.notifier).markSignedIn();
    final nextAccount = container.read(mapTripsCacheProvider);
    expect(identical(signedOut, nextAccount), isFalse);
    await nextAccount.load();
    expect(api.maps, 2);
  });

  test('two callers share the request that is already running', () async {
    final api = FakeTripsApi()
      ..mapTrips = [trip]
      ..mapDelay = const Duration(milliseconds: 30);
    final cache = MapTripsCache(api);

    final both = await Future.wait([cache.load(), cache.load()]);

    expect(api.maps, 1);
    expect(identical(both[0], both[1]), isTrue);
  });

  testWidgets('opening the map reuses routes already loaded for the list', (
    tester,
  ) async {
    tester.view.physicalSize = const Size(360, 800);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.resetPhysicalSize);
    addTearDown(tester.view.resetDevicePixelRatio);

    final api = FakeTripsApi();
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          silentMapTilesOverride,
          tokenStorageProvider.overrideWithValue(MemoryTokenStorage('jwt')),
          tripsApiProvider.overrideWithValue(api),
          countriesApiProvider.overrideWithValue(FakeCountriesApi()),
          countryShapesProvider.overrideWith((ref) => Future.value(const {})),
        ],
        child: const TravelApp(),
      ),
    );
    await tester.pumpAndSettle();
    expect(api.maps, 1);

    await tester.tap(find.text('Mapa'));
    await tester.pump();
    await tester.pump(appMapTileThrottle);
    await tester.pump(appMapTileThrottle);

    expect(api.maps, 1);
    expect(find.byKey(const Key('global-map')), findsOneWidget);
  });
}
