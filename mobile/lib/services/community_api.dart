import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/services/trips_api.dart';

const _invalidTraveler = ApiException(
  'Serwer zwrócił nieprawidłowego podróżnika.',
);
const _invalidProfile = ApiException('Serwer zwrócił nieprawidłowy profil.');

/// One row of `GET /api/v1/community/travelers`.
class PublicTraveler {
  const PublicTraveler({
    required this.id,
    required this.displayName,
    required this.tripCount,
  });

  final int id;
  final String displayName;
  final int tripCount;

  factory PublicTraveler.fromJson(Object? data) {
    if (data is! Map) {
      throw _invalidTraveler;
    }
    final id = data['id'];
    final displayName = data['displayName'];
    final tripCount = data['tripCount'];
    if (id is! num || displayName is! String || tripCount is! num) {
      throw _invalidTraveler;
    }
    return PublicTraveler(
      id: id.toInt(),
      displayName: displayName,
      tripCount: tripCount.toInt(),
    );
  }
}

/// `GET /api/v1/community/travelers/{userId}`: name, bio and whole-history stats.
class PublicProfile {
  const PublicProfile({
    required this.displayName,
    required this.bio,
    required this.statistics,
  });

  final String displayName;

  /// Null when the traveler wrote nothing.
  final String? bio;
  final TravelStatistics statistics;

  factory PublicProfile.fromJson(Object? data) {
    if (data is! Map) {
      throw _invalidProfile;
    }
    final displayName = data['displayName'];
    final bio = data['bio'];
    if (displayName is! String || (bio != null && bio is! String)) {
      throw _invalidProfile;
    }
    final text = bio as String?;
    return PublicProfile(
      displayName: displayName,
      bio: text == null || text.trim().isEmpty ? null : text,
      statistics: TravelStatistics.fromJson(data['statistics']),
    );
  }
}

class CommunityApi {
  CommunityApi(this._client);

  final ApiClient _client;

  /// Public travelers, sorted by the server. A blank [query] means all of them.
  Future<List<PublicTraveler>> travelers({String? query}) async {
    final q = query?.trim();
    final response = await _client.get<dynamic>(
      '/api/v1/community/travelers',
      queryParameters: q == null || q.isEmpty ? null : {'q': q},
    );
    final data = response.data;
    if (data is! List) {
      throw const ApiException(
        'Serwer zwrócił nieprawidłową listę podróżników.',
      );
    }
    return [for (final item in data) PublicTraveler.fromJson(item)];
  }

  Future<PublicProfile> profile(int userId) async {
    final response = await _client.get<dynamic>(
      '/api/v1/community/travelers/$userId',
    );
    return PublicProfile.fromJson(response.data);
  }

  Future<List<TripSummary>> trips(int userId) async {
    final response = await _client.get<dynamic>(
      '/api/v1/community/travelers/$userId/trips',
    );
    final data = response.data;
    if (data is! List) {
      throw const ApiException('Serwer zwrócił nieprawidłową listę podróży.');
    }
    return [for (final item in data) TripSummary.fromJson(item)];
  }

  Future<TripDetails> trip(int userId, int tripId) async {
    final response = await _client.get<dynamic>(
      '/api/v1/community/travelers/$userId/trips/$tripId',
    );
    return TripDetails.fromJson(response.data);
  }
}

final communityApiProvider = Provider<CommunityApi>(
  (ref) => CommunityApi(ref.watch(apiClientProvider)),
);

/// "AN" from "Anna Nowak", "AN" from a single word "Anna".
String travelerInitials(String name) {
  final parts = name
      .trim()
      .split(RegExp(r'\s+'))
      .where((part) => part.isNotEmpty)
      .toList();
  if (parts.isEmpty) {
    return '?';
  }
  if (parts.length == 1) {
    final word = parts.first;
    final count = word.length < 2 ? word.length : 2;
    return word.substring(0, count).toUpperCase();
  }
  return '${parts.first[0]}${parts[1][0]}'.toUpperCase();
}
