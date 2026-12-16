import 'package:dio/dio.dart';
import 'package:travel_app/services/api_client.dart';
import 'package:travel_app/services/api_exception.dart';
import 'package:travel_app/services/profile_api.dart';

class FakeProfileApi extends ProfileApi {
  FakeProfileApi(this.profile) : super(ApiClient(Dio()));

  UserProfile profile;
  int updates = 0;
  int reads = 0;
  String? displayName;
  String? bio;
  bool? isPublic;
  ApiException? updateError;
  ApiException? loadError;
  ApiException? passwordError;
  int passwordChanges = 0;
  String? currentPassword;
  String? newPassword;
  String changedToken = 'new-jwt';
  Future<void>? passwordDelay;

  @override
  Future<UserProfile> getProfile() async {
    reads++;
    if (loadError != null) {
      throw loadError!;
    }
    return profile;
  }

  @override
  Future<UserProfile> updateProfile({
    required String displayName,
    required String bio,
    required bool isPublic,
  }) async {
    if (updateError != null) {
      throw updateError!;
    }
    updates++;
    this.displayName = displayName;
    this.bio = bio;
    this.isPublic = isPublic;
    final trimmedBio = bio.trim();
    profile = UserProfile(
      id: profile.id,
      email: profile.email,
      displayName: displayName.trim(),
      bio: trimmedBio.isEmpty ? null : trimmedBio,
      isPublic: isPublic,
    );
    return profile;
  }

  @override
  Future<String> changePassword({
    required String currentPassword,
    required String newPassword,
  }) async {
    passwordChanges++;
    this.currentPassword = currentPassword;
    this.newPassword = newPassword;
    final delay = passwordDelay;
    if (delay != null) {
      await delay;
    }
    if (passwordError != null) {
      throw passwordError!;
    }
    return changedToken;
  }
}
