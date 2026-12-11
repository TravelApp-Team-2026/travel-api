import 'package:dio/dio.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/auth_api.dart';

class FakeAuthApi extends AuthApi {
  FakeAuthApi() : super(ApiClient(Dio()));

  ApiException? loginError;
  ApiException? registerError;
  int loginCalls = 0;
  int registerCalls = 0;

  @override
  Future<void> register({
    required String email,
    required String password,
    required String displayName,
  }) async {
    registerCalls++;
    if (registerError != null) {
      throw registerError!;
    }
  }

  @override
  Future<String> login({
    required String email,
    required String password,
  }) async {
    loginCalls++;
    if (loginError != null) {
      throw loginError!;
    }
    return 'jwt';
  }
}
