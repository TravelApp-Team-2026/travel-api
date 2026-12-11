import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:travel_app/screens/login_screen.dart';
import 'package:travel_app/screens/register_screen.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/auth_api.dart';
import 'package:travel_app/theme/app_theme.dart';

import 'fake_auth_api.dart';
import 'silent_map_tile_provider.dart';

const _limitMessage = 'Zbyt wiele prób. Spróbuj ponownie za 1 min.';
const _takenMessage =
    'Nie udało się utworzyć konta. Jeśli masz już konto, zaloguj się.';

void main() {
  group('login', () {
    testWidgets('429 shows the message and blocks the button until Retry-After',
        (tester) async {
      final api = FakeAuthApi()
        ..loginError = const ApiException(
          _limitMessage,
          statusCode: 429,
          retryAfter: Duration(seconds: 60),
        );
      await _pump(tester, api, const LoginScreen());

      await _fillLogin(tester);
      await _submit(tester);

      expect(find.text(_limitMessage), findsOneWidget);
      expect(_submitButton(tester).onPressed, isNull);

      await _submit(tester);
      expect(api.loginCalls, 1);

      await tester.pump(const Duration(seconds: 30));
      expect(_submitButton(tester).onPressed, isNull);

      await tester.pump(const Duration(seconds: 31));
      expect(_submitButton(tester).onPressed, isNotNull);
    });

    testWidgets('429 without Retry-After keeps the button enabled', (
      tester,
    ) async {
      final api = FakeAuthApi()
        ..loginError = const ApiException(_limitMessage, statusCode: 429);
      await _pump(tester, api, const LoginScreen());

      await _fillLogin(tester);
      await _submit(tester);

      expect(find.text(_limitMessage), findsOneWidget);
      expect(_submitButton(tester).onPressed, isNotNull);
    });

    testWidgets('wrong credentials keep the button enabled', (tester) async {
      final api = FakeAuthApi()
        ..loginError = const ApiException(
          'Nieprawidłowy e-mail lub hasło.',
          statusCode: 401,
        );
      await _pump(tester, api, const LoginScreen());

      await _fillLogin(tester);
      await _submit(tester);

      expect(find.text('Nieprawidłowy e-mail lub hasło.'), findsOneWidget);
      expect(_submitButton(tester).onPressed, isNotNull);
    });
  });

  group('registration', () {
    testWidgets('429 shows the message and blocks the button until Retry-After',
        (tester) async {
      final api = FakeAuthApi()
        ..registerError = const ApiException(
          _limitMessage,
          statusCode: 429,
          retryAfter: Duration(seconds: 60),
        );
      await _pump(tester, api, const RegisterScreen());

      await _fillRegister(tester);
      await _submit(tester);

      expect(find.text(_limitMessage), findsOneWidget);
      expect(_submitButton(tester).onPressed, isNull);

      await _submit(tester);
      expect(api.registerCalls, 1);

      await tester.pump(const Duration(seconds: 60));
      expect(_submitButton(tester).onPressed, isNotNull);
    });

    testWidgets('409 shows the server message as it is', (tester) async {
      final api = FakeAuthApi()
        ..registerError = const ApiException(_takenMessage, statusCode: 409);
      await _pump(tester, api, const RegisterScreen());

      await _fillRegister(tester);
      await _submit(tester);

      expect(find.text(_takenMessage), findsOneWidget);
      expect(_submitButton(tester).onPressed, isNotNull);
      expect(api.registerCalls, 1);
      expect(api.loginCalls, 0);
    });
  });
}

Future<void> _pump(WidgetTester tester, FakeAuthApi api, Widget screen) async {
    tester.view.physicalSize = const Size(800, 1600);
  tester.view.devicePixelRatio = 1;
  addTearDown(tester.view.resetPhysicalSize);
  addTearDown(tester.view.resetDevicePixelRatio);
  await tester.pumpWidget(
    ProviderScope(
      overrides: [
        silentMapTilesOverride,
        authApiProvider.overrideWithValue(api),
      ],
      child: MaterialApp(theme: AppTheme.light, home: screen),
    ),
  );
  await tester.pumpAndSettle();
}

Future<void> _fillLogin(WidgetTester tester) async {
  final fields = find.byType(TextField);
  await tester.enterText(fields.at(0), 'jan@example.com');
  await tester.enterText(fields.at(1), 'haslo1234');
}

Future<void> _fillRegister(WidgetTester tester) async {
  final fields = find.byType(TextField);
  await tester.enterText(fields.at(0), 'Jan');
  await tester.enterText(fields.at(1), 'jan@example.com');
  await tester.enterText(fields.at(2), 'haslo1234');
  await tester.enterText(fields.at(3), 'haslo1234');
}

Future<void> _submit(WidgetTester tester) async {
  await tester.tap(find.byType(FilledButton), warnIfMissed: false);
  await tester.pumpAndSettle();
}

FilledButton _submitButton(WidgetTester tester) {
  return tester.widget<FilledButton>(find.byType(FilledButton));
}
