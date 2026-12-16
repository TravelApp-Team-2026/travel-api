import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:travel_app/screens/change_password_screen.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/profile_api.dart';
import 'package:travel_app/services/token_storage.dart';
import 'package:travel_app/theme/app_theme.dart';

import 'fake_profile_api.dart';
import 'memory_token_storage.dart';

void main() {
  const profile = UserProfile(
    id: 1,
    email: 'jan@example.com',
    displayName: 'Jan',
    bio: null,
    isPublic: false,
  );

  testWidgets(
    'matching passwords replace the stored token and leave the screen',
    (tester) async {
      final api = FakeProfileApi(profile)..changedToken = 'fresh-jwt';
      final storage = MemoryTokenStorage('old-jwt');
      final router = _router();
      await _pump(tester, api, storage, router);

      await _fill(tester, current: 'old-password', next: 'new-password-1');
      await _submit(tester);

      expect(api.passwordChanges, 1);
      expect(api.currentPassword, 'old-password');
      expect(api.newPassword, 'new-password-1');
      expect(await storage.getToken(), 'fresh-jwt');
      expect(router.state.uri.path, '/profile');
    },
  );

  testWidgets('a wrong current password stays on the field', (tester) async {
    final api = FakeProfileApi(profile)
      ..passwordError = const ApiException(
        'Przesłane dane są nieprawidłowe.',
        fieldErrors: {'currentPassword': 'Obecne hasło jest nieprawidłowe.'},
      );
    final storage = MemoryTokenStorage('old-jwt');
    await _pump(tester, api, storage, _router());

    await _fill(tester, current: 'nope', next: 'new-password-1');
    await _submit(tester);

    expect(find.text('Obecne hasło jest nieprawidłowe.'), findsOneWidget);
    expect(await storage.getToken(), 'old-jwt');
    expect(_submitButton(tester).onPressed, isNotNull);
  });

  testWidgets('429 blocks the button until Retry-After', (tester) async {
    final api = FakeProfileApi(profile)
      ..passwordError = const ApiException(
        'Zbyt wiele prób. Spróbuj ponownie za 1 min.',
        statusCode: 429,
        retryAfter: Duration(seconds: 60),
      );
    await _pump(tester, api, MemoryTokenStorage('old-jwt'), _router());

    await _fill(tester, current: 'old-password', next: 'new-password-1');
    await _submit(tester);

    expect(
      find.text('Zbyt wiele prób. Spróbuj ponownie za 1 min.'),
      findsOneWidget,
    );
    expect(_submitButton(tester).onPressed, isNull);

    await _submit(tester);
    expect(api.passwordChanges, 1);

    await tester.pump(const Duration(seconds: 60));
    expect(_submitButton(tester).onPressed, isNotNull);
  });

  testWidgets('a new password equal to the current one is not sent', (
    tester,
  ) async {
    final api = FakeProfileApi(profile);
    await _pump(tester, api, MemoryTokenStorage('old-jwt'), _router());

    await _fill(tester, current: 'same-password', next: 'same-password');
    await _submit(tester);

    expect(api.passwordChanges, 0);
    expect(
      find.text('Nowe hasło musi się różnić od obecnego.'),
      findsOneWidget,
    );
  });

  testWidgets('a password outside 8-64 characters is not sent', (tester) async {
    final api = FakeProfileApi(profile);
    await _pump(tester, api, MemoryTokenStorage('old-jwt'), _router());

    await _fill(tester, current: 'old-password', next: 'a' * 65);
    await _submit(tester);

    expect(api.passwordChanges, 0);
    expect(find.text('Hasło musi mieć od 8 do 64 znaków.'), findsOneWidget);
  });

  testWidgets('a password over 72 UTF-8 bytes is not sent', (tester) async {
    final api = FakeProfileApi(profile);
    await _pump(tester, api, MemoryTokenStorage('old-jwt'), _router());

    await _fill(tester, current: 'old-password', next: 'ą' * 40);
    await _submit(tester);

    expect(api.passwordChanges, 0);
    expect(
      find.text(
        'Hasło jest zbyt długie. Skróć je lub użyj mniej znaków specjalnych i polskich liter.',
      ),
      findsOneWidget,
    );
  });

  testWidgets('back is blocked while the change is in flight', (tester) async {
    final gate = Completer<void>();
    final api = FakeProfileApi(profile)..passwordDelay = gate.future;
    final router = _router();
    await _pump(tester, api, MemoryTokenStorage('old-jwt'), router);

    await _fill(tester, current: 'old-password', next: 'new-password-1');
    await tester.tap(find.byType(FilledButton));
    await tester.pump();

    expect(router.state.uri.path, '/profile/password');
    await tester.binding.handlePopRoute();
    await tester.pump();
    expect(router.state.uri.path, '/profile/password');

    gate.complete();
    await tester.pumpAndSettle();
    expect(router.state.uri.path, '/profile');
  });

  testWidgets('passwords that differ are not sent', (tester) async {
    final api = FakeProfileApi(profile);
    await _pump(tester, api, MemoryTokenStorage('old-jwt'), _router());

    final fields = find.byType(TextField);
    await tester.enterText(fields.at(0), 'old-password');
    await tester.enterText(fields.at(1), 'new-password-1');
    await tester.enterText(fields.at(2), 'new-password-2');
    await _submit(tester);

    expect(api.passwordChanges, 0);
    expect(find.text('Hasła nie są takie same'), findsOneWidget);
  });
}

GoRouter _router() {
  return GoRouter(
    initialLocation: '/profile/password',
    routes: [
      GoRoute(
        path: '/profile',
        builder: (context, state) => const Scaffold(body: Text('Profil')),
        routes: [
          GoRoute(
            path: 'password',
            builder: (context, state) => const ChangePasswordScreen(),
          ),
        ],
      ),
    ],
  );
}

Future<void> _pump(
  WidgetTester tester,
  FakeProfileApi api,
  MemoryTokenStorage storage,
  GoRouter router,
) async {
  tester.view.physicalSize = const Size(800, 1600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  addTearDown(router.dispose);
  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        profileApiProvider.overrideWithValue(api),
        tokenStorageProvider.overrideWithValue(storage),
      ],
      child: MaterialApp.router(theme: AppTheme.light, routerConfig: router),
    ),
  );
  await tester.pumpAndSettle();
}

Future<void> _fill(
  WidgetTester tester, {
  required String current,
  required String next,
}) async {
  final fields = find.byType(TextField);
  await tester.enterText(fields.at(0), current);
  await tester.enterText(fields.at(1), next);
  await tester.enterText(fields.at(2), next);
}

Future<void> _submit(WidgetTester tester) async {
  await tester.tap(find.byType(FilledButton), warnIfMissed: false);
  await tester.pumpAndSettle();
}

FilledButton _submitButton(WidgetTester tester) {
  return tester.widget<FilledButton>(find.byType(FilledButton));
}
