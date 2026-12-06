import 'dart:async';

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/map_trips_cache.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/widgets/empty_state_view.dart';
import 'package:travel_app/widgets/error_view.dart';
import 'package:travel_app/widgets/loading_view.dart';
import 'package:travel_app/widgets/map_geometry.dart';
import 'package:travel_app/widgets/trip_card.dart';

/// Trips list from the mockup: cards, pull-to-refresh and empty state.
class TripsScreen extends ConsumerStatefulWidget {
  const TripsScreen({super.key});

  @override
  ConsumerState<TripsScreen> createState() => _TripsScreenState();
}

enum _Status { loading, ready, error }

class _TripsScreenState extends ConsumerState<TripsScreen> {
  final _messengerKey = GlobalKey<ScaffoldMessengerState>();
  var _status = _Status.loading;
  var _request = 0;
  var _trips = const <TripSummary>[];
  var _routes = const <int, List<MapLeg>>{};
  String? _loadError;

  @override
  void initState() {
    super.initState();
    unawaited(_load());
  }

  Future<void> _load({bool fromRefresh = false}) async {
    final request = ++_request;
    if (!fromRefresh) {
      setState(() {
        _status = _Status.loading;
        _loadError = null;
      });
    }
    try {
      final api = ref.read(tripsApiProvider);
      final tripsFuture = api.listTrips();
      final routesFuture = _routesFor(refresh: fromRefresh);
      final trips = await tripsFuture;
      final routes = await routesFuture;
      if (!mounted || request != _request) {
        return;
      }
      setState(() {
        _trips = trips;
        _routes = routes;
        _status = _Status.ready;
        _loadError = null;
      });
    } on ApiException catch (error) {
      if (!mounted || request != _request) {
        return;
      }
      if (fromRefresh && _status == _Status.ready) {
        _showMessage(error.message);
        return;
      }
      setState(() {
        _status = _Status.error;
        _loadError = error.message;
      });
    }
  }

  /// Same payload the map tab reads. A failure leaves the cards without a
  /// sketch instead of hiding the list.
  Future<Map<int, List<MapLeg>>> _routesFor({required bool refresh}) async {
    try {
      final trips = await ref
          .read(mapTripsCacheProvider)
          .load(refresh: refresh);
      return {
        for (final trip in trips)
          trip.id: mapLegsFrom(waypoints: trip.waypoints, legs: trip.legs),
      };
    } on ApiException {
      return const {};
    }
  }

  void _showMessage(String message) {
    final messenger = _messengerKey.currentState;
    if (messenger == null) {
      return;
    }
    messenger
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _openEditor() async {
    await context.push('/trips/new');
    if (mounted) {
      await _load(fromRefresh: true);
    }
  }

  Future<void> _openDetails(TripSummary trip) async {
    await context.push('/trips/${trip.id}', extra: trip);
    if (mounted) {
      await _load(fromRefresh: true);
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final showFab = _status == _Status.ready && _trips.isNotEmpty;

    return ScaffoldMessenger(
      key: _messengerKey,
      child: Scaffold(
        floatingActionButton: showFab
            ? FloatingActionButton(
                key: const Key('add-trip'),
                onPressed: _openEditor,
                backgroundColor: colors.primary,
                foregroundColor: colors.onPrimary,
                elevation: 0,
                shape: const CircleBorder(),
                child: const Icon(Icons.add),
              )
            : null,
        body: SafeArea(
          bottom: false,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(24, 16, 24, 0),
                child: _Header(
                  status: _status,
                  trips: _trips,
                  onTravelers: () => context.push('/travelers'),
                ),
              ),
              const SizedBox(height: 12),
              Expanded(child: _body()),
            ],
          ),
        ),
      ),
    );
  }

  Widget _body() {
    switch (_status) {
      case _Status.loading:
        return const LoadingView();
      case _Status.error:
        return _Refreshable(
          onRefresh: () => _load(fromRefresh: true),
          child: ErrorView(
            title: 'Brak połączenia z serwerem',
            message:
                _loadError ??
                'Sprawdź połączenie z internetem i spróbuj ponownie za chwilę.',
            onRetry: () => unawaited(_load()),
          ),
        );
      case _Status.ready:
        if (_trips.isEmpty) {
          return _Refreshable(
            onRefresh: () => _load(fromRefresh: true),
            child: EmptyStateView(
              icon: Icons.luggage_outlined,
              title: 'Nie masz jeszcze podróży',
              message:
                  'Dodaj pierwszą podróż, aby zobaczyć ją na mapie '
                  'i zacząć budować swoje statystyki.',
              actionLabel: 'Dodaj pierwszą podróż',
              onAction: _openEditor,
            ),
          );
        }
        return _PullToRefresh(
          onRefresh: () => _load(fromRefresh: true),
          child: ListView.separated(
            physics: _refreshPhysics,
            padding: const EdgeInsets.fromLTRB(16, 12, 16, 88),
            itemCount: _trips.length,
            separatorBuilder: (context, index) => const SizedBox(height: 12),
            itemBuilder: (context, index) {
              final trip = _trips[index];
              return TripCard(
                key: Key('trip-card-${trip.id}'),
                trip: trip,
                route: _routes[trip.id],
                onTap: () => unawaited(_openDetails(trip)),
              );
            },
          ),
        );
    }
  }
}

const _refreshPhysics = AlwaysScrollableScrollPhysics(
  parent: BouncingScrollPhysics(),
);

class _PullToRefresh extends StatelessWidget {
  const _PullToRefresh({required this.onRefresh, required this.child});

  final Future<void> Function() onRefresh;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    return ScrollConfiguration(
      behavior: ScrollConfiguration.of(context).copyWith(
        dragDevices: {
          PointerDeviceKind.touch,
          PointerDeviceKind.mouse,
          PointerDeviceKind.trackpad,
          PointerDeviceKind.stylus,
        },
      ),
      child: RefreshIndicator(
        color: colors.primary,
        backgroundColor: colors.surface,
        onRefresh: onRefresh,
        child: child,
      ),
    );
  }
}

class _Refreshable extends StatelessWidget {
  const _Refreshable({required this.onRefresh, required this.child});

  final Future<void> Function() onRefresh;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, constraints) {
        return _PullToRefresh(
          onRefresh: onRefresh,
          child: SingleChildScrollView(
            physics: _refreshPhysics,
            child: ConstrainedBox(
              constraints: BoxConstraints(minHeight: constraints.maxHeight),
              child: child,
            ),
          ),
        );
      },
    );
  }
}

const openTravelersKey = Key('open-travelers');

class _Header extends StatelessWidget {
  const _Header({
    required this.status,
    required this.trips,
    required this.onTravelers,
  });

  final _Status status;
  final List<TripSummary> trips;
  final VoidCallback onTravelers;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final subtitle = switch (status) {
      _Status.loading => '',
      _Status.error => 'Nie udało się pobrać danych',
      _Status.ready => formatTripsSubtitle(
        trips.length,
        trips.fold<double>(0, (sum, trip) => sum + trip.totalDistanceKm),
      ),
    };

    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Moje podróże', style: theme.textTheme.headlineMedium),
              if (subtitle.isNotEmpty) ...[
                const SizedBox(height: 4),
                Text(
                  subtitle,
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colors.onSurfaceVariant,
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(width: 12),
        Material(
          color: colors.surface,
          shape: CircleBorder(
            side: BorderSide(color: colors.outline, width: 1.5),
          ),
          child: InkWell(
            key: openTravelersKey,
            customBorder: const CircleBorder(),
            onTap: onTravelers,
            child: const SizedBox(
              width: 40,
              height: 40,
              child: Icon(Icons.people_outline, size: 22),
            ),
          ),
        ),
      ],
    );
  }
}
