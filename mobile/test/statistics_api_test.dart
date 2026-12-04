import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/theme/transport_mode.dart';

void main() {
  test('statistics reads GET /api/v1/statistics', () async {
    final dio = Dio();
    RequestOptions? seen;
    dio.httpClientAdapter = _JsonAdapter('''
      {
        "totalTrips": 4,
        "totalDistanceKm": 11628.00,
        "distanceByTransportMode": {
          "CAR": 1030.00,
          "PLANE": 9043.00,
          "TRAIN": 1510.00,
          "OTHER": 45.00
        },
        "visitedCountriesCount": 8,
        "visitedCountries": [
          {"code": "pl", "name": "Polska", "tripCount": 3},
          {"code": "NOPE"}
        ],
        "visitedPlacesCount": 12,
        "availableYears": [2026, 2025, 2024]
      }
      ''', onRequest: (options) => seen = options);

    final stats = await StatisticsApi(ApiClient(dio)).statistics();

    expect(seen?.method, 'GET');
    expect(seen?.path, '/api/v1/statistics');
    expect(seen?.queryParameters.containsKey('year'), isNot(true));
    expect(stats.totalTrips, 4);
    expect(stats.totalDistanceKm, 11628);
    expect(stats.distanceByTransportMode[TransportMode.car], 1030);
    expect(stats.distanceByTransportMode[TransportMode.plane], 9043);
    expect(stats.distanceByTransportMode[TransportMode.train], 1510);
    expect(stats.distanceByTransportMode[TransportMode.other], 45);
    expect(stats.visitedCountriesCount, 8);
    expect(stats.visitedCountries.single.code, 'PL');
    expect(stats.visitedPlacesCount, 12);
    expect(stats.availableYears, [2026, 2025, 2024]);
  });

  test('statistics sends the selected year', () async {
    final dio = Dio();
    RequestOptions? seen;
    dio.httpClientAdapter = _JsonAdapter(
      _emptyBody,
      onRequest: (options) => seen = options,
    );

    final stats = await StatisticsApi(ApiClient(dio)).statistics(year: 2026);

    expect(seen?.queryParameters, {'year': '2026'});
    expect(stats.totalTrips, 0);
    expect(stats.availableYears, isEmpty);
    expect(stats.distanceByTransportMode[TransportMode.plane], 0);
  });

  test('statistics rejects a payload without the totals', () async {
    final dio = Dio();
    dio.httpClientAdapter = _JsonAdapter('{"totalTrips": 1}');

    expect(
      StatisticsApi(ApiClient(dio)).statistics(),
      throwsA(isA<ApiException>()),
    );
  });

  test('card labels use Polish plural', () {
    expect(statisticsTripsLabel(1), 'podróż');
    expect(statisticsTripsLabel(4), 'podróże');
    expect(statisticsTripsLabel(0), 'podróży');
    expect(statisticsTripsLabel(12), 'podróży');
    expect(statisticsCountriesLabel(1), 'kraj');
    expect(statisticsCountriesLabel(2), 'kraje');
    expect(statisticsCountriesLabel(8), 'krajów');
    expect(statisticsPlacesLabel(1), 'odwiedzone miejsce');
    expect(statisticsPlacesLabel(3), 'odwiedzone miejsca');
    expect(statisticsPlacesLabel(12), 'odwiedzonych miejsc');
    expect(statisticsPeriodSubtitle(null), 'Cała historia podróży');
    expect(statisticsPeriodSubtitle(2026), 'Podróże z 2026');
  });
}

const _emptyBody = '''
{
  "totalTrips": 0,
  "totalDistanceKm": 0,
  "distanceByTransportMode": {"CAR": 0, "PLANE": 0, "TRAIN": 0, "OTHER": 0},
  "visitedCountriesCount": 0,
  "visitedCountries": [],
  "visitedPlacesCount": 0,
  "availableYears": []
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
