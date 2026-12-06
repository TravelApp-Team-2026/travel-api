import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/theme/transport_mode.dart';
import 'package:travel_app/widgets/app_map.dart';
import 'package:travel_app/widgets/map_geometry.dart';
import 'package:travel_app/widgets/map_route_layer.dart';
import 'package:travel_app/widgets/trip_stop_marker.dart';

const loginMapBannerKey = Key('login-map-banner');

/// Mockup hero: full-bleed strip, bottom corners rounded by 24.
const loginMapBannerHeight = 200.0;

/// One fixed camera on the same OSM tiles as [AppMap], plus a sample route.
///
/// Centers sit on country labels, and the zoom keeps those labels inside a
/// strip about [loginMapBannerHeight] tall. Stops are real cities checked
/// against a 360×200 phone crop, so the whole route stays inside the banner
/// on a phone and on a wider window. [modes] has one entry per leg.
class LoginMapSnippet {
  const LoginMapSnippet({
    required this.center,
    required this.zoom,
    required this.stops,
    required this.modes,
  });

  final LatLng center;
  final double zoom;
  final List<LatLng> stops;
  final List<TransportMode> modes;

  List<MapLeg> get legs => [
    for (var i = 0; i < modes.length; i++)
      MapLeg(
        mode: modes[i],
        points: modes[i] == TransportMode.plane
            ? planeArc(stops[i], stops[i + 1])
            : [stops[i], stops[i + 1]],
      ),
  ];
}

/// Europe, North America, South America, Africa, Asia. Parts only.
///
/// Each route uses car, train and plane, in an order that does not stack the
/// markers on top of each other.
const loginMapSnippets = <LoginMapSnippet>[
  // Nürnberg, Leipzig, Dresden, Wrocław.
  LoginMapSnippet(
    center: LatLng(50.7, 14.0),
    zoom: 5,
    stops: [
      LatLng(49.4521, 11.0767),
      LatLng(51.3396, 12.3731),
      LatLng(51.0504, 13.7373),
      LatLng(51.1079, 17.0385),
    ],
    modes: [TransportMode.car, TransportMode.train, TransportMode.plane],
  ),
  // Omaha, Kansas City, St. Louis, Chicago.
  LoginMapSnippet(
    center: LatLng(40.5, -93.0),
    zoom: 4,
    stops: [
      LatLng(41.2565, -95.9345),
      LatLng(39.0997, -94.5786),
      LatLng(38.6270, -90.1994),
      LatLng(41.8781, -87.6298),
    ],
    modes: [TransportMode.car, TransportMode.train, TransportMode.plane],
  ),
  // Cochabamba, Santa Cruz, Cuiabá, Goiânia.
  LoginMapSnippet(
    center: LatLng(-16.0, -58.0),
    zoom: 4,
    stops: [
      LatLng(-17.3895, -66.1568),
      LatLng(-17.8146, -63.1561),
      LatLng(-15.6014, -56.0979),
      LatLng(-16.6869, -49.2648),
    ],
    modes: [TransportMode.car, TransportMode.train, TransportMode.plane],
  ),
  // Lagos, Abuja, Garoua, Yaoundé.
  LoginMapSnippet(
    center: LatLng(8.0, 12.0),
    zoom: 4,
    stops: [
      LatLng(6.5244, 3.3792),
      LatLng(9.0765, 7.3986),
      LatLng(9.3012, 13.3932),
      LatLng(3.8480, 11.5021),
    ],
    modes: [TransportMode.car, TransportMode.train, TransportMode.plane],
  ),
  // Xining, Baoji, Guangyuan, Chengdu.
  LoginMapSnippet(
    center: LatLng(34.5, 103.0),
    zoom: 4,
    stops: [
      LatLng(36.6171, 101.7782),
      LatLng(34.3610, 107.2372),
      LatLng(32.4355, 105.8438),
      LatLng(30.5728, 104.0668),
    ],
    modes: [TransportMode.car, TransportMode.train, TransportMode.plane],
  ),
];

/// Decorative map on the login screen. Not interactive: it is a preview, not
/// the travel map. [snippet] is chosen once per visit when omitted.
class LoginMapBanner extends ConsumerStatefulWidget {
  const LoginMapBanner({super.key, this.snippet});

  final LoginMapSnippet? snippet;

  @override
  ConsumerState<LoginMapBanner> createState() => _LoginMapBannerState();
}

class _LoginMapBannerState extends ConsumerState<LoginMapBanner> {
  late final TileProvider _tileProvider;
  late final LoginMapSnippet _snippet;

  @override
  void initState() {
    super.initState();
    _snippet =
        widget.snippet ??
        loginMapSnippets[math.Random().nextInt(loginMapSnippets.length)];
    _tileProvider = ref.read(mapTileProviderFactoryProvider)();
  }

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: 'Fragment mapy',
      child: SizedBox(
        key: loginMapBannerKey,
        height: loginMapBannerHeight,
        width: double.infinity,
        child: ClipRRect(
          borderRadius: const BorderRadius.vertical(
            bottom: Radius.circular(24),
          ),
          child: Stack(
            fit: StackFit.expand,
            children: [
              ExcludeSemantics(
                child: FlutterMap(
                  options: MapOptions(
                    initialCenter: _snippet.center,
                    initialZoom: _snippet.zoom,
                    minZoom: _snippet.zoom,
                    maxZoom: _snippet.zoom,
                    backgroundColor: AppColors.surfaceVariant,
                    interactionOptions: const InteractionOptions(
                      flags: InteractiveFlag.none,
                    ),
                  ),
                  children: [
                    TileLayer(
                      urlTemplate: osmTileUrlTemplate,
                      userAgentPackageName: osmUserAgentPackageName,
                      maxNativeZoom: appMapMaxNativeZoom,
                      panBuffer: 0,
                      keepBuffer: 0,
                      tileProvider: _tileProvider,
                    ),
                    ...mapRouteChildren(_snippet.legs),
                    IgnorePointer(
                      child: MarkerLayer(
                        markers: [
                          for (var i = 0; i < _snippet.stops.length; i++)
                            Marker(
                              point: _snippet.stops[i],
                              width: tripStopCircleSize,
                              height: tripStopCircleSize,
                              child: TripStopMarker(label: '${i + 1}'),
                            ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
              const OsmAttribution(
                safeArea: false,
                padding: EdgeInsets.only(right: 28, bottom: 8),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
