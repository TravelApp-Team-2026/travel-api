import 'package:dio/dio.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/community_api.dart';
import 'package:travel_app/services/trips_api.dart';

class FakeCommunityApi extends CommunityApi {
  FakeCommunityApi({
    this.people = const [],
    this.profileData,
    this.tripList = const [],
    this.tripDetails,
  }) : super(ApiClient(Dio()));

  List<PublicTraveler> people;
  PublicProfile? profileData;
  List<TripSummary> tripList;
  TripDetails? tripDetails;
  ApiException? error;
  ApiException? queryError;
  String? lastQuery;
  int? lastUserId;
  int? lastTripId;

  @override
  Future<List<PublicTraveler>> travelers({String? query}) async {
    lastQuery = query;
    final q = (query ?? '').trim().toLowerCase();
    if (queryError != null && q.isNotEmpty) {
      throw queryError!;
    }
    if (error != null) {
      throw error!;
    }
    if (q.isEmpty) {
      return List.of(people);
    }
    return [
      for (final traveler in people)
        if (traveler.displayName.toLowerCase().contains(q)) traveler,
    ];
  }

  @override
  Future<PublicProfile> profile(int userId) async {
    lastUserId = userId;
    if (error != null) {
      throw error!;
    }
    final found = profileData;
    if (found == null) {
      throw const ApiException('Nie znaleziono użytkownika.');
    }
    return found;
  }

  @override
  Future<List<TripSummary>> trips(int userId) async {
    lastUserId = userId;
    if (error != null) {
      throw error!;
    }
    return List.of(tripList);
  }

  @override
  Future<TripDetails> trip(int userId, int tripId) async {
    lastUserId = userId;
    lastTripId = tripId;
    if (error != null) {
      throw error!;
    }
    final found = tripDetails;
    if (found == null || found.id != tripId) {
      throw const ApiException('Nie znaleziono podróży.');
    }
    return found;
  }
}
