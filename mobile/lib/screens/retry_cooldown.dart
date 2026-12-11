import 'dart:async';

/// Blocks an action for the time the server asked to wait (HTTP 429).
///
/// [onChanged] is called when the block starts and when it ends, so the owner
/// can rebuild.
class RetryCooldown {
  RetryCooldown({required this.onChanged});

  final void Function() onChanged;
  Timer? _timer;

  bool get isActive => _timer?.isActive ?? false;

  void start(Duration duration) {
    _timer?.cancel();
    _timer = Timer(duration, onChanged);
    onChanged();
  }

  void dispose() {
    _timer?.cancel();
    _timer = null;
  }
}
