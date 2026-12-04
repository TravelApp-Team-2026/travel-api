import 'package:flutter/material.dart';
import 'package:travel_app/services/countries_api.dart';
import 'package:travel_app/theme/app_colors.dart';

const visitedCountriesSwitchKey = Key('visited-countries-switch');

/// Top bar from `docs/mockups/map_global.svg`: title, count, show/hide switch.
class VisitedCountriesBar extends StatelessWidget {
  const VisitedCountriesBar({
    super.key,
    required this.count,
    required this.year,
    required this.visible,
    required this.onChanged,
    this.error,
  });

  final int count;

  /// Null means the whole history ("wszystkie lata").
  final int? year;
  final bool visible;
  final ValueChanged<bool> onChanged;
  final String? error;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final subtitle = error ?? formatVisitedCountriesLine(count, year);
    return Material(
      color: AppColors.surface.withValues(alpha: 0.97),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(16),
        side: const BorderSide(color: AppColors.border, width: 1.5),
      ),
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 10, 12, 10),
        child: Row(
          children: [
            const DecoratedBox(
              decoration: BoxDecoration(
                color: AppColors.primaryTint,
                shape: BoxShape.circle,
              ),
              child: SizedBox(
                width: 32,
                height: 32,
                child: Icon(
                  Icons.layers_outlined,
                  size: 18,
                  color: AppColors.primaryPressed,
                ),
              ),
            ),
            const SizedBox(width: 10),
            Expanded(
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Odwiedzone kraje',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.titleSmall?.copyWith(
                      color: AppColors.text,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    subtitle,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: error == null
                          ? AppColors.textSecondary
                          : AppColors.error,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 8),
            _CountrySwitch(value: visible, onChanged: onChanged),
          ],
        ),
      ),
    );
  }
}

class _CountrySwitch extends StatelessWidget {
  const _CountrySwitch({required this.value, required this.onChanged});

  final bool value;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      toggled: value,
      label: 'Pokaż odwiedzone kraje',
      child: GestureDetector(
        key: visitedCountriesSwitchKey,
        onTap: () => onChanged(!value),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 150),
          width: 44,
          height: 26,
          padding: const EdgeInsets.all(3),
          decoration: BoxDecoration(
            color: value ? AppColors.primary : AppColors.border,
            borderRadius: BorderRadius.circular(13),
          ),
          child: AnimatedAlign(
            duration: const Duration(milliseconds: 150),
            alignment: value ? Alignment.centerRight : Alignment.centerLeft,
            child: Container(
              width: 20,
              height: 20,
              decoration: const BoxDecoration(
                color: AppColors.onPrimary,
                shape: BoxShape.circle,
              ),
            ),
          ),
        ),
      ),
    );
  }
}
