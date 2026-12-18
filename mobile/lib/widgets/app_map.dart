import 'dart:math' as math;

import 'package:flutter/material.dart';
import 'package:flutter_map/flutter_map.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:latlong2/latlong.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:url_launcher/link.dart';

/// Android `applicationId`. OSM blocks generic agents such as `com.example.app`.
const osmUserAgentPackageName = 'com.example.travel_app';

const osmTileUrlTemplate = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';

const osmAttribution = '© OpenStreetMap contributors';

final osmAttributionUri = Uri.https('www.openstreetmap.org', '/copyright');

/// Transitous asks for a visible link to its data sources wherever its train
/// routes are shown.
const transitousAttribution = 'Trasy kolejowe: Transitous';

final transitousSourcesUri = Uri.https('transitous.org', '/sources/');

/// Geometric centre of Poland — a sensible default before a trip is fitted.
const appMapDefaultCenter = LatLng(52.069167, 19.480556);

const appMapDefaultZoom = 6.0;

/// Zoom at which the Mercator world is just taller than [height].
/// Further out, the map background shows above and below the tiles.
double mapZoomThatFillsHeight(double height) {
  if (height <= 256) {
    return 0;
  }
  return math.log(height / 256) / math.ln2 + 0.02;
}

/// Camera zoom cap. Native OSM tiles stop earlier and are stretched past that
/// so a close zoom does not request a new z17 grid on every pan.
const appMapMaxZoom = 16.0;

const appMapMaxNativeZoom = 14;

/// After the last pan/zoom event, wait this long before loading tiles.
/// Loading on every wheel/trackpad tick floods OSM and freezes the UI.
const appMapTileThrottle = Duration(milliseconds: 150);

/// One HTTP client per map. [TileLayer] disposes it; do not share across maps.
NetworkTileProvider createOsmTileProvider() {
  return NetworkTileProvider(
    cachingProvider: BuiltInMapCachingProvider.getOrCreateInstance(),
    silenceExceptions: true,
  );
}

typedef MapTileProviderFactory = TileProvider Function();

/// Builds the tile provider for each [AppMap]. Tests override this so widget
/// tests never hit the network.
final mapTileProviderFactoryProvider = Provider<MapTileProviderFactory>(
  (ref) => createOsmTileProvider,
);

/// Shared OSM map: pan, zoom, cached tiles, visible attribution.
///
/// Lives under a [ProviderScope]. Pass [tileProvider] only when the caller
/// already owns a provider; otherwise the map reads
/// [mapTileProviderFactoryProvider].
class AppMap extends ConsumerStatefulWidget {
  const AppMap({
    super.key,
    this.mapController,
    this.children = const [],
    this.initialCenter = appMapDefaultCenter,
    this.initialZoom = appMapDefaultZoom,
    this.minZoom = 3,
    this.cameraConstraint = const CameraConstraint.unconstrained(),
    this.initialCameraFit,
    this.tileProvider,
    this.onMapReady,
    this.onTap,
    this.onPointerDown,
    this.onPointerUp,
    this.showTransitousAttribution = false,
  });

  final MapController? mapController;
  final List<Widget> children;
  final LatLng initialCenter;
  final double initialZoom;

  /// Lowest zoom the user (and [CameraFit]) can reach. The global map uses 0
  /// and [cameraConstraint] so a pinch cannot leave empty bands above and
  /// below the tiles.
  final double minZoom;
  final CameraConstraint cameraConstraint;
  final CameraFit? initialCameraFit;
  final TileProvider? tileProvider;
  final VoidCallback? onMapReady;
  final TapCallback? onTap;
  final PointerDownCallback? onPointerDown;
  final PointerUpCallback? onPointerUp;

  /// Adds the Transitous credit next to the OSM one: set it when the map shows
  /// a train route.
  final bool showTransitousAttribution;

  @override
  ConsumerState<AppMap> createState() => _AppMapState();
}

class _AppMapState extends ConsumerState<AppMap> {
  late final TileProvider _tileProvider;
  late final TileUpdateTransformer _tileUpdates;

  @override
  void initState() {
    super.initState();
    _tileProvider =
        widget.tileProvider ?? ref.read(mapTileProviderFactoryProvider)();
    _tileUpdates = TileUpdateTransformers.debounce(appMapTileThrottle);
  }

  @override
  Widget build(BuildContext context) {
    return FlutterMap(
      mapController: widget.mapController,
      options: MapOptions(
        initialCenter: widget.initialCenter,
        initialZoom: widget.initialZoom,
        initialCameraFit: widget.initialCameraFit,
        minZoom: widget.minZoom,
        maxZoom: appMapMaxZoom,
        cameraConstraint: widget.cameraConstraint,
        backgroundColor: AppColors.surfaceVariant,
        interactionOptions: const InteractionOptions(
          flags:
              InteractiveFlag.drag |
              InteractiveFlag.pinchMove |
              InteractiveFlag.pinchZoom |
              InteractiveFlag.doubleTapZoom |
              InteractiveFlag.scrollWheelZoom,
        ),
        onMapReady: widget.onMapReady,
        onTap: widget.onTap,
        onPointerDown: widget.onPointerDown,
        onPointerUp: widget.onPointerUp,
      ),
      children: [
        TileLayer(
          urlTemplate: osmTileUrlTemplate,
          userAgentPackageName: osmUserAgentPackageName,
          maxNativeZoom: appMapMaxNativeZoom,
          panBuffer: 1,
          keepBuffer: 2,
          tileUpdateTransformer: _tileUpdates,
          tileProvider: _tileProvider,
        ),
        ...widget.children,
        OsmAttribution(showTransitous: widget.showTransitousAttribution),
      ],
    );
  }
}

/// OSM credit. Required wherever their tiles are shown, including the login banner.
/// With [showTransitous] it also credits Transitous for the train routes.
class OsmAttribution extends StatelessWidget {
  const OsmAttribution({
    super.key,
    this.safeArea = true,
    this.padding = const EdgeInsets.all(8),
    this.showTransitous = false,
  });

  /// Full-screen maps sit under the home indicator. A banner at the top does not.
  final bool safeArea;
  final EdgeInsets padding;
  final bool showTransitous;

  @override
  Widget build(BuildContext context) {
    final chip = Padding(
      padding: padding,
      child: DecoratedBox(
        decoration: BoxDecoration(
          color: AppColors.surface.withValues(alpha: 0.96),
          borderRadius: const BorderRadius.all(Radius.circular(4)),
        ),
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
          // One credit per line: both in one line do not fit a narrow phone.
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              _AttributionLink(
                key: const Key('osm-attribution'),
                uri: osmAttributionUri,
                label: osmAttribution,
              ),
              if (showTransitous)
                _AttributionLink(
                  key: const Key('transitous-attribution'),
                  uri: transitousSourcesUri,
                  label: transitousAttribution,
                ),
            ],
          ),
        ),
      ),
    );
    return Align(
      alignment: Alignment.bottomRight,
      child: safeArea ? SafeArea(child: chip) : chip,
    );
  }
}

const _attributionStyle = TextStyle(
  fontSize: 11,
  fontWeight: FontWeight.w400,
  color: AppColors.text,
);

class _AttributionLink extends StatelessWidget {
  const _AttributionLink({
    required super.key,
    required this.uri,
    required this.label,
  });

  final Uri uri;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Link(
      uri: uri,
      target: LinkTarget.blank,
      builder: (context, followLink) {
        return MouseRegion(
          cursor: SystemMouseCursors.click,
          child: GestureDetector(
            onTap: followLink,
            child: Semantics(
              link: true,
              button: true,
              label: label,
              child: Text(
                label,
                style: _attributionStyle.copyWith(
                  decoration: TextDecoration.underline,
                  decorationColor: AppColors.text,
                ),
              ),
            ),
          ),
        );
      },
    );
  }
}

/// Fits [points] in the viewport. One point zooms in; none keeps the default
/// Poland view.
CameraFit fitMapToBounds(
  Iterable<LatLng> points, {
  EdgeInsets padding = const EdgeInsets.all(48),
  double minZoom = 0,
  double maxZoom = 16,
}) {
  final list = points.toList();
  if (list.isEmpty) {
    return const CameraFit.coordinates(
      coordinates: [appMapDefaultCenter],
      minZoom: appMapDefaultZoom,
      maxZoom: appMapDefaultZoom,
    );
  }
  if (list.length == 1) {
    return CameraFit.coordinates(coordinates: list, minZoom: 12, maxZoom: 12);
  }
  // Pixel-space fit so an unwrapped Pacific arc (lon -221) stays on the short
  // ocean path. LatLngBounds.fromPoints asserts outside [-180, 180] in debug
  // and wrapping those points zooms to the long way around the world.
  return CameraFit.coordinates(
    coordinates: list,
    padding: padding,
    minZoom: minZoom,
    maxZoom: maxZoom,
  );
}
