import 'package:fl_chart/fl_chart.dart';
import 'package:flutter/material.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/services/trips_api.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/theme/transport_mode.dart';

const statisticsDistanceChartKey = Key('statistics-distance-chart');

/// Mockup ring is radius 48 and stroke 22, so the outer edge is 59.
/// One pixel stays inside the 118 box so the stroke is not clipped.
const _chartBox = 118.0;
const _holeRadius = 36.0;
const _ringWidth = 21.0;

/// Legend order from `docs/mockups/statistics.svg`.
const statisticsChartModes = [
  TransportMode.plane,
  TransportMode.train,
  TransportMode.car,
  TransportMode.other,
];

/// `9 043 km · 77,8%` under a transport name.
String statisticsModeShare(double km, double totalKm) {
  final percent = totalKm <= 0 ? 0.0 : km / totalKm * 100;
  final text = percent.toStringAsFixed(1).replaceAll('.', ',');
  return '${formatDistanceKm(km)} · $text%';
}

/// Pie of distance by transport mode. Colors are the T-014 mode colors.
class StatisticsDistanceChart extends StatelessWidget {
  const StatisticsDistanceChart({super.key, required this.stats});

  final TravelStatistics stats;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final total = stats.totalDistanceKm;
    final number = formatDistanceKm(total).replaceFirst(' km', '');

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Dystans wg transportu', style: theme.textTheme.titleSmall),
        const SizedBox(height: 8),
        DecoratedBox(
          decoration: BoxDecoration(
            color: colors.surface,
            borderRadius: BorderRadius.circular(18),
            border: Border.all(color: colors.outline, width: 1.5),
          ),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(12, 16, 12, 16),
            child: Row(
              children: [
                SizedBox(
                  key: statisticsDistanceChartKey,
                  width: _chartBox,
                  height: _chartBox,
                  child: Stack(
                    alignment: Alignment.center,
                    children: [
                      PieChart(
                        PieChartData(
                          startDegreeOffset: -90,
                          sectionsSpace: 0,
                          centerSpaceRadius: _holeRadius,
                          pieTouchData: PieTouchData(enabled: false),
                          sections: [
                            for (final mode in statisticsChartModes)
                              if ((stats.distanceByTransportMode[mode] ?? 0) >
                                  0)
                                PieChartSectionData(
                                  value:
                                      stats.distanceByTransportMode[mode] ?? 0,
                                  color: mode.color,
                                  radius: _ringWidth,
                                  showTitle: false,
                                ),
                            if (total <= 0)
                              PieChartSectionData(
                                value: 1,
                                color: AppColors.border,
                                radius: _ringWidth,
                                showTitle: false,
                              ),
                          ],
                        ),
                      ),
                      SizedBox(
                        width: _holeRadius * 2 - 8,
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            FittedBox(
                              fit: BoxFit.scaleDown,
                              child: Text(
                                number,
                                style: theme.textTheme.titleSmall?.copyWith(
                                  fontSize: 17,
                                  fontWeight: FontWeight.w700,
                                  color: colors.onSurface,
                                ),
                              ),
                            ),
                            Text(
                              'km łącznie',
                              style: theme.textTheme.labelSmall?.copyWith(
                                color: colors.onSurfaceVariant,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: Column(
                    children: [
                      for (final mode in statisticsChartModes)
                        _ModeRow(
                          mode: mode,
                          share: statisticsModeShare(
                            stats.distanceByTransportMode[mode] ?? 0,
                            total,
                          ),
                        ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ],
    );
  }
}

class _ModeRow extends StatelessWidget {
  const _ModeRow({required this.mode, required this.share});

  final TransportMode mode;
  final String share;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(
        children: [
          Container(
            width: 24,
            height: 24,
            alignment: Alignment.center,
            decoration: BoxDecoration(
              color: mode.color.withValues(alpha: 0.2),
              shape: BoxShape.circle,
            ),
            child: Icon(mode.icon, size: 14, color: mode.onColor),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(mode.label, style: theme.textTheme.labelLarge),
                Text(
                  share,
                  style: theme.textTheme.labelSmall?.copyWith(
                    color: colors.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Visited countries from the statistics payload, same period as the cards.
class StatisticsCountriesList extends StatelessWidget {
  const StatisticsCountriesList({super.key, required this.stats});

  final TravelStatistics stats;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;
    final countries = stats.visitedCountries;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                'Odwiedzone kraje',
                style: theme.textTheme.titleSmall,
              ),
            ),
            Text(
              '${stats.visitedCountriesCount}',
              style: theme.textTheme.titleSmall?.copyWith(
                color: AppColors.primaryPressed,
              ),
            ),
          ],
        ),
        const SizedBox(height: 8),
        for (var i = 0; i < countries.length; i++) ...[
          _CountryRow(country: countries[i]),
          if (i != countries.length - 1)
            Padding(
              padding: const EdgeInsets.only(left: 40),
              child: Divider(height: 1, color: colors.outline),
            ),
        ],
      ],
    );
  }
}

class _CountryRow extends StatelessWidget {
  const _CountryRow({required this.country});

  final VisitedCountry country;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colors = theme.colorScheme;

    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Row(
        children: [
          _CountryFlag(code: country.code),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  country.name,
                  style: theme.textTheme.bodyMedium?.copyWith(
                    fontWeight: FontWeight.w700,
                  ),
                ),
                Text(
                  '${country.tripCount} ${statisticsTripsLabel(country.tripCount)}',
                  style: theme.textTheme.labelSmall?.copyWith(
                    color: colors.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _CountryFlag extends StatelessWidget {
  const _CountryFlag({required this.code});

  final String code;

  @override
  Widget build(BuildContext context) {
    final letters = code.toUpperCase();
    final flag = letters.length == 2
        ? String.fromCharCodes(letters.codeUnits.map((unit) => unit + 0x1F1A5))
        : letters;

    return Container(
      key: Key('country-flag-$letters'),
      width: 28,
      height: 20,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.circular(4),
        border: Border.all(color: AppColors.text.withValues(alpha: 0.18)),
      ),
      child: Text(flag, style: const TextStyle(fontSize: 12, height: 1)),
    );
  }
}
