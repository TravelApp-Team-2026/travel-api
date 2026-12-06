import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:travel_app/services/auth_session.dart';
import 'package:travel_app/services/trips_api.dart';

/// How long the trips list and the map tab share one `GET /api/v1/trips/map`.
const mapTripsCacheLifetime = Duration(seconds: 30);

/// One copy of every own route. The trips list fills it; the first opening of
/// the map reads it instead of downloading the same payload again.
class MapTripsCache {
  MapTripsCache(this._api, {DateTime Function()? now, Duration? lifetime})
    : _now = now ?? DateTime.now,
      lifetime = lifetime ?? mapTripsCacheLifetime;

  final TripsApi _api;
  final DateTime Function() _now;
  final Duration lifetime;

  List<TripOnMap>? _trips;
  DateTime? _at;
  Future<List<TripOnMap>>? _pending;
  var _epoch = 0;

  Future<List<TripOnMap>> load({bool refresh = false}) {
    if (!refresh) {
      final trips = _trips;
      final at = _at;
      if (trips != null && at != null && _now().difference(at) < lifetime) {
        return Future<List<TripOnMap>>.value(trips);
      }
      final pending = _pending;
      if (pending != null) {
        return pending;
      }
    } else {
      _epoch++;
    }
    final epoch = _epoch;
    final future = _api.listMapTrips();
    late final Future<List<TripOnMap>> result;
    result = future.then(
      (trips) {
        if (epoch == _epoch) {
          _trips = List<TripOnMap>.unmodifiable(trips);
          _at = _now();
        }
        if (identical(_pending, result)) {
          _pending = null;
        }
        return epoch == _epoch ? _trips! : trips;
      },
      onError: (Object error, StackTrace stack) {
        if (identical(_pending, result)) {
          _pending = null;
        }
        Error.throwWithStackTrace(error, stack);
      },
    );
    _pending = result;
    return result;
  }

  void invalidate() {
    _epoch++;
    _trips = null;
    _at = null;
    _pending = null;
  }
}

final mapTripsCacheProvider = Provider<MapTripsCache>((ref) {
  ref.watch(authSessionProvider);
  return MapTripsCache(ref.watch(tripsApiProvider));
});
