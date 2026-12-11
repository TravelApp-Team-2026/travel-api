import 'package:dio/dio.dart';

class ApiException implements Exception {
  const ApiException(
    this.message, {
    this.fieldErrors = const {},
    this.statusCode,
    this.retryAfter,
  });

  static const _httpTooManyRequests = 429;

  final String message;

  /// Field name to message, from a ProblemDetail `fieldErrors` object.
  final Map<String, String> fieldErrors;

  /// HTTP status of the response, null when there was no response.
  final int? statusCode;

  /// Wait time from the `Retry-After` header of an HTTP 429 response.
  /// Null when the header is missing or is not a positive number of seconds.
  final Duration? retryAfter;

  bool get isRateLimited => statusCode == _httpTooManyRequests;

  factory ApiException.fromDioException(DioException exception) {
    final response = exception.response;
    final data = response?.data;
    final fieldErrors = _fieldErrors(data);
    final statusCode = response?.statusCode;
    final retryAfter = _retryAfter(response);

    if (data is Map) {
      final detail = data['detail'];
      final title = data['title'];

      if (detail is String && detail.isNotEmpty) {
        return ApiException(
          detail,
          fieldErrors: fieldErrors,
          statusCode: statusCode,
          retryAfter: retryAfter,
        );
      }

      if (title is String && title.isNotEmpty) {
        return ApiException(
          title,
          fieldErrors: fieldErrors,
          statusCode: statusCode,
          retryAfter: retryAfter,
        );
      }
    }

    switch (exception.type) {
      case DioExceptionType.connectionTimeout:
      case DioExceptionType.sendTimeout:
      case DioExceptionType.receiveTimeout:
        return const ApiException(
          'Serwer nie odpowiedział na czas. Spróbuj ponownie.',
        );

      case DioExceptionType.connectionError:
        return const ApiException(
          'Brak połączenia z serwerem. Sprawdź połączenie internetowe.',
        );

      case DioExceptionType.badResponse:
        return ApiException(
          'Serwer zwrócił błąd. Spróbuj ponownie później.',
          statusCode: statusCode,
          retryAfter: retryAfter,
        );

      default:
        return const ApiException('Coś poszło nie tak. Spróbuj ponownie.');
    }
  }

  @override
  String toString() => message;

  static Duration? _retryAfter(Response<dynamic>? response) {
    if (response?.statusCode != _httpTooManyRequests) {
      return null;
    }
    final seconds = int.tryParse(
      response?.headers.value('retry-after')?.trim() ?? '',
    );
    if (seconds == null || seconds <= 0) {
      return null;
    }
    return Duration(seconds: seconds);
  }

  static Map<String, String> _fieldErrors(Object? data) {
    if (data is! Map) {
      return const {};
    }
    final raw = data['fieldErrors'];
    if (raw is! Map) {
      return const {};
    }
    return {
      for (final entry in raw.entries)
        if (entry.key is String &&
            entry.value is String &&
            (entry.value as String).isNotEmpty)
          entry.key as String: entry.value as String,
    };
  }
}
