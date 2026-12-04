import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/theme/transport_mode.dart';

const _invalid = ApiException('Serwer zwrócił nieprawidłowe statystyki.');

/// Totals from `GET /api/v1/statistics` (T-038).
///
/// The tab shows the four counts. Transport distances and the country list
/// stay on the model so a later chart can use the same response.
class TravelStatistics {
  const TravelStatistics({
    required this.totalTrips,
    required this.totalDistanceKm,
    required this.distanceByTransportMode,
    required this.visitedCountriesCount,
    required this.visitedCountries,
    required this.visitedPlacesCount,
    required this.availableYears,
  });

  static const empty = TravelStatistics(
    totalTrips: 0,
    totalDistanceKm: 0,
    distanceByTransportMode: {
      TransportMode.car: 0.0,
      TransportMode.plane: 0.0,
      TransportMode.train: 0.0,
      TransportMode.other: 0.0,
    },
    visitedCountriesCount: 0,
    visitedCountries: [],
    visitedPlacesCount: 0,
    availableYears: [],
  );

  final int totalTrips;
  final double totalDistanceKm;
  final Map<TransportMode, double> distanceByTransportMode;
  final int visitedCountriesCount;
  final List<VisitedCountry> visitedCountries;
  final int visitedPlacesCount;

  /// Trip start years, newest first, always the whole history.
  final List<int> availableYears;

  factory TravelStatistics.fromJson(Object? data) {
    if (data is! Map) {
      throw _invalid;
    }
    return TravelStatistics(
      totalTrips: _whole(data['totalTrips']),
      totalDistanceKm: _number(data['totalDistanceKm']),
      distanceByTransportMode: _distances(data['distanceByTransportMode']),
      visitedCountriesCount: _whole(data['visitedCountriesCount']),
      visitedCountries: _countries(data['visitedCountries']),
      visitedPlacesCount: _whole(data['visitedPlacesCount']),
      availableYears: _years(data['availableYears']),
    );
  }
}

class StatisticsApi {
  StatisticsApi(this._client);

  final ApiClient _client;

  /// [year] is the trip start year. Null is the whole history.
  Future<TravelStatistics> statistics({int? year}) async {
    final response = await _client.get<dynamic>(
      '/api/v1/statistics',
      queryParameters: year == null ? null : {'year': '$year'},
    );
    return TravelStatistics.fromJson(response.data);
  }
}

final statisticsApiProvider = Provider<StatisticsApi>(
  (ref) => StatisticsApi(ref.watch(apiClientProvider)),
);

String statisticsTripsLabel(int count) {
  return _plural(count, 'podróż', 'podróże', 'podróży');
}

String statisticsCountriesLabel(int count) {
  return _plural(count, 'kraj', 'kraje', 'krajów');
}

String statisticsPlacesLabel(int count) {
  return _plural(
    count,
    'odwiedzone miejsce',
    'odwiedzone miejsca',
    'odwiedzonych miejsc',
  );
}

/// Subtitle under the title. [year] null is the whole history.
String statisticsPeriodSubtitle(int? year) {
  return year == null ? 'Cała historia podróży' : 'Podróże z $year';
}

int _whole(Object? value) {
  if (value is! num || value.toInt() != value) {
    throw _invalid;
  }
  return value.toInt();
}

double _number(Object? value) {
  if (value is! num) {
    throw _invalid;
  }
  return value.toDouble();
}

Map<TransportMode, double> _distances(Object? data) {
  if (data is! Map) {
    throw _invalid;
  }
  final distances = <TransportMode, double>{};
  for (final mode in TransportMode.values) {
    distances[mode] = _number(data[mode.apiName]);
  }
  return distances;
}

List<VisitedCountry> _countries(Object? data) {
  if (data is! List) {
    throw _invalid;
  }
  final countries = <VisitedCountry>[];
  for (final item in data) {
    try {
      countries.add(VisitedCountry.fromJson(item));
    } on ApiException {
      // One broken country must not hide the totals.
    }
  }
  return countries;
}

List<int> _years(Object? data) {
  if (data is! List) {
    throw _invalid;
  }
  return [for (final year in data) _whole(year)];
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
