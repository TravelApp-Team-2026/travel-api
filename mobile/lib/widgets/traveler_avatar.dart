import 'package:flutter/material.dart';
import 'package:travel_app/services/community_api.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/theme/transport_mode.dart';

/// Initials circle. The list cycles transport colors; a profile uses the brand.
class TravelerAvatar extends StatelessWidget {
  const TravelerAvatar({
    super.key,
    required this.name,
    this.size = 44,
    this.colorIndex = 0,
    this.filled = false,
  });

  final String name;
  final double size;
  final int colorIndex;

  /// Brand circle with white initials, as on the public profile.
  final bool filled;

  @override
  Widget build(BuildContext context) {
    final mode = TransportMode.values[colorIndex % TransportMode.values.length];
    final background = filled
        ? AppColors.primary
        : mode.color.withValues(alpha: 0.22);
    final foreground = filled ? AppColors.onPrimary : mode.onColor;

    return Container(
      width: size,
      height: size,
      alignment: Alignment.center,
      decoration: BoxDecoration(color: background, shape: BoxShape.circle),
      child: Text(
        travelerInitials(name),
        style: TextStyle(
          color: foreground,
          fontWeight: FontWeight.w700,
          fontSize: filled ? size * 0.375 : size * 0.32,
          height: 1,
        ),
      ),
    );
  }
}
