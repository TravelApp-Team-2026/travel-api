import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';

/// One country from `GET /api/v1/countries/visited` (T-036).
class VisitedCountry {
  const VisitedCountry({
    required this.code,
    required this.name,
    required this.tripCount,
  });

  /// ISO 3166-1 alpha-2.
  final String code;
  final String name;
  final int tripCount;

  factory VisitedCountry.fromJson(Object? data) {
    if (data is! Map) {
      throw const ApiException('Serwer zwrócił nieprawidłowy kraj.');
    }
    final code = data['code'];
    final name = data['name'];
    final tripCount = data['tripCount'];
    if (code is! String ||
        code.length != 2 ||
        name is! String ||
        tripCount is! num) {
      throw const ApiException('Serwer zwrócił nieprawidłowy kraj.');
    }
    return VisitedCountry(
      code: code.toUpperCase(),
      name: name,
      tripCount: tripCount.toInt(),
    );
  }
}

class CountriesApi {
  CountriesApi(this._client);

  final ApiClient _client;

  /// [year] is the trip start year. Null is the whole history.
  Future<List<VisitedCountry>> listVisited({int? year}) async {
    final response = await _client.get<dynamic>(
      '/api/v1/countries/visited',
      queryParameters: year == null ? null : {'year': '$year'},
    );
    final data = response.data;
    if (data is! List) {
      throw const ApiException('Serwer zwrócił nieprawidłową listę krajów.');
    }
    final countries = <VisitedCountry>[];
    for (final item in data) {
      try {
        countries.add(VisitedCountry.fromJson(item));
      } on ApiException {
        // One broken country must not hide the rest of the layer.
      }
    }
    if (data.isNotEmpty && countries.isEmpty) {
      throw const ApiException('Serwer zwrócił nieprawidłową listę krajów.');
    }
    return countries;
  }
}

final countriesApiProvider = Provider<CountriesApi>(
  (ref) => CountriesApi(ref.watch(apiClientProvider)),
);

/// `8 krajów · wszystkie lata` or `8 krajów · 2026`, from the map mockup.
String formatVisitedCountriesLine(int count, int? year) {
  final noun = _plural(count, 'kraj', 'kraje', 'krajów');
  final scope = year == null ? 'wszystkie lata' : '$year';
  return '$count $noun · $scope';
}

String _plural(int count, String one, String few, String many) {
  final mod10 = count % 10;
  final mod100 = count % 100;
  if (count == 1) {
    return one;
  }
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) {
    return few;
  }
  return many;
}
