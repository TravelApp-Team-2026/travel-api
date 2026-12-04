import 'dart:typed_data';

import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/countries_api.dart';

void main() {
  test('listVisited reads GET /api/v1/countries/visited', () async {
    final dio = Dio();
    RequestOptions? seen;
    dio.httpClientAdapter = _JsonAdapter('''
      [
        {"code": "PL", "name": "Polska", "tripCount": 3},
        {"code": "de", "name": "Niemcy", "tripCount": 1}
      ]
      ''', onRequest: (options) => seen = options);

    final countries = await CountriesApi(ApiClient(dio)).listVisited();

    expect(seen?.method, 'GET');
    expect(seen?.path, '/api/v1/countries/visited');
    expect(seen?.queryParameters.containsKey('year'), isNot(true));
    expect(countries, hasLength(2));
    expect(countries.first.code, 'PL');
    expect(countries.first.tripCount, 3);
    expect(countries.last.code, 'DE');
  });

  test('listVisited sends the statistics year', () async {
    final dio = Dio();
    RequestOptions? seen;
    dio.httpClientAdapter = _JsonAdapter(
      '[{"code": "ES", "name": "Hiszpania", "tripCount": 1}]',
      onRequest: (options) => seen = options,
    );

    final countries = await CountriesApi(
      ApiClient(dio),
    ).listVisited(year: 2024);

    expect(seen?.queryParameters, {'year': '2024'});
    expect(countries.single.code, 'ES');
  });

  test('listVisited skips one invalid country', () async {
    final dio = Dio();
    dio.httpClientAdapter = _JsonAdapter('''
      [
        {"code": "PL"},
        {"code": "DE", "name": "Niemcy", "tripCount": 1}
      ]
      ''');

    final countries = await CountriesApi(ApiClient(dio)).listVisited();

    expect(countries.single.code, 'DE');
  });

  test('formatVisitedCountriesLine follows the mockup', () {
    expect(formatVisitedCountriesLine(0, null), '0 krajów · wszystkie lata');
    expect(formatVisitedCountriesLine(1, null), '1 kraj · wszystkie lata');
    expect(formatVisitedCountriesLine(2, 2026), '2 kraje · 2026');
    expect(formatVisitedCountriesLine(5, 2024), '5 krajów · 2024');
    expect(formatVisitedCountriesLine(12, null), '12 krajów · wszystkie lata');
    expect(formatVisitedCountriesLine(22, null), '22 kraje · wszystkie lata');
  });
}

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
