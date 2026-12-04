import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/widgets/app_map.dart';
import 'package:travel_app/widgets/country_shapes.dart';
import 'package:travel_app/widgets/error_view.dart';
import 'package:travel_app/widgets/map_geometry.dart';
import 'package:travel_app/widgets/map_legend.dart';
import 'package:travel_app/widgets/map_route_layer.dart';
import 'package:travel_app/widgets/visited_countries_bar.dart';

const mapTripCardKey = Key('map-trip-card');

/// `year` query used when statistics opens the map (`/map?year=2026`).
/// Null means the whole history. Values outside 1900–2100 are ignored.
int? mapYearQuery(Uri uri) {
  final year = int.tryParse(uri.queryParameters['year'] ?? '');
  if (year == null || year < 1900 || year > 2100) {
    return null;
  }
  return year;
}

/// Bumped when statistics opens the map, so a hidden countries layer is shown.
class ShowVisitedCountriesRequest extends Notifier<int> {
  @override
  int build() => 0;

  void ask() => state++;
}

final showVisitedCountriesRequestProvider =
    NotifierProvider<ShowVisitedCountriesRequest, int>(
      ShowVisitedCountriesRequest.new,
    );

/// Map tab: every trip from T-034, drawn with T-032 styles, visited countries shaded.
class MapScreen extends ConsumerStatefulWidget {
  const MapScreen({super.key, this.year});

  /// Trip start year from statistics. Null shades every visited country.
  final int? year;

  @override
  ConsumerState<MapScreen> createState() => _MapScreenState();
}

class _MapScreenState extends ConsumerState<MapScreen> {
  final _controller = MapController();
  var _trips = const <TripOnMap>[];
  var _legs = const <MapLeg>[];
  var _stops = const <({String key, LatLng point})>[];
  var _fittedStops = <String>{};
  var _mapReady = false;
  var _visible = false;
  var _request = 0;
  var _countries = const <VisitedCountry>[];
  var _shapes = const <String, List<CountryShape>>{};
  var _showCountries = true;
  var _countryRequest = 0;
  String? _countriesError;
  int? _selectedTripId;
  Offset? _pointerDown;
  String? _error;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    final visible = TickerMode.valuesOf(context).enabled;
    if (visible == _visible) {
      return;
    }
    _visible = visible;
    if (visible) {
      unawaited(_load());
      unawaited(_loadCountries());
    }
  }

  @override
  void didUpdateWidget(covariant MapScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.year == widget.year) {
      return;
    }
    _countries = const [];
    _countriesError = null;
    if (_visible) {
      unawaited(_loadCountries());
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final request = ++_request;
    if (_error != null) {
      setState(() => _error = null);
    }
    try {
      final trips = await ref.read(tripsApiProvider).listMapTrips();
      if (!mounted || request != _request) {
        return;
      }
      final placed = _placeTrips(trips);
      final selected = trips.any((trip) => trip.id == _selectedTripId)
          ? _selectedTripId
          : null;
      setState(() {
        _trips = trips;
        _legs = placed.legs;
        _stops = placed.stops;
        _selectedTripId = selected;
      });
      _fitIfNeeded();
    } on ApiException catch (error) {
      if (!mounted || request != _request) {
        return;
      }
      if (_legs.isNotEmpty) {
        return;
      }
      setState(() => _error = error.message);
    }
  }

  Future<void> _loadCountries() async {
    final request = ++_countryRequest;
    final year = widget.year;
    try {
      final countries = await ref
          .read(countriesApiProvider)
          .listVisited(year: year);
      if (!mounted || request != _countryRequest || year != widget.year) {
        return;
      }
      setState(() {
        _countries = countries;
        _countriesError = null;
      });
      final shapes = await ref.read(countryShapesProvider);
      if (!mounted || request != _countryRequest || year != widget.year) {
        return;
      }
      setState(() => _shapes = shapes);
    } on ApiException catch (error) {
      if (!mounted || request != _countryRequest || year != widget.year) {
        return;
      }
      setState(() {
        _countries = const [];
        _countriesError = error.message;
      });
    } catch (_) {
      if (!mounted || request != _countryRequest || year != widget.year) {
        return;
      }
      setState(() {
        _countriesError = 'Nie udało się wczytać granic krajów.';
      });
    }
  }

  ({List<MapLeg> legs, List<({String key, LatLng point})> stops}) _placeTrips(
    List<TripOnMap> trips,
  ) {
    final raw = <({String key, double latitude, double longitude})>[];
    for (final trip in trips.reversed) {
      for (final place in trip.waypoints) {
        final point = LatLng(place.latitude, place.longitude);
        raw.add((
          key: stopKey(point),
          latitude: place.latitude,
          longitude: place.longitude,
        ));
      }
    }
    final shown = displayLongitudes([for (final stop in raw) stop.longitude]);
    final legs = <MapLeg>[];
    final stops = <({String key, LatLng point})>[];
    var cursor = 0;
    for (final trip in trips.reversed) {
      final drawn = mapLegsFrom(
        waypoints: trip.waypoints,
        legs: trip.legs,
        hitValue: trip.id,
      );
      for (var i = 0; i < drawn.length; i++) {
        final from = raw[cursor + i];
        legs.add(
          MapLeg(
            mode: drawn[i].mode,
            points: shiftPath(
              drawn[i].points,
              from.longitude,
              shown[cursor + i],
            ),
            hitValue: trip.id,
          ),
        );
      }
      for (var i = 0; i < trip.waypoints.length; i++) {
        stops.add((
          key: raw[cursor + i].key,
          point: LatLng(raw[cursor + i].latitude, shown[cursor + i]),
        ));
      }
      cursor += trip.waypoints.length;
    }
    return (legs: legs, stops: stops);
  }

  void _fitIfNeeded() {
    if (!_mapReady || _stops.isEmpty) {
      return;
    }
    final fit = shouldRefitCamera(
      alreadyFitted: _fittedStops,
      stops: _stops,
      isInView: _isInView,
    );
    _fittedStops = {for (final stop in _stops) stop.key};
    if (!fit) {
      return;
    }
    _controller.fitCamera(
      fitMapToBounds(
        [for (final stop in _stops) stop.point],
        minZoom: mapZoomThatFillsHeight(
          _controller.camera.nonRotatedSize.height,
        ),
      ),
    );
  }

  void _clampZoomToFill(double height) {
    if (!_mapReady || height <= 0) {
      return;
    }
    final minZoom = mapZoomThatFillsHeight(height);
    final camera = _controller.camera;
    if (camera.zoom + 0.01 >= minZoom) {
      return;
    }
    _controller.move(camera.center, minZoom);
  }

  bool _isInView(LatLng point) {
    final bounds = _controller.camera.visibleBounds;
    final longitude = point.longitude;
    return bounds.contains(point) ||
        bounds.contains(LatLng(point.latitude, longitude + 360)) ||
        bounds.contains(LatLng(point.latitude, longitude - 360));
  }

  TripOnMap? get _selected {
    final id = _selectedTripId;
    if (id == null) {
      return null;
    }
    for (final trip in _trips) {
      if (trip.id == id) {
        return trip;
      }
    }
    return null;
  }

  void _onPointerDown(PointerDownEvent event, LatLng _) {
    _pointerDown = event.position;
  }

  void _onPointerUp(PointerUpEvent event, LatLng _) {
    final start = _pointerDown;
    _pointerDown = null;
    if (start == null || (event.position - start).distance > 8) {
      return;
    }
    final box = context.findRenderObject();
    if (!_mapReady || box is! RenderBox) {
      return;
    }
    final id = nearestLegHit(
      tap: box.globalToLocal(event.position),
      legs: _legs,
      toScreen: _controller.camera.latLngToScreenOffset,
    );
    if (id == _selectedTripId) {
      return;
    }
    setState(() => _selectedTripId = id);
  }

  Future<void> _openSelected() async {
    final trip = _selected;
    if (trip == null) {
      return;
    }
    await context.push('/trips/${trip.id}');
    if (mounted) {
      await _load();
      await _loadCountries();
    }
  }

  @override
  Widget build(BuildContext context) {
    ref.listen(showVisitedCountriesRequestProvider, (previous, next) {
      if (previous == next || _showCountries) {
        return;
      }
      setState(() => _showCountries = true);
    });
    final selected = _selected;
    return LayoutBuilder(
      builder: (context, constraints) {
        final height = constraints.maxHeight;
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (mounted) {
            _clampZoomToFill(height);
          }
        });
        return _stack(selected);
      },
    );
  }

  Widget _stack(TripOnMap? selected) {
    return Stack(
      children: [
        AppMap(
          key: const Key('global-map'),
          mapController: _controller,
          minZoom: 0,
          cameraConstraint: const CameraConstraint.containLatitude(),
          onMapReady: () {
            _mapReady = true;
            _fitIfNeeded();
          },
          onPointerDown: _onPointerDown,
          onPointerUp: _onPointerUp,
          children: [
            if (_showCountries)
              IgnorePointer(
                child: PolygonLayer(
                  key: visitedCountriesLayerKey,
                  simplificationTolerance: 0,
                  drawInSingleWorld: true,
                  polygons: visitedCountryPolygons(_shapes, [
                    for (final country in _countries) country.code,
                  ]),
                ),
              ),
            ...mapRouteChildren(_legs, selectedIndex: _selectedTripId),
            IgnorePointer(
              child: CircleLayer(
                circles: [
                  for (final stop in _stops)
                    CircleMarker(
                      point: stop.point,
                      radius: 4,
                      color: AppColors.marker,
                      borderStrokeWidth: 1.5,
                      borderColor: AppColors.background,
                    ),
                ],
              ),
            ),
          ],
        ),
        Positioned(
          left: 16,
          right: 16,
          top: 0,
          child: SafeArea(
            bottom: false,
            child: VisitedCountriesBar(
              count: _countries.length,
              year: widget.year,
              visible: _showCountries,
              error: _countriesError,
              onChanged: (shown) => setState(() => _showCountries = shown),
            ),
          ),
        ),
        if (selected == null)
          const Positioned(left: 16, bottom: 16, child: MapLegend())
        else
          Positioned(
            left: 16,
            right: 16,
            bottom: 16,
            child: _TripMapCard(
              trip: selected,
              onTap: () => unawaited(_openSelected()),
            ),
          ),
        if (_error != null)
          ColoredBox(
            color: AppColors.background.withValues(alpha: 0.94),
            child: ErrorView(
              title: 'Nie udało się wczytać tras',
              message: _error!,
              onRetry: () => unawaited(_load()),
            ),
          ),
      ],
    );
  }
}

/// Selected route from `docs/mockups/map_global_route_selected.svg`.
class _TripMapCard extends StatelessWidget {
  const _TripMapCard({required this.trip, required this.onTap});

  final TripOnMap trip;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Material(
      color: AppColors.surface,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(18),
        side: const BorderSide(color: AppColors.border, width: 1.5),
      ),
      child: InkWell(
        key: mapTripCardKey,
        onTap: onTap,
        borderRadius: BorderRadius.circular(18),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 14, 8, 14),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                trip.title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: theme.textTheme.titleSmall?.copyWith(
                  color: AppColors.text,
                ),
              ),
              const SizedBox(height: 6),
              Row(
                children: [
                  const Icon(
                    Icons.calendar_today_outlined,
                    size: 16,
                    color: AppColors.textSecondary,
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      formatTripDateRange(trip.startDate, trip.endDate),
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: theme.textTheme.bodySmall?.copyWith(
                        color: AppColors.textSecondary,
                      ),
                    ),
                  ),
                  for (final mode in trip.modes)
                    Padding(
                      padding: const EdgeInsets.only(left: 4),
                      child: Icon(mode.icon, size: 18, color: mode.onColor),
                    ),
                  const Icon(
                    Icons.chevron_right,
                    color: AppColors.textSecondary,
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  const Icon(
                    Icons.place_outlined,
                    size: 16,
                    color: AppColors.primaryPressed,
                  ),
                  const SizedBox(width: 6),
                  Text(
                    formatStopCount(trip.stopCount),
                    style: theme.textTheme.labelLarge?.copyWith(
                      color: AppColors.text,
                    ),
                  ),
                  const SizedBox(width: 16),
                  const Icon(
                    Icons.route_outlined,
                    size: 16,
                    color: AppColors.primaryPressed,
                  ),
                  const SizedBox(width: 6),
                  Text(
                    formatDistanceKm(trip.totalDistanceKm),
                    style: theme.textTheme.labelLarge?.copyWith(
                      color: AppColors.text,
                    ),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
