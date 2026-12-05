import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/community_api.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/app_palette.dart';
import 'package:travel_app/widgets/error_view.dart';
import 'package:travel_app/widgets/loading_view.dart';
import 'package:travel_app/widgets/traveler_avatar.dart';

/// Another traveler's name, bio, statistics and read-only trips.
class PublicProfileScreen extends ConsumerStatefulWidget {
  const PublicProfileScreen({super.key, required this.userId});

  final int? userId;

  @override
  ConsumerState<PublicProfileScreen> createState() =>
      _PublicProfileScreenState();
}

enum _Status { loading, ready, error }

class _PublicProfileScreenState extends ConsumerState<PublicProfileScreen> {
  var _status = _Status.loading;
  var _request = 0;
  PublicProfile? _profile;
  var _trips = const <TripSummary>[];
  String? _error;

  @override
  void initState() {
    super.initState();
    unawaited(_load());
  }

  Future<void> _load() async {
    final id = widget.userId;
    final request = ++_request;
    if (id == null) {
      setState(() {
        _status = _Status.error;
        _error = 'Nie znaleziono użytkownika.';
      });
      return;
    }
    setState(() {
      _status = _Status.loading;
      _error = null;
    });
    try {
      final api = ref.read(communityApiProvider);
      final results = await Future.wait([api.profile(id), api.trips(id)]);
      if (!mounted || request != _request) {
        return;
      }
      setState(() {
        _profile = results[0] as PublicProfile;
        _trips = results[1] as List<TripSummary>;
        _status = _Status.ready;
      });
    } on ApiException catch (error) {
      if (!mounted || request != _request) {
        return;
      }
      setState(() {
        _status = _Status.error;
        _error = error.message;
      });
    }
  }

  void _openTrip(TripSummary trip) {
    final id = widget.userId;
    final name = _profile?.displayName;
    if (id == null) {
      return;
    }
    context.push('/travelers/$id/trips/${trip.id}', extra: name);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SafeArea(
        bottom: false,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const _TitleBar(),
            Expanded(child: _body()),
          ],
        ),
      ),
    );
  }

  Widget _body() {
    switch (_status) {
      case _Status.loading:
        return const LoadingView();
      case _Status.error:
        return ErrorView(
          title: 'Nie udało się wczytać profilu',
          message:
              _error ??
              'Sprawdź połączenie z internetem i spróbuj ponownie za chwilę.',
          onRetry: () => unawaited(_load()),
        );
      case _Status.ready:
        return ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 24),
          children: [
            _Identity(profile: _profile!),
            const SizedBox(height: 16),
            _Stats(stats: _profile!.statistics),
            const SizedBox(height: 20),
            _TripsHeader(count: _trips.length),
            const SizedBox(height: 8),
            if (_trips.isEmpty)
              Text(
                'Brak podróży',
                style: Theme.of(context).textTheme.bodySmall?.copyWith(
                  color: Theme.of(context).colorScheme.onSurfaceVariant,
                ),
              ),
            for (var i = 0; i < _trips.length; i++) ...[
              if (i > 0) const SizedBox(height: 12),
              _TripCard(trip: _trips[i], onTap: () => _openTrip(_trips[i])),
            ],
          ],
        );
    }
  }
}

class _TitleBar extends StatelessWidget {
  const _TitleBar();

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 48,
      child: Row(
        children: [
          IconButton(
            onPressed: () {
              if (context.canPop()) {
                context.pop();
              } else {
                context.go('/trips');
              }
            },
            icon: const Icon(Icons.arrow_back),
          ),
          Text('Profil', style: Theme.of(context).textTheme.titleMedium),
        ],
      ),
    );
  }
}

class _Identity extends StatelessWidget {
  const _Identity({required this.profile});

  final PublicProfile profile;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final bio = profile.bio;

    return Row(
      crossAxisAlignment: CrossAxisAlignment.center,
      children: [
        TravelerAvatar(name: profile.displayName, size: 64, filled: true),
        const SizedBox(width: 16),
        Expanded(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                profile.displayName,
                style: theme.textTheme.titleLarge?.copyWith(
                  fontWeight: FontWeight.w700,
                ),
              ),
              if (bio != null) ...[
                const SizedBox(height: 4),
                Text(
                  bio,
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: theme.colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ],
          ),
        ),
      ],
    );
  }
}

class _Stats extends StatelessWidget {
  const _Stats({required this.stats});

  final TravelStatistics stats;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Expanded(
          child: _Stat(
            value: '${stats.totalTrips}',
            label: statisticsTripsLabel(stats.totalTrips),
          ),
        ),
        const SizedBox(width: 8),
        Expanded(
          child: _Stat(
            value: '${stats.visitedCountriesCount}',
            label: statisticsCountriesLabel(stats.visitedCountriesCount),
          ),
        ),
        const SizedBox(width: 8),
        Expanded(
          child: _Stat(
            value: formatDistanceKm(stats.totalDistanceKm),
            label: 'dystans',
          ),
        ),
      ],
    );
  }
}

class _Stat extends StatelessWidget {
  const _Stat({required this.value, required this.label});

  final String value;
  final String label;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final pressed = context.palette.primaryPressed;

    return DecoratedBox(
      decoration: BoxDecoration(
        color: theme.colorScheme.surface,
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: theme.colorScheme.outline, width: 1.5),
      ),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 10, 12, 10),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            FittedBox(
              fit: BoxFit.scaleDown,
              alignment: Alignment.centerLeft,
              child: Text(
                value,
                style: theme.textTheme.titleMedium?.copyWith(
                  color: pressed,
                  fontWeight: FontWeight.w700,
                ),
              ),
            ),
            const SizedBox(height: 2),
            Text(
              label,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.labelSmall?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _TripsHeader extends StatelessWidget {
  const _TripsHeader({required this.count});

  final int count;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Row(
      children: [
        Expanded(child: Text('Podróże', style: theme.textTheme.titleSmall)),
        Text(
          '$count',
          style: theme.textTheme.bodyMedium?.copyWith(
            color: context.palette.primaryPressed,
            fontWeight: FontWeight.w700,
          ),
        ),
      ],
    );
  }
}

class _TripCard extends StatelessWidget {
  const _TripCard({required this.trip, required this.onTap});

  final TripSummary trip;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final meta = context.palette.primaryPressed;

    return Material(
      color: colors.surface,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(18),
        side: BorderSide(color: colors.outline, width: 1.5),
      ),
      child: InkWell(
        key: Key('public-trip-${trip.id}'),
        onTap: onTap,
        borderRadius: BorderRadius.circular(18),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 18),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                trip.title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: theme.textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              Row(
                children: [
                  Icon(
                    Icons.calendar_today_outlined,
                    size: 16,
                    color: colors.onSurfaceVariant,
                  ),
                  const SizedBox(width: 6),
                  Expanded(
                    child: Text(
                      formatTripDateRange(trip.startDate, trip.endDate),
                      style: theme.textTheme.bodySmall?.copyWith(
                        color: colors.onSurfaceVariant,
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 10),
              Row(
                children: [
                  Expanded(
                    child: _Meta(
                      icon: Icons.place_outlined,
                      label: formatStopCount(trip.stopCount),
                      color: meta,
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: _Meta(
                      icon: Icons.route_outlined,
                      label: formatDistanceKm(trip.totalDistanceKm),
                      color: meta,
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

class _Meta extends StatelessWidget {
  const _Meta({required this.icon, required this.label, required this.color});

  final IconData icon;
  final String label;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Icon(icon, size: 16, color: color),
        const SizedBox(width: 4),
        Expanded(
          child: Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: Theme.of(context).textTheme.labelLarge,
          ),
        ),
      ],
    );
  }
}
