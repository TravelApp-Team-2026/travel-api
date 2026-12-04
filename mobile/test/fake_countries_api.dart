import 'package:dio/dio.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/countries_api.dart';

class FakeCountriesApi extends CountriesApi {
  FakeCountriesApi() : super(ApiClient(Dio()));

  List<VisitedCountry> countries = const [];
  Map<int?, List<VisitedCountry>> byYear = {};
  int? lastYear;
  int calls = 0;
  ApiException? error;

  @override
  Future<List<VisitedCountry>> listVisited({int? year}) async {
    calls++;
    lastYear = year;
    if (error != null) {
      throw error!;
    }
    final listed = byYear[year];
    if (listed != null) {
      return List.of(listed);
    }
    return List.of(countries);
  }
}
