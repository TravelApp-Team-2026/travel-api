import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:travel_app/services/api_exception.dart';

void main() {
  group('ApiException', () {
    test('returns detail from ProblemDetail', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        response: Response(
          requestOptions: RequestOptions(path: '/test'),
          data: {
            'type': 'about:blank',
            'title': 'Bad Request',
            'status': 400,
            'detail': 'Nieprawidłowe dane.',
          },
          statusCode: 400,
        ),
        type: DioExceptionType.badResponse,
      );

      final result = ApiException.fromDioException(exception);

      expect(result.message, 'Nieprawidłowe dane.');
    });

    test('keeps field errors next to the message', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        response: Response(
          requestOptions: RequestOptions(path: '/test'),
          data: {
            'title': 'Nieprawidłowe żądanie',
            'detail': 'Przesłane dane są nieprawidłowe.',
            'fieldErrors': {'email': 'Podaj poprawny adres e-mail.'},
          },
          statusCode: 400,
        ),
        type: DioExceptionType.badResponse,
      );

      final result = ApiException.fromDioException(exception);

      expect(result.message, 'Przesłane dane są nieprawidłowe.');
      expect(result.fieldErrors['email'], 'Podaj poprawny adres e-mail.');
    });

    test('returns title when detail is missing', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        response: Response(
          requestOptions: RequestOptions(path: '/test'),
          data: {
            'title': 'Nieprawidłowe żądanie',
          },
          statusCode: 400,
        ),
        type: DioExceptionType.badResponse,
      );

      final result = ApiException.fromDioException(exception);

      expect(result.message, 'Nieprawidłowe żądanie');
    });

    test('reads Retry-After in seconds from a 429 response', () {
      final result = ApiException.fromDioException(
        _tooManyRequests(retryAfter: '90'),
      );

      expect(result.message, 'Zbyt wiele prób. Spróbuj ponownie za 2 min.');
      expect(result.statusCode, 429);
      expect(result.isRateLimited, isTrue);
      expect(result.retryAfter, const Duration(seconds: 90));
    });

    test('429 without Retry-After has no wait time', () {
      final result = ApiException.fromDioException(_tooManyRequests());

      expect(result.isRateLimited, isTrue);
      expect(result.retryAfter, isNull);
    });

    test('invalid Retry-After is ignored', () {
      for (final value in ['abc', '0', '-5', '']) {
        final result = ApiException.fromDioException(
          _tooManyRequests(retryAfter: value),
        );

        expect(result.retryAfter, isNull, reason: 'Retry-After: "$value"');
      }
    });

    test('Retry-After is ignored outside a 429 response', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        response: Response(
          requestOptions: RequestOptions(path: '/test'),
          data: {'detail': 'Nieprawidłowe dane.'},
          statusCode: 400,
          headers: Headers.fromMap({
            'retry-after': ['30'],
          }),
        ),
        type: DioExceptionType.badResponse,
      );

      final result = ApiException.fromDioException(exception);

      expect(result.statusCode, 400);
      expect(result.isRateLimited, isFalse);
      expect(result.retryAfter, isNull);
    });

    test('returns timeout message', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        type: DioExceptionType.connectionTimeout,
      );

      final result = ApiException.fromDioException(exception);

      expect(
        result.message,
        'Serwer nie odpowiedział na czas. Spróbuj ponownie.',
      );
    });

    test('returns connection error message', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        type: DioExceptionType.connectionError,
      );

      final result = ApiException.fromDioException(exception);

      expect(
        result.message,
        'Brak połączenia z serwerem. Sprawdź połączenie internetowe.',
      );
    });

    test('returns server error message', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        response: Response(
          requestOptions: RequestOptions(path: '/test'),
          statusCode: 500,
        ),
        type: DioExceptionType.badResponse,
      );

      final result = ApiException.fromDioException(exception);

      expect(
        result.message,
        'Serwer zwrócił błąd. Spróbuj ponownie później.',
      );
    });

    test('returns default message for other errors', () {
      final exception = DioException(
        requestOptions: RequestOptions(path: '/test'),
        type: DioExceptionType.cancel,
      );

      final result = ApiException.fromDioException(exception);

      expect(
        result.message,
        'Coś poszło nie tak. Spróbuj ponownie.',
      );
    });
  });
}

DioException _tooManyRequests({String? retryAfter}) {
  return DioException(
    requestOptions: RequestOptions(path: '/test'),
    response: Response(
      requestOptions: RequestOptions(path: '/test'),
      data: {
        'title': 'Zbyt wiele prób',
        'status': 429,
        'detail': 'Zbyt wiele prób. Spróbuj ponownie za 2 min.',
      },
      statusCode: 429,
      headers: retryAfter == null
          ? Headers()
          : Headers.fromMap({
              'retry-after': [retryAfter],
            }),
    ),
    type: DioExceptionType.badResponse,
  );
}
