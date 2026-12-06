import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/community_api.dart';
import 'package:travel_app/services/statistics_api.dart';
import 'package:travel_app/theme/app_colors.dart';
import 'package:travel_app/theme/app_palette.dart';
import 'package:travel_app/widgets/empty_state_view.dart';
import 'package:travel_app/widgets/error_view.dart';
import 'package:travel_app/widgets/loading_view.dart';
import 'package:travel_app/widgets/traveler_avatar.dart';

const travelersSearchKey = Key('travelers-search');
const travelersSearchClearKey = Key('travelers-search-clear');
const travelersSearchErrorKey = Key('travelers-search-error');

/// Wait before asking the server, so a name is not fetched on every letter.
const travelersSearchDelay = Duration(milliseconds: 300);

/// Public travelers from the trips header. A name filter uses `?q=`.
class TravelersScreen extends ConsumerStatefulWidget {
  const TravelersScreen({super.key});

  @override
  ConsumerState<TravelersScreen> createState() => _TravelersScreenState();
}

enum _Status { loading, ready, error }

class _TravelersScreenState extends ConsumerState<TravelersScreen> {
  final _query = TextEditingController();
  final _focus = FocusNode();
  Timer? _debounce;
  var _status = _Status.loading;
  var _refreshing = false;
  var _request = 0;
  var _applied = '';
  var _travelers = const <PublicTraveler>[];
  String? _error;

  @override
  void initState() {
    super.initState();
    _focus.addListener(_onFocus);
    unawaited(_load(''));
  }

  void _onFocus() {
    if (mounted) {
      setState(() {});
    }
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _focus.removeListener(_onFocus);
    _focus.dispose();
    _query.dispose();
    super.dispose();
  }

  Future<void> _load(String query, {bool fromRefresh = false}) async {
    final request = ++_request;
    if (!fromRefresh) {
      setState(() {
        _status = _Status.loading;
        _error = null;
        _refreshing = false;
      });
    } else {
      setState(() {
        _refreshing = true;
        _error = null;
      });
    }
    try {
      final travelers = await ref
          .read(communityApiProvider)
          .travelers(query: query);
      if (!mounted || request != _request) {
        return;
      }
      setState(() {
        _travelers = travelers;
        _applied = query;
        _status = _Status.ready;
        _error = null;
        _refreshing = false;
      });
    } on ApiException catch (error) {
      if (!mounted || request != _request) {
        return;
      }
      setState(() {
        _refreshing = false;
        _error = error.message;
        if (!fromRefresh) {
          _status = _Status.error;
        }
      });
    }
  }

  void _onQuery(String value) {
    setState(() {});
    _debounce?.cancel();
    final next = value.trim();
    if (next == _applied && _status == _Status.ready) {
      return;
    }
    if (next.isEmpty) {
      unawaited(_load('', fromRefresh: _status == _Status.ready));
      return;
    }
    _debounce = Timer(travelersSearchDelay, () {
      if (mounted) {
        unawaited(_load(next, fromRefresh: _status == _Status.ready));
      }
    });
  }

  void _submit(String value) {
    _debounce?.cancel();
    final next = value.trim();
    if (next == _applied && _status == _Status.ready) {
      return;
    }
    unawaited(_load(next, fromRefresh: _status == _Status.ready));
  }

  void _clearQuery() {
    _query.clear();
    _onQuery('');
  }

  void _open(PublicTraveler traveler) {
    context.push('/travelers/${traveler.id}');
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            const _TitleBar(),
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 0),
              child: TextField(
                key: travelersSearchKey,
                controller: _query,
                focusNode: _focus,
                textInputAction: TextInputAction.search,
                style: Theme.of(context).textTheme.bodyLarge,
                onChanged: _onQuery,
                onSubmitted: _submit,
                decoration: InputDecoration(
                  hintText: 'Szukaj po nazwie',
                  prefixIcon: Icon(
                    Icons.search,
                    size: 22,
                    color: _focus.hasFocus || _query.text.isNotEmpty
                        ? context.palette.primaryPressed
                        : AppColors.placeholder,
                  ),
                  suffixIcon: _query.text.isEmpty
                      ? null
                      : IconButton(
                          key: travelersSearchClearKey,
                          onPressed: _clearQuery,
                          icon: const DecoratedBox(
                            decoration: BoxDecoration(
                              color: AppColors.surfaceVariant,
                              shape: BoxShape.circle,
                            ),
                            child: SizedBox(
                              width: 20,
                              height: 20,
                              child: Icon(
                                Icons.close,
                                size: 12,
                                color: AppColors.textSecondary,
                              ),
                            ),
                          ),
                        ),
                ),
              ),
            ),
            if (_refreshing)
              const LinearProgressIndicator(minHeight: 2)
            else
              const SizedBox(height: 2),
            const SizedBox(height: 12),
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
          title: 'Nie udało się wczytać podróżników',
          message:
              _error ??
              'Sprawdź połączenie z internetem i spróbuj ponownie za chwilę.',
          onRetry: () =>
              unawaited(_load(_query.text.trim(), fromRefresh: false)),
        );
      case _Status.ready:
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            if (_error != null)
              _SearchError(
                message: _error!,
                onRetry: () =>
                    unawaited(_load(_query.text.trim(), fromRefresh: true)),
              ),
            Expanded(child: _readyList()),
          ],
        );
    }
  }

  Widget _readyList() {
    if (_travelers.isEmpty) {
      final searched = _applied.isNotEmpty;
      return EmptyStateView(
        icon: Icons.people_outline,
        title: searched
            ? 'Nie znaleziono podróżników'
            : 'Brak publicznych profili',
        message: searched
            ? 'Spróbuj wpisać inną nazwę. Widoczne są '
                  'tylko osoby z publicznym profilem.'
            : 'Widoczne są tylko osoby, które włączyły profil publiczny.',
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
          child: Text(
            'PUBLICZNE PROFILE · ${_travelers.length}',
            style: context.textRoles.listHeader.copyWith(
              color: Theme.of(context).colorScheme.onSurfaceVariant,
            ),
          ),
        ),
        Expanded(
          child: ListView.separated(
            keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 24),
            itemCount: _travelers.length,
            separatorBuilder: (context, index) => Divider(
              height: 1,
              indent: 60,
              color: AppColors.border.withValues(alpha: 0.8),
            ),
            itemBuilder: (context, index) {
              final traveler = _travelers[index];
              return _TravelerRow(
                traveler: traveler,
                colorIndex: index,
                onTap: () => _open(traveler),
              );
            },
          ),
        ),
      ],
    );
  }
}

class _SearchError extends StatelessWidget {
  const _SearchError({required this.message, required this.onRetry});

  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) {
    final warning = context.palette.warning;
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 0, 16, 8),
      child: Material(
        key: travelersSearchErrorKey,
        color: warning.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(12),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(12, 8, 4, 8),
          child: Row(
            children: [
              Expanded(
                child: Text(
                  message,
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: Theme.of(context).colorScheme.onSurface,
                  ),
                ),
              ),
              TextButton(
                onPressed: onRetry,
                child: const Text('Spróbuj ponownie'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

void _leave(BuildContext context) {
  if (context.canPop()) {
    context.pop();
  } else {
    context.go('/trips');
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
            onPressed: () => _leave(context),
            icon: const Icon(Icons.arrow_back),
          ),
          Text('Podróżnicy', style: Theme.of(context).textTheme.titleMedium),
        ],
      ),
    );
  }
}

class _TravelerRow extends StatelessWidget {
  const _TravelerRow({
    required this.traveler,
    required this.colorIndex,
    required this.onTap,
  });

  final PublicTraveler traveler;
  final int colorIndex;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final count = traveler.tripCount;

    return InkWell(
      key: Key('traveler-${traveler.id}'),
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: 12),
        child: Row(
          children: [
            TravelerAvatar(name: traveler.displayName, colorIndex: colorIndex),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    traveler.displayName,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: theme.textTheme.bodyLarge?.copyWith(
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    '$count ${statisticsTripsLabel(count)}',
                    style: theme.textTheme.labelLarge?.copyWith(
                      fontWeight: FontWeight.w400,
                      color: theme.colorScheme.onSurfaceVariant,
                    ),
                  ),
                ],
              ),
            ),
            const Icon(Icons.chevron_right, color: AppColors.placeholder),
          ],
        ),
      ),
    );
  }
}
