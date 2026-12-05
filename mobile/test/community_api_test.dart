import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/community_api.dart';

void main() {
  test('travelers reads the public list and an optional name', () async {
    final dio = Dio();
    RequestOptions? seen;
    dio.httpClientAdapter = _JsonAdapter('''
      [
        {"id": 1, "displayName": "Anna Nowak", "tripCount": 12},
        {"id": 4, "displayName": "Bartek", "tripCount": 0}
      ]
      ''', onRequest: (options) => seen = options);

    final api = CommunityApi(ApiClient(dio));
    final all = await api.travelers();

    expect(seen?.method, 'GET');
    expect(seen?.path, '/api/v1/community/travelers');
    expect(seen?.queryParameters.containsKey('q'), isNot(true));
    expect(all.map((t) => t.displayName), ['Anna Nowak', 'Bartek']);
    expect(all.first.tripCount, 12);
    expect(all.last.tripCount, 0);

    await api.travelers(query: '  anna ');
    expect(seen?.queryParameters, {'q': 'anna'});

    await api.travelers(query: '   ');
    expect(seen?.queryParameters.containsKey('q'), isNot(true));
  });

  test('profile reads the name, bio and statistics', () async {
    final dio = Dio();
    RequestOptions? seen;
    dio.httpClientAdapter = _JsonAdapter('''
      {
        "displayName": "Anna Nowak",
        "bio": null,
        "statistics": $_statistics
      }
      ''', onRequest: (options) => seen = options);

    final profile = await CommunityApi(ApiClient(dio)).profile(4);

    expect(seen?.path, '/api/v1/community/travelers/4');
    expect(profile.displayName, 'Anna Nowak');
    expect(profile.bio, isNull);
    expect(profile.statistics.totalTrips, 12);
    expect(profile.statistics.visitedCountriesCount, 14);
    expect(profile.statistics.totalDistanceKm, 38402);
  });

  test('trips and one trip use the community paths', () async {
    final dio = Dio();
    final paths = <String>[];
    dio.httpClientAdapter = _JsonAdapter(
      '[{"id": 9, "title": "Majorka", "startDate": "2026-08-12", "endDate": "2026-08-19", "stopCount": 2, "totalDistanceKm": 340}]',
      onRequest: (options) => paths.add(options.path),
    );

    final trips = await CommunityApi(ApiClient(dio)).trips(4);
    expect(paths.single, '/api/v1/community/travelers/4/trips');
    expect(trips.single.title, 'Majorka');
    expect(trips.single.stopCount, 2);

    dio.httpClientAdapter = _JsonAdapter(
      _trip,
      onRequest: (options) => paths.add(options.path),
    );
    final trip = await CommunityApi(ApiClient(dio)).trip(4, 9);
    expect(paths.last, '/api/v1/community/travelers/4/trips/9');
    expect(trip.title, 'Majorka');
    expect(trip.waypoints, hasLength(2));
  });

  test('a broken traveler is rejected', () async {
    final dio = Dio();
    dio.httpClientAdapter = _JsonAdapter('[{"displayName": "Anna"}]');

    expect(
      CommunityApi(ApiClient(dio)).travelers(),
      throwsA(isA<ApiException>()),
    );
  });

  test('initials use the first letters of the name', () {
    expect(travelerInitials('Anna Nowak'), 'AN');
    expect(travelerInitials('anna'), 'AN');
    expect(travelerInitials('  '), '?');
  });
}

const _statistics = '''
{
  "totalTrips": 12,
  "totalDistanceKm": 38402,
  "distanceByTransportMode": {"CAR": 0, "PLANE": 38402, "TRAIN": 0, "OTHER": 0},
  "visitedCountriesCount": 14,
  "visitedCountries": [],
  "visitedPlacesCount": 20,
  "availableYears": [2026]
}
''';

const _trip = '''
{
  "id": 9,
  "title": "Majorka",
  "description": null,
  "startDate": "2026-08-12",
  "endDate": "2026-08-19",
  "totalDistanceKm": 340,
  "waypoints": [
    {"placeName": "Legnica", "latitude": 51.21, "longitude": 16.16, "countryCode": "PL", "countryName": "Polska"},
    {"placeName": "Berlin", "latitude": 52.52, "longitude": 13.40, "countryCode": "DE", "countryName": "Niemcy"}
  ],
  "segments": [
    {"transportMode": "CAR", "distanceKm": 340, "geometry": []}
  ]
}
''';

class _JsonAdapter implements HttpClientAdapter {
  _JsonAdapter(this.body, {this.onRequest});

  final String body;
  final void Function(RequestOptions options)? onRequest;

  @override
  Future<ResponseBody> fetch(
    RequestOptions options,
    Stream<Uint8List>? requestStream,
    Future<void>? cancelFuture,
  ) async {
    onRequest?.call(options);
    return ResponseBody.fromString(
      body,
      200,
      headers: {
        Headers.contentTypeHeader: ['application/json'],
      },
    );
  }

  @override
  void close({bool force = false}) {}
}
