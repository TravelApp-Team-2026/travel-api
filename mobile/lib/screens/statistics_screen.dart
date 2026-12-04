import 'dart:async';

import 'package:flutter/gestures.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/screens/map_screen.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/app_palette.dart';
import 'package:travel_app/widgets/empty_state_view.dart';
import 'package:travel_app/widgets/error_view.dart';
import 'package:travel_app/widgets/loading_view.dart';
import 'package:travel_app/widgets/statistics_breakdown.dart';

const statisticsShowOnMapKey = Key('statistics-show-on-map');
const statisticsListKey = Key('statistics-list');

/// Statistics tab: year chips, cards, distance chart, countries, map shortcut.
class StatisticsScreen extends ConsumerStatefulWidget {
  const StatisticsScreen({super.key});

  @override
  ConsumerState<StatisticsScreen> createState() => _StatisticsScreenState();
}

enum _Status { loading, ready, error }

class _StatisticsScreenState extends ConsumerState<StatisticsScreen> {
  final _messengerKey = GlobalKey<ScaffoldMessengerState>();
  var _status = _Status.loading;
  var _visible = false;
  var _refreshing = false;
  var _request = 0;
  int? _year;
  TravelStatistics? _stats;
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
      final refresh = _stats != null;
      // The shell flips TickerMode while the tree is locked.
      final filter = ref.read(statisticsYearFilterProvider.notifier);
      final year = filter.explicit
          ? ref.read(statisticsYearFilterProvider)
          : _year;
      unawaited(
        Future<void>.microtask(() {
          if (mounted) {
            return _loadYear(year, fromRefresh: refresh);
          }
        }),
      );
    }
  }

  bool _isNewAccount(TravelStatistics stats) {
    return _year == null &&
        stats.totalTrips == 0 &&
        stats.availableYears.isEmpty;
  }

  Future<void> _load({bool fromRefresh = false}) async {
    return _loadYear(_year, fromRefresh: fromRefresh);
  }

  Future<void> _loadYear(int? year, {required bool fromRefresh}) async {
    final request = ++_request;
    if (!fromRefresh) {
      setState(() {
        _status = _Status.loading;
        _error = null;
        _refreshing = false;
      });
    } else if (!_refreshing) {
      setState(() => _refreshing = true);
    }
    try {
      final api = ref.read(statisticsApiProvider);
      var stats = await api.statistics(year: year);
      var shownYear = year;
      if (year != null && !stats.availableYears.contains(year)) {
        stats = await api.statistics();
        shownYear = null;
      }
      if (!mounted || request != _request) {
        return;
      }
      setState(() {
        _stats = stats;
        _year = shownYear;
        _status = _Status.ready;
        _error = null;
        _refreshing = false;
      });
      ref.read(statisticsYearFilterProvider.notifier).apply(shownYear);
    } on ApiException catch (error) {
      if (!mounted || request != _request) {
        return;
      }
      setState(() => _refreshing = false);
      if (fromRefresh && _stats != null) {
        _showMessage(error.message);
        return;
      }
      setState(() {
        _status = _Status.error;
        _error = error.message;
      });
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

  Future<void> _addTrip() async {
    await context.push('/trips/new');
  }

  void _selectYear(int? year) {
    if (year == _year) {
      return;
    }
    unawaited(_loadYear(year, fromRefresh: true));
  }

  void _openMap() {
    ref.read(showVisitedCountriesRequestProvider.notifier).ask();
    context.go(mapLocationForYear(_year));
  }

  @override
  Widget build(BuildContext context) {
    ref.listen(statisticsYearFilterProvider, (previous, next) {
      if (next == _year) {
        return;
      }
      unawaited(_loadYear(next, fromRefresh: _stats != null));
    });
    final stats = _stats;
    final showYears =
        _status == _Status.ready && stats != null && !_isNewAccount(stats);

    return ScaffoldMessenger(
      key: _messengerKey,
      child: Scaffold(
        body: SafeArea(
          bottom: false,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Padding(
                padding: const EdgeInsets.fromLTRB(24, 16, 24, 0),
                child: _Header(
                  status: _status,
                  year: _year,
                  empty: stats != null && _isNewAccount(stats),
                ),
              ),
              if (_refreshing)
                const LinearProgressIndicator(minHeight: 2)
              else
                const SizedBox(height: 2),
              if (showYears) ...[
                const SizedBox(height: 14),
                _YearChips(
                  years: stats.availableYears,
                  selected: _year,
                  onSelected: _selectYear,
                ),
              ],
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
            title: 'Nie udało się wczytać statystyk',
            message:
                _error ??
                'Sprawdź połączenie z internetem i spróbuj ponownie za chwilę.',
            onRetry: () => unawaited(_load()),
          ),
        );
      case _Status.ready:
        final stats = _stats!;
        if (_isNewAccount(stats)) {
          return _Refreshable(
            onRefresh: () => _load(fromRefresh: true),
            child: EmptyStateView(
              icon: Icons.bar_chart_outlined,
              title: 'Brak statystyk',
              message:
                  'Dodaj pierwszą podróż, aby zobaczyć swoje kilometry, '
                  'kraje i miejsca.',
              actionLabel: 'Dodaj podróż',
              onAction: _addTrip,
            ),
          );
        }
        return _PullToRefresh(
          onRefresh: () => _load(fromRefresh: true),
          child: ListView(
            key: statisticsListKey,
            physics: _refreshPhysics,
            padding: const EdgeInsets.fromLTRB(16, 4, 16, 24),
            children: [
              _Cards(stats: stats),
              const SizedBox(height: 16),
              StatisticsDistanceChart(stats: stats),
              const SizedBox(height: 16),
              StatisticsCountriesList(stats: stats),
              const SizedBox(height: 16),
              _ShowOnMapButton(onPressed: _openMap),
            ],
          ),
        );
    }
  }
}

class _Header extends StatelessWidget {
  const _Header({
    required this.status,
    required this.year,
    required this.empty,
  });

  final _Status status;
  final int? year;
  final bool empty;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final subtitle = switch (status) {
      _Status.loading || _Status.error => '',
      _Status.ready => empty ? 'Brak danych' : statisticsPeriodSubtitle(year),
    };

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Statystyki', style: theme.textTheme.headlineMedium),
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
    );
  }
}

class _YearChips extends StatelessWidget {
  const _YearChips({
    required this.years,
    required this.selected,
    required this.onSelected,
  });

  final List<int> years;
  final int? selected;
  final ValueChanged<int?> onSelected;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 36,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 16),
        itemCount: years.length + 1,
        separatorBuilder: (context, index) => const SizedBox(width: 8),
        itemBuilder: (context, index) {
          if (index == 0) {
            return _YearChip(
              label: 'Wszystko',
              selected: selected == null,
              onTap: () => onSelected(null),
            );
          }
          final year = years[index - 1];
          return _YearChip(
            label: '$year',
            selected: selected == year,
            onTap: () => onSelected(year),
          );
        },
      ),
    );
  }
}

class _YearChip extends StatelessWidget {
  const _YearChip({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final radius = BorderRadius.circular(18);

    return Semantics(
      button: true,
      selected: selected,
      child: Material(
        color: selected ? colors.primary : colors.surface,
        shape: RoundedRectangleBorder(
          borderRadius: radius,
          side: BorderSide(
            color: selected ? colors.primary : colors.outline,
            width: 1.5,
          ),
        ),
        child: InkWell(
          onTap: onTap,
          borderRadius: radius,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 16),
            child: Center(
              child: Text(
                label,
                style: theme.textTheme.labelLarge?.copyWith(
                  color: selected ? colors.onPrimary : colors.onSurface,
                  fontWeight: FontWeight.w600,
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _Cards extends StatelessWidget {
  const _Cards({required this.stats});

  final TravelStatistics stats;

  @override
  Widget build(BuildContext context) {
    final cards = [
      _StatCard(
        icon: Icons.luggage_outlined,
        value: '${stats.totalTrips}',
        label: statisticsTripsLabel(stats.totalTrips),
      ),
      _StatCard(
        icon: Icons.map_outlined,
        value: '${stats.visitedCountriesCount}',
        label: statisticsCountriesLabel(stats.visitedCountriesCount),
      ),
      _StatCard(
        icon: Icons.route_outlined,
        value: formatDistanceKm(stats.totalDistanceKm),
        label: 'łączny dystans',
      ),
      _StatCard(
        icon: Icons.place_outlined,
        value: '${stats.visitedPlacesCount}',
        label: statisticsPlacesLabel(stats.visitedPlacesCount),
      ),
    ];

    return LayoutBuilder(
      builder: (context, constraints) {
        final width = (constraints.maxWidth - 8) / 2;
        return Wrap(
          spacing: 8,
          runSpacing: 8,
          children: [
            for (final card in cards) SizedBox(width: width, child: card),
          ],
        );
      },
    );
  }
}

class _StatCard extends StatelessWidget {
  const _StatCard({
    required this.icon,
    required this.value,
    required this.label,
  });

  final IconData icon;
  final String value;
  final String label;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final pressed = context.palette.primaryPressed;

    return DecoratedBox(
      decoration: BoxDecoration(
        color: colors.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: colors.outline, width: 1.5),
      ),
      child: Padding(
        padding: const EdgeInsets.all(12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Container(
              width: 28,
              height: 28,
              alignment: Alignment.center,
              decoration: BoxDecoration(
                color: colors.primaryContainer,
                shape: BoxShape.circle,
              ),
              child: Icon(icon, size: 16, color: pressed),
            ),
            const SizedBox(height: 8),
            FittedBox(
              fit: BoxFit.scaleDown,
              alignment: Alignment.centerLeft,
              child: Text(
                value,
                style: theme.textTheme.titleLarge?.copyWith(
                  fontSize: 22,
                  fontWeight: FontWeight.w700,
                  color: pressed,
                  height: 1.2,
                ),
              ),
            ),
            const SizedBox(height: 2),
            Text(
              label,
              style: theme.textTheme.bodySmall?.copyWith(
                color: colors.onSurfaceVariant,
                fontSize: 12,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _ShowOnMapButton extends StatelessWidget {
  const _ShowOnMapButton({required this.onPressed});

  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final pressed = context.palette.primaryPressed;

    return SizedBox(
      height: 52,
      width: double.infinity,
      child: OutlinedButton.icon(
        key: statisticsShowOnMapKey,
        onPressed: onPressed,
        icon: const Icon(Icons.map_outlined, size: 20),
        label: const Text('Pokaż na mapie'),
        style: OutlinedButton.styleFrom(
          foregroundColor: pressed,
          side: BorderSide(color: pressed, width: 1.5),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(14),
          ),
          textStyle: theme.textTheme.titleSmall?.copyWith(
            fontWeight: FontWeight.w700,
          ),
        ),
      ),
    );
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
