import 'dart:async';

import 'package:dio/dio.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/statistics_api.dart';

class FakeStatisticsApi extends StatisticsApi {
  FakeStatisticsApi([this.result = TravelStatistics.empty])
    : super(ApiClient(Dio()));

  TravelStatistics result;
  final Map<int?, TravelStatistics> byYear = {};
  int? lastYear;
  int calls = 0;
  ApiException? error;

  /// When set, [statistics] waits for this future before returning.
  Future<void>? gate;

  @override
  Future<TravelStatistics> statistics({int? year}) async {
    calls++;
    lastYear = year;
    final pending = gate;
    if (pending != null) {
      await pending;
    }
    final failure = error;
    if (failure != null) {
      throw failure;
    }
    return byYear[year] ?? result;
  }
}
