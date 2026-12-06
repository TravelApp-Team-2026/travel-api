import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/main.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/screens/travelers_screen.dart';
import 'package:travel_app/screens/trips_screen.dart';
import 'package:travel_app/services/community_api.dart';
import 'package:travel_app/services/place_search_api.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/services/token_storage.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/transport_mode.dart';
import 'package:travel_app/widgets/app_map.dart';
import 'package:travel_app/widgets/route_thumbnail.dart';

import 'fake_community_api.dart';
import 'fake_trips_api.dart';
import 'memory_token_storage.dart';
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

void main() {
  testWidgets('the list shows a name and trip count and filters by name', (
    tester,
  ) async {
    final api = _api();
    await _pump(tester, api);

    await tester.tap(find.byKey(openTravelersKey));
    await tester.pumpAndSettle();

    expect(find.text('Podróżnicy'), findsOneWidget);
    expect(find.text('Anna Nowak'), findsOneWidget);
    expect(find.text('12 podróży'), findsOneWidget);
    expect(find.text('Piotr Wiśniewski'), findsOneWidget);
    expect(find.text('8 podróży'), findsOneWidget);
    expect(find.text('PUBLICZNE PROFILE · 2'), findsOneWidget);

    await tester.enterText(find.byKey(travelersSearchKey), 'piotr');
    await tester.pump(travelersSearchDelay);
    await tester.pumpAndSettle();

    expect(api.lastQuery, 'piotr');
    expect(find.text('Piotr Wiśniewski'), findsOneWidget);
    expect(find.text('Anna Nowak'), findsNothing);
    expect(find.text('PUBLICZNE PROFILE · 1'), findsOneWidget);

    await tester.enterText(find.byKey(travelersSearchKey), 'Zbyszek');
    await tester.pump(travelersSearchDelay);
    await tester.pumpAndSettle();

    expect(find.text('Nie znaleziono podróżników'), findsOneWidget);
    expect(
      find.text(
        'Spróbuj wpisać inną nazwę. Widoczne są '
        'tylko osoby z publicznym profilem.',
      ),
      findsOneWidget,
    );

    await tester.tap(find.byKey(travelersSearchClearKey));
    await tester.pumpAndSettle();

    expect(api.lastQuery, '');
    expect(find.text('Anna Nowak'), findsOneWidget);
  });

  testWidgets('a traveler opens a read-only profile and trip map', (
    tester,
  ) async {
    final api = _api();
    await _pump(tester, api);

    await tester.tap(find.byKey(openTravelersKey));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('traveler-1')));
    await tester.pumpAndSettle();

    expect(find.text('Profil'), findsOneWidget);
    expect(find.text('Anna Nowak'), findsOneWidget);
    expect(find.text('Pociągi, góry i dobre kawiarnie.'), findsOneWidget);
    expect(find.text('14'), findsOneWidget);
    expect(find.text('krajów'), findsOneWidget);
    expect(find.text('38 402 km'), findsOneWidget);
    expect(find.text('dystans'), findsOneWidget);
    expect(find.text('Majorka z rodziną'), findsOneWidget);
    expect(find.text('6 przystanków'), findsOneWidget);
    expect(find.byType(RouteThumbnail), findsOneWidget);
    expect(api.lastUserId, 1);

    await tester.tap(find.byKey(const Key('public-trip-9')));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 400));
    await tester.pump(appMapTileThrottle);
    await tester.pump(appMapTileThrottle);

    expect(api.lastTripId, 9);
    expect(find.byKey(const Key('trip-details-map')), findsOneWidget);
    expect(find.byKey(const Key('edit-trip')), findsNothing);
    expect(find.byKey(const Key('delete-trip')), findsNothing);
    expect(find.text('Majorka z rodziną'), findsWidgets);
    expect(find.text('Anna Nowak'), findsWidgets);
    expect(find.text('Odcinki'), findsOneWidget);
    expect(
      GoRouter.of(
        tester.element(find.byKey(const Key('trip-details-map'))),
      ).state.uri.queryParameters['name'],
      'Anna Nowak',
    );
  });

  testWidgets('a failed search keeps the list and shows the error', (
    tester,
  ) async {
    final api = _api();
    await _pump(tester, api);

    await tester.tap(find.byKey(openTravelersKey));
    await tester.pumpAndSettle();
    expect(find.text('Anna Nowak'), findsOneWidget);

    api.queryError = const ApiException('Brak sieci.');
    await tester.enterText(find.byKey(travelersSearchKey), 'piotr');
    await tester.pump(travelersSearchDelay);
    await tester.pumpAndSettle();

    expect(find.text('Anna Nowak'), findsOneWidget);
    expect(find.text('Piotr Wiśniewski'), findsOneWidget);
    expect(find.byKey(travelersSearchErrorKey), findsOneWidget);
    expect(find.text('Brak sieci.'), findsOneWidget);
    expect(find.text('Nie udało się wczytać podróżników'), findsNothing);

    api.queryError = null;
    await tester.tap(find.text('Spróbuj ponownie'));
    await tester.pumpAndSettle();

    expect(find.byKey(travelersSearchErrorKey), findsNothing);
    expect(find.text('Piotr Wiśniewski'), findsOneWidget);
    expect(find.text('Anna Nowak'), findsNothing);
  });
}

FakeCommunityApi _api() {
  return FakeCommunityApi(
    people: const [
      PublicTraveler(id: 1, displayName: 'Anna Nowak', tripCount: 12),
      PublicTraveler(id: 2, displayName: 'Piotr Wiśniewski', tripCount: 8),
    ],
    profileData: const PublicProfile(
      displayName: 'Anna Nowak',
      bio: 'Pociągi, góry i dobre kawiarnie.',
      statistics: TravelStatistics(
        totalTrips: 12,
        totalDistanceKm: 38402,
        distanceByTransportMode: {
          TransportMode.car: 0,
          TransportMode.plane: 38402,
          TransportMode.train: 0,
          TransportMode.other: 0,
        },
        visitedCountriesCount: 14,
        visitedCountries: [],
        visitedPlacesCount: 20,
        availableYears: [2026],
      ),
    ),
    tripList: [
      TripSummary(
        id: 9,
        title: 'Majorka z rodziną',
        startDate: DateTime(2026, 8, 12),
        endDate: DateTime(2026, 8, 19),
        stopCount: 6,
        totalDistanceKm: 4183,
      ),
    ],
    tripDetails: TripDetails(
      id: 9,
      title: 'Majorka z rodziną',
      description: 'Rodzinny tydzień: plaże, góry i dużo słońca.',
      startDate: DateTime(2026, 8, 12),
      endDate: DateTime(2026, 8, 19),
      totalDistanceKm: 4183,
      waypoints: [_legnica, _berlin],
      legs: [TripLeg(mode: TransportMode.car, distanceKm: 340)],
    ),
  );
}

void _useView(WidgetTester tester) {
  tester.view.physicalSize = const Size(360, 800);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
}

Future<void> _pump(WidgetTester tester, FakeCommunityApi api) {
  _useView(tester);
  return tester
      .pumpWidget(
        ProviderScope(
          overrides: [
            silentMapTilesOverride,
            tokenStorageProvider.overrideWithValue(MemoryTokenStorage('jwt')),
            tripsApiProvider.overrideWithValue(FakeTripsApi()),
            communityApiProvider.overrideWithValue(api),
          ],
          child: const TravelApp(),
        ),
      )
      .then((_) => tester.pumpAndSettle());
}
